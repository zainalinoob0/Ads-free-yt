// add near the top of InnerTube class
private val poTokenProvider = PoTokenWebView(appContext)

// inside player(videoId: String): replace the request body builder
suspend fun player(videoId: String): PlayerResponse {
    val bundle = poTokenProvider.getPoToken(videoId)
    val visitorData = bundle?.visitorData ?: ""
    val body = buildJsonObject {
        put("context", buildJsonObject {
            put("client", buildJsonObject {
                put("clientName", "ANDROID_VR")
                put("clientVersion", "1.60.19")
                put("deviceMake", "Oculus")
                put("deviceModel", "Quest 3")
                put("androidSdkVersion", 32)
                put("osName", "Android")
                put("osVersion", "12L")
                put("visitorData", visitorData)
            })
        })
        put("videoId", videoId)
        // PO token goes in serviceIntegrityDimensions for modern clients
        if (bundle != null) {
            put("serviceIntegrityDimensions", buildJsonObject {
                put("poToken", bundle.poToken)
            })
        }
    }
    // ... rest of the existing HTTP POST to /youtubei/v1/player
    // After parsing streamingData, inject pot into every googlevideo URL:
    return parsePlayerResponse(rawJson).also { resp ->
        if (bundle != null) {
            resp.streamingData?.adaptiveFormats?.forEach { fmt ->
                fmt.url = fmt.url?.let { appendPot(it, bundle.poToken) }
            }
            resp.streamingData?.formats?.forEach { fmt ->
                fmt.url = fmt.url?.let { appendPot(it, bundle.poToken) }
            }
        }
    }
}

private fun appendPot(url: String, pot: String): String =
    if (url.contains("pot=")) url
    else url + (if (url.contains("?")) "&" else "?") + "pot=" + java.net.URLEncoder.encode(pot, "UTF-8")
