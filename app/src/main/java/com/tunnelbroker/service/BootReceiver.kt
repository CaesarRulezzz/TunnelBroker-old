package com.tunnelbroker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tunnelbroker.App

/**
 * Поднимает сервис после перезагрузки: автозапуск решает, стартовать ли в фоне,
 * а «включать туннель при запуске» — включать ли сам туннель. Без туннеля сервису
 * нечего делать, поэтому нужны оба.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as App
        if (!app.store.config.startOnBoot || !app.store.config.startOnLaunch) return
        if (app.store.config.proxies.isEmpty()) return
        runCatching { ProxyService.start(context) }
    }
}
