package com.example.streamforge.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CommentsDisabled
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.SpeakerNotesOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.WebAssetOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.streamforge.model.AppFocusMode
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.util.BatteryOptimizationHelper
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.model.CategoryPreset
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.DownloadQuality
import com.example.streamforge.model.StorageMode
import com.example.streamforge.model.ToolbarAction
import com.example.streamforge.model.ToolbarPosition
import com.example.streamforge.model.VideoQualityCap
import com.example.streamforge.model.categoriesForMode
import com.example.streamforge.ui.HubSubTab

private enum class SettingsPage(val title: String) {
    ROOT("Settings"),
    PREFERENCES("Preferences"),
    BLOCKLIST("Blocklist"),
    USER_STYLES("User Styles & CSS"),
    APPEARANCE("Appearance"),
    DOWNLOAD_SITES("Download Websites"),
    IMPORT_EXPORT("Import & export"),
    ABOUT("About"),
}

fun ToolbarAction.iconVector(): ImageVector = when (this) {
    ToolbarAction.LIBRARY -> Icons.Filled.VideoLibrary
    ToolbarAction.FEEDS -> Icons.Filled.RssFeed
    ToolbarAction.SWITCH_YT_MUSIC -> Icons.Filled.SwapHoriz
    ToolbarAction.DOWNLOADS -> Icons.Filled.Download
    ToolbarAction.SETTINGS -> Icons.Filled.Settings
    ToolbarAction.TORRENT -> Icons.Filled.Public
    ToolbarAction.PLUGINS -> Icons.Filled.Extension
    ToolbarAction.ADBLOCK -> Icons.Filled.Shield
    ToolbarAction.INNERTUBE -> Icons.Filled.SmartDisplay
    ToolbarAction.ACCOUNTS -> Icons.Filled.AccountCircle
    ToolbarAction.BACK -> Icons.AutoMirrored.Filled.ArrowBack
    ToolbarAction.FORWARD -> Icons.AutoMirrored.Filled.ArrowForward
    ToolbarAction.RELOAD -> Icons.Filled.Refresh
    ToolbarAction.HOME -> Icons.Filled.Home
    ToolbarAction.DESKTOP -> Icons.Filled.DesktopWindows
    ToolbarAction.OPEN_URL -> Icons.Filled.Link
    ToolbarAction.SHARE -> Icons.Filled.Share
    ToolbarAction.SLEEP_TIMER -> Icons.Filled.Bedtime
}

@Composable
fun SettingsHubScreen(
    preferences: AppPreferences,
    accounts: List<AuthAccount>,
    authAccount: AuthAccount?,
    adBlockedCount: Int,
    pluginCount: Int,
    torrentCount: Int,
    downloadCount: Int,
    rssChannelCount: Int,
    customDownloadSites: List<CustomDownloadSite>,
    onClose: () -> Unit,
    onOpenAccountManager: () -> Unit,
    onOpenTool: (HubSubTab) -> Unit,
    onAddDownloadSite: (name: String, urlTemplate: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onUpdateDownloadSiteFlags: (id: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onRemoveDownloadSite: (String) -> Unit,
    onOpenDownloadSite: (CustomDownloadSite) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleSponsorSkip: (Boolean) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleBlockShorts: (Boolean) -> Unit,
    onToggleHideShortsNavbar: (Boolean) -> Unit,
    onToggleHideHomeFeed: (Boolean) -> Unit,
    onToggleHideRelated: (Boolean) -> Unit,
    onToggleHideEndScreens: (Boolean) -> Unit,
    onToggleHideMixPlaylist: (Boolean) -> Unit,
    onToggleHideCommunityPosts: (Boolean) -> Unit,
    onToggleHideAskAi: (Boolean) -> Unit,
    onToggleHideComments: (Boolean) -> Unit,
    onToggleDisableAutoplay: (Boolean) -> Unit,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onToggleUseExternalPlayer: (Boolean) -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onSetPipSeekSeconds: (Int) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleAutoOfflineDownload: (Boolean) -> Unit,
    onToggleAutoDownloadWifiOnly: (Boolean) -> Unit,
    onToggleAutoDownloadVideos: (Boolean) -> Unit,
    onToggleAutoDownloadShorts: (Boolean) -> Unit,
    onSyncSmartDownloads: () -> Unit,
    onOpenOfflinePlayer: () -> Unit,
    onSetAutoDownloadQuality: (DownloadQuality) -> Unit,
    onSetAutoDownloadStorageMode: (StorageMode) -> Unit,
    onSetSmartStorageLimitMb: (Int) -> Unit,
    onPickCustomDownloadFolder: (android.net.Uri) -> Unit,
    onRevokeCustomDownloadFolder: () -> Unit,
    hasCustomFolderPermission: Boolean,
    deviceFreeBytes: Long,
    deviceTotalBytes: Long,
    onClearAutoSavedDownloads: () -> Unit,
    onClearAllDownloads: () -> Unit,
    onSetFocusMode: (AppFocusMode) -> Unit,
    onSelectCategory: (CategoryPreset) -> Unit,
    onSetPreferredMaxQuality: (VideoQualityCap) -> Unit,
    onToggleDesktopSite: (Boolean) -> Unit,
    onSetTextZoom: (Int) -> Unit,
    onSetToolbarPosition: (ToolbarPosition) -> Unit,
    onToggleToolbarButton: (ToolbarAction) -> Unit,
    onAddBlockedKeyword: (String) -> Unit,
    onRemoveBlockedKeyword: (String) -> Unit,
    onSaveCustomCss: (String) -> Unit,
    onExportBackup: (android.net.Uri) -> Unit,
    onImportBackup: (android.net.Uri) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by remember { mutableStateOf(SettingsPage.ROOT) }

    BackHandler(enabled = page != SettingsPage.ROOT) {
        page = SettingsPage.ROOT
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Minimal NouTube-style header with circular Close/Back button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { if (page == SettingsPage.ROOT) onClose() else page = SettingsPage.ROOT },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("settings_nav_back"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (page == SettingsPage.ROOT) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (page == SettingsPage.ROOT) "Close settings" else "Back",
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = page.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when (page) {
            SettingsPage.ROOT -> SettingsRootPage(
                preferences = preferences,
                accountSummary = authAccount?.displayName ?: "${accounts.size} account(s)",
                adBlockedCount = adBlockedCount,
                pluginCount = pluginCount,
                torrentCount = torrentCount,
                downloadCount = downloadCount,
                downloadSiteCount = customDownloadSites.size,
                onOpenPage = { page = it },
                onOpenAccountManager = onOpenAccountManager,
                onOpenTool = onOpenTool,
            )
            SettingsPage.PREFERENCES -> PreferencesSubPage(
                prefs = preferences,
                onToggleBlockShorts = onToggleBlockShorts,
                onToggleHideShortsNavbar = onToggleHideShortsNavbar,
                onToggleHideHomeFeed = onToggleHideHomeFeed,
                onToggleHideRelated = onToggleHideRelated,
                onToggleHideEndScreens = onToggleHideEndScreens,
                onToggleHideMixPlaylist = onToggleMixPlaylistSafe(onToggleHideMixPlaylist),
                onToggleHideCommunityPosts = onToggleHideCommunityPosts,
                onToggleHideAskAi = onToggleHideAskAi,
                onToggleHideComments = onToggleHideComments,
                onToggleSponsorSkip = onToggleSponsorSkip,
                onToggleAdBlock = onToggleAdBlock,
                onToggleDisableAutoplay = onToggleDisableAutoplay,
                onToggleBackgroundPlay = onToggleBackgroundPlay,
                onToggleUseExternalPlayer = onToggleUseExternalPlayer,
                onTogglePip = onTogglePip,
                onSetPipSeekSeconds = onSetPipSeekSeconds,
                onToggleOfflineMode = onToggleOfflineMode,
                onToggleAutoOfflineDownload = onToggleAutoOfflineDownload,
                onSetAutoDownloadQuality = onSetAutoDownloadQuality,
                onSetAutoDownloadStorageMode = onSetAutoDownloadStorageMode,
                onToggleAutoDownloadWifiOnly = onToggleAutoDownloadWifiOnly,
                onToggleAutoDownloadVideos = onToggleAutoDownloadVideos,
                onToggleAutoDownloadShorts = onToggleAutoDownloadShorts,
                onSyncSmartDownloads = onSyncSmartDownloads,
                onOpenOfflinePlayer = onOpenOfflinePlayer,
                onSetSmartStorageLimitMb = onSetSmartStorageLimitMb,
                onPickCustomDownloadFolder = onPickCustomDownloadFolder,
                onRevokeCustomDownloadFolder = onRevokeCustomDownloadFolder,
                hasCustomFolderPermission = hasCustomFolderPermission,
                deviceFreeBytes = deviceFreeBytes,
                deviceTotalBytes = deviceTotalBytes,
                onClearAutoSavedDownloads = onClearAutoSavedDownloads,
                onClearAllDownloads = onClearAllDownloads,
                onSetFocusMode = onSetFocusMode,
                onSelectCategory = onSelectCategory,
                onSetPreferredMaxQuality = onSetPreferredMaxQuality,
                onToggleDesktopSite = onToggleDesktopSite,
                onSetTextZoom = onSetTextZoom,
            )
            SettingsPage.BLOCKLIST -> BlocklistSubPage(
                keywords = preferences.blockedKeywords,
                onAdd = onAddBlockedKeyword,
                onRemove = onRemoveBlockedKeyword,
                onOpenAdBlock = { onOpenTool(HubSubTab.ADBLOCK) },
            )
            SettingsPage.USER_STYLES -> UserStylesSubPage(
                currentCss = preferences.customCss,
                onSave = onSaveCustomCss,
            )
            SettingsPage.APPEARANCE -> AppearanceSubPage(
                prefs = preferences,
                onToggleDarkTheme = onToggleDarkTheme,
                onSetToolbarPosition = onSetToolbarPosition,
                onToggleToolbarButton = onToggleToolbarButton,
            )
            SettingsPage.DOWNLOAD_SITES -> DownloadSitesSubPage(
                sites = customDownloadSites,
                onAdd = onAddDownloadSite,
                onUpdateFlags = onUpdateDownloadSiteFlags,
                onRemove = onRemoveDownloadSite,
                onOpen = onOpenDownloadSite,
            )
            SettingsPage.IMPORT_EXPORT -> ImportExportSubPage(
                rssChannelCount = rssChannelCount,
                keywordCount = preferences.blockedKeywords.size,
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
            )
            SettingsPage.ABOUT -> AboutSubPage(onClearHistory = onClearHistory)
        }
    }
}

private fun onToggleMixPlaylistSafe(cb: (Boolean) -> Unit): (Boolean) -> Unit = cb

@Composable
private fun SettingsRootPage(
    preferences: AppPreferences,
    accountSummary: String,
    adBlockedCount: Int,
    pluginCount: Int,
    torrentCount: Int,
    downloadCount: Int,
    downloadSiteCount: Int,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenAccountManager: () -> Unit,
    onOpenTool: (HubSubTab) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            SettingsGroup(label = "YOUTUBE") {
                SettingsNavRow(
                    icon = Icons.Filled.Tune,
                    title = "Preferences",
                    subtitle = "Distraction-free, playback & zoom",
                    onClick = { onOpenPage(SettingsPage.PREFERENCES) },
                    testTag = "settings_row_preferences",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Block,
                    title = "Blocklist",
                    subtitle = "Hide videos by channel or title keyword",
                    badge = if (preferences.blockedKeywords.isNotEmpty()) "${preferences.blockedKeywords.size}" else null,
                    onClick = { onOpenPage(SettingsPage.BLOCKLIST) },
                    testTag = "settings_row_blocklist",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Brush,
                    title = "User Styles & Scripts",
                    subtitle = "Your own site-specific CSS rules",
                    onClick = { onOpenPage(SettingsPage.USER_STYLES) },
                    testTag = "settings_row_styles",
                )
            }
        }

        item {
            SettingsGroup(label = "ALONETUBE") {
                SettingsNavRow(
                    icon = Icons.Filled.Palette,
                    title = "Appearance",
                    subtitle = "Theme and full-screen layout.",
                    badge = if (preferences.darkTheme) "DARK" else "LIGHT",
                    onClick = { onOpenPage(SettingsPage.APPEARANCE) },
                    testTag = "settings_row_appearance",
                )
            }
        }

        item {
            SettingsGroup(label = "TOOLS") {
                SettingsNavRow(
                    icon = Icons.Filled.Sync,
                    title = "Accounts & profiles",
                    subtitle = "Google login & isolated YouTube sessions",
                    badge = accountSummary.take(10).uppercase(),
                    onClick = onOpenAccountManager,
                    testTag = "settings_row_accounts",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Public,
                    title = "Torrent Engine",
                    subtitle = "Magnet & WebSeed sequential streaming",
                    badge = if (torrentCount > 0) "$torrentCount" else null,
                    onClick = { onOpenTool(HubSubTab.TORRENT) },
                    testTag = "settings_row_torrent",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Download,
                    title = "Downloads",
                    subtitle = "Resumable queue & custom SAF folders",
                    badge = if (downloadCount > 0) "$downloadCount" else null,
                    onClick = { onOpenTool(HubSubTab.DOWNLOADS) },
                    testTag = "settings_row_downloads",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Language,
                    title = "Download websites",
                    subtitle = "Add custom sites & {url} templates",
                    badge = if (downloadSiteCount > 0) "$downloadSiteCount" else null,
                    onClick = { onOpenPage(SettingsPage.DOWNLOAD_SITES) },
                    testTag = "settings_row_download_sites",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Shield,
                    title = "Ad Blocker",
                    subtitle = "Hostlist, regex rules & URL tester",
                    badge = "$adBlockedCount",
                    onClick = { onOpenTool(HubSubTab.ADBLOCK) },
                    testTag = "settings_row_adblock",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.Extension,
                    title = "Plugins",
                    subtitle = "Import declarative .sfplugin packages",
                    badge = if (pluginCount > 0) "$pluginCount" else null,
                    onClick = { onOpenTool(HubSubTab.PLUGINS) },
                    testTag = "settings_row_plugins",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.SwapHoriz,
                    title = "Import & export",
                    subtitle = "Back up RSS feeds, rules & preferences.",
                    onClick = { onOpenPage(SettingsPage.IMPORT_EXPORT) },
                    testTag = "settings_row_import_export",
                )
            }
        }

        item {
            SettingsGroup(label = "ABOUT") {
                SettingsNavRow(
                    icon = Icons.Filled.Info,
                    title = "About",
                    subtitle = "Version, disclaimer & support email.",
                    badge = "V1.0",
                    onClick = { onOpenPage(SettingsPage.ABOUT) },
                    testTag = "settings_row_about",
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferencesSubPage(
    prefs: AppPreferences,
    onToggleBlockShorts: (Boolean) -> Unit,
    onToggleHideShortsNavbar: (Boolean) -> Unit,
    onToggleHideHomeFeed: (Boolean) -> Unit,
    onToggleHideRelated: (Boolean) -> Unit,
    onToggleHideEndScreens: (Boolean) -> Unit,
    onToggleHideMixPlaylist: (Boolean) -> Unit,
    onToggleHideCommunityPosts: (Boolean) -> Unit,
    onToggleHideAskAi: (Boolean) -> Unit,
    onToggleHideComments: (Boolean) -> Unit,
    onToggleSponsorSkip: (Boolean) -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleDisableAutoplay: (Boolean) -> Unit,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onToggleUseExternalPlayer: (Boolean) -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onSetPipSeekSeconds: (Int) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleAutoOfflineDownload: (Boolean) -> Unit,
    onToggleAutoDownloadWifiOnly: (Boolean) -> Unit,
    onToggleAutoDownloadVideos: (Boolean) -> Unit,
    onToggleAutoDownloadShorts: (Boolean) -> Unit,
    onSyncSmartDownloads: () -> Unit,
    onOpenOfflinePlayer: () -> Unit,
    onSetAutoDownloadQuality: (DownloadQuality) -> Unit,
    onSetAutoDownloadStorageMode: (StorageMode) -> Unit,
    onSetSmartStorageLimitMb: (Int) -> Unit,
    onPickCustomDownloadFolder: (android.net.Uri) -> Unit,
    onRevokeCustomDownloadFolder: () -> Unit,
    hasCustomFolderPermission: Boolean,
    deviceFreeBytes: Long,
    deviceTotalBytes: Long,
    onClearAutoSavedDownloads: () -> Unit,
    onClearAllDownloads: () -> Unit,
    onSetFocusMode: (AppFocusMode) -> Unit,
    onSelectCategory: (CategoryPreset) -> Unit,
    onSetPreferredMaxQuality: (VideoQualityCap) -> Unit,
    onToggleDesktopSite: (Boolean) -> Unit,
    onSetTextZoom: (Int) -> Unit,
) {
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) onPickCustomDownloadFolder(uri) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            SettingsGroup(label = "FOCUS MODE & CATEGORIES") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AppFocusMode.entries.forEachIndexed { idx, fMode ->
                            SegmentedButton(
                                selected = prefs.focusMode == fMode,
                                onClick = { onSetFocusMode(fMode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, AppFocusMode.entries.size),
                            ) {
                                Text(
                                    text = when (fMode) {
                                        AppFocusMode.STANDARD -> "Standard"
                                        AppFocusMode.KIDS -> "Kids"
                                        AppFocusMode.STUDY -> "Study"
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Text(
                        text = prefs.focusMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        categoriesForMode(prefs.focusMode).forEach { cat ->
                            AssistChip(
                                onClick = { onSelectCategory(cat) },
                                label = { Text(if (prefs.selectedCategory == cat.id) "✓ ${cat.label}" else cat.label) },
                            )
                        }
                    }
                }
            }
        }

        item {
            SettingsGroup(label = "DISTRACTION-FREE") {
                SettingsSwitchRow(Icons.Filled.WebAssetOff, "Hide shorts in timeline", null, prefs.blockShortsEnabled, onToggleBlockShorts)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.Menu, "Hide Shorts in navbar", null, prefs.hideShortsNavbar, onToggleHideShortsNavbar)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.Home, "Hide home feed", null, prefs.hideHomeFeed, onToggleHideHomeFeed)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.ViewList, "Hide related videos", null, prefs.hideRelatedVideos, onToggleHideRelated)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.SmartDisplay, "Hide end screens", null, prefs.hideEndScreens, onToggleHideEndScreens)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.PlaylistRemove, "Hide mix playlist", null, prefs.hideMixPlaylist, onToggleHideMixPlaylist)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.SpeakerNotesOff, "Hide community posts", null, prefs.hideCommunityPosts, onToggleHideCommunityPosts)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.AutoAwesome, "Hide Ask button", null, prefs.hideAskAiButton, onToggleHideAskAi)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.CommentsDisabled, "Hide comments", null, prefs.hideCommentsEnabled, onToggleHideComments)
            }
        }

        item {
            SettingsGroup(label = "CONTENT") {
                SettingsSwitchRow(Icons.Filled.FastForward, "SponsorBlock", "Skip sponsor, intro & outro segments.", prefs.sponsorSkipEnabled, onToggleSponsorSkip)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.Shield, "Block ads", "Turn off to let YouTube ads through and support creators.", prefs.adBlockEnabled, onToggleAdBlock)
            }
        }

        item {
            SettingsGroup(label = "PLAYBACK & DISPLAY") {
                SettingsSwitchRow(Icons.Filled.PauseCircleOutline, "Disable autoplay", "Stop recommended next videos automatically.", prefs.disableAutoplay, onToggleDisableAutoplay)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.Headphones, "Background audio play", "Keep YouTube & Music playing across tabs.", prefs.backgroundPlayEnabled, onToggleBackgroundPlay)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.SmartDisplay, "Use external video player", "Open videos in VLC, MX Player, or system player.", prefs.useExternalPlayer, onToggleUseExternalPlayer)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.PictureInPictureAlt, "Picture-in-picture", "Keep video playing in a floating window.", prefs.pipEnabled, onTogglePip)
                SettingsDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "PiP seek step (long videos): ${prefs.pipSeekSeconds}s",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "Short videos show Back / Play-Pause / Next in PiP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(5, 10, 15).forEach { sec ->
                            AssistChip(
                                onClick = { onSetPipSeekSeconds(sec) },
                                label = { Text(if (prefs.pipSeekSeconds == sec) "✓ ${sec}s" else "${sec}s") },
                                modifier = Modifier.testTag("pip_seek_${sec}s"),
                            )
                        }
                    }
                }
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.CloudOff, "Offline mode", "Prefer cached pages & downloaded files.", prefs.offlineModeEnabled, onToggleOfflineMode)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.FileDownload, "Smart Downloads (Premium style)", "Automatically saves videos & Shorts from feed to fit your storage.", prefs.autoOfflineDownloadEnabled, onToggleAutoOfflineDownload)
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.Wifi, "Smart Downloads on Wi-Fi only", "Pause auto-downloads when using mobile data.", prefs.autoDownloadWifiOnly, onToggleAutoDownloadWifiOnly)
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.VideoLibrary,
                    title = "Open Offline Player",
                    subtitle = "Play saved offline videos, Shorts & audio.",
                    badge = null,
                    onClick = onOpenOfflinePlayer,
                    testTag = "settings_open_offline_player",
                )
                SettingsDivider()
                val settingsContext = LocalContext.current
                val settingsLifecycle = LocalLifecycleOwner.current
                var batteryTick by remember { mutableIntStateOf(0) }
                DisposableEffect(settingsLifecycle) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) batteryTick++
                    }
                    settingsLifecycle.lifecycle.addObserver(observer)
                    onDispose { settingsLifecycle.lifecycle.removeObserver(observer) }
                }
                val isUnrestricted = remember(batteryTick) {
                    BatteryOptimizationHelper.isIgnoringBatteryOptimizations(settingsContext)
                }
                SettingsNavRow(
                    icon = Icons.Filled.BatterySaver,
                    title = "Battery Optimization",
                    subtitle = if (isUnrestricted) {
                        "Unrestricted — best for background downloads & live."
                    } else {
                        "Optimized — tap to allow uninterrupted downloads & live."
                    },
                    badge = if (isUnrestricted) "UNRESTRICTED" else "OPTIMIZED",
                    onClick = { BatteryOptimizationHelper.openBatterySettings(settingsContext) },
                    testTag = "settings_battery_optimization",
                )
                SettingsDivider()
                SettingsSwitchRow(Icons.Filled.DesktopWindows, "Desktop site", "Load full desktop YouTube layout.", prefs.desktopSite, onToggleDesktopSite)
            }
        }

        item {
            SettingsGroup(label = "AUTO-DOWNLOAD QUALITY & STORAGE") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AssistChip(
                            onClick = { onToggleAutoDownloadVideos(!prefs.autoDownloadVideos) },
                            label = { Text(if (prefs.autoDownloadVideos) "✓ Videos" else "Videos") },
                        )
                        AssistChip(
                            onClick = { onToggleAutoDownloadShorts(!prefs.autoDownloadShorts) },
                            label = { Text(if (prefs.autoDownloadShorts) "✓ Shorts" else "Shorts") },
                        )
                        AssistChip(
                            onClick = onSyncSmartDownloads,
                            label = { Text("Sync Now") },
                        )
                    }
                    Text("Download quality: ${prefs.autoDownloadQuality.label}", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DownloadQuality.entries.forEach { q ->
                            AssistChip(
                                onClick = { onSetAutoDownloadQuality(q) },
                                label = { Text(if (prefs.autoDownloadQuality == q) "✓ ${q.label}" else q.label) },
                            )
                        }
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        StorageMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.autoDownloadStorageMode == mode,
                                onClick = { onSetAutoDownloadStorageMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, StorageMode.entries.size),
                            ) {
                                Text(mode.label, maxLines = 1)
                            }
                        }
                    }
                    if (prefs.autoDownloadStorageMode == StorageMode.SMART) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(500 to "500 MB", 1024 to "1 GB", 2048 to "2 GB", 5120 to "5 GB", 0 to "Unlimited").forEach { (mb, label) ->
                                AssistChip(
                                    onClick = { onSetSmartStorageLimitMb(mb) },
                                    label = { Text(if (prefs.smartStorageLimitMb == mb) "✓ $label" else label) },
                                )
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { folderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Choose folder: ${prefs.customDownloadFolderLabel}")
                        }
                    }
                    HorizontalDivider()
                    val freeSummary = if (deviceTotalBytes > 0L) {
                        val freeGb = deviceFreeBytes / (1024.0 * 1024.0 * 1024.0)
                        val totalGb = deviceTotalBytes / (1024.0 * 1024.0 * 1024.0)
                        String.format("%.1f GB free of %.1f GB", freeGb, totalGb)
                    } else {
                        "Device storage ready"
                    }
                    Text(
                        text = if (hasCustomFolderPermission) {
                            "Folder access: Granted (${prefs.customDownloadFolderLabel}) • $freeSummary"
                        } else {
                            "Folder access: App private storage • $freeSummary"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { folderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (hasCustomFolderPermission) "Change Folder" else "Grant Folder", maxLines = 1)
                        }
                        if (hasCustomFolderPermission) {
                            OutlinedButton(
                                onClick = onRevokeCustomDownloadFolder,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Revoke", maxLines = 1)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onClearAutoSavedDownloads,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Free Auto-Saved", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onClearAllDownloads,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Clear All", maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            SettingsGroup(label = "MAX VIDEO QUALITY (ON AVAILABLE VIDEOS)") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(Icons.Filled.HighQuality)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Preferred max quality: ${prefs.preferredMaxQuality.label}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Requests up to 8K/4K/1080p automatically when a video offers that resolution.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        VideoQualityCap.entries.forEach { cap ->
                            AssistChip(
                                onClick = { onSetPreferredMaxQuality(cap) },
                                label = { Text(cap.label) },
                                leadingIcon = if (prefs.preferredMaxQuality == cap) {
                                    { Icon(Icons.Filled.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                            )
                        }
                    }
                }
            }
        }

        item {
            SettingsGroup(label = "TEXT ZOOM") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(Icons.Filled.ZoomIn)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Text zoom", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Adjust the text size of YouTube web pages.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onSetTextZoom(prefs.textZoomPercent - 10) }) {
                                Icon(Icons.Filled.Remove, contentDescription = "Decrease zoom", modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "${prefs.textZoomPercent}%",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                            IconButton(onClick = { onSetTextZoom(prefs.textZoomPercent + 10) }) {
                                Icon(Icons.Filled.Add, contentDescription = "Increase zoom", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlocklistSubPage(
    keywords: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenAdBlock: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroup(label = "HIDE BY CHANNEL OR KEYWORD") {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            singleLine = true,
                            placeholder = { Text("e.g. Reaction, Channel Name") },
                            modifier = Modifier.weight(1f).testTag("blocklist_keyword_input"),
                        )
                        Button(
                            onClick = {
                                onAdd(input)
                                input = ""
                            },
                            enabled = input.isNotBlank(),
                            modifier = Modifier.height(56.dp).testTag("blocklist_add_btn"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add keyword")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (keywords.isEmpty()) {
                        Text(
                            "No keywords added. Videos whose title or channel matches a keyword here will be hidden from YouTube feeds.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            keywords.forEach { kw ->
                                InputChip(
                                    selected = true,
                                    onClick = { onRemove(kw) },
                                    label = { Text(kw) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove $kw",
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(16.dp)
                                                .clickable { onRemove(kw) },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onOpenAdBlock,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Network AdBlock Hostlist & Regex Rules")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserStylesSubPage(
    currentCss: String,
    onSave: (String) -> Unit,
) {
    var cssDraft by remember(currentCss) { mutableStateOf(currentCss) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroup(label = "CUSTOM YOUTUBE & MUSIC CSS") {
                Column(modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = cssDraft,
                        onValueChange = { cssDraft = it },
                        minLines = 6,
                        maxLines = 12,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = { Text("/* Scoped safely to youtube.com */\nbody { filter: contrast(1.04); }") },
                        modifier = Modifier.fillMaxWidth().testTag("settings_css_editor"),
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AssistChip(
                            onClick = { cssDraft = "$cssDraft\nhtml, body, ytm-app { background: #000000 !important; }".trim() },
                            label = { Text("+ AMOLED Black") },
                        )
                        AssistChip(
                            onClick = { cssDraft = "$cssDraft\nytm-thumbnail-overlay-time-status-renderer { opacity: 0.75; }".trim() },
                            label = { Text("+ Subtle Badges") },
                        )
                        AssistChip(
                            onClick = { cssDraft = "" },
                            label = { Text("Clear") },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onSave(cssDraft) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("settings_css_apply"),
                    ) {
                        Text("Apply Custom CSS")
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSubPage(
    prefs: AppPreferences,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSetToolbarPosition: (ToolbarPosition) -> Unit,
    onToggleToolbarButton: (ToolbarAction) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            SettingsGroup(label = "THEME") {
                SettingsSwitchRow(
                    icon = Icons.Filled.DarkMode,
                    title = "Dark theme",
                    subtitle = "Use Obsidian dark palette across the app",
                    checked = prefs.darkTheme,
                    onCheckedChange = onToggleDarkTheme,
                )
            }
        }

        item {
            SettingsGroup(label = "NAVIGATION") {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Full-screen mode active",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Bottom toolbar buttons are hidden. Use the 3-dot menu (⋮) in the top-right corner to access YouTube Music, downloads, custom download websites, feeds, torrents, ad blocker, plugins, accounts, and settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun DownloadSitesSubPage(
    sites: List<CustomDownloadSite>,
    onAdd: (name: String, urlTemplate: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onUpdateFlags: (id: String, useForManual: Boolean, useForAuto: Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onOpen: (CustomDownloadSite) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var useForManual by remember { mutableStateOf(true) }
    var useForAuto by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroup(label = "ADD CUSTOM DOWNLOAD WEBSITE") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AssistChip(
                        onClick = {
                            name = CustomDownloadSite.PRESET_SAVEFROM_NAME
                            url = CustomDownloadSite.PRESET_SAVEFROM_URL
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Fill SaveFrom Example") },
                        modifier = Modifier.testTag("settings_dl_site_savefrom_btn"),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Display name") },
                        placeholder = { Text("e.g. SaveFrom") },
                        modifier = Modifier.fillMaxWidth().testTag("settings_dl_site_name"),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        singleLine = true,
                        label = { Text("Website URL ({url} or {id})") },
                        placeholder = { Text("https://en1.savefrom.net/...#url={url}") },
                        modifier = Modifier.fillMaxWidth().testTag("settings_dl_site_url"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Show in 3-dot video menu", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = useForManual,
                            onCheckedChange = { useForManual = it },
                            modifier = Modifier.testTag("settings_dl_site_manual_switch"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Try during auto-download", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = useForAuto,
                            onCheckedChange = { useForAuto = it },
                            modifier = Modifier.testTag("settings_dl_site_auto_switch"),
                        )
                    }
                    Text(
                        text = "Use {url} for the encoded video link or {id} for the video ID. File downloads started on any added website are handled by AloneTube. JS-only sites like SaveFrom may need a tap inside the browser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            onAdd(name, url, useForManual, useForAuto)
                            name = ""
                            url = ""
                        },
                        enabled = url.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("settings_dl_site_add_btn"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Website")
                    }
                }
            }
        }

        if (sites.isNotEmpty()) {
            item {
                SettingsGroup(label = "SAVED WEBSITES (${sites.size})") {
                    sites.forEachIndexed { idx, site ->
                        if (idx > 0) SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(site) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("settings_dl_site_row_${site.id}"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconBadge(Icons.Filled.Language)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(site.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        site.urlTemplate,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemove(site.id) },
                                    modifier = Modifier.testTag("settings_dl_site_remove_${site.id}"),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove ${site.name}")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = site.useForManual,
                                    onClick = { onUpdateFlags(site.id, !site.useForManual, site.useForAuto) },
                                    label = { Text("Manual Menu") },
                                    modifier = Modifier.testTag("settings_dl_site_manual_${site.id}"),
                                )
                                FilterChip(
                                    selected = site.useForAuto,
                                    onClick = { onUpdateFlags(site.id, site.useForManual, !site.useForAuto) },
                                    label = { Text("Auto Fallback") },
                                    modifier = Modifier.testTag("settings_dl_site_auto_${site.id}"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportExportSubPage(
    rssChannelCount: Int,
    keywordCount: Int,
    onExportBackup: (android.net.Uri) -> Unit,
    onImportBackup: (android.net.Uri) -> Unit,
) {
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportBackup(uri) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroup(label = "BACKUP & RESTORE") {
                SettingsNavRow(
                    icon = Icons.Filled.FileUpload,
                    title = "Export backup (.json)",
                    subtitle = "$rssChannelCount RSS channels, $keywordCount blocklist terms & preferences",
                    onClick = { exportLauncher.launch("alonetube-backup.json") },
                    testTag = "backup_export_btn",
                )
                SettingsDivider()
                SettingsNavRow(
                    icon = Icons.Filled.FileDownload,
                    title = "Import backup (.json)",
                    subtitle = "Restore saved feeds, toolbar setup & custom CSS",
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    testTag = "backup_import_btn",
                )
            }
        }
    }
}

@Composable
private fun AboutSubPage(onClearHistory: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val supportEmail = stringResource(R.string.support_email)
    val supportSubject = stringResource(R.string.support_email_subject)
    val disclaimerText = stringResource(R.string.app_disclaimer)
    var copiedFeedback by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroup(label = "APP INFO") {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("AloneTube v1.0", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Fast ad-free YouTube & YouTube Music player with background play, Picture-in-Picture controls, play-time touch lock, max quality up to 8K, offline downloads, RSS subscriptions, Media3 ExoPlayer, sequential WebSeed torrent streaming, safe .sfplugin support, and Keystore-encrypted multi-account management.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            SettingsGroup(label = "DISCLAIMER") {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = disclaimerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            SettingsGroup(label = "SUPPORT") {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconBadge(Icons.Filled.Email)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Support Email", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = supportEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
                                    data = android.net.Uri.parse("mailto:$supportEmail")
                                    putExtra(android.content.Intent.EXTRA_SUBJECT, supportSubject)
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    clipboard.setText(AnnotatedString(supportEmail))
                                    copiedFeedback = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("about_email_support_btn"),
                        ) {
                            Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Email Us", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(supportEmail))
                                copiedFeedback = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("about_copy_email_btn"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (copiedFeedback) "Copied!" else "Copy Email", maxLines = 1)
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onClearHistory,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("about_clear_history"),
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear Playback History")
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    label: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp, end = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}

@Composable
private fun IconBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
