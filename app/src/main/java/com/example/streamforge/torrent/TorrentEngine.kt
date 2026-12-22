package com.example.streamforge.torrent

import android.content.Context
import android.net.Uri
import com.example.streamforge.model.PieceState
import com.example.streamforge.model.TorrentFileEntry
import com.example.streamforge.model.TorrentItem
import com.example.streamforge.model.TorrentStatus
import com.example.streamforge.net.SourceDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Pure-Kotlin BitTorrent metadata & sequential stream engine:
 * - Magnet URI parser (infohash, display name, trackers, BEP 19 web seeds)
 * - .torrent bencode decoder (announce list, files, piece length, total size)
 * - Real BEP 15 UDP tracker scrape/announce & HTTP tracker announce for live peer/seeder checks
 * - Real sequential WebSeed HTTP range streaming through TorrentStreamServer (127.0.0.1:8888)
 */
class TorrentEngine(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val streamServer: TorrentStreamServer,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val peerId = "-SF0100-" + (1..12).joinToString("") { Random.nextInt(10).toString() }

    private val torrentCacheDir: File = File(context.filesDir, "torrents").apply { mkdirs() }

    private val _torrents = MutableStateFlow<List<TorrentItem>>(emptyList())
    val torrents: StateFlow<List<TorrentItem>> = _torrents.asStateFlow()

    val serverPort: StateFlow<Int?> = streamServer.boundPort
    val serverRunning: StateFlow<Boolean> = streamServer.isRunning

    companion object {
        const val PREFETCH_WINDOW_PIECES = 10
        const val DISPLAY_PIECE_SLOTS = 48
    }

    init {
        streamServer.start()
    }

    fun addMagnet(magnetUri: String): TorrentItem? {
        val trimmed = magnetUri.trim()
        if (!trimmed.startsWith("magnet:", ignoreCase = true)) return null

        val query = trimmed.substringAfter('?', "")
        val params = query.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else pair.substring(0, idx).lowercase() to
                    runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
            }

        val xt = params.firstOrNull { it.first == "xt" }?.second.orEmpty()
        val infoHash = xt.substringAfter("urn:btih:", "").lowercase()
            .ifEmpty { sha1Hex(trimmed).take(40) }
        val displayName = params.firstOrNull { it.first == "dn" }?.second
            ?.takeIf { it.isNotBlank() } ?: "Torrent ${infoHash.take(8)}"
        val trackers = params.filter { it.first == "tr" }.map { it.second }.distinct()
        val webSeeds = params.filter { it.first == "ws" }.map { it.second }
            .filter { SourceDetector.isSafeWebUrl(it) }.distinct()

        val id = UUID.randomUUID().toString()
        val item = TorrentItem(
            id = id,
            infoHash = infoHash,
            name = displayName,
            magnetOrSource = trimmed,
            status = TorrentStatus.CHECKING_PEERS,
            statusMessage = if (webSeeds.isNotEmpty()) {
                "WebSeed detected • preparing local stream…"
            } else {
                "Checking peers on ${trackers.size} tracker(s)…"
            },
            trackers = trackers,
            webSeeds = webSeeds,
            pieceCount = DISPLAY_PIECE_SLOTS,
            pieceStates = List(DISPLAY_PIECE_SLOTS) { PieceState.MISSING },
        )

        _torrents.update { listOf(item) + it.filterNot { existing -> existing.infoHash == infoHash } }
        startTorrentSession(item)
        return item
    }

    suspend fun importTorrentFile(uri: Uri): Result<TorrentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read .torrent file")
            val parsed = decodeBencode(bytes) as? Map<*, *> ?: error("Invalid bencode root dictionary")
            val infoDict = parsed["info"] as? Map<*, *> ?: error("Missing info dictionary in .torrent")
            val infoName = (infoDict["name"] as? ByteArray)?.toString(Charsets.UTF_8) ?: "Unnamed Torrent"
            val pieceLength = (infoDict["piece length"] as? Long) ?: 262_144L

            val files = mutableListOf<TorrentFileEntry>()
            val singleLen = infoDict["length"] as? Long
            val totalSize = if (singleLen != null) {
                files.add(TorrentFileEntry(infoName, singleLen))
                singleLen
            } else {
                val fileList = infoDict["files"] as? List<*> ?: emptyList<Any>()
                var sum = 0L
                for (entry in fileList) {
                    val fMap = entry as? Map<*, *> ?: continue
                    val len = fMap["length"] as? Long ?: 0L
                    val pathParts = (fMap["path"] as? List<*>)
                        ?.mapNotNull { (it as? ByteArray)?.toString(Charsets.UTF_8) }
                        ?.joinToString("/") ?: "file"
                    files.add(TorrentFileEntry(pathParts, len))
                    sum += len
                }
                sum
            }

            val trackers = mutableListOf<String>()
            (parsed["announce"] as? ByteArray)?.toString(Charsets.UTF_8)?.let { trackers.add(it) }
            (parsed["announce-list"] as? List<*>)?.forEach { tier ->
                (tier as? List<*>)?.forEach { urlBytes ->
                    (urlBytes as? ByteArray)?.toString(Charsets.UTF_8)?.let { trackers.add(it) }
                }
            }

            val webSeeds = mutableListOf<String>()
            when (val urlList = parsed["url-list"]) {
                is ByteArray -> {
                    val ws = urlList.toString(Charsets.UTF_8)
                    if (SourceDetector.isSafeWebUrl(ws)) webSeeds.add(ws)
                }
                is List<*> -> urlList.forEach {
                    val ws = (it as? ByteArray)?.toString(Charsets.UTF_8).orEmpty()
                    if (SourceDetector.isSafeWebUrl(ws)) webSeeds.add(ws)
                }
            }

            val infoHash = extractInfoHashFromBytes(bytes) ?: sha1Hex(infoName + totalSize)
            val id = UUID.randomUUID().toString()
            val item = TorrentItem(
                id = id,
                infoHash = infoHash,
                name = infoName,
                magnetOrSource = uri.toString(),
                status = TorrentStatus.CHECKING_PEERS,
                statusMessage = "Loaded .torrent (${files.size} file(s)) • checking peers…",
                totalSizeBytes = totalSize,
                pieceLengthBytes = pieceLength,
                trackers = trackers.distinct(),
                webSeeds = webSeeds.distinct(),
                files = files,
                pieceCount = DISPLAY_PIECE_SLOTS,
                pieceStates = List(DISPLAY_PIECE_SLOTS) { PieceState.MISSING },
            )

            _torrents.update { listOf(item) + it.filterNot { e -> e.infoHash == infoHash } }
            startTorrentSession(item)
            item
        }
    }

    private fun startTorrentSession(item: TorrentItem) {
        activeJobs[item.id]?.cancel()
        val job = scope.launch {
            val webSeed = item.webSeeds.firstOrNull()
            if (webSeed != null) {
                val localUrl = streamServer.registerSource(
                    hash = item.infoHash,
                    source = TorrentStreamServer.StreamSource.RemoteWebSeed(webSeed),
                )
                updateItem(item.id) {
                    it.copy(
                        localStreamUrl = localUrl,
                        status = TorrentStatus.STREAMING_WEBSEED,
                        statusMessage = "Sequential WebSeed active on 127.0.0.1:${streamServer.boundPort.value ?: 8888}",
                    )
                }
                runSequentialWebSeedPrefetch(item.id, item.infoHash, webSeed)
                return@launch
            }

            // No WebSeed: query real trackers (BEP 15 UDP / HTTP) to report peer discovery
            var maxSeeders = 0
            var maxLeechers = 0
            var reachedAnyTracker = false
            for (tracker in item.trackers.take(5)) {
                val stats = queryTracker(tracker, item.infoHash)
                if (stats != null) {
                    reachedAnyTracker = true
                    maxSeeders = maxOf(maxSeeders, stats.first)
                    maxLeechers = maxOf(maxLeechers, stats.second)
                }
            }

            updateItem(item.id) {
                if (reachedAnyTracker) {
                    it.copy(
                        seeders = maxSeeders,
                        leechers = maxLeechers,
                        status = TorrentStatus.AWAITING_LIBTORRENT_PEERS,
                        statusMessage = "Trackers responded: $maxSeeders seed(s), $maxLeechers peer(s). Attach a BEP-19 WebSeed (ws=) or native libtorrent module for direct P2P wire streaming.",
                    )
                } else {
                    it.copy(
                        status = TorrentStatus.AWAITING_LIBTORRENT_PEERS,
                        statusMessage = if (item.trackers.isEmpty()) {
                            "No trackers or WebSeed (ws=) found in magnet link."
                        } else {
                            "Trackers unreachable on this network. Checking peers requires reachable trackers or a WebSeed (ws=)."
                        },
                    )
                }
            }
        }
        activeJobs[item.id] = job
    }

    private fun runSequentialWebSeedPrefetch(itemId: String, infoHash: String, webSeedUrl: String) {
        val outFile = File(torrentCacheDir, "${infoHash.take(16)}.part")
        runCatching {
            val headReq = Request.Builder().url(webSeedUrl).head().build()
            val totalLen = httpClient.newCall(headReq).execute().use { res ->
                res.header("Content-Length")?.toLongOrNull() ?: 0L
            }

            if (totalLen > 0L) {
                val pieceSize = (totalLen / DISPLAY_PIECE_SLOTS).coerceAtLeast(64 * 1024L)
                updateItem(itemId) {
                    it.copy(
                        totalSizeBytes = totalLen,
                        pieceLengthBytes = pieceSize,
                    )
                }
            }

            // Stream sequentially into local cache file for instant local range playback
            val req = Request.Builder().url(webSeedUrl).get().build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    updateItem(itemId) {
                        it.copy(
                            status = TorrentStatus.ERROR,
                            statusMessage = "WebSeed HTTP ${res.code}",
                        )
                    }
                    return@runCatching
                }
                val contentLength = res.body?.contentLength() ?: totalLen
                val expectedTotal = if (contentLength > 0L) contentLength else totalLen
                val bodyStream = res.body?.byteStream() ?: return@runCatching

                FileOutputStream(outFile).use { fos ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastReportTime = System.currentTimeMillis()
                    var bytesSinceReport = 0L

                    while (true) {
                        val read = bodyStream.read(buffer)
                        if (read <= 0) break
                        fos.write(buffer, 0, read)
                        downloaded += read
                        bytesSinceReport += read

                        val now = System.currentTimeMillis()
                        if (now - lastReportTime >= 450L) {
                            val elapsedSec = ((now - lastReportTime) / 1000.0).coerceAtLeast(0.1)
                            val speed = (bytesSinceReport / elapsedSec).toLong()
                            bytesSinceReport = 0L
                            lastReportTime = now

                            val progressRatio = if (expectedTotal > 0L) {
                                (downloaded.toDouble() / expectedTotal).coerceIn(0.0, 1.0)
                            } else 0.0
                            val readyCount = (progressRatio * DISPLAY_PIECE_SLOTS).toInt()
                            val states = List(DISPLAY_PIECE_SLOTS) { idx ->
                                when {
                                    idx < readyCount -> PieceState.READY
                                    idx < readyCount + PREFETCH_WINDOW_PIECES -> PieceState.FETCHING
                                    else -> PieceState.MISSING
                                }
                            }
                            updateItem(itemId) {
                                it.copy(
                                    downloadedBytes = downloaded,
                                    totalSizeBytes = expectedTotal,
                                    speedBytesPerSec = speed,
                                    pieceStates = states,
                                    prefetchHeadPiece = readyCount,
                                    status = TorrentStatus.STREAMING_WEBSEED,
                                    statusMessage = "Buffering sequential pieces (${(progressRatio * 100).toInt()}%) • 127.0.0.1:${streamServer.boundPort.value ?: 8888}",
                                )
                            }
                        }
                    }

                    // Once complete, switch local HTTP server to serve the cached file directly
                    val localUrl = streamServer.registerSource(
                        hash = infoHash,
                        source = TorrentStreamServer.StreamSource.LocalFile(outFile),
                    )
                    updateItem(itemId) {
                        it.copy(
                            downloadedBytes = downloaded,
                            totalSizeBytes = maxOf(expectedTotal, downloaded),
                            speedBytesPerSec = 0L,
                            pieceStates = List(DISPLAY_PIECE_SLOTS) { PieceState.READY },
                            prefetchHeadPiece = DISPLAY_PIECE_SLOTS,
                            localStreamUrl = localUrl,
                            status = TorrentStatus.COMPLETED,
                            statusMessage = "Ready offline via local server • 127.0.0.1:${streamServer.boundPort.value ?: 8888}",
                        )
                    }
                }
            }
        }.onFailure { err ->
            // Keep remote WebSeed proxy live even if prefetch failed
            updateItem(itemId) {
                it.copy(
                    status = TorrentStatus.STREAMING_WEBSEED,
                    statusMessage = "Live proxy stream ready (${err.localizedMessage?.take(48) ?: "retry"})",
                )
            }
        }
    }

    fun pauseOrResume(itemId: String) {
        val current = _torrents.value.firstOrNull { it.id == itemId } ?: return
        if (current.status == TorrentStatus.PAUSED) {
            startTorrentSession(current)
        } else {
            activeJobs[itemId]?.cancel()
            updateItem(itemId) {
                it.copy(
                    status = TorrentStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    statusMessage = "Paused",
                )
            }
        }
    }

    fun removeTorrent(itemId: String) {
        activeJobs[itemId]?.cancel()
        activeJobs.remove(itemId)
        val existing = _torrents.value.firstOrNull { it.id == itemId }
        if (existing != null) {
            File(torrentCacheDir, "${existing.infoHash.take(16)}.part").delete()
        }
        _torrents.update { list -> list.filterNot { it.id == itemId } }
    }

    private fun updateItem(id: String, transform: (TorrentItem) -> TorrentItem) {
        _torrents.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun queryTracker(trackerUrl: String, infoHashHex: String): Pair<Int, Int>? {
        val hashBytes = hexToBytes(infoHashHex) ?: return null
        if (hashBytes.size != 20) return null
        return when {
            trackerUrl.startsWith("udp://", ignoreCase = true) -> queryUdpTracker(trackerUrl, hashBytes)
            trackerUrl.startsWith("http://", ignoreCase = true) ||
                trackerUrl.startsWith("https://", ignoreCase = true) -> queryHttpTracker(trackerUrl, hashBytes)
            else -> null
        }
    }

    private fun queryHttpTracker(url: String, hashBytes: ByteArray): Pair<Int, Int>? = runCatching {
        val encodedHash = hashBytes.joinToString("") { "%02x".format(it).let { h -> "%$h" } }
        val sep = if (url.contains('?')) '&' else '?'
        val fullUrl = "$url${sep}info_hash=$encodedHash&peer_id=${URLEncoder.encode(peerId, "UTF-8")}&port=6881&uploaded=0&downloaded=0&left=1&compact=1"
        val req = Request.Builder().url(fullUrl).get().build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val bytes = res.body?.bytes() ?: return null
            val dict = decodeBencode(bytes) as? Map<*, *> ?: return null
            val complete = (dict["complete"] as? Long)?.toInt() ?: 0
            val incomplete = (dict["incomplete"] as? Long)?.toInt() ?: 0
            complete to incomplete
        }
    }.getOrNull()

    private fun queryUdpTracker(url: String, hashBytes: ByteArray): Pair<Int, Int>? = runCatching {
        val cleaned = url.removePrefix("udp://").substringBefore('/')
        val host = cleaned.substringBefore(':')
        val port = cleaned.substringAfter(':', "80").toIntOrNull() ?: 80
        val addr = InetAddress.getByName(host)

        DatagramSocket().use { socket ->
            socket.soTimeout = 2500
            // Step 1: BEP 15 connect
            val txId = Random.nextInt()
            val connectBuf = ByteBuffer.allocate(16)
                .putLong(0x41727101980L)
                .putInt(0)
                .putInt(txId)
            val connectPacket = DatagramPacket(connectBuf.array(), 16, addr, port)
            socket.send(connectPacket)

            val respBuf = ByteArray(16)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPacket)
            val parsedConn = ByteBuffer.wrap(respBuf)
            if (parsedConn.int != 0 || parsedConn.int != txId) return null
            val connectionId = parsedConn.long

            // Step 2: announce
            val announceTx = Random.nextInt()
            val announceBuf = ByteBuffer.allocate(98)
                .putLong(connectionId)
                .putInt(1)
                .putInt(announceTx)
                .put(hashBytes)
                .put(peerId.toByteArray(Charsets.ISO_8859_1))
                .putLong(0L)
                .putLong(1L)
                .putLong(0L)
                .putInt(0)
                .putInt(0)
                .putInt(Random.nextInt())
                .putInt(10)
                .putShort(6881.toShort())
            socket.send(DatagramPacket(announceBuf.array(), 98, addr, port))

            val annResp = ByteArray(256)
            val annPacket = DatagramPacket(annResp, annResp.size)
            socket.receive(annPacket)
            val annWrap = ByteBuffer.wrap(annResp, 0, annPacket.length)
            if (annWrap.int != 1 || annWrap.int != announceTx) return null
            annWrap.int // interval
            val leechers = annWrap.int
            val seeders = annWrap.int
            seeders.coerceAtLeast(0) to leechers.coerceAtLeast(0)
        }
    }.getOrNull()

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length != 40) return null
        return runCatching {
            ByteArray(20) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }

    private fun extractInfoHashFromBytes(data: ByteArray): String? {
        // Locate "4:info" dictionary span safely and SHA-1 hash its raw bytes
        val marker = "4:info".toByteArray(Charsets.ISO_8859_1)
        var startIdx = -1
        for (i in 0..(data.size - marker.size)) {
            var match = true
            for (j in marker.indices) {
                if (data[i + j] != marker[j]) {
                    match = false
                    break
                }
            }
            if (match) {
                startIdx = i + marker.size
                break
            }
        }
        if (startIdx < 0) return null
        val cursor = IntArray(1) { startIdx }
        decodeBencodeAt(data, cursor) ?: return null
        val endIdx = cursor[0]
        if (endIdx <= startIdx || endIdx > data.size) return null
        val slice = data.copyOfRange(startIdx, endIdx)
        return MessageDigest.getInstance("SHA-1").digest(slice).joinToString("") { "%02x".format(it) }
    }

    private fun decodeBencode(data: ByteArray): Any? = runCatching {
        decodeBencodeAt(data, IntArray(1) { 0 })
    }.getOrNull()

    private fun decodeBencodeAt(data: ByteArray, pos: IntArray): Any? {
        if (pos[0] >= data.size) return null
        return when (val ch = data[pos[0]].toInt().toChar()) {
            'i' -> {
                pos[0]++
                val end = data.indexOf('e'.code.toByte(), pos[0])
                if (end < 0) return null
                val num = String(data, pos[0], end - pos[0], Charsets.ISO_8859_1).toLongOrNull()
                pos[0] = end + 1
                num
            }
            'l' -> {
                pos[0]++
                val list = mutableListOf<Any?>()
                while (pos[0] < data.size && data[pos[0]] != 'e'.code.toByte()) {
                    list.add(decodeBencodeAt(data, pos))
                }
                pos[0]++
                list
            }
            'd' -> {
                pos[0]++
                val map = LinkedHashMap<String, Any?>()
                while (pos[0] < data.size && data[pos[0]] != 'e'.code.toByte()) {
                    val keyBytes = decodeBencodeAt(data, pos) as? ByteArray ?: return null
                    val key = keyBytes.toString(Charsets.UTF_8)
                    map[key] = decodeBencodeAt(data, pos)
                }
                pos[0]++
                map
            }
            in '0'..'9' -> {
                val colon = data.indexOf(':'.code.toByte(), pos[0])
                if (colon < 0) return null
                val len = String(data, pos[0], colon - pos[0], Charsets.ISO_8859_1).toIntOrNull() ?: return null
                pos[0] = colon + 1
                if (len < 0 || pos[0] + len > data.size) return null
                val out = data.copyOfRange(pos[0], pos[0] + len)
                pos[0] += len
                out
            }
            else -> null
        }
    }

    private fun ByteArray.indexOf(target: Byte, startIndex: Int): Int {
        for (i in startIndex until size) {
            if (this[i] == target) return i
        }
        return -1
    }
}
