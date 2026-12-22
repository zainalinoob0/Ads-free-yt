package com.example.streamforge.plugins

import android.content.Context
import android.net.Uri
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
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Safe .sfplugin (ZIP) loader supporting manifest.json + declarative rules / JS hook descriptors.
 * For security and policy compliance, executable native/bytecode entries (.dex, .jar, .so, .apk)
 * are strictly rejected during archive inspection.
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
            val tempDir = File(pluginsRootDir, "tmp_${UUID.randomUUID().toString().take(8)}").apply { mkdirs() }
            try {
                val blockedBinaryFound = mutableListOf<String>()
                var extractedSize = 0L
                val maxTotalBytes = 10L * 1024L * 1024L // 10 MB zip bomb guard
                val canonicalTemp = tempDir.canonicalPath + File.separator

                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ZipInputStream(stream).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            val entryName = entry.name
                            val lower = entryName.lowercase()

                            // Strict ban on executable code loading (.dex, .jar, .so, .apk)
                            if (lower.endsWith(".dex") || lower.endsWith(".jar") || lower.endsWith(".so") || lower.endsWith(".apk")) {
                                blockedBinaryFound.add(entryName)
                                zis.closeEntry()
                                continue
                            }

                            val outFile = File(tempDir, entryName)
                            val canonicalOut = outFile.canonicalPath
                            // ZIP-Slip path traversal guard
                            if (!canonicalOut.startsWith(canonicalTemp)) {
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
                } ?: error("Unable to open selected .sfplugin file")

                if (blockedBinaryFound.isNotEmpty()) {
                    error("Rejected executable binaries (${blockedBinaryFound.joinToString()}). Only declarative JSON/JS .sfplugin packages are allowed.")
                }

                val manifestFile = File(tempDir, "manifest.json")
                if (!manifestFile.exists()) {
                    error("Missing manifest.json inside .sfplugin archive")
                }

                val manifest = JSONObject(manifestFile.readText())
                val name = manifest.optString("name").trim().ifEmpty { error("manifest.json requires 'name'") }
                val version = manifest.optString("version", "1.0.0")
                val author = manifest.optString("author", "External")
                val description = manifest.optString("description", "Imported StreamForge plugin")
                val entryFileName = manifest.optString("entry", "main.js")
                val hooks = manifest.optJSONArray("hooks").toStringList()

                val safeFolder = name.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifEmpty { "plugin" }
                val destDir = File(pluginsRootDir, safeFolder)
                if (destDir.exists()) destDir.deleteRecursively()
                if (!tempDir.renameTo(destDir)) {
                    tempDir.copyRecursively(destDir, overwrite = true)
                    tempDir.deleteRecursively()
                }

                val rulesFile = File(destDir, "rules.json")
                val scriptFile = File(destDir, entryFileName)
                val scriptPreview = if (scriptFile.exists()) scriptFile.readText().take(800) else ""

                val blockRules = mutableListOf<String>()
                val rewrites = mutableListOf<PluginRuleRewrite>()
                val schemes = mutableListOf<String>()

                parseDeclarativeRules(manifest, blockRules, rewrites, schemes)
                if (rulesFile.exists()) {
                    runCatching {
                        parseDeclarativeRules(JSONObject(rulesFile.readText()), blockRules, rewrites, schemes)
                    }
                }
                if (scriptFile.exists() && entryFileName.endsWith(".js", ignoreCase = true)) {
                    extractJsRuleCalls(scriptFile.readText(), blockRules, schemes)
                }

                val info = PluginInfo(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    version = version,
                    author = author,
                    description = description,
                    entryFile = entryFileName,
                    hooks = hooks.ifEmpty { listOf("resolve", "filter") },
                    enabled = true,
                    isBuiltInSample = false,
                    blockRules = blockRules.distinct(),
                    resolveRewrites = rewrites,
                    downloadSchemes = schemes.distinct(),
                    scriptPreview = scriptPreview,
                    installDirPath = destDir.absolutePath,
                )

                _plugins.update { existing ->
                    listOf(info) + existing.filterNot { it.name.equals(info.name, ignoreCase = true) }
                }
                persistRegistry()
                syncFilterRules()
                _lastHookLog.value = "Imported '${info.name}' v${info.version} (${info.blockRules.size} filter rule(s))"
                info
            } finally {
                if (tempDir.exists()) tempDir.deleteRecursively()
            }
        }
    }

    fun installSamplePlugin() {
        val sample = PluginInfo(
            id = "sample_privacy_shield",
            name = "CleanStream Shield",
            version = "1.2.0",
            author = "StreamForge Sample",
            description = "Adds regex ad/tracker path filters, strips tracking query params on resolve, and maps plugin://mirror/ links.",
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

    private fun parseDeclarativeRules(
        json: JSONObject,
        blockRules: MutableList<String>,
        rewrites: MutableList<PluginRuleRewrite>,
        schemes: MutableList<String>,
    ) {
        blockRules.addAll(json.optJSONArray("blockRules").toStringList())
        schemes.addAll(json.optJSONArray("downloadSchemes").toStringList())
        val rewriteArr = json.optJSONArray("resolveRewrites")
        if (rewriteArr != null) {
            for (i in 0 until rewriteArr.length()) {
                val obj = rewriteArr.optJSONObject(i) ?: continue
                val match = obj.optString("match")
                val replace = obj.optString("replace")
                if (match.isNotBlank() && replace.isNotBlank()) {
                    rewrites.add(PluginRuleRewrite(match, replace, obj.optString("label", "")))
                }
            }
        }
    }

    private fun extractJsRuleCalls(
        js: String,
        blockRules: MutableList<String>,
        schemes: MutableList<String>,
    ) {
        Regex("""addBlockRule\(\s*["']([^"']+)["']\s*\)""").findAll(js).forEach { m ->
            blockRules.add(m.groupValues[1])
        }
        Regex("""registerDownloader\(\s*["']([^"']+)["']""").findAll(js).forEach { m ->
            schemes.add(m.groupValues[1])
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
