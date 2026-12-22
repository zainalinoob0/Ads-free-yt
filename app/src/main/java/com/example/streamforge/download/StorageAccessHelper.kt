package com.example.streamforge.download

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import java.io.File

/**
 * Play-policy-compliant storage access helper using zero-permission Android APIs:
 * - Storage Access Framework (SAF) persisted folder grants via OpenDocumentTree
 * - MediaStore.Downloads for exporting copies to the public Downloads/AloneTube folder (API 29+)
 * - StatFs for accurate device free/total storage reporting
 */
object StorageAccessHelper {

    fun hasPersistedFolderPermission(context: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val target = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == target && perm.isReadPermission && perm.isWritePermission
        }
    }

    fun revokePersistedFolderPermission(context: Context, uriString: String?) {
        if (uriString.isNullOrBlank()) return
        val target = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.releasePersistableUriPermission(target, flags)
        }
    }

    fun getAvailableDeviceBytes(context: Context): Long =
        runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)

    fun getTotalDeviceBytes(context: Context): Long =
        runCatching { StatFs(context.filesDir.absolutePath).totalBytes }.getOrDefault(0L)

    fun mimeTypeFor(displayName: String): String =
        when (displayName.substringAfterLast('.', "").lowercase()) {
            "webm" -> "video/webm"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "aac" -> "audio/aac"
            "ogg", "opus" -> "audio/ogg"
            "mkv" -> "video/x-matroska"
            else -> "video/mp4"
        }

    fun exportToPublicDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
    ): Result<String> = runCatching {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            error("Offline file is missing on disk")
        }
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifEmpty { "alonetube_media.mp4" }
        val mime = mimeTypeFor(safeName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AloneTube")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads/AloneTube")
            try {
                resolver.openOutputStream(destUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 16 * 1024)
                    }
                } ?: error("Could not open output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(destUri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(destUri, null, null) }
                throw e
            }
            "Downloads/AloneTube/$safeName"
        } else {
            // On Android 9 and below, avoid broad WRITE_EXTERNAL_STORAGE permission; ask user to use Custom Folder (SAF)
            error("Choose a Custom Folder in Storage settings to export on Android 9 and below")
        }
    }
}
