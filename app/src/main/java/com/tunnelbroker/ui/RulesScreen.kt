package com.tunnelbroker.ui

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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.tunnelbroker.R
import com.tunnelbroker.core.Rules
import com.tunnelbroker.data.Config
import com.tunnelbroker.data.RuleCfg

@Composable
fun RulesScreen(
    config: Config,
    onChange: (Config) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<RuleCfg?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column(modifier) {
        Text(
            text = stringResource(R.string.rules_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp),
        )
        if (config.rules.isEmpty()) {
            Text(
                text = stringResource(R.string.rules_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(config.rules, key = { it.host }) { rule ->
                val proxy = config.proxies.firstOrNull { it.id == rule.proxyId }
                ListItem(
                    headlineContent = { Text(rule.host) },
                    supportingContent = {
                        Text(proxy?.label ?: stringResource(R.string.rule_missing_proxy))
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { on ->
                                    onChange(config.copy(rules = config.rules.map {
                                        if (it.host == rule.host) it.copy(enabled = on) else it
                                    }))
                                },
                            )
                        }
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                RuleActions(
                    onUp = if (config.rules.indexOf(rule) > 0) {
                        { onChange(config.copy(rules = config.rules.swap(rule.host, -1))) }
                    } else null,
                    onDown = if (config.rules.indexOf(rule) < config.rules.size - 1) {
                        { onChange(config.copy(rules = config.rules.swap(rule.host, +1))) }
                    } else null,
                    onEdit = { editing = rule },
                    onDelete = {
                        onChange(config.copy(rules = config.rules.filter { it.host != rule.host }))
                    },
                )
                HorizontalDivider()
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
            TextButton(onClick = { adding = true }, enabled = config.proxies.isNotEmpty()) {
                Text(stringResource(R.string.rule_add))
            }
        }
    }

    val target = if (adding) RuleCfg("", config.proxies.firstOrNull()?.id ?: "") else editing
    if (target != null) {
        RuleDialog(
            initial = target,
            config = config,
            onDismiss = { adding = false; editing = null },
            onSave = { saved ->
                val merged = when {
                    editing != null -> config.rules.map { if (it.host == editing!!.host) saved else it }
                    else -> config.rules + saved
                }
                onChange(config.copy(rules = merged))
                adding = false
                editing = null
            },
            isNew = adding,
        )
    }
}

private fun List<RuleCfg>.swap(host: String, delta: Int): List<RuleCfg> {
    val i = indexOfFirst { it.host == host }
    val j = i + delta
    if (i < 0 || j !in indices) return this
    return toMutableList().also { it[i] = this[j]; it[j] = this[i] }
}

@Composable
private fun RuleActions(
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
    ) {
        onUp?.let { TextButton(onClick = it) { Text(stringResource(R.string.rule_up)) } }
        onDown?.let { TextButton(onClick = it) { Text(stringResource(R.string.rule_down)) } }
        TextButton(onClick = onEdit) { Text(stringResource(R.string.rule_edit)) }
        TextButton(onClick = onDelete) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun RuleDialog(
    initial: RuleCfg,
    config: Config,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (RuleCfg) -> Unit,
) {
    var host by remember { mutableStateOf(initial.host) }
    var proxyId by remember { mutableStateOf(initial.proxyId) }
    var error by remember { mutableStateOf<String?>(null) }
    val emptyHost = stringResource(R.string.err_empty_domain)
    val dupHost = stringResource(R.string.err_duplicate_domain)
    val noProxy = stringResource(R.string.err_no_proxy)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.rule_add else R.string.rule_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it; error = null },
                    label = { Text(stringResource(R.string.rule_domain)) },
                    placeholder = { Text(stringResource(R.string.rule_domain_hint)) },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(12)
                Text(
                    stringResource(R.string.rule_proxy),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                for (p in config.proxies) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = proxyId == p.id,
                            onClick = { proxyId = p.id; error = null },
                        )
                        Text(p.label.ifEmpty { p.id })
                    }
                }
                error?.let {
                    VSpace(8)
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val h = host.trim().lowercase()
                val err = when {
                    h.isEmpty() -> emptyHost
                    proxyId.isEmpty() -> noProxy
                    isNew && config.rules.any { it.host == h } -> dupHost
                    isNew && !isValidPattern(h) -> emptyHost
                    else -> null
                }
                if (err != null) error = err else onSave(RuleCfg(h, proxyId))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Домен, `.домен` или `*.домен`; подчёркивания и мусор вроде «...» не пропускаем. */
private fun isValidPattern(h: String): Boolean {
    val core = h.removePrefix("*.").removePrefix(".")
    if (core.isEmpty() || core.length > 253) return false
    if (core.startsWith(".") || core.endsWith(".") || core.contains("..")) return false
    return core.all { it.isLetterOrDigit() || it == '-' || it == '.' } &&
        Rules.match(core, listOf(RuleCfg(core, "x"))) == "x"
}
