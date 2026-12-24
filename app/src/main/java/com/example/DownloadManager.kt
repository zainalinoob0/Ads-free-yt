// replace startHttpDownload's retry loop
private suspend fun startHttpDownload(item: DownloadItem) {
    var attempt = 0
    while (attempt < 2) {
        val url = if (attempt == 0) item.url else refreshStreamUrl(item)
        if (url == null) { markFailed(item, "no fresh URL"); return }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip")
            .header("Range", "bytes=0-")
            .build()

        val response = client.newCall(request).execute()
        if (response.code == 403) {
            response.close()
            attempt++
            continue
        }
        if (!response.isSuccessful) { markFailed(item, "HTTP ${response.code}"); return }
        response.body?.byteStream()?.use { stream ->
            writeToFile(item.outputFile, stream)
            markComplete(item)
        }
        return
    }
    markFailed(item, "HTTP 403 after token refresh")
}

private suspend fun refreshStreamUrl(item: DownloadItem): String? {
    val resp = innerTube.player(item.videoId)
    val itag = item.itag
    val fmt = resp.streamingData?.adaptiveFormats?.firstOrNull { it.itag == itag }
        ?: resp.streamingData?.formats?.firstOrNull { it.itag == itag }
    return fmt?.url
}
