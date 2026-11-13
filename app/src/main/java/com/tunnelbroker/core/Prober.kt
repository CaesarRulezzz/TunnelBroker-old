package com.tunnelbroker.core

import com.tunnelbroker.data.ProxyCfg
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Проверяем не «порт открыт» и не «нас пустили», а «через этот прокси ходит
 * интернет». Две глубины проверки, различающиеся ценой и достоверностью:
 * HTTP ~244 Б, TLS ~6.4 КБ.
 */
object Prober {
    /** Эталонный эндпоинт Google: 204 и пустое тело, если всё в порядке. */
    internal const val HOST = "www.gstatic.com"
    internal const val PATH = "/generate_204"
    internal const val OK_STATUS = 204
    internal const val PORT_TLS = 443
    internal const val PORT_HTTP = 80

    /**
     * Бюджет на всё, что после TCP-connect: SOCKS5-рукопожатие, TLS и чтение ответа.
     * 800 мс хватает на connect к прокси, но не на рукопожатие: Tor строит цепочку
     * секундами, и с коротким таймаутом живой Orbot каждый раз выглядел лежащим.
     * Прокси, принявший CONNECT и замолчавший, отвалится по этому таймауту,
     * а не подвесит очередь проб.
     */
    private const val HANDSHAKE_TIMEOUT_MS = 10_000

    /** Насколько глубоко копаем. */
    enum class Kind {
        /** Открытый HTTP-запрос: ловит «прокси жив, но наружу не ходит». ~244 Б. */
        Http,

        /** TLS с проверкой сертификата: ловит ещё и подмену ответа. ~6.4 КБ. */
        Tls,
    }

    /** Почему проба не прошла. Нужно, чтобы отказ был виден человеку, а не тонул в `false`. */
    enum class Failure {
        /** Прокси не принял TCP-соединение: не запущен или не тот порт. */
        Connect,

        /** Соединение принято, но за отведённое время никто не ответил: медленный Tor. */
        Timeout,

        /** Прокси отказал в CONNECT (свой код ответа SOCKS5). */
        Refused,

        /** Прокси пропустил CONNECT, но TLS-рукопожатие не удалось. */
        Tls,

        /** Ответ пришёл, но не тот, что ждём: 200/302/511 вместо 204. */
        Response,

        /** Что-то ещё. */
        Other,
    }

    /** null — прокси жив и пропускает трафик; иначе причина отказа. */
    fun probe(proxy: ProxyCfg, timeoutMs: Long, kind: Kind): Failure? {
        return try {
            Socket().use { s ->
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(proxy.host, proxy.port), timeoutMs.toInt())
                // Бюджет TCP-connect тут не годится: Tor строит цепочку секундами.
                s.soTimeout = HANDSHAKE_TIMEOUT_MS
                val secure = kind == Kind.Tls
                val port = if (secure) PORT_TLS else PORT_HTTP
                Socks5.connectUpstream(
                    s.getInputStream(),
                    s.getOutputStream(),
                    Target(HOST, port, isIp = false),
                    proxy.user,
                    proxy.pass,
                )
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
                if (isOk(channel.getInputStream())) null else Failure.Response
            }
        } catch (e: Socks5Exception) {
            Failure.Refused
        } catch (e: SocketTimeoutException) {
            Failure.Timeout
        } catch (e: ConnectException) {
            Failure.Connect
        } catch (e: SSLException) {
            Failure.Tls
        } catch (t: Throwable) {
            Failure.Other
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
