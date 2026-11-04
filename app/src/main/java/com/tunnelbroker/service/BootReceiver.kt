package com.tunnelbroker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tunnelbroker.App

/**
 * После перезагрузки приложение поднимается в фоне (сервис с уведомлением),
 * а туннель включается только если включена галка «включать при запуске».
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as App
        if (!app.store.config.startOnBoot) return
        if (app.store.config.proxies.isEmpty()) return
        runCatching { ProxyService.start(context, tunnel = app.store.config.startOnLaunch) }
    }
}
