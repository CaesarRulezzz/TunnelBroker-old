package com.tunnelbroker.core

import com.tunnelbroker.data.FailoverCfg

data class ProxyHealth(
    val up: Boolean = false,
    val failStreak: Int = 0,
    val okStreak: Int = 0,
    val sinceMs: Long = 0,
    val nextProbeAtMs: Long = 0,
    val backoffMs: Long = BACKOFF_START_MS,
    val lastProbeMs: Long = -1,
    /** Когда была последняя глубокая (TLS) проба. Нужно только режиму Combo. */
    val lastDeepMs: Long = -1,
) {
    companion object {
        const val BACKOFF_START_MS = 2_000L

        /** Combo: каждая N-я проба — глубокая. Считаем в пробах, а не в секундах: интервал
         *  зависит от состояния экрана, и глубокая не должна сваливаться на каждую пробу. */
        const val DEEP_EVERY = 5
    }
}

/**
 * Чистая логика здоровья и выбора активного прокси: без сокетов, без Android,
 * время приходит параметром. Всё, что здесь есть, тестируется обычным JUnit.
 */
class HealthStateMachine(private val cfg: FailoverCfg) {

    // LinkedHashMap: порядок обхода = порядок прокси в конфиге, значит `due` детерминирован.
    private val states = LinkedHashMap<String, ProxyHealth>()
    private var activeId: String? = null
    private var lastSwitchMs = Long.MIN_VALUE / 2

    @Synchronized
    fun health(id: String): ProxyHealth = states[id] ?: ProxyHealth()
    @Synchronized
    fun active(): String? = activeId
    @Synchronized
    fun isUp(id: String): Boolean = health(id).up

    /** Только достоверное «лежит»: прокси ещё не опрашивали — не считаем упавшим. */
    @Synchronized
    fun isKnownDown(id: String): Boolean {
        val s = states[id] ?: return false
        return s.lastProbeMs >= 0 && !s.up
    }

    /** Пора ли этому прокси делать глубокую пробу вместо дешёвой. */
    @Synchronized
    fun needsDeepProbe(id: String, nowMs: Long, upIntervalMs: Long): Boolean {
        val last = health(id).lastDeepMs
        return last < 0 || nowMs - last >= ProxyHealth.DEEP_EVERY * upIntervalMs
    }

    /** Какой прокси опрашивать сейчас; null — ждать [nextWakeMs]. */
    @Synchronized
    fun due(nowMs: Long): String? =
        states.entries.filter { it.value.nextProbeAtMs <= nowMs }.minByOrNull { it.value.nextProbeAtMs }?.key

    @Synchronized
    fun nextWakeMs(): Long = states.values.minOfOrNull { it.nextProbeAtMs } ?: Long.MAX_VALUE

    /** Регистрирует прокси, которых ещё нет в машине, и выкидывает удалённые. */
    @Synchronized
    fun syncIds(ids: Collection<String>) {
        states.keys.retainAll(ids.toSet())
        for (id in ids) states.getOrPut(id) { ProxyHealth(nextProbeAtMs = 0) }
    }

    /** Сделать все пробы срочными: экран включился — проверяем сразу, а не через 5 минут. */
    @Synchronized
    fun rescheduleAll(nowMs: Long) {
        for ((id, s) in states) states[id] = s.copy(nextProbeAtMs = nowMs)
    }

    /**
     * [upIntervalMs] — как часто опрашивать живого прокси (1 мин с включённым экраном,
     * 5 мин с выключенным). Лежащий опрашивается с бэкоффом, но не чаще этого интервала.
     */
    @Synchronized
    fun onProbeResult(id: String, nowMs: Long, ok: Boolean, upIntervalMs: Long, deep: Boolean = false) {
        val s = states.getOrPut(id) { ProxyHealth(nextProbeAtMs = 0) }
        var up = s.up
        var failStreak = s.failStreak
        var okStreak = s.okStreak
        var sinceMs = s.sinceMs
        var backoffMs = s.backoffMs

        if (ok) {
            failStreak = 0
            okStreak++
            val settled = nowMs >= sinceMs + cfg.minDwellMs
            if (!up && okStreak >= cfg.okThreshold && settled) {
                up = true
                sinceMs = nowMs
                okStreak = 0
                backoffMs = ProxyHealth.BACKOFF_START_MS
            }
        } else {
            okStreak = 0
            failStreak++
            if (up && failStreak >= cfg.failThreshold) {
                up = false
                sinceMs = nowMs
                failStreak = 0
            }
        }

        val interval = if (up) upIntervalMs else (backoffMs * 2).coerceAtMost(upIntervalMs)
        if (!up) backoffMs = interval

        states[id] = ProxyHealth(
            up = up,
            failStreak = failStreak,
            okStreak = okStreak,
            sinceMs = sinceMs,
            nextProbeAtMs = nowMs + interval,
            backoffMs = backoffMs,
            lastProbeMs = nowMs,
            lastDeepMs = if (deep) nowMs else s.lastDeepMs,
        )
    }

    /**
     * Понижение — мгновенно (активный упал → берём первый живой по приоритету).
     * Повышение — только после [FailoverCfg.returnCooldownMs] с прошлого переключения.
     */
    @Synchronized
    fun pickActive(nowMs: Long, order: List<String>): String? {
        val alive = order.filter { health(it).up }
        if (alive.isEmpty()) {
            activeId = null
            return null
        }
        val cur = activeId
        if (cur != null && health(cur).up) {
            val curIdx = order.indexOf(cur)
            val better = alive.firstOrNull { order.indexOf(it) < curIdx }
            if (better != null && nowMs - lastSwitchMs >= cfg.returnCooldownMs) {
                activeId = better
                lastSwitchMs = nowMs
                return better
            }
            return cur
        }
        val next = alive.first()
        if (next != cur) {
            activeId = next
            lastSwitchMs = nowMs
        }
        return next
    }
}
