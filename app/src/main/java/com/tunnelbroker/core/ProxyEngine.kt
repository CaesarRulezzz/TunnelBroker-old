package com.tunnelbroker.core

import android.util.Log
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.ConfigStore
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
    val activeId: String? = null,
    val activeLabel: String? = null,
    val proxies: List<ProxyStatus> = emptyList(),
    val connections: Int = 0,
    val portBusy: Boolean = false,
    val config: Config = Config(),
) {
    val anyUp: Boolean get() = proxies.any { it.up }
}

/**
 * Склейка: сервер + планировщик проб + состояние для UI. Живёт в Application,
 * запускается/останавливается сервисом. Все точки входа идемпотентны.
 */
class ProxyEngine(private val store: ConfigStore) {

    private val machine = HealthStateMachine(store.config.failover)
    private val router = Router(store.config, isKnownDown = machine::isKnownDown)
    private val _state = MutableStateFlow(EngineState(port = store.config.listenPort))
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val server = Server(router) { _, _ -> publish() }
    private var scheduler: ScheduledExecutorService? = null
    private var lastConfig: Config = store.config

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
            for (p in cfg.proxies) {
                val kind = kindFor(cfg.failover.probeMode, p.id, System.currentTimeMillis())
                val ok = Prober.probe(p, cfg.failover.probeTimeoutMs, kind)
                val now = System.currentTimeMillis()
                machine.onProbeResult(p.id, now, ok, deep = kind == Prober.Kind.Tls)
            }
            publish()
        }
    }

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
        val id = machine.due(now)
        var probed = false
        if (id != null) {
            val p = cfg.proxies.firstOrNull { it.id == id }
            if (p != null) {
                probed = true
                val kind = kindFor(cfg.failover.probeMode, p.id, System.currentTimeMillis())
                val started = System.currentTimeMillis()
                val ok = Prober.probe(p, cfg.failover.probeTimeoutMs, kind)
                lastLatency[p.id] = System.currentTimeMillis() - started
                machine.onProbeResult(p.id, System.currentTimeMillis(), ok, deep = kind == Prober.Kind.Tls)
            }
        }
        val activeBefore = router.let { machine.active() }
        val next = machine.pickActive(System.currentTimeMillis(), router.failoverOrder())
        router.updateActive(next)
        // Результат пробы — тоже повод отрисоваться: иначе индикаторы и задержка
        // висят с момента прошлого переключения, сколько бы ни прошло времени.
        if (probed || next != activeBefore || _state.value.activeId != next) publish()
    }

    /** Combo чередует дешёвую пробу с глубокой, остальные режимы всегда одинаковы. */
    private fun kindFor(mode: ProbeMode, id: String, nowMs: Long): Prober.Kind = when (mode) {
        ProbeMode.Http -> Prober.Kind.Http
        ProbeMode.Tls -> Prober.Kind.Tls
        ProbeMode.Combo -> if (machine.needsDeepProbe(id, nowMs)) Prober.Kind.Tls else Prober.Kind.Http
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
        val statuses = cfg.proxies.map { p ->
            ProxyStatus(
                id = p.id,
                label = p.label,
                up = machine.isUp(p.id),
                latencyMs = lastLatency[p.id] ?: -1,
                isActive = p.id == active,
            )
        }
        val activeProxy = cfg.proxies.firstOrNull { it.id == active }
        _state.value = _state.value.copy(
            running = server.isRunning,
            port = cfg.listenPort,
            activeId = active,
            activeLabel = activeProxy?.label,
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
