package com.tunnelbroker.core

import android.util.Log
import com.tunnelbroker.data.ProxyCfg
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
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
            val route = router.pick(target.host)
            onConnection()

            val upstream = when (route) {
                is Route.Via -> connectVia(route.proxy, target, cout)
                Route.Direct -> connectDirect(target, cout)
                Route.None -> {
                    Socks5.writeReply(cout, Socks5.REP_GENERAL_FAILURE)
                    Log.d(TAG, "$host:${target.port} -> no proxy available")
                    null
                }
            } ?: return

            (route as? Route.Via)?.let { onUpstreamOk(it.proxy.id) }
            upstream.soTimeout = 0
            client.soTimeout = 0
            Socks5.writeReply(cout, Socks5.REP_SUCCESS)
            pump(client, upstream)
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

    /** Подключение через upstream-прокси. null — клиенту уже отправлен отказ. */
    private fun connectVia(proxy: ProxyCfg, target: Target, cout: OutputStream): Socket? {
        val upstream = Socket()
        try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress(proxy.host, proxy.port), HANDSHAKE_TIMEOUT_MS)
            upstream.soTimeout = HANDSHAKE_TIMEOUT_MS
            Socks5.connectUpstream(
                upstream.getInputStream(), upstream.getOutputStream(), target, proxy.user, proxy.pass,
            )
            return upstream
        } catch (e: Socks5Exception) {
            upstream.close()
            Socks5.writeReply(cout, e.rep)
            Log.d(TAG, "${target.host}:${target.port} -> ${proxy.label} refused rep=${e.rep}")
            return null
        } catch (e: IOException) {
            upstream.close()
            Socks5.writeReply(cout, Socks5.REP_NETWORK_UNREACHABLE)
            Log.d(TAG, "${target.host}:${target.port} -> ${proxy.label} unreachable: ${e.message}")
            return null
        }
    }

    /**
     * Прямой выход: имя резолвит телефон, соединение идёт мимо прокси.
     * Резерва нет намеренно — правило «напрямую» обещает именно отсутствие прокси.
     */
    private fun connectDirect(target: Target, cout: OutputStream): Socket? {
        val upstream = Socket()
        return try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress(target.host, target.port), HANDSHAKE_TIMEOUT_MS)
            upstream
        } catch (e: IOException) {
            upstream.close()
            val rep = when (e) {
                is UnknownHostException -> Socks5.REP_HOST_UNREACHABLE
                is ConnectException -> Socks5.REP_CONNECTION_REFUSED
                else -> Socks5.REP_NETWORK_UNREACHABLE
            }
            Socks5.writeReply(cout, rep)
            Log.d(TAG, "${target.host}:${target.port} -> direct failed: ${e.message}")
            null
        }
    }

    /** Два направления, буфер 16 КБ. EOF одной стороны → shutdownOutput другой. */
    private fun pump(a: Socket, b: Socket) {
        val t1 = Thread {
            runCatching { a.getInputStream().copyTo(b.getOutputStream(), PUMP_BUFFER) }
            runCatching { b.shutdownOutput() }
        }.apply { isDaemon = true; start() }
        runCatching { b.getInputStream().copyTo(a.getOutputStream(), PUMP_BUFFER) }
        runCatching { a.shutdownOutput() }
        runCatching { t1.join(1_000) }
        runCatching { b.close() }
    }

    private companion object {
        const val TAG = "tb-server"
        const val HANDSHAKE_TIMEOUT_MS = 10_000
        const val PUMP_BUFFER = 16 * 1024
    }
}
