package com.example.streamforge.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Combines separate adaptive video-only and audio-only media files into a single
 * playable MP4 or WebM file containing BOTH video and audio using Android's MediaExtractor + MediaMuxer.
 */
object MediaMuxerHelper {

    suspend fun muxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        isWebm: Boolean,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(videoFile.exists() && videoFile.length() > 0L) { "Video track file missing" }
            require(audioFile.exists() && audioFile.length() > 0L) { "Audio track file missing" }

            val videoExtractor = MediaExtractor()
            val audioExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null

            try {
                videoExtractor.setDataSource(videoFile.absolutePath)
                audioExtractor.setDataSource(audioFile.absolutePath)

                val videoTrackIdx = findTrackIndex(videoExtractor, "video/")
                    ?: error("No video track found")
                val audioTrackIdx = findTrackIndex(audioExtractor, "audio/")
                    ?: error("No audio track found")

                val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
                val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

                videoExtractor.selectTrack(videoTrackIdx)
                audioExtractor.selectTrack(audioTrackIdx)

                if (outputFile.exists()) outputFile.delete()
                outputFile.parentFile?.mkdirs()

                val outputFormat = if (isWebm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                } else {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                }

                muxer = MediaMuxer(outputFile.absolutePath, outputFormat)
                if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                    runCatching {
                        muxer.setOrientationHint(videoFormat.getInteger(MediaFormat.KEY_ROTATION))
                    }
                }

                val dstVideoTrack = muxer.addTrack(videoFormat)
                val dstAudioTrack = muxer.addTrack(audioFormat)
                muxer.start()

                copyTrack(videoExtractor, muxer, dstVideoTrack, videoFormat)
                copyTrack(audioExtractor, muxer, dstAudioTrack, audioFormat)

                muxer.stop()
                require(outputFile.exists() && outputFile.length() > 0L) { "Muxed output file is empty" }
                outputFile
            } finally {
                runCatching { muxer?.release() }
                runCatching { videoExtractor.release() }
                runCatching { audioExtractor.release() }
            }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private fun copyTrack(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        dstTrack: Int,
        format: MediaFormat,
    ) {
        val maxInput = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
        } else {
            1024 * 1024
        }
        val buffer = ByteBuffer.allocate(maxInput)
        val info = MediaCodec.BufferInfo()
        var lastPtsUs = 0L
        while (true) {
            info.offset = 0
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.size = size
            val rawPts = extractor.sampleTime.coerceAtLeast(0L)
            val safePts = if (rawPts < lastPtsUs) lastPtsUs else rawPts
            info.presentationTimeUs = safePts
            lastPtsUs = safePts
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(dstTrack, buffer, info)
            extractor.advance()
        }
    }
}
