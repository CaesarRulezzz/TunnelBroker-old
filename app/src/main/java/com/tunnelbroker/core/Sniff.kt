package com.tunnelbroker.core

import java.io.InputStream

/**
 * Домен из первых байт клиентского потока: TLS SNI из ClientHello или `Host` из HTTP-запроса.
 *
 * Зачем: клиент может прислать в SOCKS5 только IP — так делает AdGuard, когда браузер ходит
 * в него, а он уже сам открывает соединение к нам. Тогда доменное правило сравнивать не с чем,
 * а домен виден в первых байтах после CONNECT. IP-правила от этого не страдают: они
 * срабатывают раньше, до разбора.
 */
object Sniff {
    /** Домен из начала потока. null — не распознали (не TLS и не HTTP, либо данных мало). */
    fun host(head: ByteArray, len: Int = head.size): String? {
        if (len <= 0) return null
        return if ((head[0].toInt() and 0xFF) == 0x16) tlsSni(head, len) else httpHost(head, len)
    }

    /** Есть ли смысл дочитать ещё: поток похож на TLS ClientHello или на HTTP-запрос. */
    fun mightGrow(head: ByteArray, len: Int): Boolean {
        if (len == 0) return true
        if ((head[0].toInt() and 0xFF) == 0x16) return true
        val s = String(head, 0, len, Charsets.ISO_8859_1)
        return METHODS.any { m -> m.startsWith(s) || s.startsWith(m) }
    }

    private val METHODS = listOf(
        "GET ", "POST ", "HEAD ", "PUT ", "DELETE ", "OPTIONS ", "CONNECT ", "PATCH ", "TRACE ",
    )

    /** RFC 8446: `16 03 xx len | 01 hslen | version | random | sid | ciphers | comp | exts`. */
    private fun tlsSni(b: ByteArray, len: Int): String? {
        if (len < 5) return null
        // Запись может прийти кусками: ждём её целиком по собственной длине записи.
        if (len < 5 + u16(b, 3)) return null
        if ((b[5].toInt() and 0xFF) != 0x01) return null // не ClientHello
        var i = 9 // 5 — запись, 4 — заголовок хэндшейка
        i += 2 + 32 // версия клиента + random
        if (i >= len) return null
        i += 1 + (b[i].toInt() and 0xFF) // session id
        if (i + 2 > len) return null
        i += 2 + u16(b, i) // наборы шифров
        if (i >= len) return null
        i += 1 + (b[i].toInt() and 0xFF) // методы сжатия
        if (i + 2 > len) return null
        val extEnd = minOf(len, i + 2 + u16(b, i))
        i += 2
        while (i + 4 <= extEnd) {
            val type = u16(b, i)
            val size = u16(b, i + 2)
            i += 4
            if (i + size > extEnd) return null
            if (type == 0x0000) { // server_name: listLen | nameType | nameLen | name
                if (i + 5 > extEnd) return null
                val nameLen = u16(b, i + 3)
                if (i + 5 + nameLen > extEnd) return null
                return String(b, i + 5, nameLen, Charsets.US_ASCII).trim().trimEnd('.').lowercase()
                    .ifEmpty { null }
            }
            i += size
        }
        return null
    }

    /** `GET /x HTTP/1.1` + строки заголовков до `Host:`. */
    private fun httpHost(b: ByteArray, len: Int): String? {
        val s = String(b, 0, len, Charsets.ISO_8859_1)
        var start = s.indexOf("\r\n") + 2
        if (start <= 1) return null // ещё нет ни одной целой строки
        while (start < s.length) {
            val end = s.indexOf("\r\n", start)
            if (end < 0) return null // строка не дописана
            val line = s.substring(start, end)
            if (line.startsWith("Host:", ignoreCase = true)) {
                val raw = line.substring(5).trim()
                val h = if (raw.startsWith("[")) raw.substringBefore(']').removePrefix("[")
                else raw.substringBefore(':')
                return h.trimEnd('.').lowercase().ifEmpty { null }
            }
            start = end + 2
        }
        return null
    }

    private fun u16(b: ByteArray, i: Int): Int =
        ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
}

/** Поток клиента, у которого первые байты уже прочитаны при разборе домена: отдаём их снова. */
internal class HeadInputStream(
    private val head: ByteArray,
    private val inner: InputStream,
) : InputStream() {
    private var pos = 0

    override fun read(): Int =
        if (pos < head.size) head[pos++].toInt() and 0xFF else inner.read()

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (pos < head.size) {
            val n = minOf(len, head.size - pos)
            System.arraycopy(head, pos, b, off, n)
            pos += n
            return n
        }
        return inner.read(b, off, len)
    }

    override fun available(): Int = (head.size - pos) + inner.available()
}
