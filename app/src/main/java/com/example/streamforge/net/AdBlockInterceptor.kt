package com.example.streamforge.net

import android.content.Context
import com.example.streamforge.model.AdBlockEvent
import com.example.streamforge.model.AdBlockStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Network-layer ad & tracker filter running as a single OkHttp Interceptor.
 * Combines bundled assets/adblock_hosts.txt, user custom rules, and plugin regex rules.
 */
class AdBlockInterceptor(context: Context) : Interceptor {

    private val blockedHosts = HashSet<String>(256)
    private val customHosts = CopyOnWriteArrayList<String>()
    private val pluginRegexRules = CopyOnWriteArrayList<Pair<String, Regex>>()
    private val userRegexRules = CopyOnWriteArrayList<Pair<String, Regex>>()

    private val enabled = AtomicBoolean(true)
    private val htmlStripEnabled = AtomicBoolean(true)
    private val blockedCounter = AtomicInteger(0)
    private val allowedCounter = AtomicInteger(0)

    private val _stats = MutableStateFlow(AdBlockStats())
    val stats: StateFlow<AdBlockStats> = _stats.asStateFlow()

    private val _customRules = MutableStateFlow<List<String>>(emptyList())
    val customRules: StateFlow<List<String>> = _customRules.asStateFlow()

    private val _sampleHosts = MutableStateFlow<List<String>>(emptyList())
    val sampleHosts: StateFlow<List<String>> = _sampleHosts.asStateFlow()

    private val adScriptTagRegex = Regex(
        pattern = """<script\b[^>]*\bsrc\s*=\s*["'][^"']*(?:ad[s._/-]|doubleclick|googlesyndication|pagead|analytics|tracker)[^"']*["'][^>]*>\s*</script>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    init {
        loadBundledHostList(context)
    }

    private fun loadBundledHostList(context: Context) {
        val loaded = mutableListOf<String>()
        runCatching {
            context.assets.open("adblock_hosts.txt").bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.substringBefore('#').trim().lowercase()
                    if (line.isEmpty()) return@forEach
                    val parts = line.split(Regex("\\s+"))
                    val host = when {
                        parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1") -> parts[1]
                        else -> parts[0]
                    }
                    if (host.contains('.') && host != "localhost") {
                        if (blockedHosts.add(host)) {
                            loaded.add(host)
                        }
                    }
                }
            }
        }
        _sampleHosts.value = loaded.sorted()
        publishStats(event = null)
    }

    fun setEnabled(isEnabled: Boolean) {
        enabled.set(isEnabled)
        publishStats(event = null)
    }

    fun setHtmlStripEnabled(isEnabled: Boolean) {
        htmlStripEnabled.set(isEnabled)
        publishStats(event = null)
    }

    private val protectedCoreUrls = listOf(
        "https://m.youtube.com/",
        "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        "https://youtubei.googleapis.com/youtubei/v1/player",
        "https://rr1---sn-test.googlevideo.com/videoplayback?id=123",
        "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
        "http://127.0.0.1:8888/stream",
        "https://api.github.com/repos/test/repo/zipball",
    )

    private val unsafeRuleMarkers = listOf(
        "<", ">", "\"", "'", "`", ";", "{", "}", "<!", "data-", "lang=", "dir=",
        "href=", "src=", "xmlns", "charset=", "rel=",
    )

    fun setPluginRegexRules(patterns: List<String>) {
        pluginRegexRules.clear()
        patterns.forEach { pattern ->
            val trimmed = pattern.trim()
            val lower = trimmed.lowercase()
            if (trimmed.length < 4 || trimmed.length > 180) return@forEach
            if (unsafeRuleMarkers.any { lower.contains(it) }) return@forEach
            val compiled = runCatching { Regex(trimmed, RegexOption.IGNORE_CASE) }.getOrNull() ?: return@forEach
            // Never allow a plugin rule to accidentally block core playback, API, thumbnail, or local streaming URLs
            if (protectedCoreUrls.any { compiled.containsMatchIn(it) }) return@forEach
            pluginRegexRules.add(trimmed to compiled)
        }
        publishStats(event = null)
    }

    fun addCustomRule(rawRule: String): Boolean {
        val trimmed = rawRule.trim()
        if (trimmed.isEmpty()) return false
        if (_customRules.value.contains(trimmed)) return false

        val isRegex = trimmed.startsWith("re:", ignoreCase = true) ||
            trimmed.contains('*') ||
            trimmed.contains('^') ||
            trimmed.contains('/')

        if (isRegex) {
            val expr = if (trimmed.startsWith("re:", ignoreCase = true)) {
                trimmed.substring(3)
            } else {
                trimmed
            }
            val compiled = runCatching { Regex(expr, RegexOption.IGNORE_CASE) }.getOrNull() ?: return false
            userRegexRules.add(trimmed to compiled)
        } else {
            customHosts.add(trimmed.lowercase())
        }
        _customRules.update { it + trimmed }
        publishStats(event = null)
        return true
    }

    fun removeCustomRule(rule: String) {
        customHosts.remove(rule.lowercase())
        userRegexRules.removeAll { it.first == rule }
        _customRules.update { list -> list.filterNot { it == rule } }
        publishStats(event = null)
    }

    fun clearLogs() {
        blockedCounter.set(0)
        allowedCounter.set(0)
        _stats.update { it.copy(blockedCount = 0, allowedCount = 0, recentEvents = emptyList()) }
    }

    /**
     * Checks a URL without making a network request. Useful for live rule testing in UI.
     */
    fun inspectUrl(url: String): Pair<Boolean, String?> {
        val parsed = url.trim().toHttpUrlOrNull() ?: return false to null
        val host = parsed.host.lowercase()
        val fullUrl = parsed.toString()

        if (isHostBlocked(host, blockedHosts)) {
            return true to "Host blocklist match ($host)"
        }
        if (isHostBlocked(host, customHosts.toSet())) {
            return true to "Custom host rule ($host)"
        }
        for ((pattern, regex) in userRegexRules) {
            if (regex.containsMatchIn(fullUrl)) {
                return true to "Custom regex: $pattern"
            }
        }
        for ((pattern, regex) in pluginRegexRules) {
            if (regex.containsMatchIn(fullUrl)) {
                return true to "Plugin filter: $pattern"
            }
        }
        // Brave-style heuristic patterns for rotating popunder/ad-script domains (skip core media/video streams)
        if (!isProtectedMediaHost(host)) {
            val lowerPath = parsed.encodedPath.lowercase()
            val lowerFull = fullUrl.lowercase()
            val matchedPattern = AGGRESSIVE_AD_PATH_PATTERNS.firstOrNull { lowerFull.contains(it) }
            if (matchedPattern != null) {
                return true to "Shields pattern: $matchedPattern"
            }
            if (AGGRESSIVE_AD_HOST_FRAGMENTS.any { host.contains(it) } &&
                (lowerPath.endsWith(".js") || lowerPath.contains("ad") || lowerPath.contains("pop") || lowerPath.contains("click") || lowerPath.contains("banner"))
            ) {
                return true to "Ad network host ($host)"
            }
        }
        return false to null
    }

    fun isKnownAdNavigation(url: String, originHost: String?): Boolean {
        val parsed = url.trim().toHttpUrlOrNull() ?: return false
        val targetHost = parsed.host.lowercase()
        if (isHostBlocked(targetHost, blockedHosts) || isHostBlocked(targetHost, customHosts.toSet())) {
            return true
        }
        if (isProtectedMediaHost(targetHost)) return false
        val lower = parsed.toString().lowercase()
        if (AGGRESSIVE_AD_PATH_PATTERNS.any { lower.contains(it) }) return true
        val sameSite = !originHost.isNullOrBlank() &&
            (targetHost == originHost.lowercase() ||
                targetHost.endsWith(".${originHost.lowercase()}") ||
                originHost.lowercase().endsWith(".$targetHost"))
        if (!sameSite && AGGRESSIVE_REDIRECT_HOST_FRAGMENTS.any { targetHost.contains(it) }) {
            return true
        }
        return false
    }

    private fun isProtectedMediaHost(host: String): Boolean {
        return host.endsWith("youtube.com") ||
            host.endsWith("youtu.be") ||
            host.endsWith("ytimg.com") ||
            host.endsWith("googlevideo.com") ||
            host.endsWith("googleapis.com") ||
            host.endsWith("ggpht.com") ||
            host == "127.0.0.1" ||
            host == "localhost"
    }

    companion object {
        private val AGGRESSIVE_AD_PATH_PATTERNS = listOf(
            "adsbygoogle",
            "/pagead/",
            "/adserver",
            "/popunder",
            "/pop_under",
            "/popup.js",
            "/pop.js",
            "/clicktrack",
            "/prebid",
            "/vast.xml",
            "/vpaid",
            "/doubleclick",
            "/invoke.js",
            "/show_ads",
            "/banners/",
            "/adscript",
            "/anti-adblock",
            "/push-sw.js",
            "/sw-check-permissions",
            "utm_source=pop",
        )

        private val AGGRESSIVE_AD_HOST_FRAGMENTS = listOf(
            "adserver",
            "adservice",
            "adsrv",
            "adsystem",
            "adsterra",
            "popads",
            "popcash",
            "propeller",
            "monetag",
            "exoclick",
            "juicyads",
            "clickadu",
            "hilltopads",
            "admaven",
            "ad-maven",
            "highrevenue",
            "highperformanceformat",
            "effectivegate",
            "topcreativeformat",
            "profitablegate",
            "profitabledisplay",
            "tracking.",
            "track.",
            "tracker.",
            "pixel.",
            "syndication.",
            "doubleclick",
            "googlesyndication",
        )

        private val AGGRESSIVE_REDIRECT_HOST_FRAGMENTS = listOf(
            "popads",
            "popcash",
            "propeller",
            "adsterra",
            "monetag",
            "exoclick",
            "clickadu",
            "hilltopads",
            "admaven",
            "highrevenue",
            "highperformanceformat",
            "effectivegate",
            "topcreativeformat",
            "profitablegate",
            "profitabledisplay",
            "redirect",
            "offer",
            "trk.",
            "aff.",
            "adf.ly",
            "shorte.st",
            "linkvertise",
            "ouo.io",
            "alwingulla",
            "onclck",
            "onclick",
            "push",
            "notif",
        )
    }

    private fun isHostBlocked(host: String, hostSet: Set<String>): Boolean {
        if (host in hostSet) return true
        var idx = host.indexOf('.')
        while (idx != -1 && idx + 1 < host.length) {
            val parent = host.substring(idx + 1)
            if (parent in hostSet) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val urlString = request.url.toString()
        val host = request.url.host.lowercase()

        if (enabled.get()) {
            val (blocked, reason) = inspectUrl(urlString)
            if (blocked) {
                blockedCounter.incrementAndGet()
                publishStats(
                    AdBlockEvent(
                        url = urlString,
                        host = host,
                        reason = reason ?: "Blocked rule",
                        blocked = true,
                    ),
                )
                return Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(204)
                    .message("Blocked by StreamForge AdBlock")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
        }

        val response = chain.proceed(request)
        allowedCounter.incrementAndGet()
        publishStats(
            AdBlockEvent(
                url = urlString,
                host = host,
                reason = if (enabled.get()) "Allowed" else "AdBlock paused",
                blocked = false,
            ),
        )

        val contentType = response.header("Content-Type").orEmpty()
        if (enabled.get() && htmlStripEnabled.get() && contentType.contains("text/html", ignoreCase = true)) {
            val body = response.body ?: return response
            val contentLength = body.contentLength()
            if (contentLength in -1L..2_000_000L) {
                val originalHtml = body.string()
                val sanitizedHtml = adScriptTagRegex.replace(originalHtml, "")
                val mediaType = body.contentType() ?: "text/html; charset=utf-8".toMediaType()
                return response.newBuilder()
                    .body(sanitizedHtml.toResponseBody(mediaType))
                    .build()
            }
        }
        return response
    }

    private fun publishStats(event: AdBlockEvent?) {
        _stats.update { current ->
            val updatedEvents = if (event != null) {
                (listOf(event) + current.recentEvents).take(40)
            } else {
                current.recentEvents
            }
            current.copy(
                enabled = enabled.get(),
                htmlScriptStripEnabled = htmlStripEnabled.get(),
                loadedHostCount = blockedHosts.size,
                customRuleCount = customHosts.size + userRegexRules.size + pluginRegexRules.size,
                blockedCount = blockedCounter.get(),
                allowedCount = allowedCounter.get(),
                recentEvents = updatedEvents,
            )
        }
    }
}
