package com.velvetaudio.player.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object AudioDecoder {

    private const val TIMEOUT_US = 10_000L

    data class Pcm(val samples: FloatArray, val sampleRate: Double)

    fun decodeUriRegion(
        context: Context,
        uriString: String,
        headers: Map<String, String> = emptyMap(),
        startSeconds: Double = 0.0,
        endSeconds: Double = 45.0,
        abort: () -> Boolean = { false }
    ): Pair<Pcm, Double>? {
        if (endSeconds <= startSeconds || uriString.isBlank()) return null
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "content" || uri.scheme == "file") {
                extractor.setDataSource(context, uri, headers.takeIf { it.isNotEmpty() })
            } else {
                extractor.setDataSource(uriString, headers.takeIf { it.isNotEmpty() })
            }
            val trackIdx = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(trackIdx)
            val format = extractor.getTrackFormat(trackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            val startUs = (startSeconds * 1_000_000.0).toLong()
            val endUs = (endSeconds * 1_000_000.0).toLong()
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var actualStart = -1.0
            var sawFirst = false
            var inputDone = false
            var outputDone = false
            val chunks = ArrayList<FloatArray>()

            while (!outputDone) {
                if (abort()) return null
                var progressed = false
                while (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(0L)
                    if (inIdx < 0) break
                    val buf = codec.getInputBuffer(inIdx) ?: break
                    progressed = true
                    val sampleSize = extractor.readSampleData(buf, 0)
                    val sampleTime = extractor.sampleTime
                    if (sampleSize < 0 || (sampleTime in 0..Long.MAX_VALUE && sampleTime > endUs)) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                        extractor.advance()
                    }
                }

                var timeout = if (progressed) 0L else TIMEOUT_US
                while (!outputDone) {
                    val outIdx = codec.dequeueOutputBuffer(info, timeout)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    timeout = 0L
                    when (outIdx) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        else -> if (outIdx >= 0) {
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                            if (info.size > 0) {
                                if (!sawFirst) {
                                    actualStart = info.presentationTimeUs / 1_000_000.0
                                    sawFirst = true
                                }
                                codec.getOutputBuffer(outIdx)?.let { outBuf ->
                                    chunks += toMono(outBuf, info, channels)
                                }
                                if (info.presentationTimeUs > endUs) outputDone = true
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                    }
                }
            }
            if (!sawFirst || sampleRate <= 0 || chunks.isEmpty()) return null
            val flat = FloatArray(chunks.sumOf { it.size })
            var offset = 0
            chunks.forEach { c ->
                c.copyInto(flat, offset)
                offset += c.size
            }
            return Pcm(flat, sampleRate.toDouble()) to actualStart
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun toMono(buffer: ByteBuffer, info: MediaCodec.BufferInfo, channels: Int): FloatArray {
        val ch = max(1, channels)
        val shorts = buffer.duplicate().apply {
            order(ByteOrder.LITTLE_ENDIAN)
            position(info.offset)
            limit(info.offset + info.size)
        }.asShortBuffer()
        val frames = shorts.remaining() / ch
        val out = FloatArray(frames)
        val tmp = ShortArray(ch)
        for (i in 0 until frames) {
            shorts.get(tmp, 0, ch)
            var sum = 0
            for (v in tmp) sum += v
            out[i] = (sum / ch.toFloat()) / 32768f
        }
        return out
    }
}

object VersionAudioAligner {
    private const val HOP_MS = 10.0
    private const val WIN_MS = 40.0
    private const val MAX_LAG_SECONDS = 40.0
    private const val MIN_CONFIDENCE = 0.40

    enum class CutPhase { IDLE, FETCHING, MEASURING, ALIGNED, FAILED }

    data class AlignmentStatus(
        val sourceKey: String,
        val targetKey: String,
        val phase: CutPhase,
        val offsetMs: Long? = null,
        val fromCache: Boolean = false
    )

    data class Correlation(
        val lagFrames: Int,
        val confidence: Double,
        val floor: Int,
        val ceiling: Int
    )

    private val offsetCache = ConcurrentHashMap<Pair<String, String>, Long>()
    private val _status = MutableStateFlow<AlignmentStatus?>(null)
    val status: StateFlow<AlignmentStatus?> = _status.asStateFlow()
    private val attemptCounter = AtomicLong(0L)

    fun beginAttempt(sourceKey: String, targetKey: String): Long {
        val token = attemptCounter.incrementAndGet()
        _status.value = AlignmentStatus(sourceKey, targetKey, CutPhase.FETCHING)
        return token
    }

    fun getCachedOffsetMs(sourceKey: String, targetKey: String): Long? {
        if (sourceKey == targetKey) return 0L
        return offsetCache[sourceKey to targetKey]
    }

    suspend fun findOffsetMs(
        context: Context,
        sourceKey: String,
        sourceUri: String,
        targetKey: String,
        targetUri: String,
        headers: Map<String, String> = emptyMap(),
        hopMs: Double = HOP_MS
    ): Long? = withContext(Dispatchers.IO) {
        if (sourceKey == targetKey) return@withContext 0L
        offsetCache[sourceKey to targetKey]?.let { cached ->
            _status.value = AlignmentStatus(sourceKey, targetKey, CutPhase.ALIGNED, cached, fromCache = true)
            return@withContext cached
        }
        val token = beginAttempt(sourceKey, targetKey)
        val decodes = coroutineScope {
            val a = async(Dispatchers.IO) { AudioDecoder.decodeUriRegion(context, sourceUri, headers, 0.0, 40.0) }
            val b = async(Dispatchers.IO) { AudioDecoder.decodeUriRegion(context, targetUri, headers, 0.0, 40.0) }
            a.await() to b.await()
        }
        if (attemptCounter.get() != token) return@withContext null
        val (srcDec, tgtDec) = decodes
        if (srcDec == null || tgtDec == null) {
            _status.value = AlignmentStatus(sourceKey, targetKey, CutPhase.FAILED)
            return@withContext null
        }

        _status.value = AlignmentStatus(sourceKey, targetKey, CutPhase.MEASURING)
        val srcEnv = computeEnergyEnvelope(srcDec.first.samples, srcDec.first.sampleRate, hopMs = hopMs)
        val tgtEnv = computeEnergyEnvelope(tgtDec.first.samples, tgtDec.first.sampleRate, hopMs = hopMs)
        val corr = crossCorrelate(srcEnv, tgtEnv, hopMs = hopMs)
        if (attemptCounter.get() != token) return@withContext null

        if (corr.confidence >= MIN_CONFIDENCE &&
            corr.lagFrames != corr.floor &&
            corr.lagFrames != corr.ceiling
        ) {
            val lagMs = (corr.lagFrames * hopMs).toLong()
            val startDiffMs = ((tgtDec.second - srcDec.second) * 1000.0).toLong()
            val totalOffsetMs = lagMs + startDiffMs
            offsetCache[sourceKey to targetKey] = totalOffsetMs
            offsetCache[targetKey to sourceKey] = -totalOffsetMs
            _status.value = AlignmentStatus(sourceKey, targetKey, CutPhase.ALIGNED, totalOffsetMs)
            return@withContext totalOffsetMs
        }

        _status.value = AlignmentStatus(sourceKey, targetKey, CutPhase.FAILED)
        null
    }

    /**
     * Computes sliding-window RMS energy envelope; unit-testable directly on JVM.
     */
    fun computeEnergyEnvelope(
        samples: FloatArray,
        sampleRate: Double,
        hopMs: Double = HOP_MS,
        winMs: Double = WIN_MS
    ): FloatArray {
        if (samples.isEmpty() || sampleRate <= 0.0) return FloatArray(0)
        val hopSamples = max(1, (sampleRate * (hopMs / 1000.0)).toInt())
        val winSamples = max(hopSamples, (sampleRate * (winMs / 1000.0)).toInt())
        val numFrames = max(0, (samples.size - winSamples) / hopSamples)
        if (numFrames <= 0) return FloatArray(0)

        val env = FloatArray(numFrames)
        for (i in 0 until numFrames) {
            val start = i * hopSamples
            val end = min(samples.size, start + winSamples)
            var sumSq = 0.0
            for (j in start until end) {
                val s = samples[j]
                sumSq += s * s
            }
            env[i] = sqrt(sumSq / (end - start)).toFloat()
        }
        return env
    }

    /**
     * O(n log n) centered normalized cross-correlation using radix-2 FFT.
     */
    fun crossCorrelate(
        sourceEnv: FloatArray,
        targetEnv: FloatArray,
        hopMs: Double = HOP_MS,
        maxLagSec: Double = MAX_LAG_SECONDS
    ): Correlation {
        if (sourceEnv.isEmpty() || targetEnv.isEmpty()) return Correlation(0, 0.0, 0, 0)
        val maxLagFrames = (maxLagSec * 1000.0 / hopMs).toInt()
        val minOverlapFrames = max(5, (3.0 * 1000.0 / hopMs).toInt())

        val minLag = max(-maxLagFrames, -(sourceEnv.size - minOverlapFrames))
        val maxLag = min(maxLagFrames, targetEnv.size - minOverlapFrames)
        if (minLag > maxLag) return Correlation(0, 0.0, minLag, maxLag)

        val crossTerms = crossTermsByLag(sourceEnv, targetEnv)

        val srcPrefix = DoubleArray(sourceEnv.size + 1)
        val srcSqPrefix = DoubleArray(sourceEnv.size + 1)
        for (i in sourceEnv.indices) {
            val v = sourceEnv[i].toDouble()
            srcPrefix[i + 1] = srcPrefix[i] + v
            srcSqPrefix[i + 1] = srcSqPrefix[i] + v * v
        }
        val tgtPrefix = DoubleArray(targetEnv.size + 1)
        val tgtSqPrefix = DoubleArray(targetEnv.size + 1)
        for (i in targetEnv.indices) {
            val v = targetEnv[i].toDouble()
            tgtPrefix[i + 1] = tgtPrefix[i] + v
            tgtSqPrefix[i + 1] = tgtSqPrefix[i] + v * v
        }

        var bestLag = 0
        var bestR = -1.0
        for (lag in minLag..maxLag) {
            val srcStart = max(0, -lag)
            val tgtStart = max(0, lag)
            val overlap = min(sourceEnv.size - srcStart, targetEnv.size - tgtStart)
            if (overlap < minOverlapFrames) continue

            val sumSrc = srcPrefix[srcStart + overlap] - srcPrefix[srcStart]
            val sumTgt = tgtPrefix[tgtStart + overlap] - tgtPrefix[tgtStart]
            val sumSrcSq = srcSqPrefix[srcStart + overlap] - srcSqPrefix[srcStart]
            val sumTgtSq = tgtSqPrefix[tgtStart + overlap] - tgtSqPrefix[tgtStart]

            val num = crossTerms[lag + sourceEnv.size - 1] - (sumSrc * sumTgt) / overlap
            val denSrc = sumSrcSq - (sumSrc * sumSrc) / overlap
            val denTgt = sumTgtSq - (sumTgt * sumTgt) / overlap
            val denom = sqrt(max(0.0, denSrc * denTgt))
            if (denom > 1e-6) {
                val r = num / denom
                if (r > bestR) {
                    bestR = r
                    bestLag = lag
                }
            }
        }
        return Correlation(bestLag, bestR, minLag, maxLag)
    }

    private fun crossTermsByLag(source: FloatArray, target: FloatArray): DoubleArray {
        val n = source.size
        val m = target.size
        var fftLen = 1
        while (fftLen < n + m) fftLen = fftLen shl 1

        val srcRe = DoubleArray(fftLen)
        val srcIm = DoubleArray(fftLen)
        for (i in 0 until n) srcRe[i] = source[i].toDouble()
        val tgtRe = DoubleArray(fftLen)
        val tgtIm = DoubleArray(fftLen)
        for (i in 0 until m) tgtRe[i] = target[i].toDouble()

        fft(srcRe, srcIm)
        fft(tgtRe, tgtIm)

        for (i in 0 until fftLen) {
            val a = srcRe[i]
            val b = -srcIm[i]
            val c = tgtRe[i]
            val d = tgtIm[i]
            srcRe[i] = a * c - b * d
            srcIm[i] = a * d + b * c
        }
        fft(srcRe, srcIm, inverse = true)

        val result = DoubleArray(n + m - 1)
        for (lag in -(n - 1) until m) {
            val bin = ((lag % fftLen) + fftLen) % fftLen
            result[lag + n - 1] = srcRe[bin]
        }
        return result
    }

    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean = false) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val angle = 2.0 * PI / len * (if (inverse) 1.0 else -1.0)
            val stepRe = cos(angle)
            val stepIm = sin(angle)
            for (start in 0 until n step len) {
                var twRe = 1.0
                var twIm = 0.0
                for (k in 0 until len / 2) {
                    val eRe = re[start + k]
                    val eIm = im[start + k]
                    val oRe = re[start + k + len / 2] * twRe - im[start + k + len / 2] * twIm
                    val oIm = re[start + k + len / 2] * twIm + im[start + k + len / 2] * twRe
                    re[start + k] = eRe + oRe
                    im[start + k] = eIm + oIm
                    re[start + k + len / 2] = eRe - oRe
                    im[start + k + len / 2] = eIm - oIm
                    val nextRe = twRe * stepRe - twIm * stepIm
                    twIm = twRe * stepIm + twIm * stepRe
                    twRe = nextRe
                }
            }
            len = len shl 1
        }
        if (inverse) {
            for (i in 0 until n) {
                re[i] /= n
                im[i] /= n
            }
        }
    }
}
