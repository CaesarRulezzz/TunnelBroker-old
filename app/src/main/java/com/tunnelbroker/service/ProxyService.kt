package com.tunnelbroker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import com.tunnelbroker.App
import com.tunnelbroker.MainActivity
import com.tunnelbroker.R
import com.tunnelbroker.core.EngineState
import com.tunnelbroker.core.ProxyEngine
import com.tunnelbroker.core.TunnelState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Foreground-сервис: держит процесс живым и показывает активный прокси в уведомлении. */
class ProxyService : LifecycleService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: ProxyEngine
    private var lastNotifyMs = 0L
    private var lastText: String? = null

    override fun onCreate() {
        super.onCreate()
        engine = (application as App).engine
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // После перезагрузки сервис поднимается и без туннеля: приложение в фоне,
        // туннель включает галка «включать при запуске». Ручной старт из UI всегда с туннелем.
        val tunnel = intent?.getBooleanExtra(EXTRA_TUNNEL, false)
            ?: (application as App).store.config.startOnLaunch
        start(tunnel)
        scope.launch {
            engine.state.collectLatest { st -> notifyIfChanged(st) }
        }
        // START_STICKY: система поднимет сервис заново, onStartCommand идемпотентен.
        return START_STICKY
    }

    private fun start(tunnel: Boolean) {
        if (tunnel && !engine.isRunning) engine.start()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(engine.state.value), type)
    }

    override fun onDestroy() {
        engine.stop()
        scope.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(st: EngineState): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggle = if (st.running) {
            PendingIntent.getService(
                this, 1,
                Intent(this, ProxyService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ) to getString(R.string.action_stop)
        } else {
            PendingIntent.getService(
                this, 1,
                Intent(this, ProxyService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_TUNNEL, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ) to getString(R.string.action_start)
        }
        val text = when (st.tunnel) {
            TunnelState.Off -> getString(R.string.notif_off)
            TunnelState.NoProxies -> getString(R.string.notif_no_proxies)
            TunnelState.Verified -> getString(R.string.notif_active, st.activeLabel.orEmpty(), st.port)
            TunnelState.Unverified -> getString(R.string.notif_unverified, st.fallbackLabel.orEmpty(), st.port)
            TunnelState.NoProxy -> getString(R.string.notif_no_available)
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.action_open), open).build())
            .addAction(Notification.Action.Builder(null, toggle.second, toggle.first).build())
            .setOngoing(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .build()
    }

    /** Не чаще раза в 5 с и только при смене текста — уведомление не должно дёргаться. */
    private fun notifyIfChanged(st: EngineState) {
        val key = "${st.tunnel}:${st.activeLabel}:${st.fallbackLabel}:${st.port}"
        val now = System.currentTimeMillis()
        if (key == lastText && now - lastNotifyMs < THROTTLE_MS) return
        lastText = key
        lastNotifyMs = now
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(st))
    }

    companion object {
        const val CHANNEL_ID = "tunnel"
        const val NOTIF_ID = 1
        const val ACTION_STOP = "com.tunnelbroker.action.STOP"
        const val ACTION_START = "com.tunnelbroker.action.START"
        const val EXTRA_TUNNEL = "tunnel"
        private const val THROTTLE_MS = 5_000L

        /** [tunnel] = false поднимает сервис без туннеля (так стартует автозапуск). */
        fun start(context: Context, tunnel: Boolean = true) {
            context.startForegroundService(
                Intent(context, ProxyService::class.java).putExtra(EXTRA_TUNNEL, tunnel)
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ProxyService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
