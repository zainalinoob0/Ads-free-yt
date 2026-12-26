package com.example.streamforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.model.CustomDownloadSite

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomSitesCard(
    sites: List<CustomDownloadSite>,
    onAddSite: (name: String, urlTemplate: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onUpdateFlags: (id: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onRemoveSite: (String) -> Unit,
    onOpenSite: (CustomDownloadSite) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val hasSaveFrom = sites.any { it.urlTemplate.contains("savefrom.net", ignoreCase = true) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom Download Sites (Manual & Auto)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "Use sites like SaveFrom in the 3-dot video menu or as an auto-download fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!hasSaveFrom) {
                    AssistChip(
                        onClick = {
                            onAddSite(
                                CustomDownloadSite.PRESET_SAVEFROM_NAME,
                                CustomDownloadSite.PRESET_SAVEFROM_URL,
                                true,
                                false,
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("SaveFrom Preset") },
                        modifier = Modifier.testTag("custom_sites_add_savefrom_btn"),
                    )
                }
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("custom_sites_open_add_btn"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Website")
                }
            }

            if (sites.isEmpty()) {
                Text(
                    text = "No custom sites saved yet. Add SaveFrom or any http(s):// site supporting {url} or {id}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sites.forEachIndexed { idx, site ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .testTag("custom_site_card_${site.id}"),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = site.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = site.urlTemplate,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onOpenSite(site) },
                                    modifier = Modifier.testTag("custom_site_open_${site.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.OpenInBrowser,
                                        contentDescription = "Open ${site.name}",
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveSite(site.id) },
                                    modifier = Modifier.testTag("custom_site_delete_${site.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete ${site.name}",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = site.useForManual,
                                    onClick = {
                                        onUpdateFlags(site.id, !site.useForManual, site.useForAuto)
                                    },
                                    label = { Text("Manual Menu") },
                                    modifier = Modifier.testTag("custom_site_manual_${site.id}"),
                                )
                                FilterChip(
                                    selected = site.useForAuto,
                                    onClick = {
                                        onUpdateFlags(site.id, site.useForManual, !site.useForAuto)
                                    },
                                    label = { Text("Auto Fallback") },
                                    modifier = Modifier.testTag("custom_site_auto_${site.id}"),
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "Note: Manual sites appear inside YouTube's 3-dot video menu and open in the ad-free browser. Auto Fallback scans static pages when direct streams aren't found; JS-only sites like SaveFrom usually require tapping a download button inside the browser.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var manualEnabled by remember { mutableStateOf(true) }
        var autoEnabled by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Download Website") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AssistChip(
                        onClick = {
                            name = CustomDownloadSite.PRESET_SAVEFROM_NAME
                            url = CustomDownloadSite.PRESET_SAVEFROM_URL
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Fill SaveFrom Example") },
                        modifier = Modifier.testTag("custom_site_dialog_savefrom"),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Display name") },
                        placeholder = { Text("e.g. SaveFrom") },
                        modifier = Modifier.fillMaxWidth().testTag("custom_site_dialog_name"),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        singleLine = true,
                        label = { Text("URL template ({url} or {id})") },
                        placeholder = { Text("https://en1.savefrom.net/...#url={url}") },
                        modifier = Modifier.fillMaxWidth().testTag("custom_site_dialog_url"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Show in 3-dot video menu", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = manualEnabled,
                            onCheckedChange = { manualEnabled = it },
                            modifier = Modifier.testTag("custom_site_dialog_manual_switch"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Try during auto-download", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = autoEnabled,
                            onCheckedChange = { autoEnabled = it },
                            modifier = Modifier.testTag("custom_site_dialog_auto_switch"),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Only http(s):// links are allowed. {url} inserts the encoded video link; {id} inserts the YouTube video ID.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddSite(name, url, manualEnabled, autoEnabled)
                        showAddDialog = false
                    },
                    enabled = url.isNotBlank(),
                    modifier = Modifier.testTag("custom_site_dialog_save"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
