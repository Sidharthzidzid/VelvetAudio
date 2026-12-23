package com.velvetaudio.player.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.velvetaudio.player.domain.model.AmbientMixState
import com.velvetaudio.player.domain.model.AmbientSoundType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Procedural offline ambient soundscape synthesizer that mixes Rain, Vinyl Crackle,
 * Brown Noise, and Warm Lounge tones in real time alongside active music playback.
 */
class AmbientMixerEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(AmbientMixState())
    val state: StateFlow<AmbientMixState> = _state.asStateFlow()

    private var synthJob: Job? = null
    private var audioTrack: AudioTrack? = null

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(enabled = enabled)
        syncPlaybackState()
    }

    fun setMasterVolume(volume: Float) {
        _state.value = _state.value.copy(masterVolume = volume.coerceIn(0f, 1f))
    }

    fun setLayerLevel(type: AmbientSoundType, level: Float) {
        val mutable = _state.value.layerLevels.toMutableMap()
        mutable[type] = level.coerceIn(0f, 1f)
        _state.value = _state.value.copy(layerLevels = mutable)
        syncPlaybackState()
    }

    private fun syncPlaybackState() {
        val current = _state.value
        val hasActiveLayer = current.layerLevels.values.any { it > 0.01f }
        if (current.enabled && hasActiveLayer) {
            startSynthIfNeeded()
        } else {
            stopSynth()
        }
    }

    private fun startSynthIfNeeded() {
        if (synthJob?.isActive == true) return
        synthJob = scope.launch {
            val sampleRate = 22_050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            audioTrack = track
            runCatching { track.play() }

            val chunk = ShortArray(1024)
            var brown = 0f
            var rainLp = 0f
            var vinylEnv = 0f
            var cafePhase = 0f
            val rng = Random(System.currentTimeMillis())

            while (isActive && _state.value.enabled) {
                val mix = _state.value
                val master = mix.masterVolume
                val rainAmt = mix.layerLevels[AmbientSoundType.RAIN] ?: 0f
                val vinylAmt = mix.layerLevels[AmbientSoundType.VINYL_CRACKLE] ?: 0f
                val brownAmt = mix.layerLevels[AmbientSoundType.BROWN_NOISE] ?: 0f
                val cafeAmt = mix.layerLevels[AmbientSoundType.NIGHT_CAFE] ?: 0f

                if (master <= 0.01f || (rainAmt + vinylAmt + brownAmt + cafeAmt) <= 0.01f) {
                    chunk.fill(0)
                    track.write(chunk, 0, chunk.size)
                    continue
                }

                for (i in chunk.indices) {
                    val white = rng.nextFloat() * 2f - 1f

                    // Deep Brown Noise (leaky integrator)
                    brown = (brown + 0.032f * white) * 0.985f
                    val brownSample = brown * 1.85f

                    // Midnight Rain (soft mid-filtered noise + occasional light drop sparkle)
                    rainLp = rainLp * 0.72f + white * 0.28f
                    val drop = if (rng.nextInt(900) == 0) (rng.nextFloat() * 0.45f) else 0f
                    val rainSample = rainLp * 0.85f + drop

                    // Warm Vinyl Crackle (warm low hiss + crisp rare micro pops)
                    if (rng.nextInt(1450) == 0) {
                        vinylEnv = 0.75f + rng.nextFloat() * 0.25f
                    } else {
                        vinylEnv *= 0.84f
                    }
                    val vinylSample = (rainLp * 0.12f) + (white * vinylEnv * 0.9f)

                    // Velvet Lounge (warm low-chord drone + soft room air)
                    cafePhase += (2f * PI.toFloat()) / sampleRate
                    val pad = (
                        sin(cafePhase * 110f) * 0.4f +
                            sin(cafePhase * 164.81f) * 0.3f +
                            sin(cafePhase * 220f) * 0.2f
                        ) * 0.22f
                    val cafeSample = pad + brownSample * 0.35f

                    val combined = (
                        rainSample * rainAmt +
                            vinylSample * vinylAmt +
                            brownSample * brownAmt +
                            cafeSample * cafeAmt
                        ) * master * 0.65f

                    val softClipped = tanh(combined.toDouble()).toFloat()
                    chunk[i] = (softClipped * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }

                val written = runCatching { track.write(chunk, 0, chunk.size) }.getOrDefault(-1)
                if (written < 0) break
            }

            runCatching {
                track.stop()
                track.release()
            }
            if (audioTrack === track) audioTrack = null
        }
    }

    fun release() {
        _state.value = _state.value.copy(enabled = false)
        stopSynth()
    }

    private fun stopSynth() {
        synthJob?.cancel()
        synthJob = null
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
