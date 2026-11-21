package com.tunnelbroker.core

import com.tunnelbroker.data.Config
import com.tunnelbroker.data.ProxyCfg
import com.tunnelbroker.data.RuleCfg

/** Куда отправить соединение: в прокси, напрямую или никуда. */
sealed interface Route {
    data class Via(val proxy: ProxyCfg) : Route

    /** Правило «напрямую»: прокси не нужен, резерва нет — отказ честнее подмены выхода. */
    data object Direct : Route

    data object None : Route
}

/**
 * Правило хоста (домен или IP/подсеть) → прокси, иначе активный прокси failover-группы.
 *
 * [isKnownDown] — прокси, про который проба уже сказала «лежит». Правило на такого
 * не применяется: домен уходит в failover-группу (резерв прописан в требованиях).
 * Про ещё не опрошенный прокси isKnownDown = false — пробуем его, а не отбрасываем.
 * Правило «напрямую» проверки не требует: оно срабатывает всегда.
 */
class Router(
    @Volatile private var config: Config,
    @Volatile private var activeFailoverId: String? = null,
    private val isKnownDown: (String) -> Boolean = { false },
) {
    fun update(config: Config) {
        this.config = config
    }

    fun updateActive(id: String?) {
        activeFailoverId = id
    }

    fun pick(host: String?): Route {
        val cfg = config
        val byId = cfg.proxies.associateBy { it.id }
        val ruleId = host?.let { Rules.match(it, cfg.rules) }
        if (ruleId == RuleCfg.DIRECT) return Route.Direct
        if (ruleId != null && !isKnownDown(ruleId)) byId[ruleId]?.let { return Route.Via(it) }
        activeFailoverId?.let { byId[it] }?.let { return Route.Via(it) }
        // Подтверждённого нет: берём первый по приоритету, про который проба ещё не сказала
        // «лежит». Иначе закрытый основной прокси забирал бы весь трафик, хотя резерв жив.
        failoverOrder().firstOrNull { !isKnownDown(it) }?.let { byId[it] }?.let { return Route.Via(it) }
        // Все известны как лежащие — отдаём хоть что-то: отказ клиенту хуже попытки.
        val last = byId[cfg.failover.primaryId]
            ?: byId[cfg.failover.secondaryId]
            ?: cfg.proxies.firstOrNull()
        return last?.let { Route.Via(it) } ?: Route.None
    }

    /**
     * Стоит ли вычитывать домен из первых байт потока: клиент прислал IP, ни одно правило
     * по нему не сработало, но правила по доменам есть — иначе они никогда не совпадут.
     * Явное IP-правило всегда сильнее угаданного домена, поэтому в этом случае не разбираем.
     */
    fun wantsSniff(target: Target): Boolean {
        val cfg = config
        if (!target.isIp) return false
        if (Rules.match(target.host, cfg.rules) != null) return false
        return cfg.rules.any { it.enabled && !Rules.isIpPattern(it.host) }
    }

    /** Порядок приоритета для failover: primary, secondary, затем остальные (стабильно по списку). */
    fun failoverOrder(): List<String> {
        val cfg = config
        val known = cfg.proxies.map { it.id }.toSet()
        val order = ArrayList<String>(known.size)
        cfg.failover.primaryId?.takeIf { it in known }?.let { order += it }
        cfg.failover.secondaryId?.takeIf { it in known && it !in order }?.let { order += it }
        for (p in cfg.proxies) if (p.id !in order) order += p.id
        return order
    }
}
