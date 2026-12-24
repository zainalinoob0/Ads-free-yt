package com.example.streamforge.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.view.Surface
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground service capturing the mobile screen (gaming/apps) and optional microphone
 * using Android MediaProjection + hardware H.264/AAC MediaCodec encoders.
 * Streams live over RTMP/RTMPS via [RtmpPublisher] and/or records a local MP4 via [MediaMuxer].
 */
class LiveBroadcastService : Service() {

    companion object {
        const val CHANNEL_ID = "alonetube_live_broadcast"
        private const val NOTIFICATION_ID = 4802

        const val ACTION_START = "com.example.alonetube.live.START"
        const val ACTION_STOP = "com.example.alonetube.live.STOP"
        const val ACTION_TOGGLE_MUTE = "com.example.alonetube.live.TOGGLE_MUTE"
        const val ACTION_TOGGLE_PAUSE = "com.example.alonetube.live.TOGGLE_PAUSE"
        const val ACTION_TOGGLE_SHIELD = "com.example.alonetube.live.TOGGLE_SHIELD"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private val _telemetry = MutableStateFlow(LiveTelemetry())
        val telemetry: StateFlow<LiveTelemetry> = _telemetry.asStateFlow()

        @Volatile
        var pendingConfig: LiveStreamConfig? = null

        @Volatile
        var onRecordingCompleted: ((File, String) -> Unit)? = null

        fun start(
            context: Context,
            resultCode: Int,
            data: Intent,
            config: LiveStreamConfig,
        ) {
            pendingConfig = config
            val intent = Intent(context, LiveBroadcastService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveBroadcastService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun toggleMute(context: Context) {
            val intent = Intent(context, LiveBroadcastService::class.java).apply {
                action = ACTION_TOGGLE_MUTE
            }
            runCatching { context.startService(intent) }
        }

        fun togglePause(context: Context) {
            val intent = Intent(context, LiveBroadcastService::class.java).apply {
                action = ACTION_TOGGLE_PAUSE
            }
            runCatching { context.startService(intent) }
        }

        fun toggleShield(context: Context) {
            val intent = Intent(context, LiveBroadcastService::class.java).apply {
                action = ACTION_TOGGLE_SHIELD
            }
            runCatching { context.startService(intent) }
        }

        fun clearError() {
            if (_telemetry.value.status == LiveStatus.ERROR) {
                _telemetry.value = LiveTelemetry()
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var videoEncoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var rtmpPublisher: RtmpPublisher? = null
    private var muxer: MediaMuxer? = null
    private var muxerLock = Any()
    private var muxerStarted = false
    private var muxerVideoTrack = -1
    private var muxerAudioTrack = -1
    private var outputFile: File? = null
    private var activeConfig: LiveStreamConfig? = null

    private var videoJob: Job? = null
    private var audioFeedJob: Job? = null
    private var audioDrainJob: Job? = null
    private var statsJob: Job? = null

    @Volatile private var running = false
    @Volatile private var micMuted = false
    @Volatile private var videoPaused = false
    @Volatile private var shieldActive = false
    @Volatile private var micMutedBeforeShield = false
    @Volatile private var reconnecting = false
    @Volatile private var startNano = 0L
    @Volatile private var framesSent = 0L
    @Volatile private var droppedFrames = 0L
    @Volatile private var consecutiveSendFailures = 0
    @Volatile private var recordedBytes = 0L
    @Volatile private var cachedVideoFormat: MediaFormat? = null
    @Volatile private var cachedAudioFormat: MediaFormat? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopBroadcast(isError = false, message = "Live stream ended")
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                micMuted = !micMuted
                _telemetry.update { it.copy(micMuted = micMuted) }
                updateNotification()
                return START_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                videoPaused = !videoPaused
                _telemetry.update {
                    it.copy(
                        status = if (videoPaused) LiveStatus.PAUSED else LiveStatus.LIVE,
                        statusMessage = when {
                            shieldActive -> "SHIELD ACTIVE — Screen hidden from viewers"
                            videoPaused -> "Video paused (tap Resume)"
                            it.mode == LiveBroadcastMode.RTMP_LIVE -> "LIVE"
                            else -> "Recording screen"
                        },
                    )
                }
                updateNotification()
                return START_STICKY
            }
            ACTION_TOGGLE_SHIELD -> {
                shieldActive = !shieldActive
                if (activeConfig?.shieldAutoMuteMic == true) {
                    if (shieldActive) {
                        micMutedBeforeShield = micMuted
                        micMuted = true
                    } else {
                        micMuted = micMutedBeforeShield
                    }
                }
                _telemetry.update {
                    it.copy(
                        shieldActive = shieldActive,
                        micMuted = micMuted,
                        statusMessage = when {
                            shieldActive -> "SHIELD ACTIVE — Screen hidden from viewers"
                            videoPaused -> "Video paused (tap Resume)"
                            it.mode == LiveBroadcastMode.RTMP_LIVE -> "LIVE on ${activeConfig?.platform?.label ?: "RTMP"}"
                            else -> "Recording screen"
                        },
                    )
                }
                updateNotification()
                return START_STICKY
            }
            ACTION_START -> {
                if (running) return START_STICKY
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val config = pendingConfig ?: LiveStreamConfig()
                if (data == null) {
                    _telemetry.value = LiveTelemetry(
                        status = LiveStatus.ERROR,
                        errorMessage = "Screen capture permission was not granted",
                        statusMessage = "Permission required",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                val hasMicPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val useMic = config.micEnabled && hasMicPerm
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (useMic) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    }
                } else {
                    0
                }
                val startedFg = runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification("Starting live stream…", config.title), fgsType)
                }.isSuccess
                if (!startedFg) {
                    _telemetry.value = LiveTelemetry(
                        status = LiveStatus.ERROR,
                        errorMessage = "Could not start live foreground service on this device",
                        statusMessage = "Service error",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                startBroadcast(resultCode, data, config, useMic)
            }
        }
        return START_NOT_STICKY
    }

    private fun startBroadcast(
        resultCode: Int,
        data: Intent,
        config: LiveStreamConfig,
        useMic: Boolean,
    ) {
        activeConfig = config
        running = true
        micMuted = !useMic
        videoPaused = false
        shieldActive = false
        micMutedBeforeShield = false
        reconnecting = false
        framesSent = 0L
        droppedFrames = 0L
        consecutiveSendFailures = 0
        recordedBytes = 0L
        cachedVideoFormat = null
        cachedAudioFormat = null
        muxerStarted = false
        muxerVideoTrack = -1
        muxerAudioTrack = -1

        _telemetry.value = LiveTelemetry(
            status = LiveStatus.CONNECTING,
            mode = config.mode,
            title = config.title,
            micMuted = micMuted,
            statusMessage = if (config.mode == LiveBroadcastMode.RTMP_LIVE) "Connecting to ${config.platform.label}…" else "Starting screen recorder…",
        )

        acquireWakeLock()

        scope.launch {
            runCatching {
                val width = config.resolvedWidth()
                val height = config.resolvedHeight()
                val fps = config.quality.fps
                val sampleRate = 44_100
                val isRtmp = config.mode == LiveBroadcastMode.RTMP_LIVE

                if (isRtmp) {
                    val publisher = RtmpPublisher()
                    publisher.connectAndPublish(
                        rtmpUrl = config.rtmpUrl,
                        streamKey = config.streamKey,
                        width = width,
                        height = height,
                        fps = fps,
                        videoBitrateKbps = config.quality.videoBitrateBps / 1000,
                        audioBitrateKbps = config.quality.audioBitrateBps / 1000,
                        sampleRate = sampleRate,
                        stereo = true,
                    )
                    rtmpPublisher = publisher
                }

                val shouldRecordLocal = !isRtmp || config.saveLocalCopy
                if (shouldRecordLocal) {
                    val dir = File(filesDir, "downloads/Downloaded Videos").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val safeTitle = config.title.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(40).ifEmpty { "LiveStream" }
                    val file = File(dir, "Live_${safeTitle}_$stamp.mp4")
                    outputFile = file
                    muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }

                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val projection = mpm.getMediaProjection(resultCode, data)
                    ?: error("Screen capture session could not be initialized")
                mediaProjection = projection
                projection.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        if (running) stopBroadcast(isError = false, message = "Screen sharing stopped")
                    }
                }, null)

                val vEnc = configureVideoEncoder(width, height, fps, config.quality.videoBitrateBps)
                videoEncoder = vEnc
                val surf = vEnc.createInputSurface()
                inputSurface = surf
                vEnc.start()

                val dpi = resources.displayMetrics.densityDpi
                virtualDisplay = projection.createVirtualDisplay(
                    "AloneTubeLive",
                    width,
                    height,
                    dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surf,
                    null,
                    null,
                )

                if (useMic) {
                    startAudioPipeline(sampleRate, config.quality.audioBitrateBps)
                }

                startNano = System.nanoTime()
                _telemetry.update {
                    it.copy(
                        status = LiveStatus.LIVE,
                        statusMessage = if (isRtmp) "LIVE on ${config.platform.label}" else "Recording screen (${config.quality.shortLabel})",
                        errorMessage = null,
                    )
                }
                updateNotification()

                startVideoDrainLoop()
                startStatsLoop()
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Failed to start live stream"
                stopBroadcast(isError = true, message = msg)
            }
        }
    }

    private fun configureVideoEncoder(
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
    ): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        }
        return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioPipeline(sampleRate: Int, bitrateBps: Int) {
        val channelMask = AudioFormat.CHANNEL_IN_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelMask, encoding).coerceAtLeast(4096)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelMask,
            encoding,
            minBuf * 2,
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return
        }
        val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, minBuf * 2)
        }
        val aEnc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }
        audioRecord = record
        audioEncoder = aEnc
        runCatching {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            }
        }
        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            }
        }
        record.startRecording()

        audioFeedJob = scope.launch {
            val buf = ByteArray(4096)
            while (isActive && running) {
                val read = record.read(buf, 0, buf.size)
                if (read > 0) {
                    if (micMuted) {
                        buf.fill(0, 0, read)
                    }
                    val idx = aEnc.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val inBuf = aEnc.getInputBuffer(idx)
                        inBuf?.clear()
                        inBuf?.put(buf, 0, read)
                        val ptsUs = (System.nanoTime() - startNano) / 1000L
                        aEnc.queueInputBuffer(idx, 0, read, ptsUs.coerceAtLeast(0L), 0)
                    }
                }
            }
        }

        audioDrainJob = scope.launch {
            val info = MediaCodec.BufferInfo()
            while (isActive && running) {
                val outIdx = runCatching { aEnc.dequeueOutputBuffer(info, 10_000) }.getOrDefault(-1)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = aEnc.outputFormat
                        cachedAudioFormat = fmt
                        fmt.getByteBuffer("csd-0")?.let { csd ->
                            val asc = ByteArray(csd.remaining()).also { csd.duplicate().get(it) }
                            runCatching { rtmpPublisher?.sendAacSequenceHeader(asc) }
                        }
                        tryStartMuxer()
                    }
                    outIdx >= 0 -> {
                        val outBuf = aEnc.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val data = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            outBuf.get(data)
                            val tsMs = (info.presentationTimeUs / 1000L).coerceAtLeast(0L)
                            runCatching { rtmpPublisher?.sendAudioFrame(data, tsMs) }
                            synchronized(muxerLock) {
                                if (muxerStarted && muxerAudioTrack >= 0) {
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    runCatching { muxer?.writeSampleData(muxerAudioTrack, outBuf, info) }
                                    recordedBytes += info.size
                                }
                            }
                        }
                        runCatching { aEnc.releaseOutputBuffer(outIdx, false) }
                    }
                }
            }
        }
    }

    private fun startVideoDrainLoop() {
        videoJob = scope.launch {
            val enc = videoEncoder ?: return@launch
            val info = MediaCodec.BufferInfo()
            while (isActive && running) {
                val outIdx = runCatching { enc.dequeueOutputBuffer(info, 10_000) }.getOrDefault(-1)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = enc.outputFormat
                        cachedVideoFormat = fmt
                        val sps = fmt.getByteBuffer("csd-0")?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }
                        val pps = fmt.getByteBuffer("csd-1")?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }
                        if (sps != null && pps != null) {
                            runCatching { rtmpPublisher?.sendAvcSequenceHeader(sps, pps) }
                        }
                        tryStartMuxer()
                    }
                    outIdx >= 0 -> {
                        val outBuf = enc.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && !videoPaused && !shieldActive) {
                            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val data = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.get(data)
                                val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                val tsMs = (info.presentationTimeUs / 1000L).coerceAtLeast(0L)
                                val pub = rtmpPublisher
                                val sentOk = if (pub != null && !reconnecting) {
                                    runCatching { pub.sendVideoFrame(data, tsMs, isKey) }.isSuccess
                                } else {
                                    pub == null
                                }
                                if (sentOk) {
                                    framesSent++
                                    consecutiveSendFailures = 0
                                } else {
                                    droppedFrames++
                                    consecutiveSendFailures++
                                }

                                synchronized(muxerLock) {
                                    if (muxerStarted && muxerVideoTrack >= 0) {
                                        outBuf.position(info.offset)
                                        outBuf.limit(info.offset + info.size)
                                        runCatching { muxer?.writeSampleData(muxerVideoTrack, outBuf, info) }
                                        recordedBytes += info.size
                                    }
                                }
                                if (pub != null && !sentOk && consecutiveSendFailures >= 30 && !reconnecting) {
                                    if (activeConfig?.autoReconnect == true) {
                                        val recovered = tryReconnectRtmp()
                                        if (!recovered && running) {
                                            stopBroadcast(isError = true, message = "Lost connection to streaming server")
                                            runCatching { enc.releaseOutputBuffer(outIdx, false) }
                                            return@launch
                                        }
                                    } else {
                                        stopBroadcast(isError = true, message = "Lost connection to streaming server")
                                        runCatching { enc.releaseOutputBuffer(outIdx, false) }
                                        return@launch
                                    }
                                }
                            }
                        }
                        runCatching { enc.releaseOutputBuffer(outIdx, false) }
                    }
                }
            }
        }
    }

    private suspend fun tryReconnectRtmp(): Boolean {
        val cfg = activeConfig ?: return false
        reconnecting = true
        val backoffs = listOf(2_000L, 4_000L, 6_000L)
        for ((idx, waitMs) in backoffs.withIndex()) {
            if (!running) {
                reconnecting = false
                return false
            }
            _telemetry.update {
                it.copy(
                    status = LiveStatus.CONNECTING,
                    statusMessage = "Reconnecting… (${idx + 1}/${backoffs.size})",
                )
            }
            updateNotification()
            runCatching { rtmpPublisher?.close() }
            rtmpPublisher = null
            delay(waitMs)
            val attempt = runCatching {
                val pub = RtmpPublisher()
                pub.connectAndPublish(
                    rtmpUrl = cfg.rtmpUrl,
                    streamKey = cfg.streamKey,
                    width = cfg.resolvedWidth(),
                    height = cfg.resolvedHeight(),
                    fps = cfg.quality.fps,
                    videoBitrateKbps = cfg.quality.videoBitrateBps / 1000,
                    audioBitrateKbps = cfg.quality.audioBitrateBps / 1000,
                    sampleRate = 44_100,
                    stereo = true,
                )
                cachedVideoFormat?.let { vFmt ->
                    val sps = vFmt.getByteBuffer("csd-0")?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }
                    val pps = vFmt.getByteBuffer("csd-1")?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }
                    if (sps != null && pps != null) pub.sendAvcSequenceHeader(sps, pps)
                }
                cachedAudioFormat?.getByteBuffer("csd-0")?.let { csd ->
                    val asc = ByteArray(csd.remaining()).also { csd.duplicate().get(it) }
                    pub.sendAacSequenceHeader(asc)
                }
                pub
            }
            if (attempt.isSuccess) {
                rtmpPublisher = attempt.getOrNull()
                consecutiveSendFailures = 0
                reconnecting = false
                _telemetry.update {
                    it.copy(
                        status = if (videoPaused) LiveStatus.PAUSED else LiveStatus.LIVE,
                        statusMessage = if (shieldActive) "SHIELD ACTIVE — Screen hidden from viewers" else "Reconnected • LIVE on ${cfg.platform.label}",
                    )
                }
                updateNotification()
                return true
            }
        }
        reconnecting = false
        return false
    }

    private fun tryStartMuxer() {
        synchronized(muxerLock) {
            val m = muxer ?: return
            if (muxerStarted) return
            val vFmt = cachedVideoFormat ?: return
            val expectAudio = audioEncoder != null
            val aFmt = cachedAudioFormat
            if (expectAudio && aFmt == null) return
            runCatching {
                muxerVideoTrack = m.addTrack(vFmt)
                if (aFmt != null) muxerAudioTrack = m.addTrack(aFmt)
                m.start()
                muxerStarted = true
            }
        }
    }

    private fun startStatsLoop() {
        statsJob = scope.launch {
            var lastBytes = 0L
            var lastFrames = 0L
            while (isActive && running) {
                delay(1000L)
                val elapsedSec = ((System.nanoTime() - startNano) / 1_000_000_000L).coerceAtLeast(0L)
                val curBytes = (rtmpPublisher?.getTotalBytesSent() ?: 0L) + recordedBytes
                val curFrames = framesSent
                val deltaBytes = (curBytes - lastBytes).coerceAtLeast(0L)
                val deltaFrames = (curFrames - lastFrames).coerceAtLeast(0L)
                lastBytes = curBytes
                lastFrames = curFrames
                val kbps = ((deltaBytes * 8L) / 1000L).toInt()
                _telemetry.update {
                    it.copy(
                        elapsedSeconds = elapsedSec,
                        bitrateKbps = kbps,
                        fps = deltaFrames.toInt(),
                        bytesSent = curBytes,
                        framesSent = curFrames,
                        droppedFrames = droppedFrames,
                    )
                }
                updateNotification()
            }
        }
    }

    private fun stopBroadcast(isError: Boolean, message: String) {
        if (!running && !isError) {
            stopSelf()
            return
        }
        running = false
        videoJob?.cancel(); videoJob = null
        audioFeedJob?.cancel(); audioFeedJob = null
        audioDrainJob?.cancel(); audioDrainJob = null
        statsJob?.cancel(); statsJob = null

        runCatching { virtualDisplay?.release() }; virtualDisplay = null
        runCatching { mediaProjection?.stop() }; mediaProjection = null
        runCatching { noiseSuppressor?.release() }; noiseSuppressor = null
        runCatching { echoCanceler?.release() }; echoCanceler = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }; audioRecord = null
        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }; audioEncoder = null
        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }; videoEncoder = null
        runCatching { inputSurface?.release() }; inputSurface = null
        runCatching { rtmpPublisher?.close() }; rtmpPublisher = null

        var savedFile: File? = null
        synchronized(muxerLock) {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
            savedFile = outputFile?.takeIf { it.exists() && it.length() > 1024L }
        }
        savedFile?.let { file ->
            val title = activeConfig?.title ?: "Live Recording"
            runCatching { onRecordingCompleted?.invoke(file, "$title.mp4") }
        }
        releaseWakeLock()

        _telemetry.update {
            it.copy(
                status = if (isError) LiveStatus.ERROR else LiveStatus.IDLE,
                statusMessage = message,
                errorMessage = if (isError) message else null,
                shieldActive = false,
                bitrateKbps = 0,
                fps = 0,
                lastRecordingPath = savedFile?.absolutePath ?: it.lastRecordingPath,
            )
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AloneTube::LiveBroadcast").apply {
                acquire(4 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private fun updateNotification() {
        val t = _telemetry.value
        val mm = t.elapsedSeconds / 60
        val ss = t.elapsedSeconds % 60
        val timer = String.format(Locale.US, "%02d:%02d", mm, ss)
        val statusText = when {
            t.shieldActive -> "SHIELD ON • $timer"
            t.status == LiveStatus.PAUSED -> "Paused • $timer"
            t.status == LiveStatus.LIVE -> "${if (t.mode == LiveBroadcastMode.RTMP_LIVE) "LIVE" else "REC"} • $timer • ${t.bitrateKbps} kbps"
            else -> t.statusMessage
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(NOTIFICATION_ID, buildNotification(statusText, t.title.ifBlank { "AloneTube Live" }))
    }

    private fun buildNotification(contentText: String, title: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LiveBroadcastService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val muteIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, LiveBroadcastService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val shieldIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, LiveBroadcastService::class.java).apply { action = ACTION_TOGGLE_SHIELD },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, if (shieldActive) "Shield OFF" else "Shield ON", shieldIntent)
            .addAction(0, if (micMuted) "Unmute" else "Mute", muteIntent)
            .addAction(0, "Stop Live", stopIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Live Streaming",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "Shows live broadcast status, timer, and quick stop controls"
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        if (running) stopBroadcast(isError = false, message = "Live stream stopped")
        scope.cancel()
        super.onDestroy()
    }
}
