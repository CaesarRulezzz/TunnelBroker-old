package com.tunnelbroker

import android.app.Application
import android.os.PowerManager
import com.tunnelbroker.core.ProxyEngine
import com.tunnelbroker.data.ConfigStore

class App : Application() {
    lateinit var store: ConfigStore
        private set
    lateinit var engine: ProxyEngine
        private set

    override fun onCreate() {
        super.onCreate()
        store = ConfigStore(this)
        val power = getSystemService(PowerManager::class.java)
        engine = ProxyEngine(store) { power?.isInteractive ?: true }
    }
}
