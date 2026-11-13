package com.tunnelbroker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tunnelbroker.R
import com.tunnelbroker.core.EngineState
import com.tunnelbroker.core.Prober
import com.tunnelbroker.core.ProxyStatus
import com.tunnelbroker.core.TunnelState
import com.tunnelbroker.data.ProbeMode

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatusScreen(
    state: EngineState,
    onToggle: () -> Unit,
    onCheck: () -> Unit,
    onBatterySettings: () -> Unit,
    onStartOnBootChange: (Boolean) -> Unit,
    onStartOnLaunchChange: (Boolean) -> Unit,
    onProbeModeChange: (ProbeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val headline = when (state.tunnel) {
        TunnelState.Off -> stringResource(R.string.state_off)
        TunnelState.NoProxies -> stringResource(R.string.state_no_proxies)
        TunnelState.Verified -> stringResource(R.string.state_on)
        TunnelState.Unverified -> stringResource(R.string.state_unverified)
        TunnelState.NoProxy -> stringResource(R.string.state_no_proxy)
    }
    val headlineColor = when (state.tunnel) {
        TunnelState.Unverified -> StatusWarn
        TunnelState.NoProxy -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val scale by animateFloatAsState(if (state.running) 1f else 0.94f, label = "toggleScale")
    val buttonColor by animateColorAsState(
        if (state.running) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.secondaryContainer,
        label = "toggleColor",
    )

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.displaySmall,
            color = headlineColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )

        FilledTonalButton(
            onClick = onToggle,
            enabled = state.proxies.isNotEmpty() || state.running,
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .scale(scale),
            shape = MaterialTheme.shapes.extraLarge,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = buttonColor),
        ) {
            Text(
                text = stringResource(if (state.running) R.string.action_stop else R.string.action_start),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        VSpace(20)
        SectionCard {
            LabeledValue(
                stringResource(R.string.listen_port, state.port),
                stringResource(R.string.connections, state.connections),
            )
            VSpace(8)
            LabeledValue(
                label = stringResource(R.string.tab_status),
                value = when (state.tunnel) {
                    TunnelState.Verified -> {
                        val latency = state.proxies.firstOrNull { it.id == state.activeId }?.latencyMs ?: -1
                        stringResource(R.string.active_proxy, state.activeLabel.orEmpty(), latency.coerceAtLeast(0))
                    }
                    TunnelState.Unverified ->
                        stringResource(R.string.active_unverified, state.fallbackLabel.orEmpty())
                    else -> stringResource(R.string.active_none)
                },
            )
            if (state.portBusy) {
                VSpace(8)
                Text(
                    stringResource(R.string.error_port, state.port),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (state.proxies.isNotEmpty()) {
            VSpace(12)
            SectionCard {
                val warn = state.tunnel == TunnelState.Unverified
                for (p in state.proxies) ProxyRow(p, showActive = true, warnInUse = warn)
                VSpace(4)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCheck) { Text(stringResource(R.string.check_now)) }
                }
            }
        }

        VSpace(12)
        SectionCard {
            ToggleRow(
                title = stringResource(R.string.start_on_launch),
                supporting = stringResource(R.string.start_on_launch_desc),
                checked = state.config.startOnLaunch,
                onCheckedChange = onStartOnLaunchChange,
            )
            VSpace(8)
            ToggleRow(
                title = stringResource(R.string.start_on_boot),
                supporting = stringResource(R.string.start_on_boot_desc),
                checked = state.config.startOnBoot,
                onCheckedChange = onStartOnBootChange,
            )
            VSpace(4)
            Text(
                text = stringResource(R.string.battery_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onBatterySettings) { Text(stringResource(R.string.battery_settings)) }
            }
        }

        VSpace(12)
        SectionCard {
            Text(
                text = stringResource(R.string.probe_title),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(R.string.probe_schedule),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VSpace(4)
            for (mode in ProbeMode.entries) {
                ChoiceRow(
                    title = stringResource(mode.titleRes()),
                    supporting = stringResource(mode.descRes()),
                    selected = state.config.failover.probeMode == mode,
                    onClick = { onProbeModeChange(mode) },
                )
            }
        }

        VSpace(24)
    }
}

@Composable
fun ProxyRow(p: ProxyStatus, showActive: Boolean, warnInUse: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(up = p.up, probed = p.latencyMs >= 0, active = p.isActive && warnInUse)
        HSpace(10)
        Column(Modifier.weight(1f)) {
            Text(
                text = p.label.ifEmpty { p.id },
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = when {
                    p.up -> stringResource(R.string.proxy_up)
                    p.isActive && warnInUse -> stringResource(R.string.proxy_unverified)
                    p.failure != null -> stringResource(p.failure!!.descRes())
                    else -> stringResource(R.string.proxy_down)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showActive && p.isActive) {
            Text(
                text = "●",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (p.latencyMs >= 0 && p.up) {
            HSpace(8)
            Text(
                text = stringResource(R.string.latency_ms, p.latencyMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun Prober.Failure.descRes() = when (this) {
    Prober.Failure.Connect -> R.string.probe_fail_connect
    Prober.Failure.Timeout -> R.string.probe_fail_timeout
    Prober.Failure.Refused -> R.string.probe_fail_refused
    Prober.Failure.Tls -> R.string.probe_fail_tls
    Prober.Failure.Response -> R.string.probe_fail_response
    Prober.Failure.Other -> R.string.probe_fail_other
}

private fun ProbeMode.titleRes() = when (this) {
    ProbeMode.Http -> R.string.probe_http
    ProbeMode.Tls -> R.string.probe_tls
    ProbeMode.Combo -> R.string.probe_combo
}

private fun ProbeMode.descRes() = when (this) {
    ProbeMode.Http -> R.string.probe_http_desc
    ProbeMode.Tls -> R.string.probe_tls_desc
    ProbeMode.Combo -> R.string.probe_combo_desc
}
