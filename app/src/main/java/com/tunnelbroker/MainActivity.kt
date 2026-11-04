package com.tunnelbroker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tunnelbroker.core.ProxyEngine
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.configFromImport
import com.tunnelbroker.data.toJson
import com.tunnelbroker.service.ProxyService
import com.tunnelbroker.ui.ProxiesScreen
import com.tunnelbroker.ui.RulesScreen
import com.tunnelbroker.ui.StatusScreen
import com.tunnelbroker.ui.TunnelBrokerTheme

private enum class Tab(val labelRes: Int, val icon: String) {
    Status(R.string.tab_status, "◉"),
    Rules(R.string.tab_rules, "⇄"),
    Proxies(R.string.tab_proxies, "◈"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = (application as App).engine
        setContent {
            TunnelBrokerTheme { AppRoot(engine) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppRoot(engine: ProxyEngine) {
    val state by engine.state.collectAsState()
    val context = LocalContext.current
    var tab by remember { mutableStateOf(Tab.Status) }
    var pendingImport by remember { mutableStateOf<Config?>(null) }

    // Экспорт: SAF сам даёт доступ к выбранной папке, разрешений не нужно.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)!!.use {
                it.write(state.config.toJson().toByteArray())
            }
        }.isSuccess
        Toast.makeText(
            context,
            if (ok) R.string.export_done else R.string.export_failed,
            Toast.LENGTH_SHORT,
        ).show()
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
        }.getOrNull()
        val parsed = configFromImport(text)
        when {
            parsed == null -> Toast.makeText(context, R.string.import_bad_file, Toast.LENGTH_LONG).show()
            // Импорт затирает всё целиком — спрашиваем до записи, а не после.
            else -> pendingImport = parsed
        }
    }

    // «Включать при открытии»: один заход на старте экрана, без опроса. Если сервис
    // уже жив (START_STICKY), повторный start ничего не ломает — onStartCommand идемпотентен.
    LaunchedEffect(Unit) {
        if (state.config.startOnLaunch && !state.running && state.config.proxies.isNotEmpty()) {
            ProxyService.start(context)
        }
    }

    // POST_NOTIFICATIONS спрашиваем при первом включении; отказ не мешает туннелю.
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val onToggle = {
        if (state.running) {
            ProxyService.stop(context)
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            ProxyService.start(context)
        }
    }

    Scaffold(
        bottomBar = {
            ShortNavigationBar {
                Tab.entries.forEach { t ->
                    ShortNavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Text(t.icon) },
                        label = { Text(stringResource(t.labelRes)) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier
            .fillMaxSize()
            .padding(padding)
        when (tab) {
            Tab.Status -> StatusScreen(
                state = state,
                onToggle = onToggle,
                onCheck = engine::probeNow,
                onBatterySettings = {
                    // Системный диалог «разрешить работу в фоне» вместо списка настроек.
                    val power = context.getSystemService(PowerManager::class.java)
                    if (power.isIgnoringBatteryOptimizations(context.packageName)) {
                        Toast.makeText(context, R.string.battery_already, Toast.LENGTH_SHORT).show()
                    } else {
                        val ask = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        )
                        // Прошивки без этого диалога (часть OnePlus/Xiaomi) откатываются в список.
                        runCatching { context.startActivity(ask) }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                },
                onStartOnBootChange = { on -> engine.updateConfig(state.config.copy(startOnBoot = on)) },
                onStartOnLaunchChange = { on -> engine.updateConfig(state.config.copy(startOnLaunch = on)) },
                onProbeModeChange = { mode ->
                    engine.updateConfig(state.config.copy(failover = state.config.failover.copy(probeMode = mode)))
                },
                modifier = modifier,
            )

            Tab.Rules -> RulesScreen(
                config = state.config,
                onChange = engine::updateConfig,
                modifier = modifier,
            )

            Tab.Proxies -> ProxiesScreen(
                config = state.config,
                state = state,
                onChange = engine::updateConfig,
                onExport = { exportLauncher.launch("tunnelbroker-${today()}.json") },
                onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                pendingImport = pendingImport,
                onImportConfirm = {
                    // Счётчики берём из импортируемого конфига: state обновится асинхронно.
                    val applied = pendingImport
                    applied?.let { engine.updateConfig(it) }
                    pendingImport = null
                    if (applied != null) {
                        Toast.makeText(
                            context,
                            context.getString(
                                R.string.imported_ok,
                                applied.proxies.size,
                                applied.rules.size,
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onImportCancel = { pendingImport = null },
                modifier = modifier,
            )
        }
    }
}

/** Имя файла экспорта: дата без времени, чтобы несколько экспортов за день не совпали. */
private fun today(): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
