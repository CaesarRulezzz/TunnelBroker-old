package com.tunnelbroker

import com.tunnelbroker.core.TunnelState
import com.tunnelbroker.core.tunnelState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Правило «что показать» — единственное место, где решается цвет статуса.
 * Оно чистое, поэтому и проверяется напрямую, без Android.
 */
class TunnelStateTest {

    private fun state(
        running: Boolean = true,
        proxyCount: Int = 1,
        activeId: String? = null,
        fallbackId: String? = "p1",
        alive: Boolean = false,
        unknown: Boolean = false,
    ) = tunnelState(running, proxyCount, activeId, fallbackId, alive, unknown)

    @Test
    fun offWhenNotRunning() {
        assertEquals(TunnelState.Off, state(running = false, unknown = true))
    }

    @Test
    fun nothingToCheckWithoutProxies() {
        assertEquals(TunnelState.NoProxies, state(proxyCount = 0, fallbackId = null))
    }

    @Test
    fun verifiedWhenProbeSucceeded() {
        assertEquals(TunnelState.Verified, state(activeId = "p1"))
    }

    @Test
    fun unverifiedWhileTrafficFlows() {
        // Случай Orbot: проба не проходит, а соединения идут — жёлтый.
        assertEquals(TunnelState.Unverified, state(alive = true))
    }

    @Test
    fun unverifiedUntilFirstProbeSettles() {
        // Ещё не опрошен — не врём «лежит».
        assertEquals(TunnelState.Unverified, state(unknown = true))
    }

    @Test
    fun noProxyWhenEverythingIsKnownDownAndTrafficStopped() {
        // AG VPN закрыт, Orbot лежит, трафика нет — красный, а не «подключено».
        assertEquals(TunnelState.NoProxy, state(alive = false, unknown = false))
    }
}
