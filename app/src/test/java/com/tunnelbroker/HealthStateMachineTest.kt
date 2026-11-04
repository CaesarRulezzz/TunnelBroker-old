package com.tunnelbroker

import com.tunnelbroker.core.HealthStateMachine
import com.tunnelbroker.core.ProxyHealth
import com.tunnelbroker.data.FailoverCfg
import com.tunnelbroker.data.ProbeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthStateMachineTest {

    private val cfg = FailoverCfg(
        probeMode = ProbeMode.Http,
        probeIntervalDownMaxMs = 30_000,
        failThreshold = 2,
        okThreshold = 2,
        minDwellMs = 0,
        returnCooldownMs = 10_000,
    )

    private fun machine(vararg ids: String): HealthStateMachine =
        HealthStateMachine(cfg).also { it.syncIds(ids.toList()) }

    private fun HealthStateMachine.bringUp(id: String, at: Long) {
        onProbeResult(id, at, true)
        onProbeResult(id, at + 1, true)
    }

    private fun HealthStateMachine.bringDown(id: String, at: Long) {
        onProbeResult(id, at, false)
        onProbeResult(id, at + 1, false)
    }

    @Test
    fun twoFailsBringDownOneFailKeepsUp() {
        val m = machine("a")
        m.bringUp("a", 0)
        assertTrue("2 успеха -> UP", m.isUp("a"))

        m.onProbeResult("a", 4_000, false)
        assertTrue("1 фейл -> остаётся UP", m.isUp("a"))

        m.onProbeResult("a", 7_000, false)
        assertFalse("2 фейла -> DOWN", m.isUp("a"))
    }

    @Test
    fun upProxyIsProbedAtFixedInterval() {
        val m = machine("a")
        m.bringUp("a", 0)
        m.onProbeResult("a", 5_000, true)
        assertEquals(8_000, m.health("a").nextProbeAtMs)
    }

    @Test
    fun downProxyBacksOffExponentiallyUpToCap() {
        val m = machine("a")
        var now = 0L
        val intervals = ArrayList<Long>()
        repeat(6) {
            m.onProbeResult("a", now, false)
            val next = m.health("a").nextProbeAtMs
            intervals += next - now
            now = next
        }
        assertEquals(listOf(4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L), intervals)
    }

    @Test
    fun failoverIsImmediateAndReturnWaitsCooldown() {
        val m = machine("a", "b")
        val order = listOf("a", "b")
        m.bringUp("a", 0)
        m.bringUp("b", 0)
        assertEquals("a", m.pickActive(2, order))

        m.bringDown("a", 3_000)
        assertEquals("понижение мгновенное", "b", m.pickActive(3_200, order))

        // Вернули основной — до истечения cooldown остаёмся на резерве.
        m.bringUp("a", 4_000)
        assertEquals("b", m.pickActive(5_000, order))
        assertEquals("b", m.pickActive(13_199, order))
        assertEquals("a", m.pickActive(13_200, order))
    }

    @Test
    fun flappingAtOneHertzCannotPingPong() {
        val m = machine("a", "b")
        val order = listOf("a", "b")
        m.bringUp("a", 0)
        m.bringUp("b", 0)
        m.pickActive(10, order)

        // Основной моргает раз в секунду 60 секунд подряд.
        var switches = 0
        var active = m.active()
        var now = 1_000L
        while (now < 61_000) {
            m.bringDown("a", now)
            m.pickActive(now + 1, order).let { if (it != active) { active = it; switches++ } }
            now += 2_000
            m.bringUp("a", now)
            m.pickActive(now + 1, order).let { if (it != active) { active = it; switches++ } }
            now += 1_000
        }
        // Возврат стоит не меньше returnCooldownMs, значит за 60 с — не больше 12 переключений
        // (по 2 на каждое 10-секундное окно: уход + возврат). Без cooldown было бы ~120.
        assertTrue("переключений за 60 с дребезга: $switches", switches in 1..12)
        assertEquals("после дребезга активен основной", "a", active)
    }

    @Test
    fun allDownGivesNullAndNoActive() {
        val m = machine("a", "b")
        m.bringUp("a", 0)
        m.bringUp("b", 0)
        assertEquals("a", m.pickActive(10, listOf("a", "b")))

        m.bringDown("a", 100)
        m.bringDown("b", 100)
        assertNull(m.pickActive(200, listOf("a", "b")))
        assertNull(m.active())
    }

    @Test
    fun removedProxyIsForgotten() {
        val m = machine("a", "b")
        m.bringUp("a", 0)
        m.syncIds(listOf("b"))
        assertFalse(m.isUp("a"))
        assertEquals(-1, m.health("a").lastProbeMs)
        assertEquals(0, m.health("a").nextProbeAtMs)
    }

    @Test
    fun thirdProxyIsFallbackInOrder() {
        val m = machine("a", "b", "c")
        val order = listOf("a", "b", "c")
        for (id in order) m.bringUp(id, 0)
        assertEquals("a", m.pickActive(10, order))

        m.bringDown("a", 3_000)
        assertEquals("b", m.pickActive(3_200, order))

        m.bringDown("b", 4_000)
        assertEquals("c", m.pickActive(4_200, order))
    }

    @Test
    fun comboAlternatesCheapAndDeepProbes() {
        val combo = HealthStateMachine(FailoverCfg(probeMode = ProbeMode.Combo)).also { it.syncIds(listOf("a")) }
        assertEquals("первая проба всегда глубокая", true, combo.needsDeepProbe("a", 0))
        combo.onProbeResult("a", 0, true, deep = true)
        assertEquals("сразу после глубокой идут дешёвые", false, combo.needsDeepProbe("a", 3_000))
        repeat(19) { combo.onProbeResult("a", 3_000, true) }
        assertEquals("через 3 с после глубокой — ещё рано", false, combo.needsDeepProbe("a", 3_000))
        combo.onProbeResult("a", 59_000, true)
        assertEquals("за секунду до минуты — рано", false, combo.needsDeepProbe("a", 59_000))
        combo.onProbeResult("a", 60_000, true)
        assertEquals("ровно через минуту — снова глубокая", true, combo.needsDeepProbe("a", 60_000))
    }

    @Test
    fun comboIntervalIsFastWhileTlsIsSlow() {
        assertEquals(3_000, ProbeMode.Combo.upIntervalMs)
        assertEquals(3_000, ProbeMode.Http.upIntervalMs)
        assertEquals(30_000, ProbeMode.Tls.upIntervalMs)
    }

    @Test
    fun dueReturnsEarliestProbe() {
        val m = machine("a", "b")
        assertEquals("a", m.due(0))
        m.onProbeResult("a", 0, false)
        assertEquals("b ещё ни разу не опрошен — он следующий", "b", m.due(1_000))
        assertEquals("a ждёт до 4000, b не опрошен вовсе", 0, m.nextWakeMs())
        m.onProbeResult("b", 1_000, false)
        assertEquals(4_000, m.nextWakeMs())
        assertEquals("a", m.due(4_000))
        m.onProbeResult("a", 4_000, false)
        assertEquals("теперь черед b, его проба в 5000", "b", m.due(5_000))
        assertEquals(5_000, m.nextWakeMs())
    }
}
