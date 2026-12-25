package com.example.streamforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.model.PluginInfo
import com.example.streamforge.model.PluginRuleRewrite

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionManagerDialog(
    plugin: PluginInfo,
    onDismiss: () -> Unit,
    onSaveDetails: (name: String, description: String, customCss: String) -> Unit,
    onToggleHook: (hook: String, enabled: Boolean) -> Unit,
    onAddFilterRule: (String) -> Unit,
    onRemoveFilterRule: (String) -> Unit,
    onAddRewriteRule: (match: String, replace: String, label: String) -> Unit,
    onRemoveRewriteRule: (PluginRuleRewrite) -> Unit,
    onUpdateFromSource: () -> Unit,
) {
    var name by remember(plugin.id, plugin.name) { mutableStateOf(plugin.name) }
    var description by remember(plugin.id, plugin.description) { mutableStateOf(plugin.description) }
    var customCss by remember(plugin.id, plugin.customCss) { mutableStateOf(plugin.customCss) }
    var newRule by remember { mutableStateOf("") }
    var newMatch by remember { mutableStateOf("") }
    var newReplace by remember { mutableStateOf("") }
    var newLabel by remember { mutableStateOf("") }

    val availableHooks = remember(plugin.hooks) {
        (plugin.hooks.map { it.lowercase() } + listOf("filter", "resolve", "download", "style")).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Manage Extension",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "v${plugin.version} • ${plugin.entryFile}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ext_edit_name_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    maxLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ext_edit_desc_input"),
                )

                Text(
                    text = "Active Capabilities (Hooks)",
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    availableHooks.forEach { hook ->
                        val active = plugin.disabledHooks.none { it.equals(hook, ignoreCase = true) } &&
                            plugin.hooks.any { it.equals(hook, ignoreCase = true) }
                        FilterChip(
                            selected = active,
                            onClick = { onToggleHook(hook, !active) },
                            label = { Text(hook.uppercase(), maxLines = 1) },
                            enabled = plugin.hooks.any { it.equals(hook, ignoreCase = true) },
                            modifier = Modifier.testTag("ext_dialog_hook_${hook}"),
                        )
                    }
                }

                if (plugin.sourceUrl.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Source: ${plugin.sourceUrl}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            OutlinedButton(
                                onClick = onUpdateFromSource,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ext_dialog_update_btn"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Re-fetch Update from Link", maxLines = 1)
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Filter Rules (${plugin.blockRules.size})",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = newRule,
                        onValueChange = { newRule = it },
                        placeholder = { Text("e.g. /pagead/ or ads.example.com") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ext_add_rule_input"),
                    )
                    Button(
                        onClick = {
                            if (newRule.isNotBlank()) {
                                onAddFilterRule(newRule.trim())
                                newRule = ""
                            }
                        },
                        enabled = newRule.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier.testTag("ext_add_rule_btn"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add filter rule", modifier = Modifier.size(18.dp))
                    }
                }
                if (plugin.blockRules.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        plugin.blockRules.take(25).forEach { rule ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = rule,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onRemoveFilterRule(rule) },
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Remove rule",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                        if (plugin.blockRules.size > 25) {
                            Text(
                                text = "Showing first 25 of ${plugin.blockRules.size} rules",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "URL Rewrites / Routes (${plugin.resolveRewrites.size})",
                    style = MaterialTheme.typography.labelLarge,
                )
                OutlinedTextField(
                    value = newMatch,
                    onValueChange = { newMatch = it },
                    placeholder = { Text("Match regex (e.g. plugin://my/video)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ext_add_rewrite_match_input"),
                )
                OutlinedTextField(
                    value = newReplace,
                    onValueChange = { newReplace = it },
                    placeholder = { Text("Replace URL (https://...)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ext_add_rewrite_replace_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = newLabel,
                        onValueChange = { newLabel = it },
                        placeholder = { Text("Label (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (newMatch.isNotBlank() && newReplace.isNotBlank()) {
                                onAddRewriteRule(newMatch.trim(), newReplace.trim(), newLabel.trim())
                                newMatch = ""
                                newReplace = ""
                                newLabel = ""
                            }
                        },
                        enabled = newMatch.isNotBlank() && newReplace.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier.testTag("ext_add_rewrite_btn"),
                    ) {
                        Text("Add", maxLines = 1)
                    }
                }
                plugin.resolveRewrites.forEach { rw ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (rw.label.isNotBlank()) {
                                    Text(
                                        text = rw.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${rw.matchPattern} → ${rw.replaceWith}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onRemoveRewriteRule(rw) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Remove rewrite route",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Custom CSS Style",
                    style = MaterialTheme.typography.labelLarge,
                )
                OutlinedTextField(
                    value = customCss,
                    onValueChange = { customCss = it },
                    placeholder = { Text("/* e.g. ytm-reel-shelf-renderer { display: none !important; } */") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 3,
                    maxLines = 7,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ext_css_input"),
                )
                Spacer(Modifier.height(2.dp))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveDetails(name, description, customCss)
                    onDismiss()
                },
                modifier = Modifier.testTag("ext_dialog_save_btn"),
            ) {
                Text("Save")
            }
        },
    )
}
