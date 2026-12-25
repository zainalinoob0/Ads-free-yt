package com.example.streamforge.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.net.ProxyConfigManager
import com.example.streamforge.net.ProxyProtocol
import com.example.streamforge.net.ProxyServerProfile
import com.example.streamforge.net.ProxyUiState
import com.example.streamforge.ui.components.StatusPill

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProxySettingsCard(
    state: ProxyUiState,
    onSelectProfile: (String?) -> Unit,
    onSaveProfile: (
        existingId: String?,
        label: String,
        location: String,
        protocol: ProxyProtocol,
        host: String,
        port: String,
        username: String,
        password: String?,
    ) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onTestConnection: (String?) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ProxyServerProfile?>(null) }

    val active = state.activeProfile

    Surface(
        color = if (active != null) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Public,
                    contentDescription = "Proxy server routing",
                    tint = if (active != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Proxy & Server Locations",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (active != null) {
                            "${active.location} • ${active.protocol.label} (${active.host}:${active.port})"
                        } else {
                            "Direct connection — add HTTP/SOCKS5 proxy servers to change location"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(
                    text = if (active != null) active.location.uppercase() else "DIRECT",
                    color = if (active != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = active == null,
                    onClick = { onSelectProfile(null) },
                    label = { Text("Direct (Off)", maxLines = 1) },
                    modifier = Modifier.testTag("proxy_direct_chip"),
                )
                state.profiles.forEach { profile ->
                    FilterChip(
                        selected = active?.id == profile.id,
                        onClick = { onSelectProfile(profile.id) },
                        label = {
                            Text(
                                text = "${profile.location} • ${profile.label}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = if (active?.id == profile.id) {
                            { Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.testTag("proxy_profile_chip_${profile.id}"),
                    )
                }
            }

            AnimatedVisibility(visible = state.lastTestResult != null || state.errorMessage != null || state.statusMessage != null) {
                val test = state.lastTestResult
                val isError = state.errorMessage != null || (test != null && !test.ok)
                Surface(
                    color = if (isError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = when {
                            state.errorMessage != null -> state.errorMessage
                            test != null && test.ok ->
                                "Connected • ${test.locationText} • IP ${test.exitIp} (${test.latencyMs} ms)"
                            test != null -> "Proxy check failed: ${test.error}"
                            else -> state.statusMessage.orEmpty()
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        editingProfile = null
                        showAddDialog = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("proxy_add_server_btn"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Server", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = { onTestConnection(state.activeProfileId) },
                    enabled = !state.isTesting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("proxy_test_btn"),
                ) {
                    if (state.isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Test Route", maxLines = 1, softWrap = false)
                }
            }

            if (active != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            editingProfile = active
                            showAddDialog = true
                        },
                        modifier = Modifier.testTag("proxy_edit_active_btn"),
                    ) {
                        Text("Edit Active Server")
                    }
                    IconButton(
                        onClick = { onDeleteProfile(active.id) },
                        modifier = Modifier.testTag("proxy_delete_active_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete active proxy server",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Routes all downloads, site scanning, feeds & API calls. Passwords are encrypted on device; local torrent loopback is bypassed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showAddDialog) {
        ProxyServerEditorDialog(
            initial = editingProfile,
            onDismiss = { showAddDialog = false },
            onSave = { label, location, protocol, host, port, user, pwd ->
                showAddDialog = false
                onSaveProfile(editingProfile?.id, label, location, protocol, host, port, user, pwd)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProxyServerEditorDialog(
    initial: ProxyServerProfile?,
    onDismiss: () -> Unit,
    onSave: (
        label: String,
        location: String,
        protocol: ProxyProtocol,
        host: String,
        port: String,
        username: String,
        password: String?,
    ) -> Unit,
) {
    var label by remember(initial) { mutableStateOf(initial?.label.orEmpty()) }
    var location by remember(initial) { mutableStateOf(initial?.location ?: "United States") }
    var protocol by remember(initial) { mutableStateOf(initial?.protocol ?: ProxyProtocol.HTTP) }
    var host by remember(initial) { mutableStateOf(initial?.host.orEmpty()) }
    var port by remember(initial) { mutableStateOf(initial?.port?.toString() ?: "8080") }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Proxy Server" else "Edit Proxy Server") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ProxyProtocol.entries.forEachIndexed { idx, proto ->
                        SegmentedButton(
                            selected = protocol == proto,
                            onClick = { protocol = proto },
                            shape = SegmentedButtonDefaults.itemShape(idx, ProxyProtocol.entries.size),
                            modifier = Modifier.testTag("proxy_proto_${proto.name.lowercase()}"),
                        ) {
                            Text(proto.label)
                        }
                    }
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    singleLine = true,
                    label = { Text("Server Label") },
                    placeholder = { Text("e.g., Fast EU Node") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("proxy_label_input"),
                )
                Text(
                    text = "Server Location",
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ProxyConfigManager.LOCATION_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = location.equals(preset, ignoreCase = true),
                            onClick = { location = preset },
                            label = { Text(preset, maxLines = 1) },
                        )
                    }
                }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    singleLine = true,
                    label = { Text("Custom Location / City") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        singleLine = true,
                        label = { Text("Host / IP") },
                        placeholder = { Text("proxy.example.com") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(2f)
                            .testTag("proxy_host_input"),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        singleLine = true,
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("proxy_port_input"),
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    singleLine = true,
                    label = { Text("Username (optional)") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = {
                        Text(
                            if (initial?.hasPassword == true) "Password (leave blank to keep saved)"
                            else "Password (optional)",
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(label, location, protocol, host, port, username, password.takeIf { it.isNotEmpty() })
                },
                enabled = host.isNotBlank() && (port.toIntOrNull() in 1..65535),
                modifier = Modifier.testTag("proxy_save_btn"),
            ) {
                Text("Save & Use")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
