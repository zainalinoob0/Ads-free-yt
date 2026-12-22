package com.example.streamforge.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.streamforge.model.PieceState
import com.example.streamforge.model.TorrentItem
import com.example.streamforge.model.TorrentStatus
import com.example.streamforge.torrent.TorrentEngine
import com.example.streamforge.ui.components.EmptyStateCard
import com.example.streamforge.ui.components.StatusPill
import com.example.streamforge.ui.components.formatBytes
import com.example.streamforge.ui.components.formatSpeed

@Composable
fun TorrentScreen(
    torrents: List<TorrentItem>,
    serverRunning: Boolean,
    serverPort: Int?,
    onAddMagnet: (String) -> Unit,
    onImportTorrentFile: (Uri) -> Unit,
    onStreamTorrent: (TorrentItem) -> Unit,
    onPauseResume: (String) -> Unit,
    onRemove: (String) -> Unit,
    onLoadDemoWebSeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var magnetInput by remember { mutableStateOf("") }
    val torrentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportTorrentFile(uri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Mesh Header Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .clip(RoundedCornerShape(22.dp)),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_torrent_mesh_1797918780869),
                    contentDescription = "Torrent Mesh Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xF00B0D12), Color(0xBB0B0D12), Color(0x330B0D12)),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = if (serverRunning) "LOCAL HTTP 127.0.0.1:${serverPort ?: 8888}" else "SERVER STARTING",
                            color = if (serverRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                        StatusPill(
                            text = "PREFETCH ${TorrentEngine.PREFETCH_WINDOW_PIECES} PCS",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Column {
                        Text(
                            text = "Torrent Engine",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                        )
                        Text(
                            text = "Sequential piece fetch • Bencode parser • UDP/HTTP tracker check • BEP-19 WebSeed stream",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 2,
                        )
                    }
                }
            }
        }

        // Add Magnet / Import .torrent
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = magnetInput,
                        onValueChange = { magnetInput = it },
                        singleLine = true,
                        label = { Text("Paste magnet:?xt=urn:btih:…") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Filled.AddLink, contentDescription = null)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("torrent_magnet_input"),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                onAddMagnet(magnetInput)
                                magnetInput = ""
                            },
                            enabled = magnetInput.trim().startsWith("magnet:", ignoreCase = true),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("torrent_add_button"),
                        ) {
                            Icon(Icons.Filled.Stream, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Magnet")
                        }
                        OutlinedButton(
                            onClick = { torrentPicker.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("torrent_import_file_button"),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(".torrent File")
                        }
                    }
                }
            }
        }

        if (torrents.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Hub,
                    title = "No active torrents yet",
                    message = "Paste a magnet link, open a .torrent file via SAF, or launch the open-source Sintel WebSeed stream to watch sequential piece buffering live.",
                    accent = MaterialTheme.colorScheme.secondary,
                    action = {
                        FilledTonalButton(
                            onClick = onLoadDemoWebSeed,
                            modifier = Modifier.testTag("torrent_demo_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Try Sintel WebSeed Stream")
                        }
                    },
                )
            }
        } else {
            items(torrents, key = { it.id }) { item ->
                TorrentCard(
                    item = item,
                    onStream = { onStreamTorrent(item) },
                    onPauseResume = { onPauseResume(item.id) },
                    onRemove = { onRemove(item.id) },
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun TorrentCard(
    item: TorrentItem,
    onStream: () -> Unit,
    onPauseResume: () -> Unit,
    onRemove: () -> Unit,
) {
    val statusColor = when (item.status) {
        TorrentStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
        TorrentStatus.STREAMING_WEBSEED, TorrentStatus.DOWNLOADING -> MaterialTheme.colorScheme.secondary
        TorrentStatus.ERROR -> MaterialTheme.colorScheme.error
        TorrentStatus.AWAITING_LIBTORRENT_PEERS, TorrentStatus.CHECKING_PEERS -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val readyCount = item.pieceStates.count { it == PieceState.READY }
    val progressPct = if (item.pieceCount > 0) (readyCount * 100) / item.pieceCount else 0

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("torrent_card_${item.infoHash.take(8)}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    StatusPill(
                        text = item.status.name.replace('_', ' '),
                        color = statusColor,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "hash: ${item.infoHash.take(18)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("torrent_remove_${item.infoHash.take(8)}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Remove torrent",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Sequential Piece Map Canvas
            PieceMapBar(
                pieceStates = item.pieceStates,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp),
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${formatBytes(item.downloadedBytes)} / ${if (item.totalSizeBytes > 0) formatBytes(item.totalSizeBytes) else "—"} ($progressPct%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (item.speedBytesPerSec > 0) formatSpeed(item.speedBytesPerSec) else "${item.seeders}S • ${item.leechers}P",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = item.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.localStreamUrl != null) {
                    Button(
                        onClick = onStream,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("torrent_stream_${item.infoHash.take(8)}"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stream Now")
                    }
                }
                OutlinedButton(
                    onClick = onPauseResume,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("torrent_toggle_${item.infoHash.take(8)}"),
                ) {
                    Icon(
                        imageVector = if (item.status == TorrentStatus.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (item.status == TorrentStatus.PAUSED) "Resume" else "Pause")
                }
            }
        }
    }
}

@Composable
private fun PieceMapBar(
    pieceStates: List<PieceState>,
    modifier: Modifier = Modifier,
) {
    val readyColor = MaterialTheme.colorScheme.secondary
    val fetchingColor = MaterialTheme.colorScheme.primary
    val missingColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Canvas(modifier = modifier) {
        if (pieceStates.isEmpty()) return@Canvas
        val gap = 2.dp.toPx()
        val totalGap = gap * (pieceStates.size - 1)
        val cellWidth = ((size.width - totalGap) / pieceStates.size).coerceAtLeast(1f)
        val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

        pieceStates.forEachIndexed { index, state ->
            val color = when (state) {
                PieceState.READY -> readyColor
                PieceState.FETCHING -> fetchingColor
                PieceState.MISSING -> missingColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (cellWidth + gap), 0f),
                size = Size(cellWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}
