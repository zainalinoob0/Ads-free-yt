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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.net.ClipFetchClient
import com.example.streamforge.net.ClipFetchFile
import com.example.streamforge.net.ClipFetchUiState
import com.example.streamforge.ui.components.formatBytes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipFetchSettingsCard(
    state: ClipFetchUiState,
    onSaveConfig: (
        baseUrl: String,
        format: String,
        quality: String,
        enabled: Boolean,
        autoDownload: Boolean,
        apiKey: String?,
    ) -> Unit,
    onClearApiKey: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleAutoDownload: (Boolean) -> Unit,
    onRefreshFiles: () -> Unit,
    onSendTestUrl: (String) -> Unit,
    onSendControl: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onPullFile: (ClipFetchFile) -> Unit,
    onOpenDeepLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var baseUrlInput by remember(state.baseUrl) { mutableStateOf(state.baseUrl) }
    var apiKeyInput by remember(state.maskedApiKey) { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var selectedFormat by remember(state.format) { mutableStateOf(state.format) }
    var selectedQuality by remember(state.quality) { mutableStateOf(state.quality) }
    var testUrlInput by remember { mutableStateOf("") }
    var controlActionInput by remember { mutableStateOf("") }

    val badgeText = when {
        !state.enabled -> "Disabled"
        state.isChecking -> "Checking…"
        state.isConnected == true -> state.serverStatus?.take(20)?.ifBlank { null } ?: "Connected"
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
                        text = "ClipFetch API Control",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "${state.baseUrl}/api/v1" +
                            if (state.hasApiKey) " • Key saved" else "",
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (!state.serverStatus.isNullOrBlank() && state.isConnected == true) {
                Text(
                    text = "Server: ${state.serverStatus} • ${state.jobs.size} job${if (state.jobs.size == 1) "" else "s"} • ${state.files.size} file${if (state.files.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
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

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                singleLine = true,
                label = { Text("API Control Key (optional)") },
                placeholder = {
                    Text(
                        if (state.hasApiKey && state.maskedApiKey.isNotBlank()) {
                            "Saved: ${state.maskedApiKey}"
                        } else {
                            "Bearer key from ClipFetch"
                        },
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showApiKey = !showApiKey },
                            modifier = Modifier.testTag("clipfetch_key_visibility_btn"),
                        ) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                            )
                        }
                        if (state.hasApiKey) {
                            IconButton(
                                onClick = {
                                    apiKeyInput = ""
                                    onClearApiKey()
                                },
                                modifier = Modifier.testTag("clipfetch_clear_key_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Clear saved API key",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                supportingText = {
                    Text(
                        text = if (state.hasApiKey) {
                            "Encrypted on device. Leave blank to keep saved key."
                        } else {
                            "Sent only via Authorization: Bearer header (encrypted on device)."
                        },
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clipfetch_api_key_input"),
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
                            apiKeyInput.takeIf { it.isNotBlank() },
                        )
                        apiKeyInput = ""
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("clipfetch_save_btn"),
                ) {
                    Text("Save & Connect")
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
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh ClipFetch status, jobs, and files",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Sync")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = testUrlInput,
                    onValueChange = { testUrlInput = it },
                    singleLine = true,
                    placeholder = { Text("Paste YouTube URL") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("clipfetch_send_input"),
                )
                IconButton(
                    onClick = {
                        val u = testUrlInput.trim()
                        if (u.isNotBlank()) onOpenDeepLink(u)
                    },
                    enabled = testUrlInput.isNotBlank(),
                    modifier = Modifier.testTag("clipfetch_deeplink_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open URL in ClipFetch app via clipfetch://",
                    )
                }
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
                        Icon(
                            imageVector = Icons.Filled.Send,
                            contentDescription = "Send to ClipFetch API",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text("Remote Control (/api/v1/control)", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("pause" to "Pause", "resume" to "Resume", "cancel" to "Cancel").forEach { (action, label) ->
                    SuggestionChip(
                        onClick = { onSendControl(action) },
                        enabled = state.enabled && !state.isSending,
                        label = { Text(label) },
                        modifier = Modifier.testTag("clipfetch_ctrl_$action"),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = controlActionInput,
                    onValueChange = { controlActionInput = it },
                    singleLine = true,
                    placeholder = { Text("Custom control action (e.g. clear)") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("clipfetch_control_input"),
                )
                OutlinedButton(
                    onClick = {
                        val a = controlActionInput.trim()
                        if (a.isNotBlank()) {
                            onSendControl(a)
                            controlActionInput = ""
                        }
                    },
                    enabled = state.enabled && controlActionInput.isNotBlank() && !state.isSending,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("clipfetch_control_send_btn"),
                ) {
                    Text("Run")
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

            if (state.jobs.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Jobs (${state.jobs.size})",
                    style = MaterialTheme.typography.labelLarge,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.jobs.take(10).forEach { job ->
                        val isFailed = job.status.contains("fail", ignoreCase = true) ||
                            job.status.contains("error", ignoreCase = true) ||
                            !job.error.isNullOrBlank()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = job.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = listOfNotNull(
                                    job.status.replaceFirstChar { it.uppercase() },
                                    job.progress?.let { "$it%" },
                                ).joinToString(" • ")
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isFailed) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                job.error?.let { err ->
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isFailed) {
                                IconButton(
                                    onClick = { onRetryJob(job.id) },
                                    enabled = state.enabled && !state.isSending,
                                    modifier = Modifier.testTag("clipfetch_retry_${job.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay,
                                        contentDescription = "Retry job ${job.title}",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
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
                            IconButton(
                                onClick = { onPullFile(file) },
                                enabled = state.enabled,
                                modifier = Modifier.testTag("clipfetch_pull_${file.name}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download ${file.name} into AloneTube",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "Connects to your local ClipFetch API Control server (http://127.0.0.1:8765 or https://) with optional Keystore-encrypted Bearer auth. Tap the open icon to launch a URL via clipfetch://, or pull saved files directly into AloneTube.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
