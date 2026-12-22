package com.example.streamforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CommentsDisabled
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.streamforge.model.AdBlockStats
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.ui.components.StatusPill

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdBlockSection(
    stats: AdBlockStats,
    customRules: List<String>,
    bundledHosts: List<String>,
    testResult: String?,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleHtmlStrip: (Boolean) -> Unit,
    onAddRule: (String) -> Unit,
    onRemoveRule: (String) -> Unit,
    onTestUrl: (String) -> Unit,
    onClearLogs: () -> Unit,
) {
    var ruleInput by remember { mutableStateOf("") }
    var testUrlInput by remember { mutableStateOf("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Network AdBlock Filter", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${stats.loadedHostCount} bundled hosts • ${stats.customRuleCount} custom/plugin rules",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = stats.enabled,
                            onCheckedChange = onToggleAdBlock,
                            modifier = Modifier.testTag("adblock_master_switch"),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strip HTML ad <script> tags", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Sanitizes text/html responses on the shared OkHttp chain",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = stats.htmlScriptStripEnabled,
                            onCheckedChange = onToggleHtmlStrip,
                            modifier = Modifier.testTag("adblock_html_strip_switch"),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(text = "BLOCKED: ${stats.blockedCount}", color = MaterialTheme.colorScheme.tertiary)
                        StatusPill(text = "ALLOWED: ${stats.allowedCount}", color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }

        // Live URL Rule Tester
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Test URL Against Interceptor", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = testUrlInput,
                            onValueChange = { testUrlInput = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("adblock_test_input"),
                        )
                        Button(
                            onClick = { onTestUrl(testUrlInput) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("adblock_test_button"),
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = "Test URL")
                        }
                    }
                    if (!testResult.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        val isBlocked = testResult.startsWith("BLOCKED")
                        StatusPill(
                            text = testResult,
                            color = if (isBlocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Add Custom Rule
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Custom Host or Regex Rule", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = ruleInput,
                            onValueChange = { ruleInput = it },
                            singleLine = true,
                            placeholder = { Text("ads.example.com or re:/banner/") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("adblock_rule_input"),
                        )
                        Button(
                            onClick = {
                                onAddRule(ruleInput)
                                ruleInput = ""
                            },
                            enabled = ruleInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("adblock_add_rule_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add rule")
                        }
                    }
                    if (customRules.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            customRules.forEach { rule ->
                                InputChip(
                                    selected = true,
                                    onClick = { onRemoveRule(rule) },
                                    label = { Text(rule, maxLines = 1) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove $rule",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Intercepted Requests Log
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Recent Requests (${stats.recentEvents.size})", style = MaterialTheme.typography.titleMedium)
                if (stats.recentEvents.isNotEmpty()) {
                    TextButton(onClick = onClearLogs) {
                        Text("Clear")
                    }
                }
            }
        }

        if (stats.recentEvents.isEmpty()) {
            item {
                Text(
                    text = "Bundled sample hosts: ${bundledHosts.take(6).joinToString(", ")}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(stats.recentEvents.take(15)) { evt ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = if (evt.blocked) "BLOCK" else "ALLOW",
                            color = if (evt.blocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = evt.host,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = evt.reason,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsSection(
    accounts: List<AuthAccount>,
    authAccount: AuthAccount?,
    isClientIdConfigured: Boolean,
    preferences: AppPreferences,
    onSignInGoogle: () -> Unit,
    onAddWebYouTubeAccount: (name: String, email: String) -> Unit,
    onAddLocalProfile: (name: String, email: String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onSignOutAll: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleSponsorSkip: (Boolean) -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onToggleBlockShorts: (Boolean) -> Unit,
    onToggleHideComments: (Boolean) -> Unit,
    onSaveCustomCss: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    var cssDraft by remember(preferences.customCss) { mutableStateOf(preferences.customCss) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Multi-Account Manager Card (Credential Manager + YouTube Web Sessions + Local Profiles)
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Accounts & Multiple Profiles",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Encrypted with Android Keystore AES-256-GCM • isolated YouTube cookies",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    AccountsManagerContent(
                        accounts = accounts,
                        activeAccount = authAccount,
                        isClientIdConfigured = isClientIdConfigured,
                        onAddGoogleAccount = onSignInGoogle,
                        onAddWebYouTubeAccount = onAddWebYouTubeAccount,
                        onAddLocalProfile = onAddLocalProfile,
                        onSwitchAccount = onSwitchAccount,
                        onRemoveAccount = onRemoveAccount,
                        onSignOutAll = onSignOutAll,
                    )
                }
            }
        }

        // Playback & App Preferences
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(6.dp)) {
                    SettingToggleRow(
                        icon = Icons.Filled.DarkMode,
                        title = "Obsidian Dark Theme",
                        subtitle = "High-contrast dark cinema surface palette",
                        checked = preferences.darkTheme,
                        onCheckedChange = onToggleDarkTheme,
                        testTag = "setting_dark_theme_switch",
                    )
                    SettingToggleRow(
                        icon = Icons.Filled.FastForward,
                        title = "SponsorBlock Auto-Skip",
                        subtitle = "Skip sponsor, intro & outro segments in YouTube streams",
                        checked = preferences.sponsorSkipEnabled,
                        onCheckedChange = onToggleSponsorSkip,
                        testTag = "setting_sponsor_skip_switch",
                    )
                    SettingToggleRow(
                        icon = Icons.Filled.PictureInPictureAlt,
                        title = "Picture-in-Picture (PiP)",
                        subtitle = "Automatically shrink video when leaving player",
                        checked = preferences.pipEnabled,
                        onCheckedChange = onTogglePip,
                        testTag = "setting_pip_switch",
                    )
                    SettingToggleRow(
                        icon = Icons.Filled.Headphones,
                        title = "Background Audio Play",
                        subtitle = "Keep YouTube & Music playing across tabs or screen off",
                        checked = preferences.backgroundPlayEnabled,
                        onCheckedChange = onToggleBackgroundPlay,
                        testTag = "setting_bg_play_switch",
                    )
                    SettingToggleRow(
                        icon = Icons.Filled.Block,
                        title = "Block YouTube Shorts",
                        subtitle = "Hide Shorts shelves, tabs & feed cards",
                        checked = preferences.blockShortsEnabled,
                        onCheckedChange = onToggleBlockShorts,
                        testTag = "setting_block_shorts_switch",
                    )
                    SettingToggleRow(
                        icon = Icons.Filled.CommentsDisabled,
                        title = "Hide Comments",
                        subtitle = "Distraction-free viewing on YouTube watch pages",
                        checked = preferences.hideCommentsEnabled,
                        onCheckedChange = onToggleHideComments,
                        testTag = "setting_hide_comments_switch",
                    )
                }
            }
        }

        // Custom CSS Injection Card (NouTube-style)
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Custom YouTube CSS", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = cssDraft,
                        onValueChange = { cssDraft = it },
                        minLines = 3,
                        maxLines = 6,
                        placeholder = { Text("body { filter: contrast(1.04); }") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_css_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = { onSaveCustomCss(cssDraft) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("save_custom_css_button"),
                        ) {
                            Text("Apply CSS")
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onClearHistory,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_clear_history_button"),
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear Playback History")
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("StreamForge v1.0", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Media3 ExoPlayer • OkHttp AdBlockInterceptor • InnerTube • Bencode + BEP-15/19 TorrentEngine • Safe .sfplugin Loader • Credential Manager",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
