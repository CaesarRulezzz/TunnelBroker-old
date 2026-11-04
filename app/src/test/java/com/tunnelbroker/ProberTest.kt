package com.tunnelbroker

import com.tunnelbroker.core.Prober
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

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
}
