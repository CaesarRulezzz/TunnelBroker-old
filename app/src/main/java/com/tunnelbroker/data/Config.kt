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

/**
 * Чем проверяем живость прокси. От типа пробы зависит её цена, поэтому Combo
 * чередует дешёвую HTTP-пробу с глубокой TLS.
 * Числа в комментариях — замеры на телефоне через AG VPN и Orbot.
 */
enum class ProbeMode {
    /** SOCKS5 + GET http://gstatic/generate_204: 244 Б, +0 мс. Подмену captive portal не заметит. */
    Http,

    /** SOCKS5 + TLS + GET https://: 6,4 КБ, +60…135 мс. Проверяет сертификат. */
    Tls,

    /** HTTP на каждой проверке, TLS — каждая пятая. Дешёвый отказ при честной проверке. */
    Combo,
}

data class FailoverCfg(
    val primaryId: String? = null,
    val secondaryId: String? = null,
    val probeMode: ProbeMode = ProbeMode.Combo,
    /** Живой прокси проверяем раз в минуту, пока экран включён. */
    val probeIntervalOnMs: Long = 60_000,
    /** Экран выключен — раз в 5 минут: пробы ходят через прокси и стоят трафика. */
    val probeIntervalOffMs: Long = 300_000,
    val probeTimeoutMs: Long = 800,
    val failThreshold: Int = 2,
    val okThreshold: Int = 2,
    val minDwellMs: Long = 10_000,
    val returnCooldownMs: Long = 10_000,
)

data class RuleCfg(val host: String, val proxyId: String, val enabled: Boolean = true) {
    companion object {
        /**
         * Зарезервированный proxyId: выпустить цель напрямую, мимо прокси.
         * Отдельного поля нет намеренно — правило с одним полем выбора проще и в UI, и в JSON.
         */
        const val DIRECT = "direct"
    }
}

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
        .put("probeMode", failover.probeMode.name)

    return JSONObject()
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
            failover = fo.stringOrNull("primaryId").let { primary ->
                FailoverCfg(
                    primaryId = primary,
                    // Резерв, совпавший с основным, — не резерв: переключаться некуда.
                    secondaryId = fo.stringOrNull("secondaryId").takeIf { it != primary },
                    probeMode = fo.stringOrNull("probeMode")
                        ?.let { name -> ProbeMode.entries.firstOrNull { it.name == name } } ?: d.probeMode,
                )
            },
        )
    } catch (t: Throwable) {
        Config()
    }
}

/**
 * То же, что [configFromJson], но возвращает null, если это не наш файл.
 * Нужно импорту: [configFromJson] на мусоре молча отдаёт дефолты, и отличить
 * «битый файл» от «конфиг без прокси» по результату нельзя.
 */
fun configFromImport(raw: String?): Config? {
    if (raw.isNullOrBlank()) return null
    val j = try {
        JSONObject(raw)
    } catch (t: Throwable) {
        return null
    }
    val proxies = j.optJSONArray("proxies") ?: return null
    if (proxies.length() == 0) return null
    return configFromJson(raw)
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
