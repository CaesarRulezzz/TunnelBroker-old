package com.tunnelbroker.core

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/** Цель CONNECT-запроса. Домен сохраняем строкой — DNS резолвит upstream (socks5h). */
data class Target(val host: String, val port: Int, val isIp: Boolean)

class Socks5Exception(val rep: Int, message: String) : Exception(message)

object Socks5 {
    const val VERSION = 0x05

    const val METHOD_NO_AUTH = 0x00
    const val METHOD_NONE_ACCEPTABLE = 0xFF

    const val CMD_CONNECT = 0x01

    const val ATYP_IPV4 = 0x01
    const val ATYP_DOMAIN = 0x03
    const val ATYP_IPV6 = 0x04

    const val REP_SUCCESS = 0x00
    const val REP_GENERAL_FAILURE = 0x01
    const val REP_NOT_ALLOWED = 0x02
    const val REP_NETWORK_UNREACHABLE = 0x03
    const val REP_HOST_UNREACHABLE = 0x04
    const val REP_CONNECTION_REFUSED = 0x05
    const val REP_TTL_EXPIRED = 0x06
    const val REP_COMMAND_NOT_SUPPORTED = 0x07
    const val REP_ATYP_NOT_SUPPORTED = 0x08

    /**
     * Читает приветствие клиента. Возвращает true, если выбран no-auth
     * (ответ `05 00` шлёт вызывающий), false — методов не предложено (`05 FF`).
     */
    fun readGreeting(input: InputStream): Boolean {
        val ver = readByte(input)
        if (ver != VERSION) throw Socks5Exception(REP_GENERAL_FAILURE, "bad version $ver")
        val n = readByte(input)
        if (n <= 0) return false
        val methods = readN(input, n)
        return methods.any { (it.toInt() and 0xFF) == METHOD_NO_AUTH }
    }

    /** Читает CONNECT-запрос. Всё, кроме CONNECT/известных ATYP, — [Socks5Exception] с кодом. */
    fun readRequest(input: InputStream): Target {
        val ver = readByte(input)
        if (ver != VERSION) throw Socks5Exception(REP_GENERAL_FAILURE, "bad version $ver")
        val cmd = readByte(input)
        readByte(input) // RSV
        if (cmd != CMD_CONNECT) throw Socks5Exception(REP_COMMAND_NOT_SUPPORTED, "cmd $cmd")
        val atyp = readByte(input)
        val host = when (atyp) {
            ATYP_IPV4 -> (readN(input, 4).joinToString(".") { (it.toInt() and 0xFF).toString() })
            ATYP_DOMAIN -> {
                val len = readByte(input)
                if (len <= 0) throw Socks5Exception(REP_ATYP_NOT_SUPPORTED, "empty domain")
                String(readN(input, len), Charsets.US_ASCII)
            }
            ATYP_IPV6 -> ipv6(readN(input, 16))
            else -> throw Socks5Exception(REP_ATYP_NOT_SUPPORTED, "atyp $atyp")
        }
        val port = ((readByte(input) and 0xFF) shl 8) or (readByte(input) and 0xFF)
        return Target(host, port, atyp != ATYP_DOMAIN)
    }

    /** Клиентская сторона: приветствие + CONNECT к upstream. Бросает [Socks5Exception] при отказе. */
    fun connectUpstream(input: InputStream, output: OutputStream, target: Target, timeoutMs: Int) {
        output.write(byteArrayOf(VERSION.toByte(), 1, METHOD_NO_AUTH.toByte()))
        output.flush()
        val reply = readN(input, 2)
        if ((reply[0].toInt() and 0xFF) != VERSION) throw Socks5Exception(REP_GENERAL_FAILURE, "upstream bad version")
        if ((reply[1].toInt() and 0xFF) != METHOD_NO_AUTH) throw Socks5Exception(REP_NOT_ALLOWED, "upstream wants auth")

        val req = java.io.ByteArrayOutputStream(300)
        req.write(VERSION)
        req.write(CMD_CONNECT)
        req.write(0x00)
        val hostBytes = target.host.toByteArray(Charsets.US_ASCII)
        if (target.isIp && hostBytes.size == 4) {
            req.write(ATYP_IPV4)
            req.write(hostBytes)
        } else {
            req.write(ATYP_DOMAIN)
            req.write(hostBytes.size)
            req.write(hostBytes)
        }
        req.write((target.port shr 8) and 0xFF)
        req.write(target.port and 0xFF)
        output.write(req.toByteArray())
        output.flush()

        val head = readN(input, 4)
        if ((head[0].toInt() and 0xFF) != VERSION) throw Socks5Exception(REP_GENERAL_FAILURE, "upstream bad version")
        val rep = head[1].toInt() and 0xFF
        if (rep != REP_SUCCESS) throw Socks5Exception(rep, "upstream refused $rep")
        // Съедаем BND.ADDR + BND.PORT, чтобы не отдать их клиенту как данные.
        when (head[3].toInt() and 0xFF) {
            ATYP_IPV4 -> readN(input, 4 + 2)
            ATYP_IPV6 -> readN(input, 16 + 2)
            ATYP_DOMAIN -> readN(input, readByte(input) + 2)
            else -> throw Socks5Exception(REP_GENERAL_FAILURE, "upstream bad atyp")
        }
    }

    /** Ответ клиенту. BND всегда 0.0.0.0:0 — клиенту он не нужен, а врать незачем. */
    fun writeReply(output: OutputStream, rep: Int) {
        output.write(byteArrayOf(VERSION.toByte(), rep.toByte(), 0x00, ATYP_IPV4.toByte(), 0, 0, 0, 0, 0, 0))
        output.flush()
    }

    private fun readByte(input: InputStream): Int {
        val b = input.read()
        if (b < 0) throw EOFException("socks5 eof")
        return b and 0xFF
    }

    private fun readN(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) throw EOFException("socks5 eof")
            off += r
        }
        return buf
    }

    private fun ipv6(b: ByteArray): String {
        val parts = (0 until 8).map { i ->
            (((b[i * 2].toInt() and 0xFF) shl 8) or (b[i * 2 + 1].toInt() and 0xFF)).toString(16)
        }
        return parts.joinToString(":")
    }
}
