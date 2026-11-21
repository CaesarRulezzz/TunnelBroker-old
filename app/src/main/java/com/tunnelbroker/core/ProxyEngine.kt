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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

data class ProxyStatus(
    val id: String,
    val label: String,
    val up: Boolean,
    val latencyMs: Long,
    val isActive: Boolean,
    /** Почему последняя проба не прошла; null — прошла или ещё не было. */
    val failure: Prober.Failure? = null,
)

/** Что показать про туннель. Одна точка правды вместо набора флагов в UI. */
enum class TunnelState {
    /** Выключен. */
    Off,

    /** Прокси не настроены — проверять нечего. */
    NoProxies,

    /** Проба подтвердила живой прокси. */
    Verified,

    /** Прокси не подтверждён, но доказательства жизни есть: прошёл трафик или проба
     *  ещё не отработала. Так выглядит медленный Tor. */
    Unverified,

    /** Всё проверено, всё лежит, трафика нет — туннель не работает. */
    NoProxy,
}

/**
 * Что показать пользователю. Вынесено в чистую функцию, чтобы правило можно было
 * проверить тестом: UI и уведомление больше не решают это каждая по-своему.
 */
fun tunnelState(
    running: Boolean,
    proxyCount: Int,
    activeId: String?,
    fallbackId: String?,
    fallbackAlive: Boolean,
    fallbackUnknown: Boolean,
): TunnelState = when {
    !running -> TunnelState.Off
    proxyCount == 0 -> TunnelState.NoProxies
    activeId != null -> TunnelState.Verified
    fallbackId == null -> TunnelState.NoProxy
    fallbackAlive || fallbackUnknown -> TunnelState.Unverified
    else -> TunnelState.NoProxy
}

data class EngineState(
    val running: Boolean = false,
    val port: Int = 1080,
    /** Прокси, живость которого подтверждена пробой. null — подтверждённых нет. */
    val activeId: String? = null,
    val activeLabel: String? = null,
    /** Прокси, через который реально идёт трафик, пока подтверждённых нет. */
    val fallbackId: String? = null,
    val fallbackLabel: String? = null,
    val tunnel: TunnelState = TunnelState.Off,
    val proxies: List<ProxyStatus> = emptyList(),
    val connections: Int = 0,
    val portBusy: Boolean = false,
    val config: Config = Config(),
)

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

    /** Когда прокси последний раз реально пропустил соединение: id -> мс. */
    private val lastTrafficOk = ConcurrentHashMap<String, Long>()

    private val server = Server(router, onConnection = { publish() }, onUpstreamOk = { id ->
        val now = System.currentTimeMillis()
        val prev = lastTrafficOk[id] ?: 0
        lastTrafficOk[id] = now
        // Показываем «активен» сразу, но не перерисовываем состояние на каждое
        // соединение: только когда доказательство жизни появилось после долгой тишины.
        if (now - prev > TRAFFIC_TRUST_MS) publish()
    })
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
        val failure = Prober.probe(p, cfg.failover.probeTimeoutMs, kind)
        lastLatency[p.id] = System.currentTimeMillis() - started
        lastFailure[p.id] = failure
        if (failure != null) {
            // Log.w переживает R8 (d/v вырезаются) — это единственный след отказа в release.
            Log.w(TAG, "probe ${p.label} (${p.host}:${p.port}) failed: $failure, ${lastLatency[p.id]} ms")
        }
        machine.onProbeResult(
            p.id, System.currentTimeMillis(), failure == null, interval,
            deep = kind == Prober.Kind.Tls,
        )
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
    private val lastFailure = HashMap<String, Prober.Failure?>()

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
        val fallback = if (server.isRunning && active == null) {
            (router.pick(null) as? Route.Via)?.proxy
        } else null
        val now = System.currentTimeMillis()
        val fallbackAlive = fallback?.let { p ->
            now - (lastTrafficOk[p.id] ?: 0) <= TRAFFIC_TRUST_MS
        } == true
        // Ещё не опрошенный прокси — не «лежит»: пока проба не отработала, мы просто не знаем.
        val fallbackUnknown = fallback != null && !machine.isKnownDown(fallback.id)
        val inUse = active ?: fallback?.id
        val statuses = cfg.proxies.map { p ->
            ProxyStatus(
                id = p.id,
                label = p.label,
                up = machine.isUp(p.id),
                latencyMs = lastLatency[p.id] ?: -1,
                isActive = p.id == inUse,
                failure = lastFailure[p.id],
            )
        }
        _state.value = _state.value.copy(
            running = server.isRunning,
            port = cfg.listenPort,
            activeId = active,
            activeLabel = cfg.proxies.firstOrNull { it.id == active }?.label,
            fallbackId = fallback?.id,
            fallbackLabel = fallback?.label,
            tunnel = tunnelState(
                running = server.isRunning,
                proxyCount = cfg.proxies.size,
                activeId = active,
                fallbackId = fallback?.id,
                fallbackAlive = fallbackAlive,
                fallbackUnknown = fallbackUnknown,
            ),
            proxies = statuses,
            connections = server.connectionCount,
            config = cfg,
        )
    }

    private companion object {
        const val TAG = "tb-engine"
        const val TICK_MS = 250L

        /** Сколько верим реальному трафику, если проба не проходит. Дольше — считаем,
         *  что туннель не работает: жёлтый статус не должен гореть над мёртвым прокси. */
        const val TRAFFIC_TRUST_MS = 120_000L
    }
}
