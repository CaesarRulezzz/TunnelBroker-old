package com.tunnelbroker

import com.tunnelbroker.core.Rules
import com.tunnelbroker.data.RuleCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
