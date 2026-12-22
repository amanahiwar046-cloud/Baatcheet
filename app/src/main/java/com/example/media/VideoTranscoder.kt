package com.example.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.data.CompressionPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lightweight, dependency-free video optimizer using Android's MediaExtractor + MediaCodec + MediaMuxer.
 * Downscales video bitrate (and dimensions when appropriate) to H.264/AVC while preserving the audio track.
 * Falls back safely to returning false on devices/emulators whose codecs reject the input format.
 */
object VideoTranscoder {

    private const val TIMEOUT_US = 10_000L

    suspend fun transcodeVideo(
        inputFile: File,
        outputFile: File,
        preset: CompressionPreset,
        durationMs: Long,
        srcWidth: Int,
        srcHeight: Int,
        onProgress: (Float) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (!inputFile.exists() || inputFile.length() == 0L) return@withContext false
        if (preset == CompressionPreset.HIGH) return@withContext false

        val targetMaxDim = when (preset) {
            CompressionPreset.DATA_SAVER -> 640
            CompressionPreset.BALANCED -> 960
            CompressionPreset.HIGH -> 1280
        }
        val targetBitrate = when (preset) {
            CompressionPreset.DATA_SAVER -> 650_000   // ~650 kbps
            CompressionPreset.BALANCED -> 1_350_000   // ~1.35 Mbps
            CompressionPreset.HIGH -> 2_600_000
        }

        val (outWidth, outHeight) = computeEvenScaledSize(srcWidth, srcHeight, targetMaxDim)
        if (outWidth <= 0 || outHeight <= 0) return@withContext false

        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            videoExtractor = MediaExtractor().apply { setDataSource(inputFile.absolutePath) }
            val videoTrackIndex = findTrack(videoExtractor, "video/") ?: return@withContext false
            videoExtractor.selectTrack(videoTrackIndex)
            val inputVideoFormat = videoExtractor.getTrackFormat(videoTrackIndex)
            val inputMime = inputVideoFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext false
            val frameRate = runCatching { inputVideoFormat.getInteger(MediaFormat.KEY_FRAME_RATE) }
                .getOrDefault(30).coerceIn(15, 30)

            // Prepare optional audio track pass-through
            audioExtractor = MediaExtractor().apply { setDataSource(inputFile.absolutePath) }
            val audioTrackIndex = findTrack(audioExtractor, "audio/")
            val inputAudioFormat = if (audioTrackIndex != null) {
                audioExtractor.selectTrack(audioTrackIndex)
                audioExtractor.getTrackFormat(audioTrackIndex)
            } else null

            val outputVideoFormat = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC,
                outWidth,
                outHeight
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                )
                setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(outputVideoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            decoder = MediaCodec.createDecoderByType(inputMime).apply {
                configure(inputVideoFormat, null, null, 0)
                start()
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerVideoTrack = -1
            var muxerAudioTrack = -1

            val decoderBufferInfo = MediaCodec.BufferInfo()
            val encoderBufferInfo = MediaCodec.BufferInfo()
            var extractorDone = false
            var decoderDone = false
            var encoderDone = false
            val totalDurationUs = (durationMs * 1000L).coerceAtLeast(1L)

            while (!encoderDone) {
                // Feed compressed video samples to decoder
                if (!extractorDone) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) videoExtractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorDone = true
                        } else {
                            val pts = videoExtractor.sampleTime
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            videoExtractor.advance()
                        }
                    }
                }

                // Drain decoded frames and feed into encoder (byte-buffer path for API 24+ compatibility)
                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decoderBufferInfo, TIMEOUT_US)
                    if (outIdx >= 0) {
                        val isEos = (decoderBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val decOutBuf = decoder.getOutputBuffer(outIdx)
                        val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                        if (encInIdx >= 0) {
                            val encInBuf = encoder.getInputBuffer(encInIdx)
                            if (isEos) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                decoderDone = true
                            } else if (decOutBuf != null && encInBuf != null && decoderBufferInfo.size > 0) {
                                decOutBuf.position(decoderBufferInfo.offset)
                                decOutBuf.limit(decoderBufferInfo.offset + decoderBufferInfo.size)
                                encInBuf.clear()
                                val toCopy = min(decOutBuf.remaining(), encInBuf.remaining())
                                val slice = decOutBuf.slice().apply { limit(toCopy) }
                                encInBuf.put(slice)
                                encoder.queueInputBuffer(
                                    encInIdx,
                                    0,
                                    toCopy,
                                    decoderBufferInfo.presentationTimeUs,
                                    0
                                )
                            } else {
                                encoder.queueInputBuffer(encInIdx, 0, 0, decoderBufferInfo.presentationTimeUs, 0)
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                        } else {
                            decoder.releaseOutputBuffer(outIdx, false)
                        }
                    }
                }

                // Drain encoded H.264 samples into muxer
                val encOutIdx = encoder.dequeueOutputBuffer(encoderBufferInfo, TIMEOUT_US)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            muxerVideoTrack = muxer.addTrack(encoder.outputFormat)
                            if (inputAudioFormat != null) {
                                muxerAudioTrack = runCatching { muxer.addTrack(inputAudioFormat) }.getOrDefault(-1)
                            }
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    encOutIdx >= 0 -> {
                        val encodedBuf = encoder.getOutputBuffer(encOutIdx)
                        if ((encoderBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            encoderBufferInfo.size = 0
                        }
                        if (encoderBufferInfo.size > 0 && muxerStarted && encodedBuf != null) {
                            encodedBuf.position(encoderBufferInfo.offset)
                            encodedBuf.limit(encoderBufferInfo.offset + encoderBufferInfo.size)
                            muxer.writeSampleData(muxerVideoTrack, encodedBuf, encoderBufferInfo)
                            val pct = (encoderBufferInfo.presentationTimeUs.toFloat() / totalDurationUs)
                                .coerceIn(0f, 1f)
                            onProgress(0.25f + pct * 0.6f)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if ((encoderBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderDone = true
                        }
                    }
                }
            }

            // Copy audio track unchanged if present and added to muxer
            if (muxerStarted && muxerAudioTrack >= 0 && audioTrackIndex != null) {
                val maxAudioBuf = ByteBuffer.allocate(256 * 1024)
                val audioInfo = MediaCodec.BufferInfo()
                while (true) {
                    maxAudioBuf.clear()
                    val read = audioExtractor.readSampleData(maxAudioBuf, 0)
                    if (read < 0) break
                    audioInfo.offset = 0
                    audioInfo.size = read
                    audioInfo.presentationTimeUs = audioExtractor.sampleTime
                    audioInfo.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(muxerAudioTrack, maxAudioBuf, audioInfo)
                    audioExtractor.advance()
                }
            }

            onProgress(0.95f)
            outputFile.exists() && outputFile.length() > 0L && outputFile.length() < inputFile.length()
        } catch (_: Throwable) {
            runCatching { outputFile.delete() }
            false
        } finally {
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun findTrack(extractor: MediaExtractor, prefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(prefix)) return i
        }
        return null
    }

    private fun computeEvenScaledSize(width: Int, height: Int, maxDim: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val longest = max(width, height)
        val scale = if (longest > maxDim) maxDim.toFloat() / longest.toFloat() else 1f
        val w = ((width * scale).roundToInt().coerceAtLeast(16) / 2) * 2
        val h = ((height * scale).roundToInt().coerceAtLeast(16) / 2) * 2
        return w to h
    }
}
