package com.tunnelbroker.core

import com.tunnelbroker.data.RuleCfg
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Сопоставление цели с прокси. Шаблоны:
 * `example.com` — только сам домен; `.example.com` и `*.example.com` — домен и все поддомены;
 * `10.0.0.0/8`, `2001:db8::/32` — подсеть; `1.2.3.4`, `::1` — один адрес.
 * Первое совпадение выигрывает.
 *
 * IP-правило срабатывает только на IP, присланный клиентом в SOCKS5-запросе: домен мы
 * не резолвим (это делает upstream), поэтому его адрес в момент выбора неизвестен.
 */
object Rules {
    fun match(host: String, rules: List<RuleCfg>): String? {
        val h = host.trim().trimEnd('.').lowercase()
        if (h.isEmpty()) return null
        val hostIp = parseIp(h)
        for (r in rules) {
            if (!r.enabled) continue
            val p = r.host.trim().trimEnd('.').lowercase()
            if (p.isEmpty()) continue
            val hit = if (p.contains('/') || parseIp(p) != null) {
                hostIp != null && ipHit(hostIp, p)
            } else {
                domainHit(h, p)
            }
            if (hit) return r.proxyId
        }
        return null
    }

    /** Шаблон задаёт адрес или подсеть, а не домен. */
    fun isIpPattern(pattern: String): Boolean {
        val p = pattern.trim()
        return p.contains('/') || parseIp(p) != null
    }

    /** Проверка ввода для экрана Rules: домен, `.домен`, `*.домен`, IP или CIDR. */
    fun isValidPattern(pattern: String): Boolean {
        val p = pattern.trim().trimEnd('.').lowercase()
        if (p.isEmpty()) return false
        val slash = p.indexOf('/')
        if (slash >= 0 || parseIp(p) != null) {
            val addr = parseIp(if (slash < 0) p else p.substring(0, slash)) ?: return false
            if (slash < 0) return true
            val bits = p.substring(slash + 1).toIntOrNull() ?: return false
            return bits in 0..addr.size * 8
        }
        val core = p.removePrefix("*.").removePrefix(".")
        if (core.isEmpty() || core.length > 253) return false
        if (core.startsWith(".") || core.endsWith(".") || core.contains("..")) return false
        return core.all { it.isLetterOrDigit() || it == '-' || it == '.' }
    }

    private fun domainHit(host: String, p: String): Boolean = when {
        p.startsWith("*.") -> host.endsWith(p.substring(1)) || host == p.substring(2)
        p.startsWith(".") -> host.endsWith(p) || host == p.substring(1)
        else -> host == p
    }

    /** Адрес из шаблона с префиксом: `10.0.0.0/8`, `1.2.3.4`, `2001:db8::/32`. */
    private fun ipHit(hostIp: ByteArray, pattern: String): Boolean {
        val slash = pattern.indexOf('/')
        val addr = parseIp(if (slash < 0) pattern else pattern.substring(0, slash)) ?: return false
        val maxBits = addr.size * 8
        val bits = if (slash < 0) maxBits else pattern.substring(slash + 1).toIntOrNull() ?: return false
        if (bits !in 0..maxBits || addr.size != hostIp.size) return false
        val full = bits / 8
        for (i in 0 until full) if (addr[i] != hostIp[i]) return false
        val rem = bits % 8
        if (rem == 0) return true
        val mask = (0xFF shl (8 - rem)) and 0xFF
        return (addr[full].toInt() and mask) == (hostIp[full].toInt() and mask)
    }

    private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    /**
     * IP-литерал → байты адреса, null для домена. Только числовые формы:
     * [InetAddress.getByName] на домене пошёл бы в DNS, а на «10.0.0.0/8» — угадывать.
     */
    private fun parseIp(s: String): ByteArray? {
        val v4 = IPV4.matches(s)
        val v6 = !v4 && s.contains(':') &&
            s.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' }
        if (!v4 && !v6) return null
        val a = try {
            InetAddress.getByName(s)
        } catch (t: Throwable) {
            return null
        }
        return when {
            v4 && a is Inet4Address -> a.address
            v6 && a is Inet6Address -> a.address
            else -> null
        }
    }
}
