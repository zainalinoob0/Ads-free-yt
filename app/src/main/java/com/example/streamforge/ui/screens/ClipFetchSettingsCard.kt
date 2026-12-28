package com.example.streamforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.streamforge.net.ClipFetchClient
import com.example.streamforge.net.ClipFetchUiState
import com.example.streamforge.ui.components.formatBytes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipFetchSettingsCard(
    state: ClipFetchUiState,
    onSaveConfig: (baseUrl: String, format: String, quality: String, enabled: Boolean, autoDownload: Boolean) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleAutoDownload: (Boolean) -> Unit,
    onRefreshFiles: () -> Unit,
    onSendTestUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var baseUrlInput by remember(state.baseUrl) { mutableStateOf(state.baseUrl) }
    var selectedFormat by remember(state.format) { mutableStateOf(state.format) }
    var selectedQuality by remember(state.quality) { mutableStateOf(state.quality) }
    var testUrlInput by remember { mutableStateOf("") }

    val badgeText = when {
        !state.enabled -> "Disabled"
        state.isChecking -> "Checking…"
        state.isConnected == true -> "Connected (${state.files.size})"
        state.isConnected == false -> "Offline"
        else -> "Ready"
    }
    val badgeContainer = when {
        !state.enabled -> MaterialTheme.colorScheme.surfaceVariant
        state.isConnected == true -> MaterialTheme.colorScheme.primaryContainer
        state.isConnected == false -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeContent = when {
        !state.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        state.isConnected == true -> MaterialTheme.colorScheme.onPrimaryContainer
        state.isConnected == false -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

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
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ClipFetch Auto-Downloader",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "Sends YouTube videos & Shorts to ${state.baseUrl}/api/v1/youtube",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = badgeContainer,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeContent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Enable ClipFetch API", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = state.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("clipfetch_enabled_switch"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Use for Auto-Download", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = state.autoDownloadEnabled,
                    onCheckedChange = onToggleAutoDownload,
                    enabled = state.enabled,
                    modifier = Modifier.testTag("clipfetch_auto_switch"),
                )
            }

            OutlinedTextField(
                value = baseUrlInput,
                onValueChange = { baseUrlInput = it },
                singleLine = true,
                label = { Text("ClipFetch Server URL") },
                placeholder = { Text(ClipFetchClient.DEFAULT_BASE_URL) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clipfetch_url_input"),
            )

            Text("Format", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ClipFetchClient.SUPPORTED_FORMATS.forEach { fmt ->
                    FilterChip(
                        selected = selectedFormat == fmt,
                        onClick = { selectedFormat = fmt },
                        label = { Text(fmt.uppercase()) },
                        modifier = Modifier.testTag("clipfetch_fmt_$fmt"),
                    )
                }
            }

            Text("Quality", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ClipFetchClient.SUPPORTED_QUALITIES.forEach { q ->
                    FilterChip(
                        selected = selectedQuality == q,
                        onClick = { selectedQuality = q },
                        label = { Text(q) },
                        modifier = Modifier.testTag("clipfetch_quality_$q"),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        onSaveConfig(
                            baseUrlInput,
                            selectedFormat,
                            selectedQuality,
                            state.enabled,
                            state.autoDownloadEnabled,
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("clipfetch_save_btn"),
                ) {
                    Text("Save & Test")
                }
                OutlinedButton(
                    onClick = onRefreshFiles,
                    enabled = state.enabled && !state.isChecking,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("clipfetch_refresh_btn"),
                ) {
                    if (state.isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh ClipFetch files", modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Files")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = testUrlInput,
                    onValueChange = { testUrlInput = it },
                    singleLine = true,
                    placeholder = { Text("Paste YouTube URL to send to ClipFetch") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("clipfetch_send_input"),
                )
                Button(
                    onClick = {
                        val u = testUrlInput.trim()
                        if (u.isNotBlank()) {
                            onSendTestUrl(u)
                            testUrlInput = ""
                        }
                    },
                    enabled = state.enabled && testUrlInput.isNotBlank() && !state.isSending,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("clipfetch_send_btn"),
                ) {
                    if (state.isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Filled.Send, contentDescription = "Send to ClipFetch", modifier = Modifier.size(18.dp))
                    }
                }
            }

            state.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            state.lastError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (state.files.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Saved in ClipFetch (${state.files.size})",
                    style = MaterialTheme.typography.labelLarge,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.files.take(12).forEach { file ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VideoFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = listOfNotNull(
                                    file.detail.takeIf { it.isNotBlank() },
                                    file.sizeBytes.takeIf { it > 0L }?.let { formatBytes(it) },
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "Runs against your local ClipFetch server at http://127.0.0.1:8765 (or an https:// endpoint). If ClipFetch isn’t running, auto-download falls back smoothly to AloneTube’s built-in engine.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
