package com.tunnelbroker

import com.tunnelbroker.core.EngineState
import com.tunnelbroker.core.ProxyStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Жёлтый статус («туннель активен, но не проверен») — это ровно `unverified`.
 * Условие вынесено в одно место, потому что от него зависит и заголовок, и уведомление.
 */
class EngineStateTest {

    private val proxy = ProxyStatus(id = "p1", label = "P1", up = false, latencyMs = -1, isActive = true)

    private fun state(
        running: Boolean = true,
        activeId: String? = null,
        fallbackId: String? = null,
    ) = EngineState(
        running = running,
        activeId = activeId,
        fallbackId = fallbackId,
        proxies = listOf(proxy),
    )

    @Test
    fun tunnelOffIsNotUnverified() {
        assertFalse(state(running = false, fallbackId = "p1").unverified)
    }

    @Test
    fun verifiedProxyIsNotUnverified() {
        assertFalse(state(activeId = "p1", fallbackId = null).unverified)
    }

    @Test
    fun trafficWithoutConfirmationIsUnverified() {
        // Ровно случай Orbot: проба не проходит, но Router всё равно шлёт трафик.
        assertTrue(state(activeId = null, fallbackId = "p1").unverified)
    }

    @Test
    fun noProxyToRouteThroughIsNotUnverified() {
        // Прокси не настроены: туннелю некуда ходить, жёлтый тут соврал бы.
        assertFalse(state(activeId = null, fallbackId = null).unverified)
    }
}