package com.tunnelbroker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tunnelbroker.R
import com.tunnelbroker.core.EngineState
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.FailoverCfg
import com.tunnelbroker.data.ProxyCfg
import java.util.UUID

@Composable
fun ProxiesScreen(
    config: Config,
    state: EngineState,
    onChange: (Config) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    pendingImport: Config?,
    onImportConfirm: () -> Unit,
    onImportCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<ProxyCfg?>(null) }
    var adding by remember { mutableStateOf(false) }
    var exportWarning by remember { mutableStateOf(false) }
    var portText by remember(config.listenPort) { mutableStateOf(config.listenPort.toString()) }
    var localUser by remember(config.localUser) { mutableStateOf(config.localUser) }
    var localPass by remember(config.localPass) { mutableStateOf(config.localPass) }
    val credsChanged = localUser != config.localUser || localPass != config.localPass

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, top = 20.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.proxies_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { exportWarning = true }) { Text(stringResource(R.string.config_export)) }
            TextButton(onClick = onImport) { Text(stringResource(R.string.config_import)) }
        }
        if (config.proxies.isEmpty()) {
            Text(
                text = stringResource(R.string.proxies_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(config.proxies, key = { it.id }) { p ->
                val fo = config.failover
                val role = when (p.id) {
                    fo.primaryId -> stringResource(R.string.proxy_primary)
                    fo.secondaryId -> stringResource(R.string.proxy_secondary)
                    else -> null
                }
                val st = state.proxies.firstOrNull { it.id == p.id }
                ListItem(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    leadingContent = {
                        StatusDot(
                            up = st?.up == true,
                            probed = (st?.latencyMs ?: -1) >= 0,
                            active = st?.isActive == true,
                        )
                    },
                    supportingContent = { Text("${p.host}:${p.port}" + (role?.let { " · $it" } ?: "")) },
                ) { Text(p.label.ifEmpty { p.id }) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (fo.primaryId != p.id) {
                        TextButton(onClick = {
                            onChange(config.copy(failover = fo.copy(
                                primaryId = p.id,
                                secondaryId = fo.primaryId.takeIf { it != p.id },
                            )))
                        }) { Text(stringResource(R.string.proxy_make_primary)) }
                    }
                    // У основного прокси резерва нет — менять не с чем, кнопке нечего делать.
                    if (fo.secondaryId != p.id && (fo.primaryId != p.id || fo.secondaryId != null)) {
                        TextButton(onClick = {
                            onChange(config.copy(failover = fo.copy(
                                secondaryId = p.id,
                                // Назначили резервом основной — меняемся ролями, иначе резерв == основной.
                                primaryId = fo.secondaryId.takeIf { fo.primaryId == p.id } ?: fo.primaryId,
                            )))
                        }) { Text(stringResource(R.string.proxy_make_secondary)) }
                    }
                    TextButton(onClick = { editing = p }) { Text(stringResource(R.string.proxy_edit)) }
                    TextButton(onClick = {
                        onChange(config.copy(
                            proxies = config.proxies.filter { it.id != p.id },
                            rules = config.rules.filter { it.proxyId != p.id },
                            failover = fo.afterRemove(p.id),
                        ))
                    }) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
        }

        HorizontalDivider()
        Text(
            text = stringResource(R.string.local_access),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp),
        )
        OutlinedTextField(
            value = portText,
            onValueChange = { portText = it },
            label = { Text(stringResource(R.string.listen_port_label)) },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = KeyboardType.Number,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
        OutlinedTextField(
            value = localUser,
            onValueChange = { localUser = it.trim() },
            label = { Text(stringResource(R.string.local_user)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        )
        OutlinedTextField(
            value = localPass,
            onValueChange = { localPass = it },
            label = { Text(stringResource(R.string.local_pass)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = KeyboardType.Password,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { adding = true }) { Text(stringResource(R.string.proxy_add)) }
            TextButton(
                enabled = portText.toIntOrNull()?.let { it in 1024..65535 } == true &&
                    (portText.toIntOrNull() != config.listenPort || credsChanged),
                onClick = {
                    onChange(config.copy(
                        listenPort = portText.toIntOrNull()!!,
                        localUser = localUser,
                        localPass = localPass,
                    ))
                },
            ) { Text(stringResource(R.string.save)) }
        }
    }

    val target = if (adding) ProxyCfg("", "", "", 1080) else editing
    if (target != null) {
        ProxyDialog(
            initial = target,
            isNew = adding,
            existing = config.proxies,
            onDismiss = { adding = false; editing = null },
            onSave = { saved ->
                val merged = if (editing != null) {
                    config.proxies.map { if (it.id == saved.id) saved else it }
                } else {
                    config.proxies + saved.copy(id = UUID.randomUUID().toString())
                }
                val fo = config.failover
                onChange(config.copy(
                    proxies = merged,
                    failover = if (editing == null && fo.primaryId == null) {
                        fo.copy(primaryId = merged.last().id)
                    } else fo,
                ))
                adding = false
                editing = null
            },
        )
    }

    if (exportWarning) {
        AlertDialog(
            onDismissRequest = { exportWarning = false },
            title = { Text(stringResource(R.string.config_export)) },
            text = { Text(stringResource(R.string.export_warning)) },
            confirmButton = {
                TextButton(onClick = { exportWarning = false; onExport() }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { exportWarning = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (pendingImport != null) {
        AlertDialog(
            onDismissRequest = onImportCancel,
            title = { Text(stringResource(R.string.import_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.import_confirm_text,
                        pendingImport.proxies.size,
                        pendingImport.rules.size,
                        pendingImport.listenPort,
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = onImportConfirm) { Text(stringResource(R.string.config_import)) }
            },
            dismissButton = {
                TextButton(onClick = onImportCancel) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ProxyDialog(
    initial: ProxyCfg,
    isNew: Boolean,
    existing: List<ProxyCfg>,
    onDismiss: () -> Unit,
    onSave: (ProxyCfg) -> Unit,
) {
    var label by remember { mutableStateOf(initial.label) }
    var host by remember { mutableStateOf(initial.host) }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var user by remember { mutableStateOf(initial.user) }
    var pass by remember { mutableStateOf(initial.pass) }
    var error by remember { mutableStateOf<String?>(null) }

    val emptyHost = stringResource(R.string.err_empty_host)
    val emptyLabel = stringResource(R.string.err_empty_label)
    val portRange = stringResource(R.string.err_port_range)
    val dup = stringResource(R.string.err_duplicate_proxy, host.trim(), port.toIntOrNull() ?: 0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.proxy_add else R.string.proxy_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it; error = null },
                    label = { Text(stringResource(R.string.proxy_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it; error = null },
                    label = { Text(stringResource(R.string.proxy_host)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5); error = null },
                    label = { Text(stringResource(R.string.proxy_port)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it.trim(); error = null },
                    label = { Text(stringResource(R.string.proxy_user)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; error = null },
                    label = { Text(stringResource(R.string.proxy_pass)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    VSpace(8)
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val h = host.trim()
                val p = port.toIntOrNull()
                val duplicate = existing.any {
                    it.id != initial.id && it.host.equals(h, ignoreCase = true) && it.port == p
                }
                val err = when {
                    label.isBlank() -> emptyLabel
                    h.isEmpty() -> emptyHost
                    p == null || p !in 1..65535 -> portRange
                    duplicate -> dup
                    else -> null
                }
                if (err != null) error = err
                else onSave(initial.copy(label = label.trim(), host = h, port = p!!, user = user, pass = pass))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Порядок failover при удалении основного: резервный становится основным. */
internal fun FailoverCfg.afterRemove(id: String): FailoverCfg = copy(
    primaryId = if (primaryId == id) secondaryId else primaryId,
    secondaryId = secondaryId.takeIf { it != id },
)
