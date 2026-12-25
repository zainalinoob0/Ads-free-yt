package com.example.streamforge.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.model.DownloadQuality
import com.example.streamforge.model.VideoInfo
import com.example.streamforge.ui.components.StatusPill
import com.example.streamforge.util.FileNameTemplate

data class BatchQueryUiState(
    val isLoading: Boolean = false,
    val sourceTitle: String = "",
    val sourceKind: String = "",
    val items: List<VideoInfo> = emptyList(),
    val errorMessage: String? = null,
    val showDialog: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchDownloaderCard(
    state: BatchQueryUiState,
    fileNameTemplate: String,
    autoDownloadSubtitles: Boolean,
    preferredQuality: DownloadQuality,
    onResolveQuery: (String) -> Unit,
    onAutoDownloadQuery: (String) -> Unit,
    onChangeTemplate: (String) -> Unit,
    onToggleSubtitles: (Boolean) -> Unit,
    onDownloadSelected: (videos: List<VideoInfo>, quality: DownloadQuality, saveCaptions: Boolean) -> Unit,
    onDismissDialog: () -> Unit,
) {
    var queryInput by remember { mutableStateOf("") }
    var showTemplateEditor by remember { mutableStateOf(false) }

    val previewName = remember(fileNameTemplate, preferredQuality) {
        FileNameTemplate.format(
            template = fileNameTemplate,
            title = "Sample Video",
            author = "Creator",
            videoId = "dQw4w9WgXcQ",
            index = 1,
            totalCount = 12,
            quality = preferredQuality.label,
            extension = if (preferredQuality.audioOnly) "m4a" else "mp4",
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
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
                    imageVector = Icons.Filled.PlaylistPlay,
                    contentDescription = "Playlist and batch downloader",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Playlist, Channel & Batch Downloader",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "Used automatically by Smart Downloads — playlists, channels, search, filename templates & .srt captions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = queryInput,
                    onValueChange = { queryInput = it },
                    singleLine = true,
                    placeholder = { Text("Playlist URL, @channel, or search…") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("batch_query_input"),
                )
                Button(
                    onClick = { onResolveQuery(queryInput) },
                    enabled = queryInput.isNotBlank() && !state.isLoading,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(56.dp)
                        .testTag("batch_fetch_btn"),
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = "Fetch playlist or search")
                    }
                }
            }

            Button(
                onClick = { onAutoDownloadQuery(queryInput) },
                enabled = queryInput.isNotBlank() && !state.isLoading,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_auto_download_btn"),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto-Download All Matches", maxLines = 1, softWrap = false)
            }

            state.errorMessage?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ClosedCaption,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Save .srt captions",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = autoDownloadSubtitles,
                    onCheckedChange = onToggleSubtitles,
                    modifier = Modifier.testTag("batch_subtitles_switch"),
                )
            }

            OutlinedButton(
                onClick = { showTemplateEditor = !showTemplateEditor },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_template_toggle_btn"),
            ) {
                Text(
                    text = if (showTemplateEditor) "Hide Filename Template" else "Filename Template: $fileNameTemplate",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AnimatedVisibility(visible = showTemplateEditor) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FileNameTemplate.PRESETS.forEach { (label, tpl) ->
                            FilterChip(
                                selected = fileNameTemplate == tpl,
                                onClick = { onChangeTemplate(tpl) },
                                label = { Text(label, maxLines = 1) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = fileNameTemplate,
                        onValueChange = onChangeTemplate,
                        singleLine = true,
                        label = { Text("Template (\$title, \$author, \$id, \$num, \$numc, \$quality)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_template_input"),
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Preview: $previewName",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }

    if (state.showDialog && state.items.isNotEmpty()) {
        BatchSelectionDialog(
            state = state,
            fileNameTemplate = fileNameTemplate,
            defaultQuality = preferredQuality,
            defaultSaveCaptions = autoDownloadSubtitles,
            onDismiss = onDismissDialog,
            onConfirm = onDownloadSelected,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchSelectionDialog(
    state: BatchQueryUiState,
    fileNameTemplate: String,
    defaultQuality: DownloadQuality,
    defaultSaveCaptions: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<VideoInfo>, DownloadQuality, Boolean) -> Unit,
) {
    val selectedIds = remember(state.items) {
        mutableStateListOf<String>().apply { addAll(state.items.map { it.videoId }) }
    }
    var chosenQuality by remember(defaultQuality) { mutableStateOf(defaultQuality) }
    var saveCaptions by remember(defaultSaveCaptions) { mutableStateOf(defaultSaveCaptions) }

    val qualityChoices = remember {
        listOf(
            DownloadQuality.HD1080,
            DownloadQuality.HD720,
            DownloadQuality.SD480,
            DownloadQuality.AUDIO_ONLY,
        )
    }

    val firstSelected = state.items.firstOrNull { it.videoId in selectedIds }
    val livePreview = remember(firstSelected, fileNameTemplate, chosenQuality, selectedIds.size) {
        if (firstSelected == null) "" else FileNameTemplate.format(
            template = fileNameTemplate,
            title = firstSelected.title,
            author = firstSelected.channelName,
            videoId = firstSelected.videoId,
            index = 1,
            totalCount = selectedIds.size,
            quality = chosenQuality.label,
            extension = if (chosenQuality.audioOnly) "m4a" else "mp4",
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = state.sourceTitle.ifBlank { "Select Videos" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${state.sourceKind} • ${selectedIds.size}/${state.items.size} selected",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    qualityChoices.forEach { q ->
                        FilterChip(
                            selected = chosenQuality == q,
                            onClick = { chosenQuality = q },
                            label = { Text(q.label, maxLines = 1) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            if (selectedIds.size == state.items.size) selectedIds.clear()
                            else {
                                selectedIds.clear()
                                selectedIds.addAll(state.items.map { it.videoId })
                            }
                        },
                        modifier = Modifier.testTag("batch_select_all_btn"),
                    ) {
                        Text(if (selectedIds.size == state.items.size) "Clear All" else "Select All")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = saveCaptions,
                            onCheckedChange = { saveCaptions = it },
                        )
                        Text(".srt", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (livePreview.isNotBlank()) {
                    Text(
                        text = livePreview,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(state.items, key = { _, it -> it.videoId }) { index, video ->
                        val checked = video.videoId in selectedIds
                        Surface(
                            color = if (checked) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(video.videoId)
                                    else selectedIds.add(video.videoId)
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        if (isChecked && !checked) selectedIds.add(video.videoId)
                                        else if (!isChecked) selectedIds.remove(video.videoId)
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${index + 1}. ${video.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = video.channelName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                StatusPill(
                                    text = video.durationText.ifBlank { "YT" },
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = state.items.filter { it.videoId in selectedIds }
                    onConfirm(chosen, chosenQuality, saveCaptions)
                },
                enabled = selectedIds.isNotEmpty(),
                modifier = Modifier.testTag("batch_download_selected_btn"),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Download (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
