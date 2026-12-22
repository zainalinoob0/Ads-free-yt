package com.example.streamforge.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.streamforge.model.AdBlockStats
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.model.CuratedSampleStream
import com.example.streamforge.model.HistoryEntry
import com.example.streamforge.model.SourceType
import com.example.streamforge.net.SourceDetector
import com.example.streamforge.ui.HubSubTab
import com.example.streamforge.ui.MainTab
import com.example.streamforge.ui.components.MetricTile
import com.example.streamforge.ui.components.StatusPill

@Composable
fun HomeScreen(
    pasteInput: String,
    adBlockStats: AdBlockStats,
    activeTorrentCount: Int,
    torrentServerPort: Int?,
    activePluginCount: Int,
    activeDownloadCount: Int,
    authAccount: AuthAccount?,
    accountCount: Int,
    curatedStreams: List<CuratedSampleStream>,
    history: List<HistoryEntry>,
    onPasteInputChange: (String) -> Unit,
    onSubmitInput: (String) -> Unit,
    onPlayCurated: (CuratedSampleStream) -> Unit,
    onDownloadCurated: (CuratedSampleStream) -> Unit,
    onOpenHistory: (HistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onOpenAccountManager: () -> Unit,
    onNavigateTab: (MainTab) -> Unit,
    onNavigateHubSub: (HubSubTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val detected by remember(pasteInput) {
        derivedStateOf { SourceDetector.detect(pasteInput) }
    }

    val badgeColor = when (detected.type) {
        SourceType.MAGNET, SourceType.TORRENT_FILE -> MaterialTheme.colorScheme.secondary
        SourceType.YOUTUBE -> MaterialTheme.colorScheme.error
        SourceType.PLUGIN_SCHEME -> MaterialTheme.colorScheme.tertiary
        SourceType.DIRECT_HTTP -> MaterialTheme.colorScheme.primary
        SourceType.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Atmospheric Hero Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(RoundedCornerShape(24.dp)),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_streamforge_1797918754899),
                    contentDescription = "StreamForge Hero Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xEE0B0D12),
                                    Color(0xBB0B0D12),
                                    Color(0x330B0D12),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = if (adBlockStats.enabled) "SHIELD ACTIVE • ${adBlockStats.loadedHostCount} HOSTS" else "SHIELD PAUSED",
                            color = if (adBlockStats.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                        )
                        Surface(
                            onClick = onOpenAccountManager,
                            color = Color.Black.copy(alpha = 0.45f),
                            shape = CircleShape,
                            modifier = Modifier.testTag("home_account_chip"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (authAccount?.photoUrl != null) {
                                    AsyncImage(
                                        model = authAccount.photoUrl,
                                        contentDescription = "Account avatar",
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.AccountCircle,
                                        contentDescription = "Accounts",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = buildString {
                                        append(authAccount?.displayName?.substringBefore(' ') ?: "Sign in")
                                        if (accountCount > 1) append(" ($accountCount)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }

                    Column {
                        Text(
                            text = "StreamForge",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                        )
                        Text(
                            text = "Torrent-first player, InnerTube data & unified ad shield",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                }
            }
        }

        // Universal Smart Paste Bar
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Universal Source Launcher",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (pasteInput.isNotBlank()) {
                            StatusPill(text = detected.type.name, color = badgeColor)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pasteInput,
                        onValueChange = onPasteInputChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "magnet:, YouTube URL, plugin://, or http://",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val clipText = clipboard.getText()?.text.orEmpty()
                                        if (clipText.isNotBlank()) onPasteInputChange(clipText)
                                    },
                                    modifier = Modifier.testTag("home_paste_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Paste from clipboard",
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onSubmitInput(pasteInput) }),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_source_input"),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = detected.displayHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onSubmitInput(pasteInput) },
                            enabled = pasteInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("home_launch_button"),
                        ) {
                            Text("Launch")
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2x2 Engine Status Telemetry
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Engine Telemetry",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricTile(
                        label = "AdBlock Shield",
                        value = adBlockStats.blockedCount.toString(),
                        subtext = "${adBlockStats.loadedHostCount + adBlockStats.customRuleCount} rules loaded",
                        icon = Icons.Filled.Shield,
                        accent = MaterialTheme.colorScheme.tertiary,
                        onClick = {
                            onNavigateTab(MainTab.FORGE)
                            onNavigateHubSub(HubSubTab.ADBLOCK)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Torrent Engine",
                        value = activeTorrentCount.toString(),
                        subtext = "127.0.0.1:${torrentServerPort ?: 8888}",
                        icon = Icons.Filled.Hub,
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = {
                            onNavigateTab(MainTab.FORGE)
                            onNavigateHubSub(HubSubTab.TORRENT)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricTile(
                        label = "Plugins Active",
                        value = activePluginCount.toString(),
                        subtext = "resolve • filter • dl",
                        icon = Icons.Filled.Extension,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = {
                            onNavigateTab(MainTab.FORGE)
                            onNavigateHubSub(HubSubTab.PLUGINS)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Downloads",
                        value = activeDownloadCount.toString(),
                        subtext = "Resumable queue",
                        icon = Icons.Filled.Download,
                        accent = MaterialTheme.colorScheme.error,
                        onClick = {
                            onNavigateTab(MainTab.FORGE)
                            onNavigateHubSub(HubSubTab.DOWNLOADS)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Quick-Launch Open-Source Media Streams
        item {
            Text(
                text = "Test Playback Sources",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        items(curatedStreams, key = { it.id }) { stream ->
            Surface(
                onClick = { onPlayCurated(stream) },
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("curated_stream_${stream.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(
                                Brush.linearGradient(
                                    if (stream.isTorrentDemo) {
                                        listOf(
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        )
                                    } else {
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                                        )
                                    },
                                ),
                                RoundedCornerShape(14.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play ${stream.title}",
                            tint = if (stream.isTorrentDemo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusPill(
                                text = stream.badge,
                                color = if (stream.isTorrentDemo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stream.duration,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stream.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stream.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onDownloadCurated(stream) },
                        modifier = Modifier.testTag("download_curated_${stream.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Download ${stream.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Recent History
        if (history.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Recent Sources",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_history_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
            items(history.take(8), key = { it.id }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenHistory(entry) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = entry.sourceType.name.take(6),
                        color = when (entry.sourceType) {
                            SourceType.MAGNET -> MaterialTheme.colorScheme.secondary
                            SourceType.YOUTUBE -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (entry.subtitle.isNotBlank()) {
                            Text(
                                text = entry.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}
