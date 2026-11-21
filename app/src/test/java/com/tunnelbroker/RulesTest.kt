package com.tunnelbroker

import com.tunnelbroker.core.Rules
import com.tunnelbroker.data.RuleCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {

    private fun rules(vararg r: Pair<String, String>) = r.map { RuleCfg(host = it.first, proxyId = it.second) }

    @Test
    fun exactMatchOnly() {
        val rs = rules("example.com" to "a")
        assertEquals("a", Rules.match("example.com", rs))
        assertEquals("a", Rules.match("EXAMPLE.com.", rs))
        assertNull(Rules.match("sub.example.com", rs))
        assertNull(Rules.match("notexample.com", rs))
    }

    @Test
    fun wildcardCoversApexAndSubdomains() {
        for (pattern in listOf("*.example.com", ".example.com")) {
            val rs = rules(pattern to "a")
            assertEquals(pattern, "a", Rules.match("example.com", rs))
            assertEquals(pattern, "a", Rules.match("sub.example.com", rs))
            assertEquals(pattern, "a", Rules.match("deep.sub.example.com", rs))
            assertNull(pattern, Rules.match("badexample.com", rs))
        }
    }

    @Test
    fun firstMatchWinsAndDisabledIsSkipped() {
        val rs = listOf(
            RuleCfg("*.example.com", "disabled", enabled = false),
            RuleCfg("*.example.com", "wild"),
            RuleCfg("api.example.com", "exact"),
        )
        assertEquals("wild", Rules.match("api.example.com", rs))
        assertEquals("wild", Rules.match("x.example.com", rs))
    }

    @Test
    fun blankAndMissingAreIgnored() {
        val rs = listOf(RuleCfg("   ", "a"), RuleCfg("", "b"))
        assertNull(Rules.match("anything.com", rs))
        assertNull(Rules.match("", rs))
    }

    @Test
    fun proxyIdReturnedEvenIfUnknown() {
        // Существование прокси проверяет Router, а не Rules.
        assertEquals("ghost", Rules.match("a.com", rules("a.com" to "ghost")))
    }

    @Test
    fun ipExactAndCidr() {
        val rs = listOf(RuleCfg("10.0.0.0/8", "lan"), RuleCfg("1.2.3.4", "one"))
        assertEquals("lan", Rules.match("10.1.2.3", rs))
        assertEquals("lan", Rules.match("10.255.255.255", rs))
        assertNull(Rules.match("11.0.0.1", rs))
        assertEquals("one", Rules.match("1.2.3.4", rs))
        assertNull(Rules.match("1.2.3.5", rs))
    }

    @Test
    fun ipv6ExactAndCidr() {
        val rs = listOf(RuleCfg("2001:db8::/32", "v6"), RuleCfg("::1", "loop"))
        assertEquals("v6", Rules.match("2001:db8::1", rs))
        // SOCKS5 отдаёт адрес без сжатия — разбор должен понимать обе формы.
        assertEquals("v6", Rules.match("2001:db8:0:0:0:0:0:1", rs))
        assertNull(Rules.match("2001:db9::1", rs))
        assertEquals("loop", Rules.match("::1", rs))
        assertNull(Rules.match("::2", rs))
    }

    @Test
    fun ipAndDomainRulesDoNotCross() {
        // Домен не резолвим, поэтому IP-правило на него не срабатывает, и наоборот.
        assertNull(Rules.match("example.com", rules("10.0.0.0/8" to "ip")))
        assertNull(Rules.match("10.1.2.3", rules("example.com" to "dom")))
        assertEquals("ip", Rules.match("10.1.2.3", rules("10.0.0.0/8" to "ip", "example.com" to "dom")))
    }

    @Test
    fun ipv4RuleDoesNotMatchIpv6Host() {
        assertNull(Rules.match("::1", rules("0.0.0.0/0" to "all4")))
        assertEquals("all4", Rules.match("9.9.9.9", rules("0.0.0.0/0" to "all4")))
    }

    @Test
    fun invalidCidrNeverMatches() {
        for (p in listOf("10.0.0.0/33", "10.0.0.0/", "10.0.0.0/x", "2001:db8::/129")) {
            assertNull(p, Rules.match("10.0.0.1", rules(p to "x")))
        }
    }

    @Test
    fun validPatternsAccepted() {
        for (p in listOf(
            "example.com", "*.example.com", ".example.com", "sub-domain.example.com",
            "1.2.3.4", "::1", "10.0.0.0/8", "0.0.0.0/0", "2001:db8::/32",
        )) {
            assertTrue(p, Rules.isValidPattern(p))
        }
    }

    @Test
    fun invalidPatternsRejected() {
        for (p in listOf(
            "", "   ", "...", "*.", "*.exa mple.com", "10.0.0.0/33", "10.0.0.0/", "10.0.0.0/x",
        )) {
            assertFalse(p, Rules.isValidPattern(p))
        }
    }
}
