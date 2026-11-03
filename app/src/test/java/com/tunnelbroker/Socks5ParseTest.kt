package com.tunnelbroker

import com.tunnelbroker.core.Socks5
import com.tunnelbroker.core.Socks5Exception
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException

class Socks5ParseTest {

    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    private fun stream(vararg b: Int) = ByteArrayInputStream(bytes(*b))

    @Test
    fun greetingWithoutAuthPicksNoAuth() {
        assertEquals(Socks5.METHOD_NO_AUTH, Socks5.readGreeting(stream(0x05, 0x01, 0x00), requireAuth = false))
        assertEquals(Socks5.METHOD_NO_AUTH, Socks5.readGreeting(stream(0x05, 0x02, 0x02, 0x00), requireAuth = false))
    }

    @Test
    fun greetingWithAuthRefusesNoAuth() {
        assertEquals(Socks5.METHOD_NONE_ACCEPTABLE, Socks5.readGreeting(stream(0x05, 0x01, 0x00), requireAuth = true))
        assertEquals(Socks5.METHOD_NONE_ACCEPTABLE, Socks5.readGreeting(stream(0x05, 0x01, 0x02).let { it }, requireAuth = false))
        assertEquals(Socks5.METHOD_NONE_ACCEPTABLE, Socks5.readGreeting(stream(0x05, 0x00), requireAuth = false))
        assertEquals(Socks5.METHOD_USERPASS, Socks5.readGreeting(stream(0x05, 0x02, 0x00, 0x02), requireAuth = true))
    }

    @Test
    fun authCredentialsParsed() {
        val raw = bytes(0x01, 0x04) + "user".toByteArray() + bytes(0x04) + "pass".toByteArray()
        val (u, p) = Socks5.readAuth(ByteArrayInputStream(raw))
        assertEquals("user", u)
        assertEquals("pass", p)
    }

    @Test
    fun authReplyBytesAreWellFormed() {
        val ok = ByteArrayOutputStream().also { Socks5.writeAuthReply(it, true) }
        val no = ByteArrayOutputStream().also { Socks5.writeAuthReply(it, false) }
        assertTrue(ok.toByteArray().contentEquals(byteArrayOf(0x01, 0x00)))
        assertTrue(no.toByteArray().contentEquals(byteArrayOf(0x01, 0x01)))
    }

    @Test
    fun upstreamHandshakeSendsPasswordWhenServerAsks() {
        // upstream: 05 02 (просит пароль), 01 00 (принял), затем 05 00 00 01 + BND
        val upstream = ByteArrayInputStream(
            byteArrayOf(0x05, 0x02, 0x01, 0x00, 0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0)
        )
        val out = ByteArrayOutputStream()
        Socks5.connectUpstream(
            upstream, out,
            com.tunnelbroker.core.Target("example.com", 443, isIp = false), "user", "pass",
        )
        val sent = out.toByteArray()
        // 05 02 00 02 | 01 04 user 04 pass | запрос CONNECT
        assertEquals(0x05, sent[0].toInt())
        assertEquals(0x02, sent[1].toInt())
        assertEquals(0x02, sent[3].toInt())
        assertEquals(0x01, sent[4].toInt())
        assertEquals(4, sent[5].toInt())
        assertEquals("user", String(sent, 6, 4))
        assertEquals(4, sent[10].toInt())
        assertEquals("pass", String(sent, 11, 4))
        assertEquals(0x05, sent[15].toInt())
        assertEquals(0x01, sent[16].toInt())
    }

    @Test
    fun upstreamAuthRejectionIsNotAllowed() {
        val upstream = ByteArrayInputStream(byteArrayOf(0x05, 0x02, 0x01, 0x01))
        val e = runCatching {
            Socks5.connectUpstream(
                upstream, ByteArrayOutputStream(),
                com.tunnelbroker.core.Target("a.com", 80, isIp = false), "user", "bad",
            )
        }.exceptionOrNull()
        assertEquals(Socks5.REP_NOT_ALLOWED, (e as Socks5Exception).rep)
    }

    @Test
    fun domainRequestParsed() {
        val raw = bytes(0x05, 0x01, 0x00, 0x03, 0x0B) + "example.com".toByteArray() + bytes(0x01, 0xBB)
        val t = Socks5.readRequest(ByteArrayInputStream(raw))
        assertEquals("example.com", t.host)
        assertEquals(443, t.port)
        assertFalse(t.isIp)
    }

    @Test
    fun ipv4RequestParsed() {
        val t = Socks5.readRequest(stream(0x05, 0x01, 0x00, 0x01, 192, 168, 1, 10, 0x00, 0x50))
        assertEquals("192.168.1.10", t.host)
        assertEquals(80, t.port)
        assertTrue(t.isIp)
    }

    @Test
    fun ipv6RequestParsed() {
        // 15 нулей + 0x01 = ::1, затем порт 8080.
        val addr = ByteArray(15) { 0x00.toByte() } + bytes(0x01)
        val raw = bytes(0x05, 0x01, 0x00, 0x04) + addr + bytes(0x1F, 0x90)
        val t = Socks5.readRequest(ByteArrayInputStream(raw))
        assertEquals("0:0:0:0:0:0:0:1", t.host)
        assertEquals(8080, t.port)
        assertTrue(t.isIp)
    }

    @Test
    fun nonConnectCommandRejectedWithCode7() {
        val e = runCatching { Socks5.readRequest(stream(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0)) }.exceptionOrNull()
        assertTrue(e is Socks5Exception)
        assertEquals(Socks5.REP_COMMAND_NOT_SUPPORTED, (e as Socks5Exception).rep)
    }

    @Test
    fun unknownAtypRejectedWithCode8() {
        val e = runCatching { Socks5.readRequest(stream(0x05, 0x01, 0x00, 0x09, 1, 2, 3)) }.exceptionOrNull()
        assertEquals(Socks5.REP_ATYP_NOT_SUPPORTED, (e as Socks5Exception).rep)
    }

    @Test
    fun truncatedRequestIsEof() {
        assertTrue(runCatching { Socks5.readRequest(stream(0x05, 0x01, 0x00, 0x03, 0x05)) }.exceptionOrNull() is EOFException)
    }

    @Test
    fun replyBytesAreWellFormed() {
        val out = ByteArrayOutputStream()
        Socks5.writeReply(out, Socks5.REP_SUCCESS)
        assertTrue(
            out.toByteArray().contentEquals(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        )
    }

    @Test
    fun upstreamHandshakeSendsDomainAndEatsBindAddress() {
        // upstream: приветствие 05 00, ответ 05 00 00 01 <4 байта> <2 порта>
        val upstream = ByteArrayInputStream(byteArrayOf(0x05, 0x00, 0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        val out = ByteArrayOutputStream()
        Socks5.connectUpstream(
            upstream, out,
            com.tunnelbroker.core.Target("example.com", 443, isIp = false), "", "",
        )
        val sent = out.toByteArray()
        // [0..2] приветствие 05 01 00, [3..] запрос.
        assertEquals("размер: 3 приветствие + 4 заголовок + 1 длина + 11 домен + 2 порт", 21, sent.size)
        assertEquals(0x05, sent[0].toInt())
        assertEquals(0x00, sent[2].toInt())
        assertEquals(0x05, sent[3].toInt())
        assertEquals(0x01, sent[4].toInt())
        assertEquals(0x03, sent[6].toInt())
        assertEquals(11, sent[7].toInt())
        assertEquals("example.com", String(sent, 8, 11))
        assertEquals(0x01.toByte(), sent[19])
        assertEquals(0xBB.toByte(), sent[20])
        assertEquals(0, upstream.available())
    }

    @Test
    fun upstreamRefusalIsPropagated() {
        val upstream = ByteArrayInputStream(byteArrayOf(0x05, 0x00, 0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        val e = runCatching {
            Socks5.connectUpstream(
                upstream, ByteArrayOutputStream(),
                com.tunnelbroker.core.Target("a.com", 80, isIp = false), "", "",
            )
        }.exceptionOrNull()
        assertEquals(Socks5.REP_CONNECTION_REFUSED, (e as Socks5Exception).rep)
    }
}
