package com.example.streamforge.util

import java.util.Locale

/**
 * Formats download filenames using YoutubeDownloader-compatible template variables:
 * $title, $author, $id, $num, $numc, $quality.
 */
object FileNameTemplate {

    const val DEFAULT_TEMPLATE = "\$title"

    val PRESETS: List<Pair<String, String>> = listOf(
        "Title" to "\$title",
        "# - Title" to "\$num - \$title",
        "Author - Title" to "\$author - \$title",
        "Title [ID]" to "\$title [\$id]",
        "# - Author - Title" to "\$num - \$author - \$title",
    )

    fun format(
        template: String,
        title: String,
        author: String = "",
        videoId: String = "",
        index: Int = 1,
        totalCount: Int = 1,
        quality: String = "",
        extension: String = "mp4",
    ): String {
        val rawTemplate = template.trim().ifEmpty { DEFAULT_TEMPLATE }
        val padWidth = totalCount.coerceAtLeast(1).toString().length.coerceAtLeast(2)
        val numStr = if (totalCount > 1) {
            index.coerceAtLeast(1).toString().padStart(padWidth, '0')
        } else {
            index.coerceAtLeast(1).toString()
        }
        val safeTitle = cleanToken(title).ifEmpty { cleanToken(videoId).ifEmpty { "video" } }
        val safeAuthor = cleanToken(author).ifEmpty { "Unknown" }
        val safeId = cleanToken(videoId).ifEmpty { "media" }
        val safeQuality = cleanToken(quality)

        // Replace longer variable names first so $numc isn't partially eaten by $num.
        val expanded = rawTemplate
            .replace("\$numc", totalCount.coerceAtLeast(1).toString(), ignoreCase = true)
            .replace("\$num", numStr, ignoreCase = true)
            .replace("\$title", safeTitle, ignoreCase = true)
            .replace("\$author", safeAuthor, ignoreCase = true)
            .replace("\$id", safeId, ignoreCase = true)
            .replace("\$quality", safeQuality, ignoreCase = true)

        val cleanedStem = expanded
            .replace("..", "_")
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("^[-_.\\s]+|[-_.\\s]+$"), "")
            .take(84)
            .trim()
            .ifEmpty { safeTitle.take(56) }

        val cleanExt = extension
            .trim()
            .removePrefix(".")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]"), "")
            .ifEmpty { "mp4" }

        return "$cleanedStem.$cleanExt"
    }

    private fun cleanToken(value: String): String =
        value.replace("..", "_")
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
