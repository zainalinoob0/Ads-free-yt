package com.example.streamforge.net

import android.util.Xml
import com.example.streamforge.model.RssChannel
import com.example.streamforge.model.RssVideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/**
 * Fetches and parses real YouTube Atom/RSS feeds (no Google login required),
 * routed through StreamForge's AdBlockInterceptor-equipped OkHttpClient.
 */
class RssFeedClient(
    private val httpClient: OkHttpClient,
) {
    suspend fun fetchChannelFeed(channel: RssChannel): Result<List<RssVideoItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeUrl = channel.feedUrl.trim()
                if (!SourceDetector.isSafeWebUrl(safeUrl)) {
                    error("Invalid RSS feed URL")
                }
                val req = Request.Builder()
                    .url(safeUrl)
                    .header("User-Agent", "StreamForge/1.0 (RSS Reader)")
                    .get()
                    .build()

                val xml = httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) error("Feed HTTP ${res.code}")
                    res.body?.string().orEmpty()
                }
                parseAtomFeed(xml, channel.name)
            }
        }

    fun normalizeChannelToFeed(raw: String, customName: String): RssChannel? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val directChannelId = Regex("""(?:channel_id=|youtube\.com/channel/)?(UC[A-Za-z0-9_-]{22})""")
            .find(trimmed)?.groupValues?.getOrNull(1)

        if (directChannelId != null) {
            return RssChannel(
                id = directChannelId,
                name = customName.trim().ifEmpty { "Channel ${directChannelId.takeLast(6)}" },
                channelId = directChannelId,
                feedUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=$directChannelId",
            )
        }

        if (SourceDetector.isSafeWebUrl(trimmed) && trimmed.contains("feeds/videos.xml")) {
            val cid = trimmed.substringAfter("channel_id=", "").substringBefore('&').ifEmpty { trimmed.hashCode().toString() }
            return RssChannel(
                id = cid,
                name = customName.trim().ifEmpty { "YouTube RSS" },
                channelId = cid,
                feedUrl = trimmed,
            )
        }
        return null
    }

    private fun parseAtomFeed(xml: String, fallbackChannel: String): List<RssVideoItem> {
        val items = mutableListOf<RssVideoItem>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var inEntry = false
        var currentTag = ""
        var videoId = ""
        var title = ""
        var author = fallbackChannel
        var published = ""
        var thumb = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && items.size < 25) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag == "entry") {
                        inEntry = true
                        videoId = ""
                        title = ""
                        author = fallbackChannel
                        published = ""
                        thumb = ""
                    } else if (inEntry && currentTag == "media:thumbnail") {
                        thumb = parser.getAttributeValue(null, "url").orEmpty()
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inEntry) {
                        val txt = parser.text?.trim().orEmpty()
                        if (txt.isNotEmpty()) {
                            when (currentTag) {
                                "yt:videoId" -> videoId = txt
                                "title" -> if (title.isEmpty()) title = txt
                                "name" -> author = txt
                                "published" -> published = txt.take(10)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "entry" && inEntry) {
                        inEntry = false
                        if (videoId.isNotBlank() && title.isNotBlank()) {
                            items.add(
                                RssVideoItem(
                                    videoId = videoId,
                                    title = title,
                                    channelName = author,
                                    publishedText = published,
                                    thumbnailUrl = thumb.ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                                    watchUrl = "https://m.youtube.com/watch?v=$videoId",
                                ),
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return items
    }

    companion object {
        val starterChannels: List<RssChannel> = listOf(
            RssChannel(
                id = "UCSMOQeBJ2RAnuFungnQOxLg",
                name = "Blender",
                channelId = "UCSMOQeBJ2RAnuFungnQOxLg",
                feedUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=UCSMOQeBJ2RAnuFungnQOxLg",
            ),
            RssChannel(
                id = "UCHnyfMqiRRG1u-2MsSQLbXA",
                name = "Veritasium",
                channelId = "UCHnyfMqiRRG1u-2MsSQLbXA",
                feedUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=UCHnyfMqiRRG1u-2MsSQLbXA",
            ),
            RssChannel(
                id = "UCsBjURrPoezykLs9EqgamOA",
                name = "Fireship",
                channelId = "UCsBjURrPoezykLs9EqgamOA",
                feedUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=UCsBjURrPoezykLs9EqgamOA",
            ),
        )
    }
}
