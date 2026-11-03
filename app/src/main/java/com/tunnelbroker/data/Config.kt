package com.tunnelbroker.data

import org.json.JSONArray
import org.json.JSONObject

data class ProxyCfg(
    val id: String,
    val label: String,
    val host: String,
    val port: Int,
    val user: String = "",
    val pass: String = "",
)

data class FailoverCfg(
    val primaryId: String? = null,
    val secondaryId: String? = null,
    val probeIntervalUpMs: Long = 3_000,
    val probeIntervalDownMaxMs: Long = 30_000,
    val probeTimeoutMs: Long = 800,
    val failThreshold: Int = 2,
    val okThreshold: Int = 2,
    val minDwellMs: Long = 10_000,
    val returnCooldownMs: Long = 10_000,
)

data class RuleCfg(val host: String, val proxyId: String, val enabled: Boolean = true)

data class Config(
    val listenPort: Int = 1080,
    val localUser: String = "",
    val localPass: String = "",
    val startOnBoot: Boolean = false,
    val startOnLaunch: Boolean = false,
    val proxies: List<ProxyCfg> = emptyList(),
    val failover: FailoverCfg = FailoverCfg(),
    val rules: List<RuleCfg> = emptyList(),
)

private const val CONFIG_VERSION = 1

fun Config.toJson(): String {
    val proxiesJson = JSONArray()
    for (p in proxies) proxiesJson.put(
        JSONObject().put("id", p.id).put("label", p.label).put("host", p.host).put("port", p.port)
            .put("user", p.user).put("pass", p.pass)
    )
    val rulesJson = JSONArray()
    for (r in rules) rulesJson.put(
        JSONObject().put("host", r.host).put("proxyId", r.proxyId).put("enabled", r.enabled)
    )
    val failoverJson = JSONObject()
        .put("primaryId", failover.primaryId ?: JSONObject.NULL)
        .put("secondaryId", failover.secondaryId ?: JSONObject.NULL)
        .put("probeIntervalUpMs", failover.probeIntervalUpMs)
        .put("probeIntervalDownMaxMs", failover.probeIntervalDownMaxMs)
        .put("probeTimeoutMs", failover.probeTimeoutMs)
        .put("failThreshold", failover.failThreshold)
        .put("okThreshold", failover.okThreshold)
        .put("minDwellMs", failover.minDwellMs)
        .put("returnCooldownMs", failover.returnCooldownMs)

    return JSONObject()
        .put("version", CONFIG_VERSION)
        .put("listenPort", listenPort)
        .put("localUser", localUser)
        .put("localPass", localPass)
        .put("startOnBoot", startOnBoot)
        .put("startOnLaunch", startOnLaunch)
        .put("proxies", proxiesJson)
        .put("rules", rulesJson)
        .put("failover", failoverJson)
        .toString()
}

/** Битый или отсутствующий JSON — не повод падать: уходим в дефолты. */
fun configFromJson(raw: String?): Config {
    if (raw.isNullOrBlank()) return Config()
    return try {
        val j = JSONObject(raw)
        val d = FailoverCfg()
        val fo = j.optJSONObject("failover") ?: JSONObject()
        Config(
            listenPort = j.optInt("listenPort", 1080),
            startOnBoot = j.optBoolean("startOnBoot", false),
            startOnLaunch = j.optBoolean("startOnLaunch", false),
            localUser = j.optString("localUser"),
            localPass = j.optString("localPass"),
            proxies = j.optJSONArray("proxies").mapObjects {
                ProxyCfg(
                    id = it.optString("id"),
                    label = it.optString("label"),
                    host = it.optString("host"),
                    port = it.optInt("port"),
                    user = it.optString("user"),
                    pass = it.optString("pass"),
                )
            }.filter { it.id.isNotEmpty() && it.host.isNotEmpty() && it.port in 1..65535 },
            rules = j.optJSONArray("rules").mapObjects {
                RuleCfg(
                    host = it.optString("host"),
                    proxyId = it.optString("proxyId"),
                    enabled = it.optBoolean("enabled", true),
                )
            }.filter { it.host.isNotEmpty() && it.proxyId.isNotEmpty() },
            failover = FailoverCfg(
                primaryId = fo.stringOrNull("primaryId"),
                secondaryId = fo.stringOrNull("secondaryId"),
                probeIntervalUpMs = fo.optLong("probeIntervalUpMs", d.probeIntervalUpMs),
                probeIntervalDownMaxMs = fo.optLong("probeIntervalDownMaxMs", d.probeIntervalDownMaxMs),
                probeTimeoutMs = fo.optLong("probeTimeoutMs", d.probeTimeoutMs),
                failThreshold = fo.optInt("failThreshold", d.failThreshold),
                okThreshold = fo.optInt("okThreshold", d.okThreshold),
                minDwellMs = fo.optLong("minDwellMs", d.minDwellMs),
                returnCooldownMs = fo.optLong("returnCooldownMs", d.returnCooldownMs),
            ),
        )
    } catch (t: Throwable) {
        Config()
    }
}

private inline fun <T> JSONArray?.mapObjects(block: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    val out = ArrayList<T>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out += block(it) }
    return out
}

/** optString на JSONObject.NULL возвращает "null", а нам нужен честный null. */
private fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).ifEmpty { null }
}
