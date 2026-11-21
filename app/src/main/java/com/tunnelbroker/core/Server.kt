package com.tunnelbroker.core

import android.util.Log
import com.tunnelbroker.data.ProxyCfg
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * SOCKS5-сервер на loopback. Каждое входящее соединение — задача в пуле:
 * handshake с клиентом, выбор upstream через [router], handshake с upstream, затем перекачка.
 */
class Server(
    private val router: Router,
    private val onConnection: () -> Unit = {},
    /** Прокси принял CONNECT и пропускает трафик — единственное честное доказательство, что он жив. */
    private val onUpstreamOk: (String) -> Unit = {},
) {
    /** Логин/пароль, которые обязан предъявить локальный клиент. null — без авторизации. */
    @Volatile var localAuth: Pair<String, String>? = null

    @Volatile private var socket: ServerSocket? = null
    @Volatile private var running = false
    private var acceptor: Thread? = null
    private var pool: ExecutorService? = null
    private val seq = AtomicInteger(0)
    private val inFlight = AtomicInteger(0)

    val isRunning: Boolean get() = running
    val connectionCount: Int get() = inFlight.get()

    /** Идемпотентен: повторный вызов при живом сервере ничего не делает. */
    fun start(port: Int): Boolean {
        if (running) return true
        val ss = try {
            ServerSocket().apply {
                reuseAddress = true
                // Явно IPv4: getLoopbackAddress() на части устройств отдаёт ::1, и тогда
                // клиент, настроенный на 127.0.0.1:1080, до нас не доходит.
                // ponytail: слушаем только v4; если понадобится localhost→::1, добавить второй сокет.
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 64)
            }
        } catch (e: IOException) {
            Log.e(TAG, "bind $port failed: ${e.message}")
            return false
        }
        socket = ss
        running = true
        pool = Executors.newCachedThreadPool { r ->
            Thread(r, "tb-conn-${seq.incrementAndGet()}").apply { isDaemon = true }
        }
        acceptor = Thread({ acceptLoop(ss) }, "tb-accept").apply {
            isDaemon = true
            start()
        }
        Log.d(TAG, "listening on 127.0.0.1:$port")
        return true
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        acceptor?.interrupt()
        acceptor = null
        pool?.shutdownNow()
        pool = null
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running) {
            val client = try {
                ss.accept()
            } catch (e: IOException) {
                if (running) Log.w(TAG, "accept failed: ${e.message}")
                break
            }
            val p = pool ?: break
            inFlight.incrementAndGet()
            p.execute { handle(client) }
        }
    }

    private fun handle(client: Socket) {
        var host: String? = null
        try {
            client.soTimeout = HANDSHAKE_TIMEOUT_MS
            client.tcpNoDelay = true
            val cin = client.getInputStream()
            val cout = client.getOutputStream()

            val auth = localAuth
            val method = Socks5.readGreeting(cin, requireAuth = auth != null)
            if (method == Socks5.METHOD_NONE_ACCEPTABLE) {
                cout.write(byteArrayOf(Socks5.VERSION.toByte(), Socks5.METHOD_NONE_ACCEPTABLE.toByte()))
                cout.flush()
                return
            }
            cout.write(byteArrayOf(Socks5.VERSION.toByte(), method.toByte()))
            cout.flush()
            if (method == Socks5.METHOD_USERPASS) {
                val (u, p) = Socks5.readAuth(cin)
                val ok = auth != null && u == auth.first && p == auth.second
                Socks5.writeAuthReply(cout, ok)
                if (!ok) {
                    Log.d(TAG, "auth rejected for user '$u'")
                    return
                }
            }

            val target = Socks5.readRequest(cin)
            host = target.host
            onConnection()

            var route = router.pick(target.host)
            var clientIn: InputStream = cin
            val upstream: Socket
            if (router.wantsSniff(target)) {
                // Клиент ждёт нашего ответа, чтобы прислать ClientHello: отвечаем сразу,
                // домен узнаём из первых байт и уже по нему выбираем маршрут.
                Socks5.writeReply(cout, Socks5.REP_SUCCESS)
                val peek = peek(cin, client)
                clientIn = HeadInputStream(peek.head, cin)
                val name = peek.host
                if (name != null) {
                    val byName = router.pick(name)
                    if (byName != route) {
                        Log.d(TAG, "$host:${target.port} -> '$name': другой маршрут")
                        route = byName
                    }
                }
                // Прокси сам резолвит имя: в SOCKS5-запросе уходит домен, а не адрес.
                // Это важно, когда DNS клиента отдаёт подставные адреса (fake-IP AdGuard) —
                // такой адрес снаружи не существует, а имя прокси резолвит у себя.
                val via = if (name != null && route is Route.Via) target.copy(host = name, isIp = false) else target
                val (up, rep) = open(route, via)
                if (up == null) {
                    // Ответ уже отправлен: остаётся только закрыть, отказ прилетит клиенту как обрыв.
                    Log.d(TAG, "$host:${target.port} -> $route failed after sniff rep=$rep")
                    return
                }
                upstream = up
            } else {
                val (up, rep) = open(route, target)
                if (up == null) {
                    Socks5.writeReply(cout, rep)
                    Log.d(TAG, "$host:${target.port} -> отказ rep=$rep")
                    return
                }
                upstream = up
                Socks5.writeReply(cout, Socks5.REP_SUCCESS)
            }

            (route as? Route.Via)?.let { onUpstreamOk(it.proxy.id) }
            upstream.soTimeout = 0
            client.soTimeout = 0
            pump(client, clientIn, upstream)
        } catch (e: Socks5Exception) {
            runCatching { Socks5.writeReply(client.getOutputStream(), e.rep) }
            Log.d(TAG, "handshake reject rep=${e.rep}: ${e.message}")
        } catch (e: Throwable) {
            Log.d(TAG, "conn closed: ${e.message}")
        } finally {
            inFlight.decrementAndGet()
            runCatching { client.close() }
        }
    }

    /** Соединение по маршруту: сокет либо код отказа (ответ клиенту ещё не отправлен). */
    private fun open(route: Route, target: Target): Pair<Socket?, Int> = when (route) {
        is Route.Via -> openVia(route.proxy, target)
        Route.Direct -> openDirect(target)
        Route.None -> null to Socks5.REP_GENERAL_FAILURE
    }

    /** Подключение через upstream-прокси. */
    private fun openVia(proxy: ProxyCfg, target: Target): Pair<Socket?, Int> {
        val upstream = Socket()
        return try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress(proxy.host, proxy.port), HANDSHAKE_TIMEOUT_MS)
            upstream.soTimeout = HANDSHAKE_TIMEOUT_MS
            Socks5.connectUpstream(
                upstream.getInputStream(), upstream.getOutputStream(), target, proxy.user, proxy.pass,
            )
            upstream to Socks5.REP_SUCCESS
        } catch (e: Socks5Exception) {
            upstream.close()
            Log.d(TAG, "${target.host}:${target.port} -> ${proxy.label} refused rep=${e.rep}")
            null to e.rep
        } catch (e: IOException) {
            upstream.close()
            Log.d(TAG, "${target.host}:${target.port} -> ${proxy.label} unreachable: ${e.message}")
            null to Socks5.REP_NETWORK_UNREACHABLE
        }
    }

    /**
     * Прямой выход: имя резолвит телефон, соединение идёт мимо прокси.
     * Резерва нет намеренно — правило «напрямую» обещает именно отсутствие прокси.
     */
    private fun openDirect(target: Target): Pair<Socket?, Int> {
        val upstream = Socket()
        return try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress(target.host, target.port), HANDSHAKE_TIMEOUT_MS)
            upstream to Socks5.REP_SUCCESS
        } catch (e: IOException) {
            upstream.close()
            val rep = when (e) {
                is UnknownHostException -> Socks5.REP_HOST_UNREACHABLE
                is ConnectException -> Socks5.REP_CONNECTION_REFUSED
                else -> Socks5.REP_NETWORK_UNREACHABLE
            }
            Log.d(TAG, "${target.host}:${target.port} -> direct failed: ${e.message}")
            null to rep
        }
    }

    /** Первые байты клиента после CONNECT: домен из TLS SNI или HTTP `Host`. */
    private fun peek(cin: InputStream, client: Socket): Peek {
        val buf = ByteArray(SNIFF_MAX)
        var n = 0
        val old = client.soTimeout
        client.soTimeout = SNIFF_TIMEOUT_MS
        try {
            while (n < buf.size) {
                if (n > 0 && !Sniff.mightGrow(buf, n)) break
                val r = cin.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
                if (Sniff.host(buf, n) != null) break
            }
        } catch (_: SocketTimeoutException) {
            // Клиент молчит — домен узнать не из чего, маршрут остаётся по IP.
        } finally {
            client.soTimeout = old
        }
        return Peek(buf.copyOf(n), Sniff.host(buf, n))
    }

    private class Peek(val head: ByteArray, val host: String?)

    /** Два направления, буфер 16 КБ. EOF одной стороны → shutdownOutput другой. */
    private fun pump(client: Socket, cin: InputStream, upstream: Socket) {
        val t1 = Thread {
            runCatching { cin.copyTo(upstream.getOutputStream(), PUMP_BUFFER) }
            runCatching { upstream.shutdownOutput() }
        }.apply { isDaemon = true; start() }
        runCatching { upstream.getInputStream().copyTo(client.getOutputStream(), PUMP_BUFFER) }
        runCatching { client.shutdownOutput() }
        runCatching { t1.join(1_000) }
        runCatching { upstream.close() }
    }

    private companion object {
        const val TAG = "tb-server"
        const val HANDSHAKE_TIMEOUT_MS = 10_000
        const val PUMP_BUFFER = 16 * 1024

        /** Сколько ждём первых байт клиента, чтобы узнать домен. */
        const val SNIFF_TIMEOUT_MS = 800
        const val SNIFF_MAX = 4096
    }
}
