package com.velvetaudio.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Real-time stereo PCM processor for ExoPlayer that handles:
 * - Precision input preamp gain (-12 dB .. +12 dB) + soft-limited auto-loudness makeup
 * - L/R stereo channel balance (-1.0 .. +1.0)
 * - Karaoke vocal reduction (center-channel mid/high cancellation preserving sub-180 Hz bass)
 */
class VelvetDspAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var preampGainDb: Float = 0f

    @Volatile
    var autoLoudnessBoostDb: Float = 0f

    @Volatile
    var channelBalance: Float = 0f

    @Volatile
    var vocalCutEnabled: Boolean = false

    private fun softClip(sample: Float): Float {
        val mag = abs(sample)
        if (mag <= 0.90f) return sample
        return sign(sample) * (0.90f + 0.095f * tanh(((mag - 0.90f) / 0.16f).toDouble()).toFloat())
    }

    private var lowPassCoeff = 0.02f
    private var centerBassState = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.channelCount != 2) {
            return AudioFormat.NOT_SET
        }
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        // 1-pole IIR cutoff at ~180 Hz to preserve bass punch when cutting center vocals
        lowPassCoeff = (1.0 - exp(-2.0 * PI * 180.0 / sampleRate.toDouble())).toFloat()
            .coerceIn(0.001f, 0.25f)
        return inputAudioFormat
    }

    override fun onFlush() {
        centerBassState = 0f
    }

    override fun onReset() {
        centerBassState = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val preamp = (preampGainDb.coerceIn(-12f, 12f) + autoLoudnessBoostDb.coerceIn(0f, 3.5f))
            .coerceIn(-12f, 15.5f)
        val balance = channelBalance.coerceIn(-1f, 1f)
        val vocalCut = vocalCutEnabled

        if (preamp == 0f && balance == 0f && !vocalCut) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val gainLinear = if (preamp == 0f) 1f else 10.0.pow((preamp / 20f).toDouble()).toFloat()
        val leftScale = if (balance > 0f) (1f - balance).coerceIn(0f, 1f) else 1f
        val rightScale = if (balance < 0f) (1f + balance).coerceIn(0f, 1f) else 1f

        val outputBuffer = replaceOutputBuffer(remaining)
        val encoding = inputAudioFormat.encoding
        val alpha = lowPassCoeff
        var bassLp = centerBassState

        if (encoding == C.ENCODING_PCM_FLOAT) {
            val readBuf = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            while (readBuf.remaining() >= 8) {
                var l = readBuf.float
                var r = readBuf.float

                if (vocalCut) {
                    val mid = 0.5f * (l + r)
                    bassLp += alpha * (mid - bassLp)
                    val side = 0.5f * (l - r)
                    // Keep low bass (<180Hz) + stereo side, cut center mid/high vocal image
                    l = bassLp + side * 1.15f
                    r = bassLp - side * 1.15f
                }

                l = softClip(l * gainLinear * leftScale)
                r = softClip(r * gainLinear * rightScale)
                outputBuffer.putFloat(l)
                outputBuffer.putFloat(r)
            }
            inputBuffer.position(inputBuffer.limit())
        } else if (encoding == C.ENCODING_PCM_16BIT) {
            val readBuf = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            while (readBuf.remaining() >= 4) {
                var l = readBuf.short.toFloat() / 32768f
                var r = readBuf.short.toFloat() / 32768f

                if (vocalCut) {
                    val mid = 0.5f * (l + r)
                    bassLp += alpha * (mid - bassLp)
                    val side = 0.5f * (l - r)
                    l = bassLp + side * 1.15f
                    r = bassLp - side * 1.15f
                }

                l = softClip(l * gainLinear * leftScale)
                r = softClip(r * gainLinear * rightScale)
                outputBuffer.putShort((l * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                outputBuffer.putShort((r * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
            inputBuffer.position(inputBuffer.limit())
        }

        centerBassState = bassLp
        outputBuffer.flip()
    }
}
