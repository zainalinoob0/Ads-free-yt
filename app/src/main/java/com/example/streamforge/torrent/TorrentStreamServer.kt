package com.example.streamforge.torrent

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Local loopback HTTP 1.1 server bound strictly to 127.0.0.1 for feeding sequential
 * torrent pieces or WebSeed byte ranges directly to ExoPlayer.
 * Endpoint pattern: http://127.0.0.1:<port>/<infoHash>/stream.mp4
 */
class TorrentStreamServer(
    private val httpClient: OkHttpClient,
    private val preferredPort: Int = 8888,
) {
    sealed class StreamSource {
        data class LocalFile(val file: File, val mimeType: String = "video/mp4") : StreamSource()
        data class RemoteWebSeed(val url: String, val mimeType: String = "video/mp4") : StreamSource()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sources = ConcurrentHashMap<String, StreamSource>()
    private var serverSocket: ServerSocket? = null

    private val _boundPort = MutableStateFlow<Int?>(null)
    val boundPort: StateFlow<Int?> = _boundPort.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    fun start() {
        if (_isRunning.value) return
        scope.launch {
            val socket = runCatching {
                ServerSocket(preferredPort, 16, InetAddress.getByName("127.0.0.1"))
            }.getOrElse {
                runCatching {
                    ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
                }.getOrNull()
            } ?: return@launch

            serverSocket = socket
            _boundPort.value = socket.localPort
            _isRunning.value = true

            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
            _isRunning.value = false
        }
    }

    fun registerSource(hash: String, source: StreamSource): String {
        val cleanHash = hash.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "stream" }
        sources[cleanHash] = source
        if (!_isRunning.value) start()
        val port = _boundPort.value ?: preferredPort
        return "http://127.0.0.1:$port/$cleanHash/stream.mp4"
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        _isRunning.value = false
        _boundPort.value = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 20_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val path = parts[1].substringBefore('?')

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val segments = path.trim('/').split('/')
            val hash = segments.firstOrNull()?.lowercase().orEmpty()
            val source = sources[hash]
            val out = BufferedOutputStream(client.getOutputStream())

            if (source == null) {
                val msg = "Stream hash not registered".toByteArray()
                out.write(
                    ("HTTP/1.1 404 Not Found\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n").toByteArray(),
                )
                out.write(msg)
                out.flush()
                return
            }

            val rangeHeader = headers["range"]
            when (source) {
                is StreamSource.LocalFile -> serveLocalFile(source, rangeHeader, out)
                is StreamSource.RemoteWebSeed -> proxyWebSeed(source, rangeHeader, out)
            }
        }
    }

    private fun serveLocalFile(
        source: StreamSource.LocalFile,
        rangeHeader: String?,
        out: BufferedOutputStream,
    ) {
        if (!source.file.exists()) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return
        }
        val totalLen = source.file.length()
        val (start, end, isPartial) = parseRange(rangeHeader, totalLen)
        val contentLen = (end - start + 1).coerceAtLeast(0L)

        val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n"
        val headerBuilder = StringBuilder(statusLine)
            .append("Content-Type: ${source.mimeType}\r\n")
            .append("Accept-Ranges: bytes\r\n")
            .append("Content-Length: $contentLen\r\n")
            .append("Connection: close\r\n")
        if (isPartial) {
            headerBuilder.append("Content-Range: bytes $start-$end/$totalLen\r\n")
        }
        headerBuilder.append("\r\n")
        out.write(headerBuilder.toString().toByteArray())

        RandomAccessFile(source.file, "r").use { raf ->
            raf.seek(start)
            val buffer = ByteArray(16 * 1024)
            var remaining = contentLen
            while (remaining > 0) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = raf.read(buffer, 0, toRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                remaining -= read
            }
        }
        out.flush()
    }

    private fun proxyWebSeed(
        source: StreamSource.RemoteWebSeed,
        rangeHeader: String?,
        out: BufferedOutputStream,
    ) {
        val reqBuilder = Request.Builder().url(source.url)
        if (!rangeHeader.isNullOrBlank()) {
            reqBuilder.header("Range", rangeHeader)
        }
        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                val code = res.code
                val message = res.message.ifEmpty { if (code == 206) "Partial Content" else "OK" }
                val body = res.body ?: return
                val contentType = res.header("Content-Type") ?: source.mimeType
                val contentLength = res.header("Content-Length")
                val contentRange = res.header("Content-Range")

                val headerBuilder = StringBuilder("HTTP/1.1 $code $message\r\n")
                    .append("Content-Type: $contentType\r\n")
                    .append("Accept-Ranges: bytes\r\n")
                    .append("Connection: close\r\n")
                if (contentLength != null) headerBuilder.append("Content-Length: $contentLength\r\n")
                if (contentRange != null) headerBuilder.append("Content-Range: $contentRange\r\n")
                headerBuilder.append("\r\n")
                out.write(headerBuilder.toString().toByteArray())

                body.byteStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                }
                out.flush()
            }
        }.onFailure {
            runCatching {
                out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                out.flush()
            }
        }
    }

    private fun parseRange(rangeHeader: String?, totalLength: Long): Triple<Long, Long, Boolean> {
        if (rangeHeader.isNullOrBlank() || !rangeHeader.startsWith("bytes=")) {
            return Triple(0L, (totalLength - 1).coerceAtLeast(0L), false)
        }
        val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
        val bounds = spec.split('-')
        val start = bounds.getOrNull(0)?.toLongOrNull() ?: 0L
        val end = bounds.getOrNull(1)?.toLongOrNull()?.coerceAtMost(totalLength - 1)
            ?: (totalLength - 1).coerceAtLeast(0L)
        return Triple(start.coerceIn(0L, (totalLength - 1).coerceAtLeast(0L)), end, true)
    }
}
