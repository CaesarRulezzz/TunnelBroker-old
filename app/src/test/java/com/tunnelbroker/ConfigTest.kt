package com.tunnelbroker

import com.tunnelbroker.data.Config
import com.tunnelbroker.data.FailoverCfg
import com.tunnelbroker.data.ProbeMode
import com.tunnelbroker.data.ProxyCfg
import com.tunnelbroker.data.RuleCfg
import com.tunnelbroker.data.configFromImport
import com.tunnelbroker.data.configFromJson
import com.tunnelbroker.data.toJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Экспорт и импорт конфига: то, на чём стоят кнопки на экране «Прокси». */
class ConfigTest {

    private val full = Config(
        listenPort = 1088,
        localUser = "me",
        localPass = "s3cret",
        startOnBoot = true,
        startOnLaunch = false,
        proxies = listOf(
            ProxyCfg("p1", "Frankfurt", "de.example.net", 1080, "u1", "pw1"),
            ProxyCfg("p2", "Amsterdam", "nl.example.net", 1081, "", ""),
        ),
        rules = listOf(RuleCfg("*.example.com", "p2")),
        failover = FailoverCfg(primaryId = "p1", secondaryId = "p2", probeMode = ProbeMode.Tls),
    )

    @Test
    fun `round trip сохраняет все поля`() {
        val back = configFromJson(full.toJson())
        assertEquals(full, back)
    }

    @Test
    fun `правило напрямую переживает экспорт и импорт`() {
        val cfg = Config(
            proxies = listOf(ProxyCfg("p1", "A", "h.example", 1080)),
            rules = listOf(RuleCfg("10.0.2.2", RuleCfg.DIRECT), RuleCfg("*.example.com", "p1")),
        )
        val back = configFromImport(cfg.toJson())
        assertEquals(cfg, back)
        assertEquals(RuleCfg.DIRECT, back?.rules?.first()?.proxyId)
    }

    @Test
    fun `импорт принимает свой же экспорт`() {
        val back = configFromImport(full.toJson())
        assertNotNull(back)
        assertEquals(full, back)
    }

    @Test
    fun `импорт отвергает мусор`() {
        assertNull(configFromImport("не json"))
        assertNull(configFromImport(""))
        assertNull(configFromImport(null))
        assertNull(configFromImport("{}"))
        assertNull(configFromImport("""{"proxies":[]}"""))
    }

    @Test
    fun `импорт отвергает файл без прокси, даже если остальное валидно`() {
        val noProxies = full.copy(proxies = emptyList(), rules = emptyList())
        assertNull(configFromImport(noProxies.toJson()))
        // configFromJson при этом честно отдаёт конфиг — на нём не отличить битый файл.
        assertEquals(1088, configFromJson(noProxies.toJson()).listenPort)
    }

    @Test
    fun `битый json даёт дефолты, а не падение`() {
        assertEquals(Config(), configFromJson("{сломано"))
        assertEquals(Config(), configFromJson(null))
    }

    @Test
    fun `прокси без хоста или с плохим портом отбрасываются`() {
        val raw = """
            {"proxies":[
              {"id":"a","host":"ok.example","port":1080},
              {"id":"b","host":"","port":1080},
              {"id":"c","host":"ok2.example","port":0}
            ]}
        """.trimIndent()
        val cfg = configFromJson(raw)
        assertEquals(listOf("a"), cfg.proxies.map { it.id })
    }

    @Test
    fun `неизвестный режим пробы откатывается в дефолтный`() {
        val cfg = configFromJson("""{"failover":{"probeMode":"Nonsense"}}""")
        assertEquals(ProbeMode.Combo, cfg.failover.probeMode)
    }

    @Test
    fun `резерв, совпавший с основным, отбрасывается`() {
        val cfg = configFromJson("""{"failover":{"primaryId":"a","secondaryId":"a"}}""")
        assertEquals("a", cfg.failover.primaryId)
        assertNull(cfg.failover.secondaryId)
    }

    @Test
    fun `разные основной и резервный сохраняются как есть`() {
        val cfg = configFromJson("""{"failover":{"primaryId":"a","secondaryId":"b"}}""")
        assertEquals("a", cfg.failover.primaryId)
        assertEquals("b", cfg.failover.secondaryId)
    }
}
