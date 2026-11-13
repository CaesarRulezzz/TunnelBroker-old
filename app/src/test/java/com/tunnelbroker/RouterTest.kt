package com.tunnelbroker

import com.tunnelbroker.core.Router
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.FailoverCfg
import com.tunnelbroker.data.ProxyCfg
import com.tunnelbroker.data.RuleCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouterTest {

    private val a = ProxyCfg(id = "a", label = "A", host = "127.0.0.1", port = 9050)
    private val b = ProxyCfg(id = "b", label = "B", host = "127.0.0.1", port = 9051)
    private val c = ProxyCfg(id = "c", label = "C", host = "127.0.0.1", port = 9052)

    private fun cfg(vararg rules: RuleCfg) = Config(
        proxies = listOf(a, b, c),
        rules = rules.toList(),
        failover = FailoverCfg(primaryId = "a", secondaryId = "b"),
    )

    @Test
    fun ruleWinsWhenItsProxyIsHealthy() {
        val r = Router(cfg(RuleCfg("example.com", "c")), activeFailoverId = "a")
        assertEquals("c", r.pick("example.com")?.id)
    }

    @Test
    fun ruleFallsBackToFailoverWhenItsProxyIsDown() {
        val r = Router(cfg(RuleCfg("example.com", "c")), activeFailoverId = "b", isKnownDown = { it == "c" })
        assertEquals("b", r.pick("example.com")?.id)
    }

    @Test
    fun unprobedRuleProxyIsTriedNotSkipped() {
        val r = Router(cfg(RuleCfg("example.com", "c")), activeFailoverId = "a", isKnownDown = { false })
        assertEquals("c", r.pick("example.com")?.id)
    }

    @Test
    fun ipLiteralSkipsRules() {
        val r = Router(cfg(RuleCfg("example.com", "c")), activeFailoverId = "a")
        assertEquals("a", r.pick(null)?.id)
    }

    @Test
    fun unknownRuleProxyIgnored() {
        val r = Router(cfg(RuleCfg("example.com", "ghost")), activeFailoverId = "b")
        assertEquals("b", r.pick("example.com")?.id)
    }

    @Test
    fun knownDownPrimaryIsSkippedForLiveSecondary() {
        // AG VPN закрыт, Orbot не подтверждён пробой, но и не «лежит»: трафик должен идти в Orbot.
        val r = Router(cfg(), activeFailoverId = null, isKnownDown = { it == "a" })
        assertEquals("b", r.pick("example.com")?.id)
    }

    @Test
    fun allKnownDownStillPicksPrimary() {
        val r = Router(cfg(), activeFailoverId = null, isKnownDown = { true })
        assertEquals("отказ хуже попытки", "a", r.pick(null)?.id)
    }

    @Test
    fun noProxiesGivesNull() {
        val r = Router(Config(), activeFailoverId = null)
        assertNull(r.pick("example.com"))
    }
}