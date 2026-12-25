package com.example.waveline.data

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Builds a fixed-size loudness envelope for a track by decoding it with the platform
 * MediaExtractor/MediaCodec (no FFmpeg, no extra libraries). The result is cached per track.
 */
object WaveformExtractor {
    const val BUCKETS = 256
    private const val MAX_DECODE_MS = 120_000L

    fun cacheFile(paths: AppPaths, trackId: String) = File(paths.waveforms, "$trackId.wf")

    fun loadCached(file: File): FloatArray? {
        if (!file.isFile || file.length() != BUCKETS * 4L) return null
        return runCatching {
            val buffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            FloatArray(BUCKETS) { buffer.float }
        }.getOrNull()
    }

    fun save(file: File, peaks: FloatArray) {
        runCatching {
            val buffer = ByteBuffer.allocate(BUCKETS * 4).order(ByteOrder.LITTLE_ENDIAN)
            peaks.forEach { buffer.putFloat(it) }
            file.writeBytes(buffer.array())
        }
    }

    /**
     * Blocking. Returns [BUCKETS] values in 0..1, or null when the file cannot be decoded
     * (the UI then keeps showing its animated placeholder waveform).
     */
    fun extract(file: File, durationHintMs: Long, isActive: () -> Boolean): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)

            val formatDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val totalUs = max(durationHintMs * 1000, formatDurationUs)
            if (totalUs <= 0) return null

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val energy = DoubleArray(BUCKETS)
            val counts = LongArray(BUCKETS)
            val info = MediaCodec.BufferInfo()
            var floatPcm = false
            var inputDone = false
            var outputDone = false
            val deadline = System.currentTimeMillis() + MAX_DECODE_MS

            while (!outputDone) {
                if (!isActive() || System.currentTimeMillis() > deadline) return null

                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = codec.getInputBuffer(inIndex)
                        val size = if (inBuffer != null) extractor.readSampleData(inBuffer, 0) else -1
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex >= 0 -> {
                        val out = codec.getOutputBuffer(outIndex)
                        if (out != null && info.size > 0) {
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            out.order(ByteOrder.nativeOrder())
                            var sumSquares = 0.0
                            var n = 0L
                            if (floatPcm) {
                                val fb = out.asFloatBuffer()
                                while (fb.hasRemaining()) {
                                    val v = fb.get().toDouble()
                                    sumSquares += v * v
                                    n++
                                }
                            } else {
                                val sb = out.asShortBuffer()
                                while (sb.hasRemaining()) {
                                    val v = sb.get() / 32768.0
                                    sumSquares += v * v
                                    n++
                                }
                            }
                            if (n > 0) {
                                val bucket = (info.presentationTimeUs * BUCKETS / totalUs).toInt().coerceIn(0, BUCKETS - 1)
                                energy[bucket] += sumSquares
                                counts[bucket] += n
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = codec.outputFormat
                        floatPcm = outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                }
            }
            return normalise(energy, counts)
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** RMS per bucket -> smooth, normalised 0..1 envelope with a gentle curve for visual contrast. */
    private fun normalise(energy: DoubleArray, counts: LongArray): FloatArray? {
        val rms = DoubleArray(BUCKETS) { if (counts[it] > 0) sqrt(energy[it] / counts[it]) else Double.NaN }
        if (rms.all { it.isNaN() }) return null

        // Fill empty buckets from the nearest filled neighbour on the left, then on the right.
        var last = Double.NaN
        for (i in 0 until BUCKETS) if (rms[i].isNaN()) rms[i] = last else last = rms[i]
        last = Double.NaN
        for (i in BUCKETS - 1 downTo 0) if (rms[i].isNaN()) rms[i] = last else last = rms[i]

        val peak = rms.max().takeIf { it > 1e-6 } ?: return null
        return FloatArray(BUCKETS) { i ->
            (rms[i] / peak).pow(0.65).toFloat().coerceIn(0.04f, 1f)
        }
    }
}
