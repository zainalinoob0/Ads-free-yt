package com.example.streamforge.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.streamforge.model.DownloadItem
import com.example.streamforge.model.DownloadScheme
import com.example.streamforge.model.DownloadStatus
import com.example.streamforge.net.SourceDetector
import com.example.streamforge.plugins.PluginLoader
import com.example.streamforge.torrent.TorrentEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Resumable download manager supporting three schemes:
 * - http(s):// — OkHttp ranged download with .part + .meta persistence (ETag, offset, totalBytes)
 * - magnet:    — routed into TorrentEngine
 * - plugin://  — resolved via PluginLoader.onDownload()
 */
class DownloadManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val torrentEngine: TorrentEngine,
    private val pluginLoader: PluginLoader,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
    private data class SessionDownloadHeaders(
        val referer: String? = null,
        val cookie: String? = null,
        val authorization: String? = null,
    )

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val sessionHeaders = ConcurrentHashMap<String, SessionDownloadHeaders>()
    private val httpSemaphore = Semaphore(3)

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    @Volatile
    var onAutoDownloadSkipped: ((sourceUrl: String) -> Unit)? = null

    private fun isHttpProblemError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        return message.contains("HTTP 4", ignoreCase = true) ||
            message.contains("HTTP 5", ignoreCase = true) ||
            message.contains("HTTP ", ignoreCase = true)
    }

    companion object {
        const val CHANNEL_ID = "streamforge_downloads"
    }

    init {
        ensureNotificationChannel()
        restorePersistedDownloads()
    }

    fun enqueue(
        rawUrl: String,
        title: String? = null,
        safTreeUri: Uri? = null,
        isShort: Boolean = false,
        isAutoSaved: Boolean = false,
        qualityLabel: String = "",
        sourceUrl: String = "",
        userAgent: String? = null,
        audioUrl: String? = null,
        audioUserAgent: String? = null,
        fallbackMuxedUrl: String? = null,
        thumbnailUrl: String = "",
        channelName: String = "",
        durationSeconds: Long = 0L,
        durationText: String = "",
        refererHeader: String? = null,
        cookieHeader: String? = null,
        authorizationHeader: String? = null,
    ): DownloadItem? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null

        val scheme = when {
            trimmed.startsWith("magnet:", ignoreCase = true) -> DownloadScheme.TORRENT
            trimmed.startsWith("plugin://", ignoreCase = true) -> DownloadScheme.PLUGIN
            SourceDetector.isSafeWebUrl(trimmed) -> DownloadScheme.HTTP
            else -> return null
        }

        val resolvedUrl = when (scheme) {
            DownloadScheme.PLUGIN -> pluginLoader.onDownload(trimmed) ?: trimmed
            DownloadScheme.HTTP -> pluginLoader.onResolve(trimmed)
            DownloadScheme.TORRENT -> trimmed
        }

        val id = UUID.randomUUID().toString()
        val displayTitle = title?.takeIf { it.isNotBlank() } ?: deriveFilename(resolvedUrl, scheme)
        val effectiveUa = userAgent ?: defaultUserAgentFor(resolvedUrl)

        val isAudioFile = qualityLabel.equals("Audio", ignoreCase = true) ||
            displayTitle.lowercase().let {
                it.endsWith(".m4a") || it.endsWith(".mp3") || it.endsWith(".aac") ||
                    it.endsWith(".ogg") || it.endsWith(".opus")
            }
        val categoryFolder = categoryFolderName(isShort = isShort, isAudio = isAudioFile)
        val targetDir = File(downloadsDir, categoryFolder).apply { mkdirs() }
        val item = DownloadItem(
            id = id,
            title = displayTitle,
            url = resolvedUrl,
            scheme = scheme,
            status = DownloadStatus.QUEUED,
            localPath = File(targetDir, sanitizeFileName(displayTitle)).absolutePath,
            safTreeUri = safTreeUri?.toString(),
            isShort = isShort && !isAudioFile,
            isAutoSaved = isAutoSaved,
            qualityLabel = qualityLabel,
            sourceUrl = sourceUrl.ifBlank { trimmed },
            userAgent = effectiveUa,
            audioUrl = audioUrl?.takeIf { it.isNotBlank() },
            audioUserAgent = audioUserAgent?.takeIf { it.isNotBlank() },
            fallbackMuxedUrl = fallbackMuxedUrl?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumbnailUrl.trim(),
            channelName = channelName.trim(),
            durationSeconds = durationSeconds.coerceAtLeast(0L),
            durationText = durationText.trim(),
        )

        _downloads.update { listOf(item) + it }
        if (!refererHeader.isNullOrBlank() || !cookieHeader.isNullOrBlank() || !authorizationHeader.isNullOrBlank()) {
            sessionHeaders[id] = SessionDownloadHeaders(
                referer = refererHeader?.takeIf { it.isNotBlank() },
                cookie = cookieHeader?.takeIf { it.isNotBlank() },
                authorization = authorizationHeader?.takeIf { it.isNotBlank() },
            )
        }
        saveMeta(item)
        if (item.thumbnailUrl.isNotBlank() && SourceDetector.isSafeWebUrl(item.thumbnailUrl)) {
            cacheThumbnailAsync(item.id, item.thumbnailUrl)
        }

        when (scheme) {
            DownloadScheme.TORRENT -> {
                val added = torrentEngine.addMagnet(resolvedUrl)
                updateItem(id) {
                    it.copy(
                        status = if (added != null) DownloadStatus.DOWNLOADING else DownloadStatus.FAILED,
                        errorMessage = if (added == null) "Invalid magnet link" else null,
                    )
                }
            }
            DownloadScheme.PLUGIN -> {
                if (SourceDetector.isSafeWebUrl(resolvedUrl)) {
                    startHttpDownload(item)
                } else if (resolvedUrl.startsWith("magnet:", ignoreCase = true)) {
                    torrentEngine.addMagnet(resolvedUrl)
                    updateItem(id) { it.copy(status = DownloadStatus.DOWNLOADING) }
                } else {
                    updateItem(id) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            errorMessage = "No active plugin handles this plugin:// scheme",
                        )
                    }
                }
            }
            DownloadScheme.HTTP -> startHttpDownload(item)
        }
        return item
    }

    fun pause(id: String) {
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        updateItem(id) { it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L) }
        syncForegroundService()
    }

    fun resume(id: String) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        if (item.scheme == DownloadScheme.HTTP || SourceDetector.isSafeWebUrl(item.url)) {
            startHttpDownload(item)
        }
    }

    fun cancelAndRemove(id: String) {
        activeJobs[id]?.cancel()
        activeJobs.remove(id)
        val item = _downloads.value.firstOrNull { it.id == id }
        if (item != null) {
            partFileFor(item).delete()
            audioPartFileFor(item).delete()
            metaFileFor(item).delete()
            thumbFileFor(item).delete()
            if (item.localThumbPath.isNotBlank()) File(item.localThumbPath).delete()
            if (item.localPath.isNotBlank()) File(item.localPath).delete()
        }
        _downloads.update { list -> list.filterNot { it.id == id } }
        syncForegroundService()
    }

    fun getDownloadsDirectory(): File = downloadsDir

    fun hasDownloadMatching(token: String): Boolean {
        if (token.isBlank()) return false
        return _downloads.value.any {
            it.status != DownloadStatus.FAILED &&
                it.status != DownloadStatus.CANCELED &&
                (
                    it.url.contains(token, ignoreCase = true) ||
                        it.title.contains(token, ignoreCase = true) ||
                        it.sourceUrl.contains(token, ignoreCase = true)
                    )
        }
    }

    fun registerCompletedLocalFile(file: File, title: String): DownloadItem {
        val id = UUID.randomUUID().toString()
        val item = DownloadItem(
            id = id,
            title = title,
            url = "file://${file.absolutePath}",
            scheme = DownloadScheme.HTTP,
            status = DownloadStatus.COMPLETED,
            downloadedBytes = file.length(),
            totalBytes = file.length(),
            localPath = file.absolutePath,
            supportsResume = false,
        )
        _downloads.update { listOf(item) + it }
        saveMeta(item)
        postNotification(item)
        return item
    }

    fun updateUrlAndResume(id: String, newUrl: String, newUserAgent: String?, qualityLabel: String = "") {
        val updated = updateAndGet(id) {
            it.copy(
                url = newUrl,
                userAgent = newUserAgent ?: defaultUserAgentFor(newUrl),
                qualityLabel = qualityLabel.ifBlank { it.qualityLabel },
                errorMessage = null,
                status = DownloadStatus.QUEUED,
            )
        } ?: return
        partFileFor(updated).delete()
        saveMeta(updated)
        startHttpDownload(updated)
    }

    fun getTotalUsedBytes(): Long {
        val items = _downloads.value
        return items.filter { it.status == DownloadStatus.COMPLETED }
            .sumOf { maxOf(it.downloadedBytes, File(it.localPath).takeIf { f -> f.exists() }?.length() ?: 0L) }
    }

    fun getInFlightEstimatedBytes(): Long {
        return _downloads.value
            .filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }
            .sumOf { item ->
                when {
                    item.totalBytes > 0L -> maxOf(item.totalBytes, item.downloadedBytes)
                    item.downloadedBytes > 0L -> item.downloadedBytes + 2L * 1024L * 1024L
                    item.isShort -> 4L * 1024L * 1024L
                    item.qualityLabel.equals("Audio", ignoreCase = true) -> 3L * 1024L * 1024L
                    else -> 12L * 1024L * 1024L
                }
            }
    }

    fun getReservedBytes(): Long = getTotalUsedBytes() + getInFlightEstimatedBytes()

    fun estimateRemainingBytes(limitBytes: Long): Long {
        if (limitBytes <= 0L) return Long.MAX_VALUE
        return (limitBytes - getReservedBytes()).coerceAtLeast(0L)
    }

    fun getCompletedAutoSavedCount(): Int =
        _downloads.value.count { it.status == DownloadStatus.COMPLETED && it.isAutoSaved }

    fun enforceSmartStorageCap(limitBytes: Long) {
        if (limitBytes <= 0L) return
        var used = getTotalUsedBytes()
        if (used <= limitBytes) return
        // Prefer pruning oldest auto-saved items first so manual saves stay safe
        val candidates = _downloads.value
            .filter { it.status == DownloadStatus.COMPLETED }
            .sortedWith(compareByDescending<DownloadItem> { it.isAutoSaved }.thenBy { it.createdAtMs })
        for (item in candidates) {
            if (used <= limitBytes) break
            val size = File(item.localPath).takeIf { it.exists() }?.length() ?: item.downloadedBytes
            cancelAndRemove(item.id)
            used -= size
        }
    }

    fun clearAutoSavedDownloads(): Int {
        val targets = _downloads.value.filter { it.status == DownloadStatus.COMPLETED && it.isAutoSaved }
        targets.forEach { cancelAndRemove(it.id) }
        return targets.size
    }

    fun clearAllCompletedDownloads(): Int {
        val targets = _downloads.value.filter { it.status == DownloadStatus.COMPLETED }
        targets.forEach { cancelAndRemove(it.id) }
        return targets.size
    }

    private fun defaultUserAgentFor(url: String): String? {
        val lower = url.lowercase()
        return if (lower.contains("googlevideo.com")) {
            com.example.streamforge.net.InnerTube.lastActiveUserAgent
        } else {
            "AloneTube/1.0 (Android)"
        }
    }

    private fun startHttpDownload(initialItem: DownloadItem) {
        activeJobs[initialItem.id]?.cancel()
        val job = scope.launch {
            httpSemaphore.withPermit {
                val partFile = partFileFor(initialItem)
                val audioPartFile = audioPartFileFor(initialItem)
                val finalFile = File(initialItem.localPath)
                val needsMux = !initialItem.audioUrl.isNullOrBlank() &&
                    SourceDetector.isSafeWebUrl(initialItem.audioUrl)

                updateItem(initialItem.id) {
                    it.copy(
                        status = DownloadStatus.DOWNLOADING,
                        downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
                        errorMessage = null,
                    )
                }
                syncForegroundService()

                try {
                    runCatching {
                        val videoResult = downloadUrlToFile(
                            itemId = initialItem.id,
                            url = initialItem.url,
                            preferredUa = initialItem.userAgent,
                            etag = initialItem.etag,
                            outFile = partFile,
                            reportProgress = true,
                        )

                        if (needsMux) {
                            val audioUrl = initialItem.audioUrl!!
                            val muxAttempt = runCatching {
                                audioPartFile.delete()
                                downloadUrlToFile(
                                    itemId = initialItem.id,
                                    url = audioUrl,
                                    preferredUa = initialItem.audioUserAgent ?: initialItem.userAgent,
                                    etag = null,
                                    outFile = audioPartFile,
                                    reportProgress = false,
                                )
                                val isWebm = finalFile.extension.equals("webm", ignoreCase = true)
                                MediaMuxerHelper.muxVideoAndAudio(
                                    videoFile = partFile,
                                    audioFile = audioPartFile,
                                    outputFile = finalFile,
                                    isWebm = isWebm,
                                ).getOrThrow()
                            }
                            if (muxAttempt.isSuccess) {
                                partFile.delete()
                                audioPartFile.delete()
                            } else {
                                audioPartFile.delete()
                                val fallbackUrl = initialItem.fallbackMuxedUrl
                                if (!fallbackUrl.isNullOrBlank() && SourceDetector.isSafeWebUrl(fallbackUrl)) {
                                    partFile.delete()
                                    downloadUrlToFile(
                                        itemId = initialItem.id,
                                        url = fallbackUrl,
                                        preferredUa = initialItem.userAgent,
                                        etag = null,
                                        outFile = partFile,
                                        reportProgress = true,
                                    )
                                    finalFile.parentFile?.mkdirs()
                                    if (finalFile.exists()) finalFile.delete()
                                    if (!partFile.renameTo(finalFile)) {
                                        partFile.copyTo(finalFile, overwrite = true)
                                        partFile.delete()
                                    }
                                } else {
                                    throw muxAttempt.exceptionOrNull()
                                        ?: IllegalStateException("Could not combine video and audio tracks")
                                }
                            }
                        } else {
                            finalFile.parentFile?.mkdirs()
                            if (finalFile.exists()) finalFile.delete()
                            if (!partFile.renameTo(finalFile)) {
                                partFile.copyTo(finalFile, overwrite = true)
                                partFile.delete()
                            }
                        }

                        // Copy to custom user-selected SAF folder if provided (inside Downloaded Videos / Shorts / Audio)
                        var safCopyWarning: String? = null
                        initialItem.safTreeUri?.let { treeUriStr ->
                            val isAudioItem = initialItem.qualityLabel.equals("Audio", ignoreCase = true) ||
                                initialItem.title.lowercase().let {
                                    it.endsWith(".m4a") || it.endsWith(".mp3") || it.endsWith(".aac") ||
                                        it.endsWith(".ogg") || it.endsWith(".opus")
                                }
                            val subFolder = categoryFolderName(isShort = initialItem.isShort, isAudio = isAudioItem)
                            val copied = copyFileToSafTree(finalFile, Uri.parse(treeUriStr), initialItem.title, subFolder)
                            if (!copied) {
                                safCopyWarning = "Saved in app storage (grant Custom Folder access again to mirror externally)"
                            }
                        }

                        val finalSize = finalFile.length()
                        val finished = updateAndGet(initialItem.id) {
                            it.copy(
                                status = DownloadStatus.COMPLETED,
                                downloadedBytes = finalSize,
                                totalBytes = maxOf(videoResult.totalBytes, finalSize),
                                speedBytesPerSec = 0L,
                                errorMessage = safCopyWarning,
                            )
                        }
                        if (finished != null) {
                            saveMeta(finished)
                            postNotification(finished)
                        }
                    }.onFailure { err ->
                        audioPartFile.delete()
                        val errMsg = err.localizedMessage ?: "Download failed"
                        if (initialItem.isAutoSaved && isHttpProblemError(errMsg)) {
                            partFile.delete()
                            metaFileFor(initialItem).delete()
                            thumbFileFor(initialItem).delete()
                            if (initialItem.localThumbPath.isNotBlank()) File(initialItem.localThumbPath).delete()
                            _downloads.update { list -> list.filterNot { it.id == initialItem.id } }
                            onAutoDownloadSkipped?.invoke(initialItem.sourceUrl.ifBlank { initialItem.url })
                        } else {
                            val failed = updateAndGet(initialItem.id) {
                                if (it.status == DownloadStatus.PAUSED) it
                                else it.copy(
                                    status = DownloadStatus.FAILED,
                                    speedBytesPerSec = 0L,
                                    errorMessage = errMsg,
                                )
                            }
                            if (failed != null) saveMeta(failed)
                        }
                    }
                } finally {
                    activeJobs.remove(initialItem.id)
                    syncForegroundService()
                }
            }
        }
        activeJobs[initialItem.id] = job
        syncForegroundService()
    }

    private data class HttpFileResult(val totalBytes: Long)

    private fun downloadUrlToFile(
        itemId: String,
        url: String,
        preferredUa: String?,
        etag: String?,
        outFile: File,
        reportProgress: Boolean,
    ): HttpFileResult {
        val existingOffset = if (reportProgress && outFile.exists()) outFile.length() else 0L
        val isGoogleVideo = url.contains("googlevideo.com", ignoreCase = true)
        val uaCandidates = buildList {
            preferredUa?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (isGoogleVideo) {
                addAll(com.example.streamforge.net.InnerTube.fallbackUserAgents)
            } else {
                add("AloneTube/1.0 (Android)")
            }
        }.distinct()

        val maxTransientRetries = 3
        val retryDelaysMs = longArrayOf(800L, 1600L, 2800L)
        var transientAttempt = 0
        var totalBytesKnown = -1L

        while (true) {
            val offsetStart = if (reportProgress && outFile.exists()) outFile.length() else existingOffset
            var activeRes: okhttp3.Response? = null
            var lastErr = "Download failed"
            var offset = offsetStart
            var curEtag = etag
            var resetAfter416 = false

            try {
                val extraHeaders = sessionHeaders[itemId]
                for (ua in uaCandidates) {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("User-Agent", ua)
                        .header("Accept", "*/*")
                    extraHeaders?.referer?.let { ref ->
                        if (SourceDetector.isSafeWebUrl(ref)) reqBuilder.header("Referer", ref)
                    }
                    extraHeaders?.cookie?.let { cookie ->
                        reqBuilder.header("Cookie", cookie)
                    }
                    extraHeaders?.authorization?.let { auth ->
                        reqBuilder.header("Authorization", auth)
                    }
                    if (offset > 0L) {
                        reqBuilder.header("Range", "bytes=$offset-")
                        curEtag?.let { reqBuilder.header("If-Range", it) }
                    }
                    val res = httpClient.newCall(reqBuilder.build()).execute()
                    val code = res.code
                    if (res.isSuccessful || code == 206) {
                        activeRes = res
                        break
                    } else {
                        res.close()
                        if (code == 416 && !resetAfter416) {
                            resetAfter416 = true
                            runCatching { outFile.delete() }
                            offset = 0L
                            curEtag = null
                            val freshReqBuilder = Request.Builder()
                                .url(url)
                                .header("User-Agent", ua)
                                .header("Accept", "*/*")
                            extraHeaders?.referer?.let { ref ->
                                if (SourceDetector.isSafeWebUrl(ref)) freshReqBuilder.header("Referer", ref)
                            }
                            extraHeaders?.cookie?.let { cookie ->
                                freshReqBuilder.header("Cookie", cookie)
                            }
                            extraHeaders?.authorization?.let { auth ->
                                freshReqBuilder.header("Authorization", auth)
                            }
                            val retryRes = httpClient.newCall(freshReqBuilder.build()).execute()
                            if (retryRes.isSuccessful) {
                                activeRes = retryRes
                                break
                            } else {
                                lastErr = if (retryRes.code == 403) {
                                    "HTTP 403 Forbidden — access restricted by server"
                                } else {
                                    "HTTP ${retryRes.code} ${retryRes.message}"
                                }
                                retryRes.close()
                                error(lastErr)
                            }
                        } else {
                            lastErr = if (code == 403) {
                                "HTTP 403 Forbidden — access restricted by server"
                            } else {
                                "HTTP $code ${res.message}"
                            }
                            if (code != 403) {
                                error(lastErr)
                            }
                        }
                    }
                }

                val res = activeRes ?: error(lastErr)
                res.use {
                    val contentType = res.header("Content-Type").orEmpty().lowercase()
                    val targetNameLower = outFile.name.lowercase()
                    val expectsBinaryMedia = targetNameLower.endsWith(".mp4") ||
                        targetNameLower.endsWith(".m4a") ||
                        targetNameLower.endsWith(".webm") ||
                        targetNameLower.endsWith(".mkv") ||
                        targetNameLower.endsWith(".mp3") ||
                        targetNameLower.endsWith(".part")
                    if (reportProgress && expectsBinaryMedia && contentType.contains("text/html")) {
                        error("Server returned a web page instead of a video file — try your custom download site or Apify API")
                    }
                    val body = res.body ?: error("Empty response body")
                    val isPartial = res.code == 206
                    val resEtag = res.header("ETag") ?: curEtag
                    val acceptRanges = res.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true || isPartial

                    val totalBytes = if (isPartial) {
                        res.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                            ?: (offset + body.contentLength())
                    } else {
                        body.contentLength()
                    }
                    if (totalBytes > 0L) totalBytesKnown = totalBytes

                    val append = isPartial && offset > 0L
                    var downloaded = if (append) offset else 0L
                    var lastReport = System.currentTimeMillis()
                    var bytesSinceReport = 0L

                    if (reportProgress) {
                        updateItem(itemId) {
                            it.copy(
                                totalBytes = totalBytes,
                                downloadedBytes = downloaded,
                                etag = resEtag,
                                supportsResume = acceptRanges,
                            )
                        }
                    }

                    FileOutputStream(outFile, append).use { fos ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                fos.write(buf, 0, read)
                                downloaded += read
                                bytesSinceReport += read

                                if (reportProgress) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastReport >= 400L) {
                                        val elapsedSec = ((now - lastReport) / 1000.0).coerceAtLeast(0.1)
                                        val speed = (bytesSinceReport / elapsedSec).toLong()
                                        bytesSinceReport = 0L
                                        lastReport = now
                                        val updated = updateAndGet(itemId) {
                                            it.copy(
                                                downloadedBytes = downloaded,
                                                totalBytes = totalBytes,
                                                speedBytesPerSec = speed,
                                                status = DownloadStatus.DOWNLOADING,
                                            )
                                        }
                                        if (updated != null) {
                                            saveMeta(updated)
                                            postNotification(updated)
                                            syncForegroundService()
                                        }
                                    }
                                }
                            }
                        }
                    }
                    return HttpFileResult(totalBytes = maxOf(totalBytes, outFile.length()))
                }
            } catch (ioErr: java.io.IOException) {
                runCatching { activeRes?.close() }
                if (Thread.currentThread().isInterrupted) throw ioErr
                if (transientAttempt >= maxTransientRetries) throw ioErr
                val waitMs = retryDelaysMs[transientAttempt.coerceAtMost(retryDelaysMs.lastIndex)]
                transientAttempt++
                if (reportProgress) {
                    val curLen = outFile.length()
                    updateItem(itemId) {
                        it.copy(
                            downloadedBytes = curLen,
                            totalBytes = maxOf(it.totalBytes, totalBytesKnown),
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.DOWNLOADING,
                            errorMessage = null,
                        )
                    }
                }
                Thread.sleep(waitMs)
            }
        }
    }

    private fun restorePersistedDownloads() {
        val metaFiles = downloadsDir.listFiles { f -> f.name.endsWith(".meta") } ?: return
        val restored = metaFiles.mapNotNull { file ->
            runCatching {
                val o = JSONObject(file.readText())
                val statusStr = o.optString("status", DownloadStatus.PAUSED.name)
                val status = runCatching { DownloadStatus.valueOf(statusStr) }.getOrDefault(DownloadStatus.PAUSED)
                val normalized = if (status == DownloadStatus.DOWNLOADING) DownloadStatus.PAUSED else status
                DownloadItem(
                    id = o.getString("id"),
                    title = o.optString("title", "Download"),
                    url = o.getString("url"),
                    scheme = runCatching { DownloadScheme.valueOf(o.optString("scheme")) }.getOrDefault(DownloadScheme.HTTP),
                    status = normalized,
                    downloadedBytes = o.optLong("downloadedBytes", 0L),
                    totalBytes = o.optLong("totalBytes", -1L),
                    localPath = o.optString("localPath", ""),
                    safTreeUri = o.optString("safTreeUri").takeIf { it.isNotBlank() },
                    etag = o.optString("etag").takeIf { it.isNotBlank() },
                    supportsResume = o.optBoolean("supportsResume", false),
                    errorMessage = o.optString("errorMessage").takeIf { it.isNotBlank() },
                    isShort = o.optBoolean("isShort", false),
                    isAutoSaved = o.optBoolean("isAutoSaved", false),
                    qualityLabel = o.optString("qualityLabel", ""),
                    sourceUrl = o.optString("sourceUrl", ""),
                    userAgent = o.optString("userAgent").takeIf { it.isNotBlank() },
                    audioUrl = o.optString("audioUrl").takeIf { it.isNotBlank() },
                    audioUserAgent = o.optString("audioUserAgent").takeIf { it.isNotBlank() },
                    fallbackMuxedUrl = o.optString("fallbackMuxedUrl").takeIf { it.isNotBlank() },
                    thumbnailUrl = o.optString("thumbnailUrl", ""),
                    localThumbPath = o.optString("localThumbPath", ""),
                    channelName = o.optString("channelName", ""),
                    durationSeconds = o.optLong("durationSeconds", 0L),
                    durationText = o.optString("durationText", ""),
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                ).also { restoredItem ->
                    if (restoredItem.isAutoSaved && restoredItem.status == DownloadStatus.FAILED &&
                        isHttpProblemError(restoredItem.errorMessage)
                    ) {
                        partFileFor(restoredItem).delete()
                        audioPartFileFor(restoredItem).delete()
                        thumbFileFor(restoredItem).delete()
                        file.delete()
                        return@mapNotNull null
                    }
                }
            }.getOrNull()
        }.sortedByDescending { it.createdAtMs }
        _downloads.value = restored
    }

    private fun saveMeta(item: DownloadItem) {
        runCatching {
            val json = JSONObject()
                .put("id", item.id)
                .put("title", item.title)
                .put("url", item.url)
                .put("scheme", item.scheme.name)
                .put("status", item.status.name)
                .put("downloadedBytes", item.downloadedBytes)
                .put("totalBytes", item.totalBytes)
                .put("localPath", item.localPath)
                .put("safTreeUri", item.safTreeUri.orEmpty())
                .put("etag", item.etag.orEmpty())
                .put("supportsResume", item.supportsResume)
                .put("errorMessage", item.errorMessage.orEmpty())
                .put("isShort", item.isShort)
                .put("isAutoSaved", item.isAutoSaved)
                .put("qualityLabel", item.qualityLabel)
                .put("sourceUrl", item.sourceUrl)
                .put("userAgent", item.userAgent.orEmpty())
                .put("audioUrl", item.audioUrl.orEmpty())
                .put("audioUserAgent", item.audioUserAgent.orEmpty())
                .put("fallbackMuxedUrl", item.fallbackMuxedUrl.orEmpty())
                .put("thumbnailUrl", item.thumbnailUrl)
                .put("localThumbPath", item.localThumbPath)
                .put("channelName", item.channelName)
                .put("durationSeconds", item.durationSeconds)
                .put("durationText", item.durationText)
                .put("createdAtMs", item.createdAtMs)
            metaFileFor(item).writeText(json.toString())
        }
    }

    private fun updateItem(id: String, transform: (DownloadItem) -> DownloadItem) {
        _downloads.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun updateAndGet(id: String, transform: (DownloadItem) -> DownloadItem): DownloadItem? {
        var result: DownloadItem? = null
        _downloads.update { list ->
            list.map {
                if (it.id == id) {
                    val updated = transform(it)
                    result = updated
                    updated
                } else it
            }
        }
        return result
    }

    private fun partFileFor(item: DownloadItem) = File(downloadsDir, "${item.id}.part")
    private fun audioPartFileFor(item: DownloadItem) = File(downloadsDir, "${item.id}.audio.part")
    private fun metaFileFor(item: DownloadItem) = File(downloadsDir, "${item.id}.meta")
    private fun thumbFileFor(item: DownloadItem) = File(downloadsDir, "${item.id}.thumb.jpg")

    private fun cacheThumbnailAsync(itemId: String, thumbUrl: String) {
        scope.launch {
            runCatching {
                val outFile = File(downloadsDir, "$itemId.thumb.jpg")
                val req = Request.Builder()
                    .url(thumbUrl)
                    .header("User-Agent", "AloneTube/1.0 (Android)")
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val bytes = res.body?.bytes() ?: return@use
                    if (bytes.isEmpty() || bytes.size > 1_500_000) return@use
                    outFile.writeBytes(bytes)
                    val updated = updateAndGet(itemId) {
                        it.copy(localThumbPath = outFile.absolutePath)
                    }
                    if (updated != null) saveMeta(updated)
                }
            }
        }
    }

    private fun deriveFilename(url: String, scheme: DownloadScheme): String {
        if (scheme == DownloadScheme.TORRENT) {
            return url.substringAfter("dn=", "").substringBefore('&')
                .takeIf { it.isNotBlank() }?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                ?: "Torrent download"
        }
        val segment = Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() }
        return segment ?: "alonetube_${System.currentTimeMillis()}.mp4"
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifEmpty { "download.bin" }

    private fun categoryFolderName(isShort: Boolean, isAudio: Boolean): String = when {
        isAudio -> "Downloaded Audio"
        isShort -> "Downloaded Shorts"
        else -> "Downloaded Videos"
    }

    private fun copyFileToSafTree(
        sourceFile: File,
        treeUri: Uri,
        displayName: String,
        subFolderName: String? = null,
    ): Boolean {
        return runCatching {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val targetDirUri = if (!subFolderName.isNullOrBlank()) {
                findOrCreateSafSubfolder(treeUri, rootDocUri, rootDocId, subFolderName) ?: rootDocUri
            } else {
                rootDocUri
            }
            val mimeType = StorageAccessHelper.mimeTypeFor(displayName)
            val destUri = DocumentsContract.createDocument(
                resolver,
                targetDirUri,
                mimeType,
                sanitizeFileName(displayName),
            ) ?: return false
            resolver.openOutputStream(destUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
            } ?: return false
            true
        }.getOrDefault(false)
    }

    private fun findOrCreateSafSubfolder(
        treeUri: Uri,
        parentDocUri: Uri,
        parentDocId: String,
        folderName: String,
    ): Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    val mime = cursor.getString(2)
                    if (name.equals(folderName, ignoreCase = true) && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        return@runCatching DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                    }
                }
            }
            DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                folderName,
            )
        }.getOrNull()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_downloads),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notification_channel_downloads_desc)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun postNotification(item: DownloadItem) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val progress = if (item.totalBytes > 0L) {
            ((item.downloadedBytes * 100) / item.totalBytes).toInt().coerceIn(0, 100)
        } else 0
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(item.title)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        when (item.status) {
            DownloadStatus.COMPLETED -> builder
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentText("Download complete")
                .setProgress(0, 0, false)
            else -> builder
                .setContentText(if (item.totalBytes > 0L) "$progress% downloaded" else "Downloading…")
                .setProgress(100, progress, item.totalBytes <= 0L)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), builder.build())
        }
    }

    private fun syncForegroundService() {
        val active = _downloads.value.filter {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }
        if (active.isEmpty()) {
            DownloadForegroundService.sync(context, 0, -1, "")
            return
        }
        val knownTotal = active.filter { it.totalBytes > 0L }
        val overallProgress = if (knownTotal.isNotEmpty()) {
            val total = knownTotal.sumOf { it.totalBytes }
            val done = knownTotal.sumOf { it.downloadedBytes.coerceAtMost(it.totalBytes) }
            if (total > 0L) ((done * 100L) / total).toInt().coerceIn(0, 100) else -1
        } else -1
        val title = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING }?.title
            ?: active.firstOrNull()?.title.orEmpty()
        DownloadForegroundService.sync(context, active.size, overallProgress, title)
    }
}
