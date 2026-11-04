package com.tunnelbroker.core

import com.tunnelbroker.data.ProxyCfg
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Проверяем не «порт открыт» и не «нас пустили», а «через этот прокси ходит
 * интернет». Три глубины проверки, различающиеся ценой и достоверностью:
 * хендшейк ~30 Б, HTTP ~244 Б, TLS ~6.4 КБ.
 */
object Prober {
    /** Эталонный эндпоинт Google: 204 и пустое тело, если всё в порядке. */
    internal const val HOST = "www.gstatic.com"
    internal const val PATH = "/generate_204"
    internal const val OK_STATUS = 204
    internal const val PORT_TLS = 443
    internal const val PORT_HTTP = 80

    /**
     * Отдельный бюджет на TLS+HTTP: 800 мс хватает на connect к прокси, но через
     * Tor рукопожатие дольше. Прокси, принявший CONNECT и замолчавший, отвалится
     * по этому таймауту, а не подвесит очередь проб.
     */
    private const val HANDSHAKE_TIMEOUT_MS = 4_000

    /** Насколько глубоко копаем. */
    enum class Kind {
        /** Только SOCKS5-CONNECT: прокси пустил нас к gstatic. ~30 Б. */
        Handshake,

        /** Открытый HTTP-запрос: ловит «прокси жив, но наружу не ходит». ~244 Б. */
        Http,

        /** TLS с проверкой сертификата: ловит ещё и подмену ответа. ~6.4 КБ. */
        Tls,
    }

    fun probe(proxy: ProxyCfg, timeoutMs: Long, kind: Kind = Kind.Tls): Boolean {
        return try {
            Socket().use { s ->
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(proxy.host, proxy.port), timeoutMs.toInt())
                s.soTimeout = timeoutMs.toInt()
                val secure = kind == Kind.Tls
                val port = if (secure) PORT_TLS else PORT_HTTP
                Socks5.connectUpstream(
                    s.getInputStream(),
                    s.getOutputStream(),
                    Target(HOST, port, isIp = false),
                    proxy.user,
                    proxy.pass,
                )
                if (kind == Kind.Handshake) return true

                s.soTimeout = HANDSHAKE_TIMEOUT_MS
                val channel = if (secure) {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    (factory.createSocket(s, HOST, port, true) as SSLSocket).also {
                        it.soTimeout = HANDSHAKE_TIMEOUT_MS
                        it.startHandshake()
                    }
                } else {
                    s
                }
                val request = "GET $PATH HTTP/1.1\r\n" +
                    "Host: $HOST\r\n" +
                    "User-Agent: TunnelBroker\r\n" +
                    "Connection: close\r\n\r\n"
                channel.outputStream.write(request.toByteArray(Charsets.US_ASCII))
                channel.outputStream.flush()
                isOk(channel.getInputStream())
            }
        } catch (t: Throwable) {
            false
        }
    }

    /** Строка статуса вида `HTTP/1.1 204 No Content`. Всё прочее — цепочка не работает. */
    internal fun isOk(input: InputStream): Boolean {
        val line = readLine(input) ?: return false
        val parts = line.trim().split(' ')
        return parts.size >= 2 && parts[1].toIntOrNull() == OK_STATUS
    }

    /** Читаем только первую строку ответа: тело 204 пустое, остальное нам не нужно. */
    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 128) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString().takeIf { it.isNotEmpty() }
    }
}
