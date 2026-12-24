package com.example.streamforge.live

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.net.ssl.SSLSocketFactory
import kotlin.math.min

/**
 * Pure-Kotlin RTMP/RTMPS publisher supporting H.264 (AVC) video + AAC-LC audio.
 * Compatible with YouTube Live, Twitch, Kick (RTMPS), Facebook Live (RTMPS), and custom ingest servers.
 */
class RtmpPublisher : Closeable {

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: BufferedOutputStream? = null

    private var outChunkSize = 128
    private var inChunkSize = 128
    private var nextTxId = 1.0
    private var streamId = 1

    private val writeLock = Any()
    private val bytesSentLock = Any()
    private var totalBytesSent = 0L

    private var videoConfigSent = false
    private var audioConfigSent = false

    @Volatile
    var isConnected: Boolean = false
        private set

    fun getTotalBytesSent(): Long = synchronized(bytesSentLock) { totalBytesSent }

    private data class ParsedEndpoint(
        val useTls: Boolean,
        val host: String,
        val port: Int,
        val app: String,
        val tcUrl: String,
    )

    private fun parseEndpoint(rawUrl: String): ParsedEndpoint {
        val trimmed = rawUrl.trim()
        require(trimmed.startsWith("rtmp://", ignoreCase = true) || trimmed.startsWith("rtmps://", ignoreCase = true)) {
            "Stream URL must start with rtmp:// or rtmps://"
        }
        val uri = URI(trimmed)
        val useTls = uri.scheme.equals("rtmps", ignoreCase = true)
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("Invalid stream server host")
        val port = if (uri.port > 0) uri.port else if (useTls) 443 else 1935
        val rawPath = uri.path?.trim('/') ?: ""
        val app = rawPath.ifBlank { "live2" }
        val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
        val tcUrl = "${if (useTls) "rtmps" else "rtmp"}://$host:$port/$app$query"
        return ParsedEndpoint(useTls, host, port, app, tcUrl)
    }

    fun connectAndPublish(
        rtmpUrl: String,
        streamKey: String,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateKbps: Int,
        audioBitrateKbps: Int,
        sampleRate: Int,
        stereo: Boolean,
    ) {
        val cleanKey = streamKey.trim()
        require(cleanKey.isNotEmpty()) { "Stream key is required to go live" }
        val ep = parseEndpoint(rtmpUrl)

        val sock = if (ep.useTls) {
            (SSLSocketFactory.getDefault().createSocket() as Socket).apply {
                connect(InetSocketAddress(ep.host, ep.port), 10_000)
            }
        } else {
            Socket().apply {
                connect(InetSocketAddress(ep.host, ep.port), 10_000)
            }
        }
        sock.soTimeout = 10_000
        sock.tcpNoDelay = true
        sock.sendBufferSize = 256 * 1024

        socket = sock
        input = DataInputStream(BufferedInputStream(sock.getInputStream(), 32 * 1024))
        output = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
        outChunkSize = 128
        inChunkSize = 128
        videoConfigSent = false
        audioConfigSent = false
        nextTxId = 1.0
        synchronized(bytesSentLock) { totalBytesSent = 0L }

        performHandshake()
        setOutboundChunkSize(4096)

        // 1. connect
        val connectTx = nextTxId++
        val connectObj = linkedMapOf<String, Any?>(
            "app" to ep.app,
            "flashVer" to "FMLE/3.0 (compatible; AloneTube/1.0)",
            "tcUrl" to ep.tcUrl,
            "fpad" to false,
            "capabilities" to 15.0,
            "audioCodecs" to 3191.0,
            "videoCodecs" to 252.0,
            "videoFunction" to 1.0,
            "type" to "nonprivate",
        )
        sendAmfCommand("connect", connectTx, connectObj)
        waitForCommandResult(connectTx, "connect")

        // 2. releaseStream + FCPublish (best-effort compatibility with YouTube/Twitch/Kick)
        sendAmfCommand("releaseStream", nextTxId++, null, cleanKey)
        sendAmfCommand("FCPublish", nextTxId++, null, cleanKey)

        // 3. createStream
        val createTx = nextTxId++
        sendAmfCommand("createStream", createTx, null)
        val createdStreamId = waitForCreateStreamResult(createTx)
        streamId = createdStreamId

        // 4. publish
        val pubTx = nextTxId++
        sendAmfCommand("publish", pubTx, null, cleanKey, "live", msgStreamId = streamId)
        waitForPublishStart()

        // 5. @setDataFrame onMetaData
        val meta = linkedMapOf<String, Any?>(
            "width" to width.toDouble(),
            "height" to height.toDouble(),
            "videodatarate" to videoBitrateKbps.toDouble(),
            "framerate" to fps.toDouble(),
            "videocodecid" to 7.0,
            "audiodatarate" to audioBitrateKbps.toDouble(),
            "audiosamplerate" to sampleRate.toDouble(),
            "audiosamplesize" to 16.0,
            "stereo" to stereo,
            "audiocodecid" to 10.0,
            "encoder" to "AloneTube Live 1.0",
        )
        val metaBytes = ByteArrayOutputStream().apply {
            writeAmfString(this, "@setDataFrame")
            writeAmfString(this, "onMetaData")
            writeEcmaArray(this, meta)
        }.toByteArray()
        writeChunkedMessage(
            csid = 4,
            msgType = 18,
            msgStreamId = streamId,
            timestampMs = 0,
            payload = metaBytes,
        )

        isConnected = true
    }

    fun sendAvcSequenceHeader(sps: ByteArray, pps: ByteArray) {
        if (!isConnected || sps.isEmpty() || pps.isEmpty()) return
        val cleanSps = stripStartCode(sps)
        val cleanPps = stripStartCode(pps)
        if (cleanSps.size < 4 || cleanPps.isEmpty()) return

        val record = ByteArrayOutputStream().apply {
            write(0x01) // configurationVersion
            write(cleanSps[1].toInt() and 0xFF) // AVCProfileIndication
            write(cleanSps[2].toInt() and 0xFF) // profile_compatibility
            write(cleanSps[3].toInt() and 0xFF) // AVCLevelIndication
            write(0xFF) // lengthSizeMinusOne = 3 (4-byte NAL length)
            write(0xE1) // numOfSequenceParameterSets = 1
            write((cleanSps.size ushr 8) and 0xFF)
            write(cleanSps.size and 0xFF)
            write(cleanSps)
            write(0x01) // numOfPictureParameterSets = 1
            write((cleanPps.size ushr 8) and 0xFF)
            write(cleanPps.size and 0xFF)
            write(cleanPps)
        }.toByteArray()

        val flv = ByteArrayOutputStream(5 + record.size).apply {
            write(0x17) // keyframe + AVC
            write(0x00) // AVC sequence header
            write(0x00); write(0x00); write(0x00) // composition time 0
            write(record)
        }.toByteArray()

        writeChunkedMessage(csid = 6, msgType = 9, msgStreamId = streamId, timestampMs = 0, payload = flv)
        videoConfigSent = true
    }

    fun sendVideoFrame(annexBOrAvcc: ByteArray, timestampMs: Long, isKeyFrame: Boolean) {
        if (!isConnected || !videoConfigSent || annexBOrAvcc.isEmpty()) return
        val avcc = toAvccNalUnits(annexBOrAvcc)
        if (avcc.isEmpty()) return

        val flv = ByteArrayOutputStream(5 + avcc.size).apply {
            write(if (isKeyFrame) 0x17 else 0x27)
            write(0x01) // AVC NALU
            write(0x00); write(0x00); write(0x00) // CTS = 0
            write(avcc)
        }.toByteArray()

        writeChunkedMessage(
            csid = 6,
            msgType = 9,
            msgStreamId = streamId,
            timestampMs = timestampMs.coerceAtLeast(0L).toInt(),
            payload = flv,
        )
    }

    fun sendAacSequenceHeader(audioSpecificConfig: ByteArray) {
        if (!isConnected || audioSpecificConfig.isEmpty()) return
        val flv = ByteArray(2 + audioSpecificConfig.size)
        flv[0] = 0xAF.toByte() // AAC, 44kHz, 16-bit, stereo
        flv[1] = 0x00 // AudioSpecificConfig
        System.arraycopy(audioSpecificConfig, 0, flv, 2, audioSpecificConfig.size)
        writeChunkedMessage(csid = 5, msgType = 8, msgStreamId = streamId, timestampMs = 0, payload = flv)
        audioConfigSent = true
    }

    fun sendAudioFrame(rawAac: ByteArray, timestampMs: Long) {
        if (!isConnected || !audioConfigSent || rawAac.isEmpty()) return
        val flv = ByteArray(2 + rawAac.size)
        flv[0] = 0xAF.toByte()
        flv[1] = 0x01 // Raw AAC frame
        System.arraycopy(rawAac, 0, flv, 2, rawAac.size)
        writeChunkedMessage(
            csid = 5,
            msgType = 8,
            msgStreamId = streamId,
            timestampMs = timestampMs.coerceAtLeast(0L).toInt(),
            payload = flv,
        )
    }

    override fun close() {
        isConnected = false
        runCatching {
            if (output != null && streamId > 0) {
                sendAmfCommand("FCUnpublish", nextTxId++, null)
                sendAmfCommand("deleteStream", nextTxId++, null, streamId.toDouble())
            }
        }
        runCatching { output?.flush() }
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }

    private fun performHandshake() {
        val out = output ?: error("RTMP output closed")
        val inp = input ?: error("RTMP input closed")

        val c1 = ByteArray(1536)
        SecureRandom().nextBytes(c1)
        // timestamp = 0, version = 0
        for (i in 0 until 8) c1[i] = 0

        synchronized(writeLock) {
            out.write(0x03) // C0
            out.write(c1) // C1
            out.flush()
        }

        val s0 = inp.readUnsignedByte()
        if (s0 != 0x03) error("Unsupported RTMP version from server: $s0")

        val s1 = ByteArray(1536)
        inp.readFully(s1)
        val s2 = ByteArray(1536)
        inp.readFully(s2)

        // C2 echoes S1
        synchronized(writeLock) {
            out.write(s1)
            out.flush()
        }
    }

    private fun setOutboundChunkSize(size: Int) {
        val payload = ByteBuffer.allocate(4).putInt(size).array()
        writeChunkedMessage(csid = 2, msgType = 1, msgStreamId = 0, timestampMs = 0, payload = payload)
        outChunkSize = size
    }

    private fun writeChunkedMessage(
        csid: Int,
        msgType: Int,
        msgStreamId: Int,
        timestampMs: Int,
        payload: ByteArray,
    ) {
        val out = output ?: error("RTMP disconnected")
        val useExtTs = timestampMs >= 0xFFFFFF
        val headerTs = if (useExtTs) 0xFFFFFF else (timestampMs and 0xFFFFFF)

        synchronized(writeLock) {
            var offset = 0
            var first = true
            var written = 0L
            while (offset < payload.size || (payload.isEmpty() && first)) {
                if (first) {
                    out.write(csid and 0x3F) // fmt 0
                    writeU24BE(out, headerTs)
                    writeU24BE(out, payload.size)
                    out.write(msgType and 0xFF)
                    writeI32LE(out, msgStreamId)
                    if (useExtTs) writeI32BE(out, timestampMs)
                    written += if (useExtTs) 16 else 12
                    first = false
                } else {
                    out.write(0xC0 or (csid and 0x3F)) // fmt 3
                    written += 1
                    if (useExtTs) {
                        writeI32BE(out, timestampMs)
                        written += 4
                    }
                }
                val chunkLen = min(outChunkSize, payload.size - offset)
                if (chunkLen > 0) {
                    out.write(payload, offset, chunkLen)
                    offset += chunkLen
                    written += chunkLen
                }
            }
            out.flush()
            synchronized(bytesSentLock) { totalBytesSent += written }
        }
    }

    private data class IncomingMessage(
        val msgType: Int,
        val msgStreamId: Int,
        val payload: ByteArray,
    )

    private data class ChunkHeaderState(
        var timestamp: Int = 0,
        var length: Int = 0,
        var msgType: Int = 0,
        var msgStreamId: Int = 0,
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream(),
    )

    private val chunkStates = HashMap<Int, ChunkHeaderState>()

    private fun readNextMessage(): IncomingMessage {
        val inp = input ?: throw EOFException("RTMP closed")
        while (true) {
            val basic = inp.readUnsignedByte()
            val fmt = (basic ushr 6) and 0x03
            var csid = basic and 0x3F
            if (csid == 0) csid = inp.readUnsignedByte() + 64
            else if (csid == 1) {
                val b1 = inp.readUnsignedByte()
                val b2 = inp.readUnsignedByte()
                csid = 64 + b1 + (b2 * 256)
            }

            val st = chunkStates.getOrPut(csid) { ChunkHeaderState() }
            when (fmt) {
                0 -> {
                    st.timestamp = readU24BE(inp)
                    st.length = readU24BE(inp)
                    st.msgType = inp.readUnsignedByte()
                    st.msgStreamId = readI32LE(inp)
                    if (st.timestamp == 0xFFFFFF) st.timestamp = inp.readInt()
                    st.buffer.reset()
                }
                1 -> {
                    val delta = readU24BE(inp)
                    st.length = readU24BE(inp)
                    st.msgType = inp.readUnsignedByte()
                    st.timestamp += if (delta == 0xFFFFFF) inp.readInt() else delta
                    st.buffer.reset()
                }
                2 -> {
                    val delta = readU24BE(inp)
                    st.timestamp += if (delta == 0xFFFFFF) inp.readInt() else delta
                }
                else -> Unit
            }

            val remaining = st.length - st.buffer.size()
            if (remaining > 0) {
                val toRead = min(inChunkSize, remaining)
                val tmp = ByteArray(toRead)
                inp.readFully(tmp)
                st.buffer.write(tmp)
            }

            if (st.buffer.size() >= st.length) {
                val data = st.buffer.toByteArray()
                st.buffer.reset()
                when (st.msgType) {
                    1 -> if (data.size >= 4) {
                        inChunkSize = ByteBuffer.wrap(data).int.coerceAtLeast(128)
                    }
                    4 -> {
                        // PingRequest -> reply PingResponse
                        if (data.size >= 6 && data[0].toInt() == 0 && data[1].toInt() == 6) {
                            val reply = data.copyOf()
                            reply[1] = 7
                            writeChunkedMessage(2, 4, 0, 0, reply)
                        }
                    }
                    else -> return IncomingMessage(st.msgType, st.msgStreamId, data)
                }
            }
        }
    }

    private fun waitForCommandResult(expectedTxId: Double, stepName: String) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val msg = readNextMessage()
            if (msg.msgType == 20) {
                val values = decodeAmf0(msg.payload)
                val cmd = values.getOrNull(0) as? String ?: continue
                val tx = (values.getOrNull(1) as? Number)?.toDouble() ?: -1.0
                if (cmd == "_error" && tx == expectedTxId) {
                    val desc = extractAmfDescription(values.getOrNull(3)) ?: "$stepName rejected by server"
                    error(desc)
                }
                if (cmd == "_result" && tx == expectedTxId) return
            }
        }
        error("Timed out waiting for server response during $stepName")
    }

    private fun waitForCreateStreamResult(expectedTxId: Double): Int {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val msg = readNextMessage()
            if (msg.msgType == 20) {
                val values = decodeAmf0(msg.payload)
                val cmd = values.getOrNull(0) as? String ?: continue
                val tx = (values.getOrNull(1) as? Number)?.toDouble() ?: -1.0
                if (cmd == "_error" && tx == expectedTxId) {
                    val desc = extractAmfDescription(values.getOrNull(3)) ?: "createStream rejected"
                    error(desc)
                }
                if (cmd == "_result" && tx == expectedTxId) {
                    return (values.getOrNull(3) as? Number)?.toInt() ?: 1
                }
            }
        }
        error("Timed out waiting for createStream")
    }

    private fun waitForPublishStart() {
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val msg = readNextMessage()
            if (msg.msgType == 20) {
                val values = decodeAmf0(msg.payload)
                val cmd = values.getOrNull(0) as? String ?: continue
                if (cmd == "onStatus") {
                    val info = values.getOrNull(3) as? Map<*, *>
                    val code = info?.get("code") as? String ?: ""
                    if (code.contains("Publish.Start")) return
                    if (code.contains("BadName") || code.contains("Rejected") || code.contains("Failed") || code.contains("Denied")) {
                        val desc = info?.get("description") as? String ?: code
                        error("Stream rejected: $desc")
                    }
                } else if (cmd == "_error") {
                    val desc = extractAmfDescription(values.getOrNull(3)) ?: "Publish rejected"
                    error(desc)
                }
            }
        }
        // Some ingest servers begin accepting media right away without explicit onStatus
    }

    private fun extractAmfDescription(obj: Any?): String? {
        val map = obj as? Map<*, *> ?: return null
        return (map["description"] as? String)?.takeIf { it.isNotBlank() }
            ?: (map["code"] as? String)?.takeIf { it.isNotBlank() }
    }

    private fun sendAmfCommand(
        name: String,
        txId: Double,
        commandObj: Map<String, Any?>?,
        vararg args: Any?,
        msgStreamId: Int = 0,
    ) {
        val bytes = ByteArrayOutputStream().apply {
            writeAmfString(this, name)
            writeAmfNumber(this, txId)
            if (commandObj != null) writeAmfObject(this, commandObj) else write(0x05) // null
            args.forEach { arg ->
                when (arg) {
                    null -> write(0x05)
                    is String -> writeAmfString(this, arg)
                    is Number -> writeAmfNumber(this, arg.toDouble())
                    is Boolean -> {
                        write(0x01)
                        write(if (arg) 1 else 0)
                    }
                }
            }
        }.toByteArray()
        writeChunkedMessage(csid = 3, msgType = 20, msgStreamId = msgStreamId, timestampMs = 0, payload = bytes)
    }

    private fun writeAmfString(out: ByteArrayOutputStream, s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        out.write(0x02)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun writeAmfRawKey(out: ByteArrayOutputStream, s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun writeAmfNumber(out: ByteArrayOutputStream, value: Double) {
        out.write(0x00)
        val bits = java.lang.Double.doubleToRawLongBits(value)
        for (shift in 56 downTo 0 step 8) {
            out.write(((bits ushr shift) and 0xFF).toInt())
        }
    }

    private fun writeAmfValue(out: ByteArrayOutputStream, value: Any?) {
        when (value) {
            null -> out.write(0x05)
            is Boolean -> {
                out.write(0x01)
                out.write(if (value) 1 else 0)
            }
            is Number -> writeAmfNumber(out, value.toDouble())
            is String -> writeAmfString(out, value)
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                writeAmfObject(out, value as Map<String, Any?>)
            }
            else -> writeAmfString(out, value.toString())
        }
    }

    private fun writeAmfObject(out: ByteArrayOutputStream, map: Map<String, Any?>) {
        out.write(0x03)
        for ((k, v) in map) {
            writeAmfRawKey(out, k)
            writeAmfValue(out, v)
        }
        out.write(0x00); out.write(0x00); out.write(0x09)
    }

    private fun writeEcmaArray(out: ByteArrayOutputStream, map: Map<String, Any?>) {
        out.write(0x08)
        writeI32BE(out, map.size)
        for ((k, v) in map) {
            writeAmfRawKey(out, k)
            writeAmfValue(out, v)
        }
        out.write(0x00); out.write(0x00); out.write(0x09)
    }

    private fun decodeAmf0(data: ByteArray): List<Any?> {
        val out = mutableListOf<Any?>()
        var pos = 0

        fun readU16(): Int {
            val v = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
            pos += 2
            return v
        }

        fun readOne(): Any? {
            if (pos >= data.size) return null
            return when (data[pos++].toInt() and 0xFF) {
                0x00 -> {
                    var bits = 0L
                    for (i in 0 until 8) bits = (bits shl 8) or (data[pos++].toLong() and 0xFF)
                    java.lang.Double.longBitsToDouble(bits)
                }
                0x01 -> data[pos++].toInt() != 0
                0x02 -> {
                    val len = readU16()
                    val s = String(data, pos, len, Charsets.UTF_8)
                    pos += len
                    s
                }
                0x03 -> {
                    val map = linkedMapOf<String, Any?>()
                    while (pos + 2 < data.size) {
                        val kLen = readU16()
                        if (kLen == 0 && pos < data.size && data[pos].toInt() == 0x09) {
                            pos++
                            break
                        }
                        val k = String(data, pos, kLen, Charsets.UTF_8)
                        pos += kLen
                        map[k] = readOne()
                    }
                    map
                }
                0x05, 0x06 -> null
                0x08 -> {
                    pos += 4 // approximate array length
                    val map = linkedMapOf<String, Any?>()
                    while (pos + 2 < data.size) {
                        val kLen = readU16()
                        if (kLen == 0 && pos < data.size && data[pos].toInt() == 0x09) {
                            pos++
                            break
                        }
                        val k = String(data, pos, kLen, Charsets.UTF_8)
                        pos += kLen
                        map[k] = readOne()
                    }
                    map
                }
                else -> null
            }
        }

        runCatching {
            while (pos < data.size) {
                out.add(readOne())
            }
        }
        return out
    }

    private fun stripStartCode(bytes: ByteArray): ByteArray = when {
        bytes.size >= 4 && bytes[0].toInt() == 0 && bytes[1].toInt() == 0 && bytes[2].toInt() == 0 && bytes[3].toInt() == 1 ->
            bytes.copyOfRange(4, bytes.size)
        bytes.size >= 3 && bytes[0].toInt() == 0 && bytes[1].toInt() == 0 && bytes[2].toInt() == 1 ->
            bytes.copyOfRange(3, bytes.size)
        else -> bytes
    }

    private fun toAvccNalUnits(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size + 16)
        val nals = mutableListOf<ByteArray>()
        var i = 0
        var nalStart = -1
        while (i < input.size) {
            val is4 = i + 3 < input.size && input[i].toInt() == 0 && input[i + 1].toInt() == 0 &&
                input[i + 2].toInt() == 0 && input[i + 3].toInt() == 1
            val is3 = !is4 && i + 2 < input.size && input[i].toInt() == 0 && input[i + 1].toInt() == 0 &&
                input[i + 2].toInt() == 1
            if (is4 || is3) {
                if (nalStart >= 0 && i > nalStart) {
                    nals.add(input.copyOfRange(nalStart, i))
                }
                i += if (is4) 4 else 3
                nalStart = i
            } else {
                i++
            }
        }
        if (nalStart >= 0 && nalStart < input.size) {
            nals.add(input.copyOfRange(nalStart, input.size))
        }
        if (nals.isEmpty()) {
            // Already single raw NALU without start code
            writeI32BE(out, input.size)
            out.write(input)
        } else {
            for (nal in nals) {
                if (nal.isEmpty()) continue
                val nalType = nal[0].toInt() and 0x1F
                if (nalType == 9) continue // skip AUD
                writeI32BE(out, nal.size)
                out.write(nal)
            }
        }
        return out.toByteArray()
    }

    private fun writeU24BE(out: BufferedOutputStream, v: Int) {
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun readU24BE(inp: DataInputStream): Int =
        (inp.readUnsignedByte() shl 16) or (inp.readUnsignedByte() shl 8) or inp.readUnsignedByte()

    private fun writeI32BE(out: java.io.OutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeI32LE(out: BufferedOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun readI32LE(inp: DataInputStream): Int {
        val b0 = inp.readUnsignedByte()
        val b1 = inp.readUnsignedByte()
        val b2 = inp.readUnsignedByte()
        val b3 = inp.readUnsignedByte()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }
}
