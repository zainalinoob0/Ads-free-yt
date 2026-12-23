package com.example.streamforge.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.streamforge.model.MediaLaunchRequest
import com.example.streamforge.net.SourceDetector
import java.io.File

/**
 * Launches videos and audio files in external player apps (VLC, MX Player, MPV, system player, etc.)
 * using FileProvider content:// URIs for local downloads and typed ACTION_VIEW intents for streams.
 * Falls back gracefully to the built-in PlayerActivity if no compatible external player is available.
 */
object ExternalPlayerLauncher {

    /**
     * @return true if an external player chooser was launched, false if fell back to PlayerActivity.
     */
    fun open(context: Context, req: MediaLaunchRequest): Boolean {
        val rawUrl = req.url.trim()
        val (uri, mimeType) = resolveUriAndMime(context, rawUrl, req.title) ?: run {
            PlayerActivity.launch(context, req)
            return false
        }

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("title", req.title)
            putExtra(Intent.EXTRA_TITLE, req.title)
        }

        val chooser = Intent.createChooser(
            viewIntent,
            req.title.ifBlank { "Play with external player" },
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            PlayerActivity.launch(context, req)
            false
        } catch (_: SecurityException) {
            PlayerActivity.launch(context, req)
            false
        }
    }

    private fun resolveUriAndMime(
        context: Context,
        rawUrl: String,
        title: String,
    ): Pair<Uri, String>? {
        return when {
            rawUrl.startsWith("file://", ignoreCase = true) -> {
                val path = Uri.parse(rawUrl).path ?: return null
                val file = File(path)
                if (!file.exists()) return null
                val contentUri = runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                }.getOrNull() ?: return null
                contentUri to inferMimeType(file.name, title)
            }
            rawUrl.startsWith("content://", ignoreCase = true) -> {
                val uri = Uri.parse(rawUrl)
                val resolved = context.contentResolver.getType(uri) ?: inferMimeType(rawUrl, title)
                uri to resolved
            }
            SourceDetector.isSafePlaybackUrl(rawUrl) -> {
                Uri.parse(rawUrl) to inferMimeType(rawUrl, title)
            }
            else -> null
        }
    }

    private fun inferMimeType(nameOrUrl: String, title: String): String {
        val candidate = "$nameOrUrl $title".lowercase()
        val cleanPath = nameOrUrl.substringBefore('?').substringBefore('#')
        val ext = cleanPath.substringAfterLast('.', "").lowercase()
        return when {
            ext == "mp4" || ext == "m4v" -> "video/mp4"
            ext == "webm" -> "video/webm"
            ext == "mkv" -> "video/x-matroska"
            ext == "m3u8" || candidate.contains(".m3u8") -> "application/x-mpegURL"
            ext == "m4a" || ext == "aac" -> "audio/mp4"
            ext == "mp3" -> "audio/mpeg"
            ext == "opus" || ext == "ogg" -> "audio/ogg"
            ext.isNotEmpty() -> {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "video/*"
            }
            else -> "video/*"
        }
    }
}
