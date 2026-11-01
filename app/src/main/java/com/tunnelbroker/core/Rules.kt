package com.tunnelbroker.core

import com.tunnelbroker.data.RuleCfg

/**
 * Сопоставление домена с прокси. Шаблоны:
 * `example.com` — только сам домен; `.example.com` и `*.example.com` — домен и все поддомены.
 * Первое совпадение выигрывает.
 */
object Rules {
    fun match(host: String, rules: List<RuleCfg>): String? {
        val h = host.trim().trimEnd('.').lowercase()
        if (h.isEmpty()) return null
        for (r in rules) {
            if (!r.enabled) continue
            val p = r.host.trim().trimEnd('.').lowercase()
            if (p.isEmpty()) continue
            val hit = when {
                p.startsWith("*.") -> h.endsWith(p.substring(1)) || h == p.substring(2)
                p.startsWith(".") -> h.endsWith(p) || h == p.substring(1)
                else -> h == p
            }
            if (hit) return r.proxyId
        }
        return null
    }
}
