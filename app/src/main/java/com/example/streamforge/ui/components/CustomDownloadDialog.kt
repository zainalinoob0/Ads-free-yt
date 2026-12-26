package com.example.streamforge.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.VideoFormat
import com.example.streamforge.model.VideoInfo

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomDownloadDialog(
    initialTitle: String,
    initialUrl: String,
    availableFormats: List<VideoFormat> = emptyList(),
    isLoadingFormats: Boolean = false,
    formatError: String? = null,
    videoInfo: VideoInfo? = null,
    initialAudioOnly: Boolean = false,
    customSites: List<CustomDownloadSite> = emptyList(),
    onOpenCustomSite: ((CustomDownloadSite, String) -> Unit)? = null,
    onAddCustomSite: ((name: String, urlTemplate: String, useForManual: Boolean, useForAuto: Boolean) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirmDownload: (url: String, fileName: String, safTreeUri: Uri?) -> Unit,
    onConfirmWithFormat: ((url: String, fileName: String, safTreeUri: Uri?, selectedFormat: VideoFormat?, audioOnly: Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    var audioOnlyMode by remember(initialAudioOnly) { mutableStateOf(initialAudioOnly) }
    val filteredFormats = remember(availableFormats, audioOnlyMode) {
        if (audioOnlyMode) {
            availableFormats.filter { it.hasAudio && !it.hasVideo }
                .sortedByDescending { it.bitrate }
                .ifEmpty { availableFormats.filter { it.hasAudio } }
        } else {
            availableFormats.filter { it.hasVideo }.ifEmpty { availableFormats }
        }
    }

    var fileName by remember(initialTitle, videoInfo, audioOnlyMode) {
        val base = (videoInfo?.title ?: initialTitle)
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
            .take(64)
            .ifEmpty { "alonetube_media" }
        val ext = if (audioOnlyMode) "m4a" else "mp4"
        val stem = base.substringBeforeLast('.').ifBlank { base }
        mutableStateOf("$stem.$ext")
    }
    var customUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var selectedFormat by remember(filteredFormats, audioOnlyMode) {
        mutableStateOf(
            if (audioOnlyMode) filteredFormats.firstOrNull()
            else filteredFormats.firstOrNull { it.hasVideo && it.hasAudio } ?: filteredFormats.firstOrNull(),
        )
    }
    var pickedFolderUri by remember { mutableStateOf<Uri?>(null) }
    var pickedFolderLabel by remember { mutableStateOf("App Offline Library (default)") }
    var showAddSiteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(selectedFormat, audioOnlyMode) {
        val fmt = selectedFormat ?: return@LaunchedEffect
        customUrl = fmt.url
        val ext = when {
            audioOnlyMode || (fmt.hasAudio && !fmt.hasVideo) -> if (fmt.mimeType.contains("webm", true)) "webm" else "m4a"
            fmt.mimeType.contains("webm", ignoreCase = true) -> "webm"
            else -> "mp4"
        }
        val stem = fileName.substringBeforeLast('.').ifBlank { "alonetube" }
        fileName = "${stem}_${fmt.qualityLabel.replace(' ', '_')}.$ext"
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            pickedFolderUri = uri
            pickedFolderLabel = uri.lastPathSegment?.substringAfter(':') ?: "Custom folder selected"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text("Custom Download")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Video / Video-to-Audio Mode Selector
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !audioOnlyMode,
                        onClick = { audioOnlyMode = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Video") },
                        modifier = Modifier.testTag("dl_mode_video"),
                    )
                    SegmentedButton(
                        selected = audioOnlyMode,
                        onClick = { audioOnlyMode = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {
                            Icon(Icons.Filled.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Audio Only") },
                        modifier = Modifier.testTag("dl_mode_audio"),
                    )
                }

                if (isLoadingFormats) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (audioOnlyMode) "Fetching audio bitrates…" else "Fetching available YouTube qualities…",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (filteredFormats.isNotEmpty()) {
                    Text(
                        text = if (audioOnlyMode) "Audio Quality / Format" else "Video Quality / Format",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        filteredFormats.take(16).forEach { fmt ->
                            val isSelected = selectedFormat?.itag == fmt.itag
                            val hasAudioCompanion = availableFormats.any { it.hasAudio && !it.hasVideo }
                            val typeTag = when {
                                fmt.hasVideo && fmt.hasAudio -> "A+V"
                                fmt.hasVideo && hasAudioCompanion -> "A+V Mux"
                                fmt.hasVideo -> "Video"
                                else -> "Audio"
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedFormat = fmt },
                                label = { Text("${fmt.qualityLabel} ($typeTag)") },
                                modifier = Modifier.testTag("dl_format_${fmt.itag}"),
                            )
                        }
                    }
                } else if (!formatError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = formatError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    singleLine = true,
                    label = { Text("File name") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dl_filename_input"),
                )

                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    singleLine = true,
                    label = { Text("Source URL (http, magnet:, plugin://)") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dl_url_input"),
                )

                // Custom SAF Save Folder Picker
                OutlinedButton(
                    onClick = { folderPicker.launch(null) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dl_folder_picker_button"),
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = pickedFolderLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Custom Download Websites (user-supplied sites with optional {url} template)
                if (onOpenCustomSite != null && onAddCustomSite != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Custom Download Websites",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        customSites.filter { it.useForManual }.forEach { site ->
                            AssistChip(
                                onClick = {
                                    onOpenCustomSite(site, videoInfo?.watchUrl ?: initialUrl)
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Language,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(site.name, maxLines = 1) },
                                modifier = Modifier.testTag("dl_site_${site.id}"),
                            )
                        }
                        AssistChip(
                            onClick = { showAddSiteDialog = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text("Add Website") },
                            modifier = Modifier.testTag("dl_add_site_button"),
                        )
                    }
                }

                Text(
                    text = "Resumable HTTP downloads save progress (.part + .meta) and copy into your selected folder when finished.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedUrl = customUrl.trim()
                    if (trimmedUrl.isNotBlank()) {
                        val finalName = fileName.trim().ifEmpty { "download.mp4" }
                        if (onConfirmWithFormat != null) {
                            onConfirmWithFormat(trimmedUrl, finalName, pickedFolderUri, selectedFormat, audioOnlyMode)
                        } else {
                            onConfirmDownload(trimmedUrl, finalName, pickedFolderUri)
                        }
                    }
                },
                enabled = customUrl.isNotBlank() && !isLoadingFormats,
                modifier = Modifier.testTag("dl_confirm_button"),
            ) {
                Text("Start Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )

    if (showAddSiteDialog && onAddCustomSite != null) {
        var siteName by remember { mutableStateOf("") }
        var siteUrl by remember { mutableStateOf("") }
        var useForManual by remember { mutableStateOf(true) }
        var useForAuto by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddSiteDialog = false },
            title = { Text("Add Download Website") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AssistChip(
                        onClick = {
                            siteName = CustomDownloadSite.PRESET_SAVEFROM_NAME
                            siteUrl = CustomDownloadSite.PRESET_SAVEFROM_URL
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Fill SaveFrom Example") },
                        modifier = Modifier.testTag("dl_site_fill_savefrom"),
                    )
                    OutlinedTextField(
                        value = siteName,
                        onValueChange = { siteName = it },
                        singleLine = true,
                        label = { Text("Website name") },
                        placeholder = { Text("e.g. SaveFrom") },
                        modifier = Modifier.fillMaxWidth().testTag("dl_site_name_input"),
                    )
                    OutlinedTextField(
                        value = siteUrl,
                        onValueChange = { siteUrl = it },
                        singleLine = true,
                        label = { Text("URL template ({url} or {id})") },
                        placeholder = { Text("https://en1.savefrom.net/...#url={url}") },
                        modifier = Modifier.fillMaxWidth().testTag("dl_site_url_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Show in 3-dot video menu", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = useForManual,
                            onCheckedChange = { useForManual = it },
                            modifier = Modifier.testTag("dl_site_manual_switch"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Try during auto-download", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = useForAuto,
                            onCheckedChange = { useForAuto = it },
                            modifier = Modifier.testTag("dl_site_auto_switch"),
                        )
                    }
                    Text(
                        text = "Tip: include {url} or {id} to pass the video link automatically. Files clicked on the site download through AloneTube.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddCustomSite(siteName, siteUrl, useForManual, useForAuto)
                        showAddSiteDialog = false
                    },
                    enabled = siteUrl.isNotBlank(),
                    modifier = Modifier.testTag("dl_site_save_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSiteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
