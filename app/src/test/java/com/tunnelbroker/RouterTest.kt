package com.tunnelbroker

import com.tunnelbroker.core.Route
import com.tunnelbroker.core.Router
import com.tunnelbroker.core.Target
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.FailoverCfg
import com.tunnelbroker.data.ProxyCfg
import com.tunnelbroker.data.RuleCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        assertEquals("c", r.pick("example.com").viaId())
    }

    @Test
    fun ruleFallsBackToFailoverWhenItsProxyIsDown() {
        val r = Router(cfg(RuleCfg("example.com", "c")), activeFailoverId = "b", isKnownDown = { it == "c" })
        assertEquals("b", r.pick("example.com").viaId())
    }

    @Test
    fun unprobedRuleProxyIsTriedNotSkipped() {
        val r = Router(cfg(RuleCfg("example.com", "c")), activeFailoverId = "a", isKnownDown = { false })
        assertEquals("c", r.pick("example.com").viaId())
    }

    @Test
    fun ipLiteralMatchesIpRule() {
        val r = Router(cfg(RuleCfg("10.0.0.0/8", "c")), activeFailoverId = "a")
        assertEquals("c", r.pick("10.1.2.3").viaId())
        assertEquals("a", r.pick("example.com").viaId())
    }

    @Test
    fun noHostMeansFailoverOnly() {
        val r = Router(cfg(RuleCfg("10.0.0.0/8", "c")), activeFailoverId = "a")
        assertEquals("a", r.pick(null).viaId())
    }

    @Test
    fun unknownRuleProxyIgnored() {
        val r = Router(cfg(RuleCfg("example.com", "ghost")), activeFailoverId = "b")
        assertEquals("b", r.pick("example.com").viaId())
    }

    @Test
    fun knownDownPrimaryIsSkippedForLiveSecondary() {
        // AG VPN закрыт, Orbot не подтверждён пробой, но и не «лежит»: трафик должен идти в Orbot.
        val r = Router(cfg(), activeFailoverId = null, isKnownDown = { it == "a" })
        assertEquals("b", r.pick("example.com").viaId())
    }

    @Test
    fun allKnownDownStillPicksPrimary() {
        val r = Router(cfg(), activeFailoverId = null, isKnownDown = { true })
        assertEquals("отказ хуже попытки", "a", r.pick(null).viaId())
    }

    @Test
    fun directRuleGoesDirectAndIgnoresKnownDown() {
        val r = Router(cfg(RuleCfg("bank.example", RuleCfg.DIRECT)), activeFailoverId = "a", isKnownDown = { true })
        assertEquals(Route.Direct, r.pick("bank.example"))
        // Остальное по-прежнему через прокси.
        assertEquals("a", r.pick("example.com").viaId())
    }

    @Test
    fun directRuleWorksWithoutAnyProxy() {
        val r = Router(Config(rules = listOf(RuleCfg("192.168.1.1", RuleCfg.DIRECT))))
        assertEquals(Route.Direct, r.pick("192.168.1.1"))
        assertEquals(Route.None, r.pick("example.com"))
    }

    @Test
    fun sniffIsNeededWhenClientSendsIpAndDomainRuleExists() {
        val r = Router(cfg(RuleCfg("*.ru", RuleCfg.DIRECT)), activeFailoverId = "a")
        assertTrue(r.wantsSniff(Target("5.255.255.242", 443, isIp = true)))
        // Домен клиент прислал сам — разбирать нечего.
        assertFalse(r.wantsSniff(Target("ya.ru", 443, isIp = false)))
    }

    @Test
    fun sniffSkippedWhenIpRuleAlreadyMatched() {
        val r = Router(cfg(RuleCfg("10.0.0.0/8", "c"), RuleCfg("*.ru", RuleCfg.DIRECT)), activeFailoverId = "a")
        assertFalse(r.wantsSniff(Target("10.1.2.3", 443, isIp = true)))
    }

    @Test
    fun sniffSkippedWhenNoDomainRules() {
        val r = Router(cfg(RuleCfg("10.0.0.0/8", "c")), activeFailoverId = "a")
        assertFalse(r.wantsSniff(Target("5.255.255.242", 443, isIp = true)))
    }

    @Test
    fun sniffedNamePicksDirectRule() {
        val r = Router(cfg(RuleCfg("*.ru", RuleCfg.DIRECT)), activeFailoverId = "a")
        val target = Target("5.255.255.242", 443, isIp = true)
        assertEquals("a", r.pick(target.host).viaId())
        assertEquals(Route.Direct, r.pick("yandex.ru"))
    }

    @Test
    fun noProxiesGivesNull() {
        val r = Router(Config(), activeFailoverId = null)
        assertEquals(Route.None, r.pick("example.com"))
    }
}
/** id прокси, если маршрут идёт через прокси; null для direct и отказа. */
private fun Route.viaId(): String? = (this as? Route.Via)?.proxy?.id
