package com.example.streamforge.plugins

/**
 * Exposed contract for StreamForge plugins across the three pipeline stages:
 * - onResolve(url): rewrite or enrich an outbound media URL
 * - onFilter(): contribute regex patterns to the shared AdBlockInterceptor
 * - onDownload(url): map custom plugin:// schemes into resolvable HTTP(S) or magnet URLs
 */
interface PluginApi {
    fun onResolve(url: String): String
    fun onFilterRules(): List<String>
    fun onDownload(url: String): String?
}
