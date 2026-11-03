package com.tunnelbroker.core

import com.tunnelbroker.data.ProxyCfg
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Проверяем не «порт открыт», а «этот прокси нас пустит»: приветствие с паролем,
 * если он задан. Успешное приветствие ловит зависший или чужой процесс на порту.
 */
object Prober {
    fun probe(proxy: ProxyCfg, timeoutMs: Long): Boolean {
        return try {
            Socket().use { s ->
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(proxy.host, proxy.port), timeoutMs.toInt())
                s.soTimeout = timeoutMs.toInt()
                Socks5.negotiate(s.getInputStream(), s.getOutputStream(), proxy.user, proxy.pass)
                true
            }
        } catch (t: Throwable) {
            false
        }
    }
}
