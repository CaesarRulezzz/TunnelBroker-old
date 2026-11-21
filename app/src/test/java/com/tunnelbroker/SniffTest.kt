package com.tunnelbroker

import com.tunnelbroker.core.HeadInputStream
import com.tunnelbroker.core.Sniff
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class SniffTest {

    @Test
    fun sniIsReadFromClientHello() {
        assertEquals("ya.ru", Sniff.host(clientHello("ya.ru")))
        assertEquals("lenta.ru", Sniff.host(clientHello("lenta.ru")))
    }

    @Test
    fun incompleteClientHelloGivesNull() {
        val full = clientHello("ya.ru")
        // Всё, кроме последних байт записи: домен ещё не дочитан.
        assertNull(Sniff.host(full.copyOf(full.size - 4)))
    }

    @Test
    fun httpHostIsReadFromRequest() {
        val req = "GET /index.html HTTP/1.1\r\nHost: example.com:8080\r\nUser-Agent: x\r\n\r\n"
        assertEquals("example.com", Sniff.host(req.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun httpHostWithoutPortAndIncompleteLine() {
        val ok = "GET / HTTP/1.1\r\nHost: Sub.Example.COM.\r\n\r\n"
        assertEquals("sub.example.com", Sniff.host(ok.toByteArray(Charsets.ISO_8859_1)))
        val partial = "GET / HTTP/1.1\r\nHost: example.co"
        assertNull(Sniff.host(partial.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun nonTlsNonHttpGivesNull() {
        assertNull(Sniff.host("SSH-2.0-OpenSSH_9.6\r\n".toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun mightGrowOnlyForTlsAndHttp() {
        assertTrue(Sniff.mightGrow(ByteArray(0), 0))
        assertTrue(Sniff.mightGrow(byteArrayOf(0x16), 1))
        assertTrue(Sniff.mightGrow("GE".toByteArray(Charsets.ISO_8859_1), 2))
        assertTrue(Sniff.mightGrow("GET /".toByteArray(Charsets.ISO_8859_1), 5))
        assertFalse(Sniff.mightGrow("SSH-".toByteArray(Charsets.ISO_8859_1), 4))
    }

    @Test
    fun headInputStreamReplaysPeekedBytes() {
        val head = "abc".toByteArray(Charsets.ISO_8859_1)
        val rest = "def".toByteArray(Charsets.ISO_8859_1)
        val stream = HeadInputStream(head, ByteArrayInputStream(rest))
        val out = ByteArrayOutputStream()
        stream.copyTo(out)
        assertArrayEquals("abcdef".toByteArray(Charsets.ISO_8859_1), out.toByteArray())
    }

    /** Настоящий по форме TLS 1.2 ClientHello с одним расширением server_name. */
    private fun clientHello(sni: String): ByteArray {
        val name = sni.toByteArray(Charsets.US_ASCII)
        val serverName = ByteArray(5 + name.size)
        val listLen = 1 + 2 + name.size
        serverName[0] = (listLen shr 8).toByte()
        serverName[1] = listLen.toByte()
        serverName[2] = 0
        serverName[3] = (name.size shr 8).toByte()
        serverName[4] = name.size.toByte()
        name.copyInto(serverName, 5)

        val ext = ByteArray(4 + serverName.size)
        ext[2] = (serverName.size shr 8).toByte()
        ext[3] = serverName.size.toByte()
        serverName.copyInto(ext, 4)

        val body = ByteArrayOutputStream()
        body.write(byteArrayOf(0x03, 0x03)) // версия клиента
        body.write(ByteArray(32)) // random
        body.write(0) // session id
        body.write(byteArrayOf(0x00, 0x02, 0x00, 0x2f)) // наборы шифров
        body.write(byteArrayOf(0x01, 0x00)) // сжатие
        body.write(byteArrayOf((ext.size shr 8).toByte(), ext.size.toByte()))
        body.write(ext)

        val hs = body.toByteArray()
        val record = ByteArrayOutputStream()
        record.write(byteArrayOf(0x16, 0x03, 0x01))
        record.write(byteArrayOf(((hs.size + 4) shr 8).toByte(), (hs.size + 4).toByte()))
        record.write(byteArrayOf(0x01))
        record.write(byteArrayOf((hs.size shr 16).toByte(), (hs.size shr 8).toByte(), hs.size.toByte()))
        record.write(hs)
        return record.toByteArray()
    }
}
