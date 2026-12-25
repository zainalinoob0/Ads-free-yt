package com.example.streamforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.net.ApifyUsageInfo
import com.example.streamforge.ui.components.StatusPill
import java.util.Locale

data class ApifyUiState(
    val hasToken: Boolean = false,
    val maskedToken: String = "",
    val taskId: String = "ehCX66DAz1aTRnfUb",
    val enabled: Boolean = false,
    val autoFallback: Boolean = false,
    val isBusy: Boolean = false,
    val usage: ApifyUsageInfo? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApifySettingsCard(
    state: ApifyUiState,
    onSaveConfig: (token: String, taskId: String, enabled: Boolean, autoFallback: Boolean) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onRefreshUsage: () -> Unit,
    onClearToken: () -> Unit,
) {
    var expanded by remember { mutableStateOf(!state.hasToken) }
    var tokenInput by remember { mutableStateOf("") }
    var taskIdInput by remember(state.taskId) { mutableStateOf(state.taskId) }
    var showToken by remember { mutableStateOf(false) }

    val badgeColor = when {
        state.enabled && state.hasToken -> MaterialTheme.colorScheme.tertiary
        state.hasToken -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeLabel = when {
        state.enabled && state.hasToken -> "ACTIVE"
        state.hasToken -> "PAUSED"
        else -> "OPTIONAL API"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Apify Downloader API",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (state.hasToken) {
                            "Task ${state.taskId} • ${state.maskedToken}"
                        } else {
                            "Add your own Apify token to run task & track usage"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(text = badgeLabel, color = badgeColor)
            }

            if (state.hasToken) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Use Apify for video & Short links",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.enabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("apify_enable_switch"),
                    )
                }
            }

            state.usage?.let { usage ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "@${usage.username}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (usage.planName.isNotBlank()) {
                                StatusPill(text = usage.planName.uppercase(), color = MaterialTheme.colorScheme.primary)
                            }
                        }

                        val used = usage.monthlyUsageUsd
                        val max = usage.maxMonthlyUsageUsd
                        if (used != null && max != null && max > 0.0) {
                            val ratio = (used / max).toFloat().coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth(),
                                color = if (ratio >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = String.format(Locale.US, "Monthly usage: $%.3f / $%.2f USD", used, max),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        } else if (used != null) {
                            Text(
                                text = String.format(Locale.US, "Monthly usage: $%.3f USD", used),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            usage.computeUnitsUsed?.let { cu ->
                                StatusPill(
                                    text = String.format(Locale.US, "%.2f CU", cu),
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            if (usage.cycleEndDate.isNotBlank()) {
                                StatusPill(
                                    text = "RESETS ${usage.cycleEndDate}",
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            if (state.isBusy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = state.statusMessage ?: "Contacting Apify…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (!state.errorMessage.isNullOrBlank()) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (!state.statusMessage.isNullOrBlank()) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { expanded = !expanded },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("apify_configure_btn"),
                ) {
                    Text(if (expanded) "Hide API Setup" else if (state.hasToken) "API Settings" else "Add Apify Token", maxLines = 1)
                }
                if (state.hasToken) {
                    OutlinedButton(
                        onClick = onRefreshUsage,
                        enabled = !state.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("apify_refresh_usage_btn"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh usage", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Usage", maxLines = 1, softWrap = false)
                    }
                }
            }

            if (expanded) {
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text(if (state.hasToken) "New Apify API Token (optional)" else "Apify API Token") },
                    placeholder = { Text("apify_api_...") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showToken) "Hide token" else "Show token",
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apify_token_input"),
                )

                OutlinedTextField(
                    value = taskIdInput,
                    onValueChange = { taskIdInput = it },
                    label = { Text("Actor Task ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apify_task_id_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fallback in Auto-Download",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Uses your Apify credits when direct stream fails",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.autoFallback,
                        onCheckedChange = onToggleAutoFallback,
                        enabled = state.hasToken || tokenInput.isNotBlank(),
                        modifier = Modifier.testTag("apify_auto_fallback_switch"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            onSaveConfig(
                                tokenInput,
                                taskIdInput,
                                true,
                                state.autoFallback,
                            )
                            tokenInput = ""
                        },
                        enabled = !state.isBusy && (tokenInput.isNotBlank() || state.hasToken),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("apify_save_btn"),
                    ) {
                        Text("Save & Check Usage", maxLines = 1)
                    }
                    if (state.hasToken) {
                        IconButton(
                            onClick = onClearToken,
                            modifier = Modifier.testTag("apify_clear_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Remove Apify API token",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                Text(
                    text = "Stored encrypted on this device with Android Keystore and sent only to api.apify.com via Bearer auth.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
