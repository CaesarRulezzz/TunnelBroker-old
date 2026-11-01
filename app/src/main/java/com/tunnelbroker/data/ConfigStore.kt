package com.tunnelbroker.data

import android.content.Context

/** Конфиг целиком живёт одной JSON-строкой в SharedPreferences. */
class ConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("config", Context.MODE_PRIVATE)

    var config: Config
        get() = configFromJson(prefs.getString(KEY, null))
        set(value) {
            prefs.edit().putString(KEY, value.toJson()).apply()
        }

    private companion object {
        const val KEY = "config.v1"
    }
}
