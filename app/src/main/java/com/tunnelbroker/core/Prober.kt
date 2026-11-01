package com.tunnelbroker.core

import com.tunnelbroker.data.ProxyCfg
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Проверяем не «порт открыт», а «это рабочий SOCKS5 без авторизации»:
 * два лишних байта ловят зависший или чужой процесс на порту.
 */
object Prober {
    fun probe(proxy: ProxyCfg, timeoutMs: Long): Boolean {
        return try {
            Socket().use { s ->
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(proxy.host, proxy.port), timeoutMs.toInt())
                s.soTimeout = timeoutMs.toInt()
                s.getOutputStream().apply {
                    write(byteArrayOf(Socks5.VERSION.toByte(), 1, Socks5.METHOD_NO_AUTH.toByte()))
                    flush()
                }
                val a = s.getInputStream().read()
                val b = s.getInputStream().read()
                a == Socks5.VERSION && b == Socks5.METHOD_NO_AUTH
            }
        } catch (t: Throwable) {
            false
        }
    }
}
