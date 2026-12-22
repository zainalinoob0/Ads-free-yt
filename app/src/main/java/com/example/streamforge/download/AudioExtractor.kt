package com.example.streamforge.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Pure on-device video-to-audio extractor using Android MediaExtractor + MediaMuxer.
 * Copies the encoded audio track (AAC/MP4A etc.) from a downloaded video into a standalone .m4a file.
 */
object AudioExtractor {

    suspend fun extractAudioToM4a(sourceVideo: File, outputFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(sourceVideo.exists() && sourceVideo.length() > 0L) {
                    "Downloaded video file not found"
                }
                val extractor = MediaExtractor()
                var muxer: MediaMuxer? = null
                try {
                    extractor.setDataSource(sourceVideo.absolutePath)
                    var audioTrackIndex = -1
                    var audioFormat: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val format = extractor.getTrackFormat(i)
                        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            audioTrackIndex = i
                            audioFormat = format
                            break
                        }
                    }
                    require(audioTrackIndex >= 0 && audioFormat != null) {
                        "No extractable audio track found in this video"
                    }

                    extractor.selectTrack(audioTrackIndex)
                    if (outputFile.exists()) outputFile.delete()
                    muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    val dstTrack = muxer.addTrack(audioFormat)
                    muxer.start()

                    val maxInput = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
                    } else {
                        256 * 1024
                    }
                    val buffer = ByteBuffer.allocate(maxInput)
                    val bufferInfo = MediaCodec.BufferInfo()

                    while (true) {
                        bufferInfo.offset = 0
                        bufferInfo.size = extractor.readSampleData(buffer, 0)
                        if (bufferInfo.size < 0) break
                        bufferInfo.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                        bufferInfo.flags = extractor.sampleFlags
                        muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                        extractor.advance()
                    }
                    muxer.stop()
                    outputFile
                } finally {
                    runCatching { muxer?.release() }
                    runCatching { extractor.release() }
                }
            }
        }
}
