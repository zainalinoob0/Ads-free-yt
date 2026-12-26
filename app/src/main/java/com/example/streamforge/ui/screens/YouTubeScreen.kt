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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.streamforge.model.AppFocusMode
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.CategoryPreset
import com.example.streamforge.model.UiResult
import com.example.streamforge.model.VideoFormat
import com.example.streamforge.model.VideoInfo
import com.example.streamforge.model.categoriesForMode
import com.example.streamforge.net.AdBlockInterceptor
import com.example.streamforge.ui.YouTubeMode
import com.example.streamforge.ui.components.EmptyStateCard
import com.example.streamforge.ui.components.StatusPill

@Composable
fun YouTubeScreen(
    mode: YouTubeMode,
    webUrl: String,
    reloadToken: Int,
    preferences: AppPreferences,
    adBlockInterceptor: AdBlockInterceptor,
    commandEvent: WebCommandEvent?,
    query: String,
    playerResult: UiResult<VideoInfo>,
    searchResult: UiResult<List<VideoInfo>>,
    onSelectMode: (YouTubeMode) -> Unit,
    onWebUrlChange: (String) -> Unit,
    onAdBlocked: () -> Unit,
    onOpenCustomDownload: (String) -> Unit,
    onSaveCookies: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onSelectVideo: (VideoInfo) -> Unit,
    onPlayFormat: (VideoInfo, VideoFormat) -> Unit,
    onDownloadFormat: (VideoInfo, VideoFormat) -> Unit,
    onEnterPip: (() -> Unit)? = null,
    onOpenInAppPlayer: ((String) -> Unit)? = null,
    onPlaybackStateChanged: ((Boolean) -> Unit)? = null,
    onPlaybackContextChanged: ((playing: Boolean, isWatchOrShort: Boolean, isShort: Boolean) -> Unit)? = null,
    onVideoOpenedForAutoDownload: ((String) -> Unit)? = null,
    onRecommendedVideosFound: ((List<String>) -> Unit)? = null,
    onSetFocusMode: ((AppFocusMode) -> Unit)? = null,
    onSelectCategory: ((CategoryPreset) -> Unit)? = null,
    customDownloadSites: List<com.example.streamforge.model.CustomDownloadSite> = emptyList(),
    onOpenCustomDownloadSite: ((siteId: String, mediaUrl: String) -> Unit)? = null,
    isInPip: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isWatchOrShorts = webUrl.contains("/watch?") || webUrl.contains("/watch/") || webUrl.contains("/shorts/")
    val showModeCategoryBar = !isInPip && mode == YouTubeMode.AD_FREE_WEB && !isWatchOrShorts &&
        onSetFocusMode != null && onSelectCategory != null
    val categories = categoriesForMode(preferences.focusMode)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (showModeCategoryBar) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(end = 60.dp),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(AppFocusMode.entries, key = { it.name }) { fMode ->
                    FilterChip(
                        selected = preferences.focusMode == fMode,
                        onClick = { onSetFocusMode?.invoke(fMode) },
                        label = {
                            Text(
                                text = when (fMode) {
                                    AppFocusMode.STANDARD -> "All"
                                    AppFocusMode.KIDS -> "Kids"
                                    AppFocusMode.STUDY -> "Study"
                                },
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.testTag("focus_mode_${fMode.name.lowercase()}"),
                    )
                }
                items(categories, key = { it.id }) { cat ->
                    AssistChip(
                        onClick = { onSelectCategory?.invoke(cat) },
                        label = {
                            Text(
                                text = if (preferences.selectedCategory == cat.id) "● ${cat.label}" else cat.label,
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.testTag("yt_category_${cat.id}"),
                    )
                }
            }
        }

        // Keep the Ad-Free WebView mounted cleanly at full bleed so switching to InnerTube API never loses your YouTube session!
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
        ) {
            AdFreeYouTubeWebView(
                targetUrl = webUrl,
                preferences = preferences,
                adBlockInterceptor = adBlockInterceptor,
                reloadToken = reloadToken,
                commandEvent = commandEvent,
                onAdBlocked = onAdBlocked,
                onUrlChanged = onWebUrlChange,
                onOpenCustomDownload = onOpenCustomDownload,
                onSaveCookies = onSaveCookies,
                onEnterPip = onEnterPip,
                onOpenInAppPlayer = onOpenInAppPlayer,
                onPlaybackStateChanged = onPlaybackStateChanged,
                onPlaybackContextChanged = onPlaybackContextChanged,
                onVideoOpenedForAutoDownload = onVideoOpenedForAutoDownload,
                onRecommendedVideosFound = onRecommendedVideosFound,
                customDownloadSites = customDownloadSites,
                onOpenCustomDownloadSite = onOpenCustomDownloadSite,
                isInPip = isInPip,
                modifier = Modifier.fillMaxSize(),
            )

        if (mode == YouTubeMode.INNERTUBE) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { onSelectMode(YouTubeMode.AD_FREE_WEB) },
                        modifier = Modifier.testTag("yt_back_to_web"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to YouTube",
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "InnerTube Client",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Direct stream extraction + SponsorBlock",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                singleLine = true,
                                placeholder = { Text("Paste YouTube URL or search query") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSubmitQuery(query) }),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("youtube_query_input"),
                            )
                            Button(
                                onClick = { onSubmitQuery(query) },
                                enabled = query.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(56.dp)
                                    .testTag("youtube_search_button"),
                            ) {
                                Text("Fetch")
                            }
                        }
                    }

                    when (playerResult) {
                        is UiResult.Loading -> {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                        Text("Querying InnerTube /player & SponsorBlock…")
                                    }
                                }
                            }
                        }
                        is UiResult.Error -> {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "InnerTube error: ${playerResult.message}",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }
                        }
                        is UiResult.Success -> {
                            item {
                                VideoDetailCard(
                                    info = playerResult.data,
                                    onPlayFormat = { fmt -> onPlayFormat(playerResult.data, fmt) },
                                    onDownloadFormat = { fmt -> onDownloadFormat(playerResult.data, fmt) },
                                )
                            }
                        }
                        UiResult.Idle -> Unit
                    }

                    when (searchResult) {
                        is UiResult.Loading -> {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Searching YouTube via InnerTube…")
                                }
                            }
                        }
                        is UiResult.Error -> {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Search error: ${searchResult.message}",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }
                        }
                        is UiResult.Success -> {
                            if (searchResult.data.isNotEmpty()) {
                                item {
                                    Text(
                                        text = "Search Results (${searchResult.data.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                                items(searchResult.data, key = { it.videoId }) { video ->
                                    Surface(
                                        onClick = { onSelectVideo(video) },
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("yt_result_${video.videoId}"),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            AsyncImage(
                                                model = video.thumbnailUrl,
                                                contentDescription = video.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .width(112.dp)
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
                                                Text(
                                                    text = video.channelName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                                Text(
                                                    text = listOf(video.durationText, video.viewCountText)
                                                        .filter { it.isNotBlank() }.joinToString(" • "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        UiResult.Idle -> {
                            if (playerResult is UiResult.Idle) {
                                item {
                                    EmptyStateCard(
                                        icon = Icons.Filled.OndemandVideo,
                                        title = "Search or paste a YouTube link",
                                        message = "AloneTube queries InnerTube directly through your AdBlock filter and fetches SponsorBlock skip timestamps automatically.",
                                        accent = MaterialTheme.colorScheme.error,
                                        action = {
                                            OutlinedButton(
                                                onClick = {
                                                    val sample = "Big Buck Bunny Blender Open Movie"
                                                    onQueryChange(sample)
                                                    onSubmitQuery(sample)
                                                },
                                                modifier = Modifier.testTag("yt_sample_search_button"),
                                            ) {
                                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Search Blender Open Movies")
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoDetailCard(
    info: VideoInfo,
    onPlayFormat: (VideoFormat) -> Unit,
    onDownloadFormat: (VideoFormat) -> Unit,
) {
    val bestFormat = info.formats.firstOrNull { it.hasVideo && it.hasAudio } ?: info.formats.firstOrNull()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            AsyncImage(
                model = info.thumbnailUrl,
                contentDescription = info.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp)),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = info.playabilityStatus,
                    color = if (info.playabilityStatus == "OK") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                )
                StatusPill(text = info.durationText, color = MaterialTheme.colorScheme.primary)
                if (info.sponsorSegments.isNotEmpty()) {
                    StatusPill(
                        text = "${info.sponsorSegments.size} SKIP SEGMENTS",
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = info.title,
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = listOf(info.channelName, info.viewCountText).filter { it.isNotBlank() }.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (bestFormat != null) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onPlayFormat(bestFormat) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("yt_play_best_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Play ${bestFormat.qualityLabel}")
                    }
                    OutlinedButton(
                        onClick = { onDownloadFormat(bestFormat) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("yt_download_best_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                if (info.formats.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Available Direct Formats (${info.formats.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        info.formats.take(8).forEach { fmt ->
                            AssistChip(
                                onClick = { onPlayFormat(fmt) },
                                label = { Text("${fmt.qualityLabel} • ${fmt.mimeType.substringAfter('/')}") },
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = info.playabilityReason
                            ?: "Metadata resolved, but YouTube returned ciphered/no direct stream URLs for this client. Use a mirrored torrent/WebSeed or direct link.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}
