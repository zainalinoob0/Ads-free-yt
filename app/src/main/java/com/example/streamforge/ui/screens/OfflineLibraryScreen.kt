package com.example.streamforge.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.model.DownloadStatus
import com.example.streamforge.model.StorageMode
import com.example.streamforge.player.cleanDisplayTitle
import com.example.streamforge.player.isOfflineAudio
import com.example.streamforge.player.isOfflineShort
import com.example.streamforge.player.preferredThumbModel
import com.example.streamforge.ui.components.EmptyStateCard
import com.example.streamforge.ui.components.StatusPill
import com.example.streamforge.ui.components.formatBytes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineLibraryScreen(
    downloads: List<DownloadItem>,
    preferences: AppPreferences,
    usedBytes: Long,
    deviceFreeBytes: Long,
    hasCustomFolderPermission: Boolean,
    onPlayOffline: (DownloadItem) -> Unit,
    onOpenOfflineVideos: () -> Unit,
    onOpenOfflineShorts: () -> Unit,
    onExtractAudio: (DownloadItem) -> Unit,
    onExportToDevice: (DownloadItem) -> Unit,
    onOpenDownloadsManager: () -> Unit,
    onGoOnline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf("ALL") }
    val completed = remember(downloads) { downloads.filter { it.status == DownloadStatus.COMPLETED } }
    val videos = remember(completed) { completed.filter { !it.isOfflineAudio() && !it.isOfflineShort() } }
    val shorts = remember(completed) { completed.filter { it.isOfflineShort() } }
    val audios = remember(completed) { completed.filter { it.isOfflineAudio() } }

    val visibleItems = remember(completed, filter) {
        when (filter) {
            "VIDEOS" -> videos
            "SHORTS" -> shorts
            "AUDIO" -> audios
            else -> completed
        }
    }

    val storageSummary = buildString {
        if (preferences.autoDownloadStorageMode == StorageMode.SMART) {
            val capLabel = if (preferences.smartStorageLimitMb > 0) {
                if (preferences.smartStorageLimitMb >= 1024) "${preferences.smartStorageLimitMb / 1024} GB" else "${preferences.smartStorageLimitMb} MB"
            } else {
                "Unlimited"
            }
            append("Smart Storage • ${formatBytes(usedBytes)} / $capLabel")
        } else {
            val status = if (hasCustomFolderPermission) "Access granted" else "Grant needed"
            append("${preferences.customDownloadFolderLabel} • $status")
        }
        if (deviceFreeBytes > 0L) {
            append(" • ${formatBytes(deviceFreeBytes)} free")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 58.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Offline Mode",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = "${videos.size} videos • ${shorts.size} Shorts • ${audios.size} audio saved",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = storageSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        if (videos.isNotEmpty() || shorts.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onOpenOfflineVideos,
                                    enabled = videos.isNotEmpty() || audios.isNotEmpty(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("offline_open_video_player_btn"),
                                ) {
                                    Icon(Icons.Filled.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play Videos")
                                }
                                Button(
                                    onClick = onOpenOfflineShorts,
                                    enabled = shorts.isNotEmpty(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("offline_open_shorts_player_btn"),
                                ) {
                                    Icon(Icons.Filled.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play Shorts")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onGoOnline,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("offline_go_online_btn"),
                            ) {
                                Icon(Icons.Filled.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Go Online")
                            }
                            OutlinedButton(
                                onClick = onOpenDownloadsManager,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("offline_manage_downloads_btn"),
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Manage")
                            }
                        }
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "ALL" to "All (${completed.size})",
                        "VIDEOS" to "Downloaded Videos (${videos.size})",
                        "SHORTS" to "Downloaded Shorts (${shorts.size})",
                        "AUDIO" to "Audio (${audios.size})",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label) },
                            modifier = Modifier.testTag("offline_filter_${key.lowercase()}"),
                        )
                    }
                }
            }

            if (visibleItems.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.CloudOff,
                        title = "No saved offline items yet",
                        message = "Turn on Smart Downloads in Downloads to automatically save videos & Shorts like YouTube Premium, and play them here in the dedicated Offline Player.",
                        accent = MaterialTheme.colorScheme.secondary,
                        action = {
                            Button(
                                onClick = onOpenDownloadsManager,
                                modifier = Modifier.testTag("offline_empty_open_downloads"),
                            ) {
                                Text("Open Smart Downloads")
                            }
                        },
                    )
                }
            } else {
                items(visibleItems, key = { it.id }) { item ->
                    val isAudio = item.isOfflineAudio()
                    val isShort = item.isOfflineShort()
                    val thumb = remember(item.localThumbPath, item.thumbnailUrl) { item.preferredThumbModel() }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(if (isShort) 68.dp else 112.dp)
                                        .aspectRatio(if (isShort) 9f / 14f else 16f / 9f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumb != null) {
                                        AsyncImage(
                                            model = thumb,
                                            contentDescription = item.cleanDisplayTitle(),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (isAudio) Icons.Filled.MusicNote else Icons.Filled.PlayArrow,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                    if (item.durationText.isNotBlank()) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.78f),
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                                        ) {
                                            Text(
                                                text = item.durationText,
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        StatusPill(
                                            text = when {
                                                isAudio -> "AUDIO"
                                                isShort -> "SHORT"
                                                else -> "VIDEO"
                                            },
                                            color = when {
                                                isAudio -> MaterialTheme.colorScheme.secondary
                                                isShort -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.primary
                                            },
                                        )
                                        if (item.qualityLabel.isNotBlank()) {
                                            StatusPill(text = item.qualityLabel, color = MaterialTheme.colorScheme.tertiary)
                                        }
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        text = item.cleanDisplayTitle(),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = buildString {
                                            if (item.channelName.isNotBlank()) {
                                                append(item.channelName)
                                                append(" • ")
                                            }
                                            append(formatBytes(item.downloadedBytes))
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onPlayOffline(item) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("offline_play_${item.id}"),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        when {
                                            isAudio -> "Play Audio"
                                            isShort -> "Play Short"
                                            else -> "Play Offline"
                                        },
                                    )
                                }
                                if (!isAudio) {
                                    OutlinedButton(
                                        onClick = { onExtractAudio(item) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("offline_to_audio_${item.id}"),
                                    ) {
                                        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("To Audio", maxLines = 1)
                                    }
                                }
                                IconButton(
                                    onClick = { onExportToDevice(item) },
                                    modifier = Modifier.testTag("offline_export_device_${item.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FileDownload,
                                        contentDescription = "Save copy to device Downloads/AloneTube",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
