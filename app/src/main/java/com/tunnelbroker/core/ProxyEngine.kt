package com.tunnelbroker.core

import android.util.Log
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.ConfigStore
import com.tunnelbroker.data.FailoverCfg
import com.tunnelbroker.data.ProbeMode
import com.tunnelbroker.data.ProxyCfg
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

data class ProxyStatus(
    val id: String,
    val label: String,
    val up: Boolean,
    val latencyMs: Long,
    val isActive: Boolean,
)

data class EngineState(
    val running: Boolean = false,
    val port: Int = 1080,
    /** Прокси, живость которого подтверждена пробой. null — подтверждённых нет. */
    val activeId: String? = null,
    val activeLabel: String? = null,
    /** Прокси, через который реально идёт трафик, пока подтверждённых нет. */
    val fallbackId: String? = null,
    val fallbackLabel: String? = null,
    val proxies: List<ProxyStatus> = emptyList(),
    val connections: Int = 0,
    val portBusy: Boolean = false,
    val config: Config = Config(),
) {
    /**
     * Туннель поднят и куда-то ходит, но ни одна проба это не подтвердила.
     * Так выглядит медленный прокси (Tor): проверка не проходит, а соединения живут.
     */
    val unverified: Boolean get() = running && activeId == null && fallbackId != null
}

/**
 * Склейка: сервер + планировщик проб + состояние для UI. Живёт в Application,
 * запускается/останавливается сервисом. Все точки входа идемпотентны.
 */
class ProxyEngine(
    private val store: ConfigStore,
    /** Горит ли экран. От этого зависит интервал проб: 1 мин против 5. */
    private val screenOn: () -> Boolean,
) {

    private val machine = HealthStateMachine(store.config.failover)
    private val router = Router(store.config, isKnownDown = machine::isKnownDown)
    private val _state = MutableStateFlow(EngineState(port = store.config.listenPort))
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val server = Server(router) { publish() }
    private var scheduler: ScheduledExecutorService? = null
    private var lastConfig: Config = store.config
    private var lastScreenOn: Boolean? = null

    val isRunning: Boolean get() = server.isRunning

    @Synchronized
    fun start(): Boolean {
        if (server.isRunning) return true
        val cfg = store.config
        lastConfig = cfg
        router.update(cfg)
        router.updateActive(null)
        server.localAuth = cfg.localUser.takeIf { it.isNotEmpty() }?.let { it to cfg.localPass }
        machine.syncIds(cfg.proxies.map { it.id })
        if (!server.start(cfg.listenPort)) {
            _state.value = _state.value.copy(running = false, portBusy = true)
            return false
        }
        startScheduler()
        _state.value = _state.value.copy(running = true, port = cfg.listenPort, portBusy = false)
        publish()
        return true
    }

    @Synchronized
    fun stop() {
        scheduler?.shutdownNow()
        scheduler = null
        server.stop()
        publish()
    }

    /** Применить новый конфиг. Смена listenPort требует перезапуска — честно говорим об этом в UI. */
    @Synchronized
    fun updateConfig(newConfig: Config) {
        val portChanged = newConfig.listenPort != lastConfig.listenPort
        lastConfig = newConfig
        store.config = newConfig
        router.update(newConfig)
        machine.syncIds(newConfig.proxies.map { it.id })
        server.localAuth = newConfig.localUser.takeIf { it.isNotEmpty() }?.let { it to newConfig.localPass }
        if (server.isRunning && portChanged) {
            stop()
            start()
        } else {
            publish()
        }
    }

    /** Разовая проверка всех прокси — для кнопки «Проверить» и первого запуска. */
    fun probeNow() {
        val cfg = lastConfig
        scheduler?.execute {
            for (p in cfg.proxies) probeOne(p, cfg)
            publish()
        }
    }

    /** Одна проба: выбор глубины, замер задержки, запись результата. */
    private fun probeOne(p: ProxyCfg, cfg: Config) {
        val now = System.currentTimeMillis()
        val interval = probeIntervalMs(cfg.failover)
        val kind = kindFor(cfg.failover.probeMode, p.id, now, interval)
        val started = System.currentTimeMillis()
        val ok = Prober.probe(p, cfg.failover.probeTimeoutMs, kind)
        lastLatency[p.id] = System.currentTimeMillis() - started
        machine.onProbeResult(p.id, System.currentTimeMillis(), ok, interval, deep = kind == Prober.Kind.Tls)
    }

    /** Живой прокси не дёргаем чаще минуты: каждая проба идёт через прокси и стоит трафика. */
    private fun probeIntervalMs(cfg: FailoverCfg): Long =
        if (screenOn()) cfg.probeIntervalOnMs else cfg.probeIntervalOffMs

    private fun startScheduler() {
        val sched = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "tb-probe").apply { isDaemon = true }
        }
        scheduler = sched
        // Одна нить: пробы строго последовательно, гонок в машине состояний нет.
        sched.scheduleWithFixedDelay({
            try {
                probeTick()
            } catch (t: Throwable) {
                Log.w(TAG, "probe tick failed: ${t.message}")
            }
        }, 0, TICK_MS, TimeUnit.MILLISECONDS)
    }

    private fun probeTick() {
        val cfg = lastConfig
        if (cfg.proxies.isEmpty()) return
        val now = System.currentTimeMillis()
        // Разблокировали телефон — не ждём отведённые пять минут: телефон мог простоять
        // в Doze без сети, и прокси успели записаться лежащими.
        val awake = screenOn()
        if (lastScreenOn == false && awake) machine.rescheduleAll(now)
        lastScreenOn = awake
        val id = machine.due(now)
        var probed = false
        if (id != null) {
            val p = cfg.proxies.firstOrNull { it.id == id }
            if (p != null) {
                probed = true
                probeOne(p, cfg)
            }
        }
        val activeBefore = machine.active()
        val next = machine.pickActive(System.currentTimeMillis(), router.failoverOrder())
        router.updateActive(next)
        // Результат пробы — тоже повод отрисоваться: иначе индикаторы и задержка
        // висят с момента прошлого переключения, сколько бы ни прошло времени.
        if (probed || next != activeBefore || _state.value.activeId != next) publish()
    }

    /** Combo чередует дешёвую пробу с глубокой, остальные режимы всегда одинаковы. */
    private fun kindFor(mode: ProbeMode, id: String, nowMs: Long, intervalMs: Long): Prober.Kind = when (mode) {
        ProbeMode.Http -> Prober.Kind.Http
        ProbeMode.Tls -> Prober.Kind.Tls
        ProbeMode.Combo -> if (machine.needsDeepProbe(id, nowMs, intervalMs)) Prober.Kind.Tls else Prober.Kind.Http
    }

    private val lastLatency = HashMap<String, Long>()

    /** Состояние всегда — проекция конфига и здоровья, даже когда движок не запущен:
     *  иначе UI показывает пустые списки и правки строятся из дефолтов, затирая конфиг. */
    init {
        publish()
    }

    @Synchronized
    private fun publish() {
        val cfg = lastConfig
        val active = if (server.isRunning) machine.active() else null
        // Подтверждённых нет, а Router всё равно отправляет трафик в основной прокси:
        // показываем, куда именно, иначе UI врёт «нет доступных прокси» при живом туннеле.
        val fallback = if (server.isRunning && active == null) router.pick(null) else null
        val inUse = active ?: fallback?.id
        val statuses = cfg.proxies.map { p ->
            ProxyStatus(
                id = p.id,
                label = p.label,
                up = machine.isUp(p.id),
                latencyMs = lastLatency[p.id] ?: -1,
                isActive = p.id == inUse,
            )
        }
        _state.value = _state.value.copy(
            running = server.isRunning,
            port = cfg.listenPort,
            activeId = active,
            activeLabel = cfg.proxies.firstOrNull { it.id == active }?.label,
            fallbackId = fallback?.id,
            fallbackLabel = fallback?.label,
            proxies = statuses,
            connections = server.connectionCount,
            config = cfg,
        )
    }

    private companion object {
        const val TAG = "tb-engine"
        const val TICK_MS = 250L
    }
}
