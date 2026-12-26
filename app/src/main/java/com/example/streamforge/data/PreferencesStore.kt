package com.example.streamforge.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.streamforge.model.AppFocusMode
import com.example.streamforge.model.AppPreferences
import com.example.streamforge.model.CustomDownloadSite
import com.example.streamforge.model.DEFAULT_TOOLBAR_BUTTONS
import com.example.streamforge.model.DownloadQuality
import com.example.streamforge.model.HistoryEntry
import com.example.streamforge.model.RssChannel
import com.example.streamforge.model.SourceType
import com.example.streamforge.model.StorageMode
import com.example.streamforge.model.ToolbarAction
import com.example.streamforge.model.ToolbarPosition
import com.example.streamforge.model.VideoQualityCap
import com.example.streamforge.net.RssFeedClient
import com.example.streamforge.net.SourceDetector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.streamForgeDataStore by preferencesDataStore(name = "streamforge_prefs")

class PreferencesStore(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val SPONSOR_SKIP = booleanPreferencesKey("sponsor_skip")
        val PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        val PIP_SEEK_SECONDS = intPreferencesKey("pip_seek_seconds")
        val ADBLOCK_ENABLED = booleanPreferencesKey("adblock_enabled")
        val HTML_STRIP_ENABLED = booleanPreferencesKey("html_strip_enabled")
        val BACKGROUND_PLAY = booleanPreferencesKey("background_play")
        val USE_EXTERNAL_PLAYER = booleanPreferencesKey("use_external_player")
        val BLOCK_SHORTS = booleanPreferencesKey("block_shorts")
        val HIDE_SHORTS_NAVBAR = booleanPreferencesKey("hide_shorts_navbar")
        val HIDE_HOME_FEED = booleanPreferencesKey("hide_home_feed")
        val HIDE_RELATED = booleanPreferencesKey("hide_related")
        val HIDE_END_SCREENS = booleanPreferencesKey("hide_end_screens")
        val HIDE_MIX_PLAYLIST = booleanPreferencesKey("hide_mix_playlist")
        val HIDE_COMMUNITY_POSTS = booleanPreferencesKey("hide_community_posts")
        val HIDE_ASK_AI = booleanPreferencesKey("hide_ask_ai")
        val HIDE_COMMENTS = booleanPreferencesKey("hide_comments")
        val DISABLE_AUTOPLAY = booleanPreferencesKey("disable_autoplay")
        val DESKTOP_SITE = booleanPreferencesKey("desktop_site")
        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val AUTO_OFFLINE_DOWNLOAD = booleanPreferencesKey("auto_offline_download")
        val AUTO_DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("auto_download_wifi_only")
        val AUTO_DOWNLOAD_VIDEOS = booleanPreferencesKey("auto_download_videos")
        val AUTO_DOWNLOAD_SHORTS = booleanPreferencesKey("auto_download_shorts")
        val AUTO_DOWNLOAD_QUALITY = stringPreferencesKey("auto_download_quality")
        val AUTO_DOWNLOAD_STORAGE_MODE = stringPreferencesKey("auto_download_storage_mode")
        val SMART_STORAGE_LIMIT_MB = intPreferencesKey("smart_storage_limit_mb")
        val CUSTOM_DOWNLOAD_FOLDER_URI = stringPreferencesKey("custom_download_folder_uri")
        val CUSTOM_DOWNLOAD_FOLDER_LABEL = stringPreferencesKey("custom_download_folder_label")
        val FILE_NAME_TEMPLATE = stringPreferencesKey("file_name_template")
        val AUTO_DOWNLOAD_SUBTITLES = booleanPreferencesKey("auto_download_subtitles")
        val PREFERRED_MAX_QUALITY = stringPreferencesKey("preferred_max_quality")
        val FOCUS_MODE = stringPreferencesKey("focus_mode")
        val SELECTED_CATEGORY = stringPreferencesKey("selected_category")
        val TEXT_ZOOM = intPreferencesKey("text_zoom")
        val TOOLBAR_POSITION = stringPreferencesKey("toolbar_position")
        val TOOLBAR_BUTTONS_JSON = stringPreferencesKey("toolbar_buttons_json")
        val BLOCKED_KEYWORDS_JSON = stringPreferencesKey("blocked_keywords_json")
        val CUSTOM_CSS = stringPreferencesKey("custom_css")
        val HISTORY_JSON = stringPreferencesKey("history_json")
        val RSS_CHANNELS_JSON = stringPreferencesKey("rss_channels_json")
        val DOWNLOAD_SITES_JSON = stringPreferencesKey("download_sites_json")
    }

    val preferences: Flow<AppPreferences> = context.streamForgeDataStore.data.map { prefs ->
        AppPreferences(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            sponsorSkipEnabled = prefs[Keys.SPONSOR_SKIP] ?: true,
            pipEnabled = prefs[Keys.PIP_ENABLED] ?: true,
            pipSeekSeconds = (prefs[Keys.PIP_SEEK_SECONDS] ?: 10).let { if (it in listOf(5, 10, 15)) it else 10 },
            adBlockEnabled = prefs[Keys.ADBLOCK_ENABLED] ?: true,
            htmlStripEnabled = prefs[Keys.HTML_STRIP_ENABLED] ?: true,
            backgroundPlayEnabled = prefs[Keys.BACKGROUND_PLAY] ?: true,
            useExternalPlayer = prefs[Keys.USE_EXTERNAL_PLAYER] ?: true,
            blockShortsEnabled = prefs[Keys.BLOCK_SHORTS] ?: true,
            hideShortsNavbar = prefs[Keys.HIDE_SHORTS_NAVBAR] ?: false,
            hideHomeFeed = prefs[Keys.HIDE_HOME_FEED] ?: false,
            hideRelatedVideos = prefs[Keys.HIDE_RELATED] ?: false,
            hideEndScreens = prefs[Keys.HIDE_END_SCREENS] ?: true,
            hideMixPlaylist = prefs[Keys.HIDE_MIX_PLAYLIST] ?: false,
            hideCommunityPosts = prefs[Keys.HIDE_COMMUNITY_POSTS] ?: true,
            hideAskAiButton = prefs[Keys.HIDE_ASK_AI] ?: false,
            hideCommentsEnabled = prefs[Keys.HIDE_COMMENTS] ?: false,
            disableAutoplay = prefs[Keys.DISABLE_AUTOPLAY] ?: true,
            desktopSite = prefs[Keys.DESKTOP_SITE] ?: false,
            offlineModeEnabled = prefs[Keys.OFFLINE_MODE] ?: false,
            autoOfflineDownloadEnabled = prefs[Keys.AUTO_OFFLINE_DOWNLOAD] ?: false,
            autoDownloadWifiOnly = prefs[Keys.AUTO_DOWNLOAD_WIFI_ONLY] ?: false,
            autoDownloadVideos = prefs[Keys.AUTO_DOWNLOAD_VIDEOS] ?: true,
            autoDownloadShorts = prefs[Keys.AUTO_DOWNLOAD_SHORTS] ?: true,
            autoDownloadQuality = runCatching {
                DownloadQuality.valueOf(prefs[Keys.AUTO_DOWNLOAD_QUALITY] ?: DownloadQuality.HD720.name)
            }.getOrDefault(DownloadQuality.HD720),
            autoDownloadStorageMode = runCatching {
                StorageMode.valueOf(prefs[Keys.AUTO_DOWNLOAD_STORAGE_MODE] ?: StorageMode.SMART.name)
            }.getOrDefault(StorageMode.SMART),
            smartStorageLimitMb = prefs[Keys.SMART_STORAGE_LIMIT_MB] ?: 1024,
            customDownloadFolderUri = prefs[Keys.CUSTOM_DOWNLOAD_FOLDER_URI]?.takeIf { it.isNotBlank() },
            customDownloadFolderLabel = prefs[Keys.CUSTOM_DOWNLOAD_FOLDER_LABEL]?.takeIf { it.isNotBlank() } ?: "App Storage",
            fileNameTemplate = prefs[Keys.FILE_NAME_TEMPLATE]?.takeIf { it.isNotBlank() } ?: "\$title",
            autoDownloadSubtitles = prefs[Keys.AUTO_DOWNLOAD_SUBTITLES] ?: false,
            preferredMaxQuality = runCatching {
                VideoQualityCap.valueOf(prefs[Keys.PREFERRED_MAX_QUALITY] ?: VideoQualityCap.UHD8K.name)
            }.getOrDefault(VideoQualityCap.UHD8K),
            focusMode = runCatching {
                AppFocusMode.valueOf(prefs[Keys.FOCUS_MODE] ?: AppFocusMode.STANDARD.name)
            }.getOrDefault(AppFocusMode.STANDARD),
            selectedCategory = prefs[Keys.SELECTED_CATEGORY]?.takeIf { it.isNotBlank() } ?: "all",
            textZoomPercent = (prefs[Keys.TEXT_ZOOM] ?: 100).coerceIn(75, 150),
            toolbarPosition = runCatching {
                ToolbarPosition.valueOf(prefs[Keys.TOOLBAR_POSITION] ?: ToolbarPosition.BOTTOM.name)
            }.getOrDefault(ToolbarPosition.BOTTOM),
            toolbarButtons = decodeToolbarButtons(prefs[Keys.TOOLBAR_BUTTONS_JSON]),
            blockedKeywords = decodeStringList(prefs[Keys.BLOCKED_KEYWORDS_JSON]),
            customCss = prefs[Keys.CUSTOM_CSS].orEmpty(),
        )
    }

    val rssChannels: Flow<List<RssChannel>> = context.streamForgeDataStore.data.map { prefs ->
        decodeChannels(prefs[Keys.RSS_CHANNELS_JSON])
    }

    val customDownloadSites: Flow<List<CustomDownloadSite>> = context.streamForgeDataStore.data.map { prefs ->
        decodeDownloadSites(prefs[Keys.DOWNLOAD_SITES_JSON])
    }

    val history: Flow<List<HistoryEntry>> = context.streamForgeDataStore.data.map { prefs ->
        val raw = prefs[Keys.HISTORY_JSON] ?: return@map emptyList()
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        HistoryEntry(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            url = o.optString("url"),
                            sourceType = runCatching {
                                SourceType.valueOf(o.optString("sourceType"))
                            }.getOrDefault(SourceType.DIRECT_HTTP),
                            subtitle = o.optString("subtitle"),
                            artworkUrl = o.optString("artworkUrl"),
                            timestampMs = o.optLong("timestampMs", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setSponsorSkip(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.SPONSOR_SKIP] = enabled }
    }

    suspend fun setPipEnabled(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.PIP_ENABLED] = enabled }
    }

    suspend fun setPipSeekSeconds(seconds: Int) {
        val valid = if (seconds in listOf(5, 10, 15)) seconds else 10
        context.streamForgeDataStore.edit { it[Keys.PIP_SEEK_SECONDS] = valid }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.ADBLOCK_ENABLED] = enabled }
    }

    suspend fun setHtmlStripEnabled(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HTML_STRIP_ENABLED] = enabled }
    }

    suspend fun setBackgroundPlay(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.BACKGROUND_PLAY] = enabled }
    }

    suspend fun setUseExternalPlayer(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.USE_EXTERNAL_PLAYER] = enabled }
    }

    suspend fun setBlockShorts(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.BLOCK_SHORTS] = enabled }
    }

    suspend fun setHideShortsNavbar(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_SHORTS_NAVBAR] = enabled }
    }

    suspend fun setHideHomeFeed(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_HOME_FEED] = enabled }
    }

    suspend fun setHideRelatedVideos(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_RELATED] = enabled }
    }

    suspend fun setHideEndScreens(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_END_SCREENS] = enabled }
    }

    suspend fun setHideMixPlaylist(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_MIX_PLAYLIST] = enabled }
    }

    suspend fun setHideCommunityPosts(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_COMMUNITY_POSTS] = enabled }
    }

    suspend fun setHideAskAiButton(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_ASK_AI] = enabled }
    }

    suspend fun setHideComments(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.HIDE_COMMENTS] = enabled }
    }

    suspend fun setDisableAutoplay(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.DISABLE_AUTOPLAY] = enabled }
    }

    suspend fun setDesktopSite(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.DESKTOP_SITE] = enabled }
    }

    suspend fun setOfflineMode(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.OFFLINE_MODE] = enabled }
    }

    suspend fun setAutoOfflineDownload(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_OFFLINE_DOWNLOAD] = enabled }
    }

    suspend fun setAutoDownloadWifiOnly(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_DOWNLOAD_WIFI_ONLY] = enabled }
    }

    suspend fun setAutoDownloadVideos(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_DOWNLOAD_VIDEOS] = enabled }
    }

    suspend fun setAutoDownloadShorts(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_DOWNLOAD_SHORTS] = enabled }
    }

    suspend fun setAutoDownloadQuality(quality: DownloadQuality) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_DOWNLOAD_QUALITY] = quality.name }
    }

    suspend fun setAutoDownloadStorageMode(mode: StorageMode) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_DOWNLOAD_STORAGE_MODE] = mode.name }
    }

    suspend fun setSmartStorageLimitMb(limitMb: Int) {
        context.streamForgeDataStore.edit { it[Keys.SMART_STORAGE_LIMIT_MB] = limitMb.coerceAtLeast(0) }
    }

    suspend fun setCustomDownloadFolder(uri: String?, label: String) {
        context.streamForgeDataStore.edit {
            it[Keys.CUSTOM_DOWNLOAD_FOLDER_URI] = uri.orEmpty()
            it[Keys.CUSTOM_DOWNLOAD_FOLDER_LABEL] = label.ifBlank { "Custom Folder" }
        }
    }

    suspend fun setFileNameTemplate(template: String) {
        val clean = template.trim().take(120).ifEmpty { "\$title" }
        context.streamForgeDataStore.edit { it[Keys.FILE_NAME_TEMPLATE] = clean }
    }

    suspend fun setAutoDownloadSubtitles(enabled: Boolean) {
        context.streamForgeDataStore.edit { it[Keys.AUTO_DOWNLOAD_SUBTITLES] = enabled }
    }

    suspend fun setPreferredMaxQuality(quality: VideoQualityCap) {
        context.streamForgeDataStore.edit { it[Keys.PREFERRED_MAX_QUALITY] = quality.name }
    }

    suspend fun setFocusMode(mode: AppFocusMode) {
        context.streamForgeDataStore.edit { it[Keys.FOCUS_MODE] = mode.name }
    }

    suspend fun setSelectedCategory(categoryId: String) {
        context.streamForgeDataStore.edit { it[Keys.SELECTED_CATEGORY] = categoryId.ifBlank { "all" } }
    }

    suspend fun setTextZoom(percent: Int) {
        context.streamForgeDataStore.edit { it[Keys.TEXT_ZOOM] = percent.coerceIn(75, 150) }
    }

    suspend fun setToolbarPosition(position: ToolbarPosition) {
        context.streamForgeDataStore.edit { it[Keys.TOOLBAR_POSITION] = position.name }
    }

    suspend fun setToolbarButtons(buttons: List<ToolbarAction>) {
        val arr = JSONArray()
        buttons.distinct().forEach { arr.put(it.name) }
        context.streamForgeDataStore.edit { it[Keys.TOOLBAR_BUTTONS_JSON] = arr.toString() }
    }

    suspend fun addBlockedKeyword(keyword: String): Boolean {
        val cleaned = keyword.trim().take(80)
        if (cleaned.isEmpty()) return false
        var added = false
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeStringList(prefs[Keys.BLOCKED_KEYWORDS_JSON])
            if (current.none { it.equals(cleaned, ignoreCase = true) }) {
                val arr = JSONArray()
                (listOf(cleaned) + current).take(100).forEach { arr.put(it) }
                prefs[Keys.BLOCKED_KEYWORDS_JSON] = arr.toString()
                added = true
            }
        }
        return added
    }

    suspend fun removeBlockedKeyword(keyword: String) {
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeStringList(prefs[Keys.BLOCKED_KEYWORDS_JSON])
            val arr = JSONArray()
            current.filterNot { it.equals(keyword, ignoreCase = true) }.forEach { arr.put(it) }
            prefs[Keys.BLOCKED_KEYWORDS_JSON] = arr.toString()
        }
    }

    suspend fun setCustomCss(css: String) {
        context.streamForgeDataStore.edit { it[Keys.CUSTOM_CSS] = css.take(8000) }
    }

    suspend fun addRssChannel(channel: RssChannel) {
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeChannels(prefs[Keys.RSS_CHANNELS_JSON])
            val updated = (listOf(channel) + current.filterNot { it.channelId == channel.channelId })
            prefs[Keys.RSS_CHANNELS_JSON] = encodeChannels(updated)
        }
    }

    suspend fun removeRssChannel(channelId: String) {
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeChannels(prefs[Keys.RSS_CHANNELS_JSON])
            val updated = current.filterNot { it.channelId == channelId }
            prefs[Keys.RSS_CHANNELS_JSON] = encodeChannels(updated)
        }
    }

    suspend fun addCustomDownloadSite(site: CustomDownloadSite) {
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeDownloadSites(prefs[Keys.DOWNLOAD_SITES_JSON])
            val updated = (listOf(site) + current.filterNot { it.urlTemplate.equals(site.urlTemplate, ignoreCase = true) }).take(25)
            prefs[Keys.DOWNLOAD_SITES_JSON] = encodeDownloadSites(updated)
        }
    }

    suspend fun removeCustomDownloadSite(id: String) {
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeDownloadSites(prefs[Keys.DOWNLOAD_SITES_JSON])
            val updated = current.filterNot { it.id == id }
            prefs[Keys.DOWNLOAD_SITES_JSON] = encodeDownloadSites(updated)
        }
    }

    suspend fun updateCustomDownloadSiteFlags(
        id: String,
        useForManual: Boolean,
        useForAuto: Boolean,
    ) {
        context.streamForgeDataStore.edit { prefs ->
            val current = decodeDownloadSites(prefs[Keys.DOWNLOAD_SITES_JSON])
            val updated = current.map { site ->
                if (site.id == id) site.copy(useForManual = useForManual, useForAuto = useForAuto) else site
            }
            prefs[Keys.DOWNLOAD_SITES_JSON] = encodeDownloadSites(updated)
        }
    }

    suspend fun exportBackupJson(): String {
        val p = preferences.first()
        val channels = rssChannels.first()
        val sites = customDownloadSites.first()
        val root = JSONObject()
            .put("version", 2)
            .put("app", "AloneTube")
            .put("darkTheme", p.darkTheme)
            .put("sponsorSkipEnabled", p.sponsorSkipEnabled)
            .put("adBlockEnabled", p.adBlockEnabled)
            .put("blockShortsEnabled", p.blockShortsEnabled)
            .put("hideShortsNavbar", p.hideShortsNavbar)
            .put("hideHomeFeed", p.hideHomeFeed)
            .put("hideRelatedVideos", p.hideRelatedVideos)
            .put("hideEndScreens", p.hideEndScreens)
            .put("hideMixPlaylist", p.hideMixPlaylist)
            .put("hideCommunityPosts", p.hideCommunityPosts)
            .put("hideAskAiButton", p.hideAskAiButton)
            .put("hideCommentsEnabled", p.hideCommentsEnabled)
            .put("disableAutoplay", p.disableAutoplay)
            .put("backgroundPlayEnabled", p.backgroundPlayEnabled)
            .put("useExternalPlayer", p.useExternalPlayer)
            .put("pipEnabled", p.pipEnabled)
            .put("pipSeekSeconds", p.pipSeekSeconds)
            .put("offlineModeEnabled", p.offlineModeEnabled)
            .put("autoOfflineDownloadEnabled", p.autoOfflineDownloadEnabled)
            .put("autoDownloadWifiOnly", p.autoDownloadWifiOnly)
            .put("autoDownloadVideos", p.autoDownloadVideos)
            .put("autoDownloadShorts", p.autoDownloadShorts)
            .put("autoDownloadQuality", p.autoDownloadQuality.name)
            .put("autoDownloadStorageMode", p.autoDownloadStorageMode.name)
            .put("smartStorageLimitMb", p.smartStorageLimitMb)
            .put("preferredMaxQuality", p.preferredMaxQuality.name)
            .put("focusMode", p.focusMode.name)
            .put("selectedCategory", p.selectedCategory)
            .put("desktopSite", p.desktopSite)
            .put("textZoomPercent", p.textZoomPercent)
            .put("toolbarPosition", p.toolbarPosition.name)
            .put("customCss", p.customCss)
            .put("toolbarButtons", JSONArray().apply { p.toolbarButtons.forEach { put(it.name) } })
            .put("blockedKeywords", JSONArray().apply { p.blockedKeywords.forEach { put(it) } })
            .put("rssChannels", JSONArray(encodeChannels(channels)))
            .put("customDownloadSites", JSONArray(encodeDownloadSites(sites)))
        return root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): Result<String> = runCatching {
        require(rawJson.length <= 512_000) { "Backup file is too large (max 512 KB)" }
        val o = JSONObject(rawJson)
        var channelCount = 0
        var keywordCount = 0
        context.streamForgeDataStore.edit { prefs ->
            if (o.has("darkTheme")) prefs[Keys.DARK_THEME] = o.optBoolean("darkTheme", true)
            if (o.has("sponsorSkipEnabled")) prefs[Keys.SPONSOR_SKIP] = o.optBoolean("sponsorSkipEnabled", true)
            if (o.has("adBlockEnabled")) prefs[Keys.ADBLOCK_ENABLED] = o.optBoolean("adBlockEnabled", true)
            if (o.has("blockShortsEnabled")) prefs[Keys.BLOCK_SHORTS] = o.optBoolean("blockShortsEnabled", true)
            if (o.has("hideShortsNavbar")) prefs[Keys.HIDE_SHORTS_NAVBAR] = o.optBoolean("hideShortsNavbar", false)
            if (o.has("hideHomeFeed")) prefs[Keys.HIDE_HOME_FEED] = o.optBoolean("hideHomeFeed", false)
            if (o.has("hideRelatedVideos")) prefs[Keys.HIDE_RELATED] = o.optBoolean("hideRelatedVideos", false)
            if (o.has("hideEndScreens")) prefs[Keys.HIDE_END_SCREENS] = o.optBoolean("hideEndScreens", true)
            if (o.has("hideMixPlaylist")) prefs[Keys.HIDE_MIX_PLAYLIST] = o.optBoolean("hideMixPlaylist", false)
            if (o.has("hideCommunityPosts")) prefs[Keys.HIDE_COMMUNITY_POSTS] = o.optBoolean("hideCommunityPosts", true)
            if (o.has("hideAskAiButton")) prefs[Keys.HIDE_ASK_AI] = o.optBoolean("hideAskAiButton", false)
            if (o.has("hideCommentsEnabled")) prefs[Keys.HIDE_COMMENTS] = o.optBoolean("hideCommentsEnabled", false)
            if (o.has("disableAutoplay")) prefs[Keys.DISABLE_AUTOPLAY] = o.optBoolean("disableAutoplay", true)
            if (o.has("backgroundPlayEnabled")) prefs[Keys.BACKGROUND_PLAY] = o.optBoolean("backgroundPlayEnabled", true)
            if (o.has("useExternalPlayer")) prefs[Keys.USE_EXTERNAL_PLAYER] = o.optBoolean("useExternalPlayer", true)
            if (o.has("pipEnabled")) prefs[Keys.PIP_ENABLED] = o.optBoolean("pipEnabled", true)
            if (o.has("pipSeekSeconds")) {
                val v = o.optInt("pipSeekSeconds", 10)
                prefs[Keys.PIP_SEEK_SECONDS] = if (v in listOf(5, 10, 15)) v else 10
            }
            if (o.has("offlineModeEnabled")) prefs[Keys.OFFLINE_MODE] = o.optBoolean("offlineModeEnabled", false)
            if (o.has("autoOfflineDownloadEnabled")) prefs[Keys.AUTO_OFFLINE_DOWNLOAD] = o.optBoolean("autoOfflineDownloadEnabled", false)
            if (o.has("autoDownloadWifiOnly")) prefs[Keys.AUTO_DOWNLOAD_WIFI_ONLY] = o.optBoolean("autoDownloadWifiOnly", false)
            if (o.has("autoDownloadVideos")) prefs[Keys.AUTO_DOWNLOAD_VIDEOS] = o.optBoolean("autoDownloadVideos", true)
            if (o.has("autoDownloadShorts")) prefs[Keys.AUTO_DOWNLOAD_SHORTS] = o.optBoolean("autoDownloadShorts", true)
            if (o.has("autoDownloadQuality")) {
                runCatching { DownloadQuality.valueOf(o.getString("autoDownloadQuality")) }
                    .getOrNull()?.let { prefs[Keys.AUTO_DOWNLOAD_QUALITY] = it.name }
            }
            if (o.has("autoDownloadStorageMode")) {
                runCatching { StorageMode.valueOf(o.getString("autoDownloadStorageMode")) }
                    .getOrNull()?.let { prefs[Keys.AUTO_DOWNLOAD_STORAGE_MODE] = it.name }
            }
            if (o.has("smartStorageLimitMb")) {
                prefs[Keys.SMART_STORAGE_LIMIT_MB] = o.optInt("smartStorageLimitMb", 1024).coerceAtLeast(0)
            }
            if (o.has("preferredMaxQuality")) {
                runCatching { VideoQualityCap.valueOf(o.getString("preferredMaxQuality")) }
                    .getOrNull()?.let { prefs[Keys.PREFERRED_MAX_QUALITY] = it.name }
            }
            if (o.has("focusMode")) {
                runCatching { AppFocusMode.valueOf(o.getString("focusMode")) }
                    .getOrNull()?.let { prefs[Keys.FOCUS_MODE] = it.name }
            }
            if (o.has("selectedCategory")) {
                prefs[Keys.SELECTED_CATEGORY] = o.optString("selectedCategory", "all").ifBlank { "all" }
            }
            if (o.has("desktopSite")) prefs[Keys.DESKTOP_SITE] = o.optBoolean("desktopSite", false)
            if (o.has("textZoomPercent")) prefs[Keys.TEXT_ZOOM] = o.optInt("textZoomPercent", 100).coerceIn(75, 150)
            if (o.has("toolbarPosition")) {
                runCatching { ToolbarPosition.valueOf(o.getString("toolbarPosition")) }
                    .getOrNull()?.let { prefs[Keys.TOOLBAR_POSITION] = it.name }
            }
            if (o.has("customCss")) prefs[Keys.CUSTOM_CSS] = o.optString("customCss", "").take(8000)

            o.optJSONArray("toolbarButtons")?.let { arr ->
                val valid = buildList {
                    for (i in 0 until arr.length()) {
                        runCatching { ToolbarAction.valueOf(arr.getString(i)) }.getOrNull()?.let { add(it) }
                    }
                }.distinct()
                if (valid.isNotEmpty()) {
                    prefs[Keys.TOOLBAR_BUTTONS_JSON] = JSONArray().apply { valid.forEach { put(it.name) } }.toString()
                }
            }

            o.optJSONArray("blockedKeywords")?.let { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val kw = arr.optString(i).trim().take(80)
                        if (kw.isNotEmpty()) add(kw)
                    }
                }.distinct().take(100)
                keywordCount = list.size
                prefs[Keys.BLOCKED_KEYWORDS_JSON] = JSONArray().apply { list.forEach { put(it) } }.toString()
            }

            o.optJSONArray("rssChannels")?.let { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        val feedUrl = c.optString("feedUrl")
                        if (!SourceDetector.isSafeWebUrl(feedUrl)) continue
                        add(
                            RssChannel(
                                id = c.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                                name = c.optString("name", "Channel").take(60),
                                channelId = c.optString("channelId").take(64),
                                feedUrl = feedUrl,
                                addedAtMs = c.optLong("addedAtMs", System.currentTimeMillis()),
                            ),
                        )
                    }
                }.take(50)
                channelCount = list.size
                prefs[Keys.RSS_CHANNELS_JSON] = encodeChannels(list)
            }

            o.optJSONArray("customDownloadSites")?.let { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optJSONObject(i) ?: continue
                        val urlTemplate = s.optString("urlTemplate").trim()
                        val testUrl = urlTemplate
                            .replace("{url}", "https://example.com")
                            .replace("{id}", "dQw4w9WgXcQ")
                        if (!SourceDetector.isSafeWebUrl(testUrl)) continue
                        add(
                            CustomDownloadSite(
                                id = s.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                                name = s.optString("name", "Download Site").take(40),
                                urlTemplate = urlTemplate.take(300),
                                addedAtMs = s.optLong("addedAtMs", System.currentTimeMillis()),
                                useForManual = s.optBoolean("useForManual", true),
                                useForAuto = s.optBoolean("useForAuto", false),
                            ),
                        )
                    }
                }.take(25)
                prefs[Keys.DOWNLOAD_SITES_JSON] = encodeDownloadSites(list)
            }
        }
        "Imported backup ($channelCount channels, $keywordCount blocklist terms)"
    }

    suspend fun recordHistory(entry: HistoryEntry) {
        context.streamForgeDataStore.edit { prefs ->
            val current = runCatching {
                JSONArray(prefs[Keys.HISTORY_JSON] ?: "[]")
            }.getOrDefault(JSONArray())
            val updated = JSONArray()
            updated.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("title", entry.title)
                    .put("url", entry.url)
                    .put("sourceType", entry.sourceType.name)
                    .put("subtitle", entry.subtitle)
                    .put("artworkUrl", entry.artworkUrl)
                    .put("timestampMs", entry.timestampMs),
            )
            for (i in 0 until current.length()) {
                val existing = current.optJSONObject(i) ?: continue
                if (existing.optString("url") != entry.url && updated.length() < 20) {
                    updated.put(existing)
                }
            }
            prefs[Keys.HISTORY_JSON] = updated.toString()
        }
    }

    suspend fun clearHistory() {
        context.streamForgeDataStore.edit { it[Keys.HISTORY_JSON] = "[]" }
    }

    private fun decodeToolbarButtons(raw: String?): List<ToolbarAction> {
        if (raw.isNullOrBlank()) return DEFAULT_TOOLBAR_BUTTONS
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    runCatching { ToolbarAction.valueOf(arr.getString(i)) }.getOrNull()?.let { add(it) }
                }
            }.distinct().ifEmpty { DEFAULT_TOOLBAR_BUTTONS }
        }.getOrDefault(DEFAULT_TOOLBAR_BUTTONS)
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeChannels(raw: String?): List<RssChannel> {
        if (raw == null) return RssFeedClient.starterChannels
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        RssChannel(
                            id = o.getString("id"),
                            name = o.optString("name", "Channel"),
                            channelId = o.optString("channelId"),
                            feedUrl = o.getString("feedUrl"),
                            addedAtMs = o.optLong("addedAtMs", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(RssFeedClient.starterChannels)
    }

    private fun encodeChannels(list: List<RssChannel>): String {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("channelId", c.channelId)
                    .put("feedUrl", c.feedUrl)
                    .put("addedAtMs", c.addedAtMs),
            )
        }
        return arr.toString()
    }

    private fun decodeDownloadSites(raw: String?): List<CustomDownloadSite> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tpl = o.optString("urlTemplate").trim()
                    if (tpl.isBlank()) continue
                    add(
                        CustomDownloadSite(
                            id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                            name = o.optString("name", "Download Site"),
                            urlTemplate = tpl,
                            addedAtMs = o.optLong("addedAtMs", 0L),
                            useForManual = o.optBoolean("useForManual", true),
                            useForAuto = o.optBoolean("useForAuto", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeDownloadSites(list: List<CustomDownloadSite>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("urlTemplate", s.urlTemplate)
                    .put("addedAtMs", s.addedAtMs)
                    .put("useForManual", s.useForManual)
                    .put("useForAuto", s.useForAuto),
            )
        }
        return arr.toString()
    }
}
