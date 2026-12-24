package com.example.streamforge.plugins

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.streamforge.model.PluginInfo
import com.example.streamforge.model.PluginRuleRewrite
import com.example.streamforge.net.AdBlockInterceptor
import com.example.streamforge.net.SourceDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Safe declarative plugin loader accepting .sfplugin, .zip, .json, .js, .txt, .hosts,
 * .list, .conf, or any plain-text rule file.
 * For security and Play policy compliance, executable native/bytecode entries
 * (.dex, .jar, .so, .apk) are strictly rejected.
 */
class PluginLoader(
    private val context: Context,
    private val adBlockInterceptor: AdBlockInterceptor,
) : PluginApi {

    private val pluginsRootDir: File = File(context.filesDir, "plugins").apply { mkdirs() }
    private val registryFile: File = File(pluginsRootDir, "registry.json")

    private val _plugins = MutableStateFlow<List<PluginInfo>>(emptyList())
    val plugins: StateFlow<List<PluginInfo>> = _plugins.asStateFlow()

    private val _lastHookLog = MutableStateFlow<String?>(null)
    val lastHookLog: StateFlow<String?> = _lastHookLog.asStateFlow()

    init {
        loadPersistedPlugins()
        syncFilterRules()
    }

    suspend fun importSfPlugin(uri: Uri): Result<PluginInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri).ifBlank { "imported_plugin" }
            val lowerName = fileName.lowercase()
            if (isBlockedExecutableName(lowerName)) {
                error("Rejected executable file ($fileName). Only declarative plugin/rule files are allowed.")
            }

            val rawBytes = readBoundedBytes(uri, maxBytes = 10L * 1024L * 1024L)
                ?: error("Unable to open selected plugin file")
            val isZip = lowerName.endsWith(".sfplugin") ||
                lowerName.endsWith(".zip") ||
                (rawBytes.size >= 4 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte())

            val info = if (isZip) {
                importFromZipBytes(rawBytes, fileName)
            } else {
                importFromPlainFile(rawBytes.toString(Charsets.UTF_8), fileName)
            }

            _plugins.update { existing ->
                listOf(info) + existing.filterNot { it.name.equals(info.name, ignoreCase = true) }
            }
            persistRegistry()
            syncFilterRules()
            _lastHookLog.value = "Imported '${info.name}' v${info.version} (${info.blockRules.size} filter rule(s), ${info.resolveRewrites.size} rewrite(s))"
            info
        }
    }

    private fun importFromZipBytes(rawBytes: ByteArray, archiveName: String): PluginInfo {
        val tempDir = File(pluginsRootDir, "tmp_${UUID.randomUUID().toString().take(8)}").apply { mkdirs() }
        try {
            val blockedBinaryFound = mutableListOf<String>()
            var extractedSize = 0L
            val maxTotalBytes = 10L * 1024L * 1024L
            val canonicalTemp = tempDir.canonicalPath + File.separator

            ZipInputStream(rawBytes.inputStream()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val entryName = entry.name
                    if (isBlockedExecutableName(entryName.lowercase())) {
                        blockedBinaryFound.add(entryName)
                        zis.closeEntry()
                        continue
                    }

                    val outFile = File(tempDir, entryName)
                    if (!outFile.canonicalPath.startsWith(canonicalTemp)) {
                        error("Rejected unsafe path in plugin archive: $entryName")
                    }

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { fos ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                extractedSize += read
                                if (extractedSize > maxTotalBytes) {
                                    error("Plugin archive exceeds 10 MB safety limit")
                                }
                                fos.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }

            if (blockedBinaryFound.isNotEmpty()) {
                error("Rejected executable binaries (${blockedBinaryFound.joinToString()}). Only declarative plugin packages are allowed.")
            }

            val allFiles = tempDir.walkTopDown().filter { it.isFile }.toList()
            if (allFiles.isEmpty()) error("Plugin archive is empty")

            // Support manifest.json at archive root OR inside a nested top-level folder
            val manifestFile = allFiles.firstOrNull { it.name.equals("manifest.json", ignoreCase = true) }
            val manifest = manifestFile?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
            val contentRoot = manifestFile?.parentFile ?: tempDir

            val defaultName = archiveName.substringBeforeLast('.').ifBlank { "Imported Plugin" }
            val name = manifest?.optString("name")?.trim()?.takeIf { it.isNotBlank() } ?: defaultName
            val version = manifest?.optString("version", "1.0.0") ?: "1.0.0"
            val author = manifest?.optString("author", "External") ?: "External"
            val description = manifest?.optString("description", "Imported from $archiveName")
                ?: "Imported from $archiveName"
            val entryFileName = manifest?.optString("entry")?.takeIf { it.isNotBlank() }
                ?: allFiles.firstOrNull { it.extension.equals("js", true) || it.extension.equals("json", true) }?.name
                ?: "rules.txt"

            val blockRules = mutableListOf<String>()
            val rewrites = mutableListOf<PluginRuleRewrite>()
            val schemes = mutableListOf<String>()
            val hooks = manifest?.optJSONArray("hooks").toStringList().toMutableList()

            if (manifest != null) {
                parseDeclarativeRules(manifest, blockRules, rewrites, schemes)
            }

            var preview = ""
            allFiles.forEach { file ->
                val ext = file.extension.lowercase()
                val text = runCatching { file.readText() }.getOrDefault("")
                if (text.isBlank()) return@forEach
                when (ext) {
                    "json" -> if (file != manifestFile) {
                        parseJsonFlexible(text, blockRules, rewrites, schemes)
                    }
                    "js", "mjs", "cjs" -> {
                        if (preview.isBlank()) preview = text.take(800)
                        extractJsRuleCalls(text, blockRules, rewrites, schemes)
                    }
                    "txt", "hosts", "list", "conf", "rules" -> {
                        if (preview.isBlank()) preview = text.take(800)
                        extractLineRules(text, blockRules)
                    }
                }
            }

            if (preview.isBlank()) {
                val entryFile = File(contentRoot, entryFileName)
                if (entryFile.exists()) preview = runCatching { entryFile.readText().take(800) }.getOrDefault("")
            }

            val resolvedHooks = buildHooks(hooks, blockRules, rewrites, schemes)
            val safeFolder = name.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifEmpty { "plugin" }
            val destDir = File(pluginsRootDir, safeFolder)
            if (destDir.exists()) destDir.deleteRecursively()
            if (!contentRoot.renameTo(destDir)) {
                contentRoot.copyRecursively(destDir, overwrite = true)
            }

            return PluginInfo(
                id = UUID.randomUUID().toString(),
                name = name,
                version = version,
                author = author,
                description = description,
                entryFile = entryFileName,
                hooks = resolvedHooks,
                enabled = true,
                isBuiltInSample = false,
                blockRules = blockRules.distinct(),
                resolveRewrites = rewrites.distinctBy { it.matchPattern + "->" + it.replaceWith },
                downloadSchemes = schemes.distinct(),
                scriptPreview = preview,
                installDirPath = destDir.absolutePath,
            )
        } finally {
            if (tempDir.exists()) tempDir.deleteRecursively()
        }
    }

    private fun importFromPlainFile(text: String, fileName: String): PluginInfo {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) error("Selected file is empty")
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val baseName = fileName.substringBeforeLast('.').ifBlank { "Imported Plugin" }

        val blockRules = mutableListOf<String>()
        val rewrites = mutableListOf<PluginRuleRewrite>()
        val schemes = mutableListOf<String>()
        val hooks = mutableListOf<String>()
        var name = baseName
        var version = "1.0.0"
        var author = "Imported File"
        var description = "Imported from $fileName"

        if (ext == "json" || trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null) {
                obj.optString("name").trim().takeIf { it.isNotBlank() }?.let { name = it }
                obj.optString("version").trim().takeIf { it.isNotBlank() }?.let { version = it }
                obj.optString("author").trim().takeIf { it.isNotBlank() }?.let { author = it }
                obj.optString("description").trim().takeIf { it.isNotBlank() }?.let { description = it }
                hooks.addAll(obj.optJSONArray("hooks").toStringList())
                parseDeclarativeRules(obj, blockRules, rewrites, schemes)
            } else {
                parseJsonFlexible(trimmed, blockRules, rewrites, schemes)
            }
        } else if (ext == "js" || ext == "mjs" || ext == "cjs" || trimmed.contains("addBlockRule(") || trimmed.contains("addRewriteRule(") || trimmed.contains("registerDownloader(")) {
            extractJsRuleCalls(trimmed, blockRules, rewrites, schemes)
            if (blockRules.isEmpty() && rewrites.isEmpty()) {
                extractLineRules(trimmed, blockRules)
            }
        } else {
            extractLineRules(trimmed, blockRules)
        }

        if (blockRules.isEmpty() && rewrites.isEmpty() && schemes.isEmpty()) {
            error("No valid filter rules, rewrites, or downloader routes found in $fileName")
        }

        val safeFolder = name.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifEmpty { "plugin" }
        val destDir = File(pluginsRootDir, safeFolder).apply { mkdirs() }
        runCatching { File(destDir, fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")).writeText(text) }

        return PluginInfo(
            id = UUID.randomUUID().toString(),
            name = name,
            version = version,
            author = author,
            description = description,
            entryFile = fileName,
            hooks = buildHooks(hooks, blockRules, rewrites, schemes),
            enabled = true,
            isBuiltInSample = false,
            blockRules = blockRules.distinct(),
            resolveRewrites = rewrites.distinctBy { it.matchPattern + "->" + it.replaceWith },
            downloadSchemes = schemes.distinct(),
            scriptPreview = trimmed.take(800),
            installDirPath = destDir.absolutePath,
        )
    }

    private fun buildHooks(
        explicit: List<String>,
        blockRules: List<String>,
        rewrites: List<PluginRuleRewrite>,
        schemes: List<String>,
    ): List<String> {
        val out = explicit.map { it.lowercase() }.toMutableSet()
        if (blockRules.isNotEmpty()) out.add("filter")
        if (rewrites.isNotEmpty()) {
            out.add("resolve")
            out.add("download")
        }
        if (schemes.isNotEmpty()) out.add("download")
        if (out.isEmpty()) {
            out.add("filter")
            out.add("resolve")
        }
        return out.toList()
    }

    private fun isBlockedExecutableName(lower: String): Boolean =
        lower.endsWith(".dex") || lower.endsWith(".jar") || lower.endsWith(".so") || lower.endsWith(".apk")

    private fun resolveDisplayName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0).orEmpty()
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    private fun readBoundedBytes(uri: Uri, maxBytes: Long): ByteArray? {
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) error("Plugin file exceeds 10 MB safety limit")
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    fun installSamplePlugin() {
        val sample = PluginInfo(
            id = "sample_privacy_shield",
            name = "CleanStream Shield",
            version = "1.2.0",
            author = "AloneTube Sample",
            description = "Adds regex ad/tracker path filters, strips tracking query params on resolve, and maps plugin://sample/bbb links.",
            entryFile = "main.js",
            hooks = listOf("resolve", "filter", "download"),
            enabled = true,
            isBuiltInSample = true,
            blockRules = listOf(
                "/pagead/",
                "/ptracking\\?",
                "stats\\.g\\.doubleclick\\.net",
                "utm_source=ad",
            ),
            resolveRewrites = listOf(
                PluginRuleRewrite(
                    matchPattern = "([?&])utm_[^&]+&?",
                    replaceWith = "$1",
                    label = "Strip UTM tracking parameters",
                ),
                PluginRuleRewrite(
                    matchPattern = "plugin://sample/bbb",
                    replaceWith = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    label = "Sample plugin:// video route",
                ),
            ),
            downloadSchemes = listOf("plugin://sample/"),
            scriptPreview = """
                // CleanStream Shield (.sfplugin sample)
                addBlockRule("/pagead/");
                addBlockRule("/ptracking\\?");
                registerDownloader("plugin://sample/", "https-direct");
            """.trimIndent(),
        )
        _plugins.update { existing ->
            listOf(sample) + existing.filterNot { it.id == sample.id }
        }
        persistRegistry()
        syncFilterRules()
        _lastHookLog.value = "Installed sample plugin '${sample.name}' with 4 filter rules"
    }

    fun togglePlugin(pluginId: String, enabled: Boolean) {
        _plugins.update { list ->
            list.map { if (it.id == pluginId) it.copy(enabled = enabled) else it }
        }
        persistRegistry()
        syncFilterRules()
        val p = _plugins.value.firstOrNull { it.id == pluginId }
        if (p != null) {
            _lastHookLog.value = "${if (enabled) "Enabled" else "Disabled"} '${p.name}' (${onFilterRules().size} active rules)"
        }
    }

    fun removePlugin(pluginId: String) {
        val target = _plugins.value.firstOrNull { it.id == pluginId }
        if (target != null && target.installDirPath.isNotBlank()) {
            val dir = File(target.installDirPath)
            if (dir.exists() && dir.canonicalPath.startsWith(pluginsRootDir.canonicalPath + File.separator)) {
                dir.deleteRecursively()
            }
        }
        _plugins.update { list -> list.filterNot { it.id == pluginId } }
        persistRegistry()
        syncFilterRules()
    }

    override fun onResolve(url: String): String {
        var current = url
        val active = _plugins.value.filter { it.enabled && it.hooks.contains("resolve") }
        for (plugin in active) {
            for (rule in plugin.resolveRewrites) {
                runCatching {
                    val replaced = Regex(rule.matchPattern, RegexOption.IGNORE_CASE)
                        .replace(current, rule.replaceWith)
                        .trimEnd('?', '&')
                    if (replaced != current && (SourceDetector.isSafeWebUrl(replaced) || replaced.startsWith("magnet:"))) {
                        current = replaced
                        _lastHookLog.value = "[${plugin.name}] onResolve → ${rule.label.ifEmpty { "rewrote URL" }}"
                    }
                }
            }
        }
        return current
    }

    override fun onFilterRules(): List<String> =
        _plugins.value
            .filter { it.enabled && it.hooks.contains("filter") }
            .flatMap { it.blockRules }
            .distinct()

    override fun onDownload(url: String): String? {
        val active = _plugins.value.filter { it.enabled && it.hooks.contains("download") }
        for (plugin in active) {
            for (rule in plugin.resolveRewrites) {
                if (url.startsWith(rule.matchPattern, ignoreCase = true) ||
                    runCatching { Regex(rule.matchPattern).containsMatchIn(url) }.getOrDefault(false)
                ) {
                    val target = if (url.equals(rule.matchPattern, ignoreCase = true)) {
                        rule.replaceWith
                    } else {
                        runCatching { Regex(rule.matchPattern).replace(url, rule.replaceWith) }.getOrDefault(rule.replaceWith)
                    }
                    if (SourceDetector.isSafeWebUrl(target) || target.startsWith("magnet:")) {
                        _lastHookLog.value = "[${plugin.name}] onDownload routed → $target"
                        return target
                    }
                }
            }
        }
        return null
    }

    private fun syncFilterRules() {
        adBlockInterceptor.setPluginRegexRules(onFilterRules())
    }

    private fun parseJsonFlexible(
        text: String,
        blockRules: MutableList<String>,
        rewrites: MutableList<PluginRuleRewrite>,
        schemes: MutableList<String>,
    ) {
        val obj = runCatching { JSONObject(text) }.getOrNull()
        if (obj != null) {
            parseDeclarativeRules(obj, blockRules, rewrites, schemes)
            return
        }
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return
        for (i in 0 until arr.length()) {
            val itemObj = arr.optJSONObject(i)
            if (itemObj != null) {
                val match = itemObj.optString("match").ifBlank { itemObj.optString("pattern") }
                val replace = itemObj.optString("replace").ifBlank { itemObj.optString("target") }
                if (match.isNotBlank() && replace.isNotBlank()) {
                    rewrites.add(PluginRuleRewrite(match, replace, itemObj.optString("label", "")))
                } else {
                    itemObj.optString("rule").takeIf { it.isNotBlank() }?.let { blockRules.add(it) }
                }
            } else {
                val str = arr.optString(i).trim()
                if (str.isNotBlank()) blockRules.add(str)
            }
        }
    }

    private fun parseDeclarativeRules(
        json: JSONObject,
        blockRules: MutableList<String>,
        rewrites: MutableList<PluginRuleRewrite>,
        schemes: MutableList<String>,
    ) {
        listOf("blockRules", "rules", "filters", "hosts", "patterns", "block").forEach { key ->
            blockRules.addAll(json.optJSONArray(key).toStringList())
        }
        listOf("downloadSchemes", "schemes").forEach { key ->
            schemes.addAll(json.optJSONArray(key).toStringList())
        }
        listOf("resolveRewrites", "rewrites", "routes").forEach { key ->
            val rewriteArr = json.optJSONArray(key) ?: return@forEach
            for (i in 0 until rewriteArr.length()) {
                val obj = rewriteArr.optJSONObject(i) ?: continue
                val match = obj.optString("match").ifBlank { obj.optString("from") }
                val replace = obj.optString("replace").ifBlank { obj.optString("to") }
                if (match.isNotBlank() && replace.isNotBlank()) {
                    rewrites.add(PluginRuleRewrite(match, replace, obj.optString("label", "")))
                }
            }
        }
    }

    private fun extractJsRuleCalls(
        js: String,
        blockRules: MutableList<String>,
        rewrites: MutableList<PluginRuleRewrite>,
        schemes: MutableList<String>,
    ) {
        Regex("""addBlockRule\(\s*["']([^"']+)["']\s*\)""").findAll(js).forEach { m ->
            blockRules.add(m.groupValues[1])
        }
        Regex("""addRewriteRule\(\s*["']([^"']+)["']\s*,\s*["']([^"']+)["'](?:\s*,\s*["']([^"']*)["'])?\s*\)""")
            .findAll(js).forEach { m ->
                rewrites.add(PluginRuleRewrite(m.groupValues[1], m.groupValues[2], m.groupValues[3]))
            }
        Regex("""registerDownloader\(\s*["']([^"']+)["'](?:\s*,\s*["']([^"']+)["'])?\s*\)""")
            .findAll(js).forEach { m ->
                val scheme = m.groupValues[1]
                schemes.add(scheme)
                val target = m.groupValues[2]
                if (target.startsWith("http://", true) || target.startsWith("https://", true)) {
                    rewrites.add(PluginRuleRewrite(scheme, target, "Downloader route"))
                }
            }
    }

    private fun extractLineRules(text: String, blockRules: MutableList<String>) {
        text.lineSequence().take(5000).forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!") || line.startsWith("//") || line.startsWith("[")) {
                return@forEach
            }
            val normalized = when {
                line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") ->
                    line.substringAfter(' ').substringBefore('#').trim()
                line.startsWith("||") ->
                    line.removePrefix("||").substringBefore('^').substringBefore('$').trim()
                else -> line.substringBefore(" #").trim()
            }
            if (normalized.length in 3..180 && !normalized.contains(' ')) {
                blockRules.add(Regex.escape(normalized))
            }
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val item = optString(i)
                if (item.isNotBlank()) add(item)
            }
        }
    }

    private fun loadPersistedPlugins() {
        if (!registryFile.exists()) return
        runCatching {
            val arr = JSONArray(registryFile.readText())
            val loaded = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rewrites = mutableListOf<PluginRuleRewrite>()
                    val rArr = o.optJSONArray("resolveRewrites")
                    if (rArr != null) {
                        for (j in 0 until rArr.length()) {
                            val r = rArr.optJSONObject(j) ?: continue
                            rewrites.add(
                                PluginRuleRewrite(
                                    r.optString("match"),
                                    r.optString("replace"),
                                    r.optString("label"),
                                ),
                            )
                        }
                    }
                    add(
                        PluginInfo(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            version = o.optString("version", "1.0.0"),
                            author = o.optString("author", "Community"),
                            description = o.optString("description"),
                            entryFile = o.optString("entryFile", "main.js"),
                            hooks = o.optJSONArray("hooks").toStringList(),
                            enabled = o.optBoolean("enabled", true),
                            isBuiltInSample = o.optBoolean("isBuiltInSample", false),
                            blockRules = o.optJSONArray("blockRules").toStringList(),
                            resolveRewrites = rewrites,
                            downloadSchemes = o.optJSONArray("downloadSchemes").toStringList(),
                            scriptPreview = o.optString("scriptPreview"),
                            installDirPath = o.optString("installDirPath"),
                            installedAtMs = o.optLong("installedAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
            _plugins.value = loaded
        }
    }

    private fun persistRegistry() {
        runCatching {
            val arr = JSONArray()
            for (p in _plugins.value) {
                val rArr = JSONArray()
                for (rw in p.resolveRewrites) {
                    rArr.put(
                        JSONObject()
                            .put("match", rw.matchPattern)
                            .put("replace", rw.replaceWith)
                            .put("label", rw.label),
                    )
                }
                arr.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("version", p.version)
                        .put("author", p.author)
                        .put("description", p.description)
                        .put("entryFile", p.entryFile)
                        .put("hooks", JSONArray(p.hooks))
                        .put("enabled", p.enabled)
                        .put("isBuiltInSample", p.isBuiltInSample)
                        .put("blockRules", JSONArray(p.blockRules))
                        .put("resolveRewrites", rArr)
                        .put("downloadSchemes", JSONArray(p.downloadSchemes))
                        .put("scriptPreview", p.scriptPreview)
                        .put("installDirPath", p.installDirPath)
                        .put("installedAtMs", p.installedAtMs),
                )
            }
            registryFile.writeText(arr.toString())
        }
    }
}
