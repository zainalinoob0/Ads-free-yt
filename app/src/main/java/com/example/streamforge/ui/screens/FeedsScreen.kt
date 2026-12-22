package com.example.streamforge.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.streamforge.model.RssChannel
import com.example.streamforge.model.RssVideoItem
import com.example.streamforge.model.UiResult
import com.example.streamforge.ui.components.EmptyStateCard
import com.example.streamforge.ui.components.StatusPill

@Composable
fun FeedsScreen(
    channels: List<RssChannel>,
    feedResult: UiResult<List<RssVideoItem>>,
    onRefreshFeeds: () -> Unit,
    onAddChannel: (name: String, idOrUrl: String) -> Unit,
    onRemoveChannel: (String) -> Unit,
    onWatchInVideoTab: (RssVideoItem) -> Unit,
    onOpenNativePlayer: (RssVideoItem) -> Unit,
    onDownloadVideo: (RssVideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("RSS Subscriptions", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Follow channels anonymously with zero login",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onRefreshFeeds,
                    modifier = Modifier.testTag("rss_refresh_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh RSS feeds")
                }
                IconButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("rss_add_channel_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add channel", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (channels.isNotEmpty()) {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(channels, key = { it.channelId }) { ch ->
                        InputChip(
                            selected = true,
                            onClick = { onRefreshFeeds() },
                            label = { Text(ch.name) },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Unfollow ${ch.name}",
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(16.dp)
                                        .clickable { onRemoveChannel(ch.channelId) }
                                        .testTag("rss_remove_${ch.channelId}"),
                                )
                            },
                            modifier = Modifier.testTag("rss_chip_${ch.channelId}"),
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "${channels.size} channel(s) followed • tap + to add UC… ID",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        when (feedResult) {
            is UiResult.Loading -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Refreshing YouTube RSS feeds…")
                    }
                }
            }
            is UiResult.Error -> {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.RssFeed,
                        title = "Couldn't load RSS feeds",
                        message = feedResult.message,
                        accent = MaterialTheme.colorScheme.error,
                        action = {
                            OutlinedButton(onClick = onRefreshFeeds) {
                                Text("Retry")
                            }
                        },
                    )
                }
            }
            is UiResult.Success -> {
                val itemsList = feedResult.data
                if (itemsList.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Filled.RssFeed,
                            title = "No feed videos yet",
                            message = "Add a YouTube channel ID (UC…) or RSS URL to track new uploads without signing in.",
                            action = {
                                Button(onClick = { showAddDialog = true }) {
                                    Text("Add Channel")
                                }
                            },
                        )
                    }
                } else {
                    items(itemsList, key = { it.videoId }) { video ->
                        Surface(
                            onClick = { onWatchInVideoTab(video) },
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("rss_video_${video.videoId}"),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AsyncImage(
                                        model = video.thumbnailUrl,
                                        contentDescription = video.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(124.dp)
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = video.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        StatusPill(
                                            text = video.channelName,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        if (video.publishedText.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = video.publishedText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { onOpenNativePlayer(video) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Native")
                                    }
                                    OutlinedButton(
                                        onClick = { onDownloadVideo(video) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Download")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            UiResult.Idle -> {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.RssFeed,
                        title = "Load your RSS timeline",
                        message = "Tap refresh to pull the latest videos from your followed channels with zero tracking or login.",
                        action = {
                            Button(onClick = onRefreshFeeds) {
                                Text("Fetch Latest Uploads")
                            }
                        },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var idOrUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Follow Channel via RSS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Channel display name") },
                        placeholder = { Text("e.g. Blender") },
                        modifier = Modifier.fillMaxWidth().testTag("rss_name_input"),
                    )
                    OutlinedTextField(
                        value = idOrUrl,
                        onValueChange = { idOrUrl = it },
                        singleLine = true,
                        label = { Text("Channel ID (UC…) or RSS URL") },
                        placeholder = { Text("UCSMOQeBJ2RAnuFungnQOxLg") },
                        modifier = Modifier.fillMaxWidth().testTag("rss_id_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddChannel(name, idOrUrl)
                        showAddDialog = false
                    },
                    enabled = idOrUrl.isNotBlank(),
                    modifier = Modifier.testTag("rss_confirm_add"),
                ) {
                    Text("Follow")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            },
        )
    }
}
