package com.tunnelbroker

import com.tunnelbroker.core.Prober
import com.tunnelbroker.data.ProxyCfg
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class ProberTest {

    private fun line(text: String) = Prober.isOk(ByteArrayInputStream(text.toByteArray(Charsets.US_ASCII)))

    @Test
    fun noContentIsOk() {
        assertTrue(line("HTTP/1.1 204 No Content\r\n\r\n"))
    }

    @Test
    fun otherStatusesAreNotOk() {
        // Прокси может ответить 200/302 — значит, запрос дошёл не туда, куда мы его послали.
        assertFalse(line("HTTP/1.1 200 OK\r\n\r\n"))
        assertFalse(line("HTTP/1.1 302 Found\r\n\r\n"))
        assertFalse(line("HTTP/1.1 403 Forbidden\r\n\r\n"))
        assertFalse(line("HTTP/1.1 511 Network Authentication Required\r\n\r\n"))
    }

    @Test
    fun garbageIsNotOk() {
        assertFalse(line(""))
        assertFalse(line("HTTP/1.1\r\n"))
        assertFalse(line("204\r\n"))
        assertFalse(Prober.isOk(ByteArrayInputStream(ByteArray(0))))
    }

    /**
     * Живой Tor отвечает на CONNECT только после того, как построит цепочку, — секундами.
     * Раньше рукопожатие ждало `probeTimeoutMs` (800 мс), и Orbot каждый раз выглядел
     * лежащим: туннель работал, а проба говорила «нет».
     */
    @Test
    fun slowHandshakeIsNotMistakenForDeadProxy() {
        SlowSocks5(delayMs = 2_000).use { srv ->
            val proxy = ProxyCfg(id = "slow", label = "slow", host = "127.0.0.1", port = srv.port)
            assertNull(
                "рукопожатие должно ждать свой таймаут, а не 800 мс connect",
                Prober.probe(proxy, timeoutMs = 800, kind = Prober.Kind.Http),
            )
        }
    }
}

/** Заглушка SOCKS5: принимает TCP, молчит [delayMs] (как Tor на построении цепочки), потом отвечает. */
private class SlowSocks5(private val delayMs: Long) : Closeable {
    private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = server.localPort

    private val worker = thread(isDaemon = true, name = "slow-socks5") { serve() }

    override fun close() {
        runCatching { server.close() }
        worker.join(1_000)
    }

    private fun serve() {
        try {
            server.accept().use { s: Socket ->
                val input = s.getInputStream()
                val out = s.getOutputStream()

                val greet = input.readFully(2)
                input.readFully(greet[1].toInt() and 0xFF) // методы
                Thread.sleep(delayMs)
                out.write(byteArrayOf(0x05, 0x00))
                out.flush()

                val request = input.readFully(4)
                when (request[3].toInt() and 0xFF) {
                    0x01 -> input.readFully(4)
                    0x03 -> input.readFully(input.readFully(1)[0].toInt() and 0xFF)
                    else -> return
                }
                input.readFully(2) // порт
                out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()

                readUntilBlankLine(input)
                out.write("HTTP/1.1 204 No Content\r\n\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }
        } catch (_: IOException) {
            // Клиент закрыл соединение первым — для теста это не ошибка.
        }
    }
}

/** `InputStream.read` может вернуть меньше запрошенного; для протокола нужен ровно n байт. */
private fun InputStream.readFully(n: Int): ByteArray {
    val buf = ByteArray(n)
    var off = 0
    while (off < n) {
        val read = read(buf, off, n - off)
        if (read < 0) throw IOException("eof after $off of $n")
        off += read
    }
    return buf
}

private fun readUntilBlankLine(input: InputStream) {
    var matched = 0
    while (matched < 4) {
        val b = input.read()
        if (b < 0) return
        matched = when {
            b == '\r'.code && matched == 0 -> 1
            b == '\n'.code && matched == 1 -> 2
            b == '\r'.code && matched == 2 -> 3
            b == '\n'.code && matched == 3 -> 4
            else -> if (b == '\r'.code) 1 else 0
        }
    }
}