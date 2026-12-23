package com.velvetaudio.player.player

import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.media3.common.AuxEffectInfo
import androidx.media3.exoplayer.ExoPlayer
import com.velvetaudio.player.data.local.prefs.BitPerfectMode
import com.velvetaudio.player.data.local.prefs.SettingsRepository
import com.velvetaudio.player.domain.model.AudioDeviceProfile
import com.velvetaudio.player.domain.model.EqualizerBandState
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.ReverbPreset
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Suppress("DEPRECATION")
class EqualizerManager(
    private val settingsRepository: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val dspProcessor = VelvetDspAudioProcessor()
    val standbyDspProcessor = VelvetDspAudioProcessor()

    fun updateDspParameters(
        preampGainDb: Float? = null,
        autoLoudnessBoostDb: Float? = null,
        channelBalance: Float? = null,
        vocalCutEnabled: Boolean? = null
    ) {
        val applyTo: (VelvetDspAudioProcessor) -> Unit = { proc ->
            preampGainDb?.let { proc.preampGainDb = it }
            autoLoudnessBoostDb?.let { proc.autoLoudnessBoostDb = it }
            channelBalance?.let { proc.channelBalance = it }
            vocalCutEnabled?.let { proc.vocalCutEnabled = it }
        }
        applyTo(dspProcessor)
        applyTo(standbyDspProcessor)
    }

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var presetReverb: PresetReverb? = null
    private var attachedPlayer: ExoPlayer? = null
    private var currentSessionId: Int = AudioManager.AUDIO_SESSION_ID_GENERATE
    private var wantParametric10Band: Boolean = true

    init {
        scope.launch {
            val saved = settingsRepository.settingsFlow.first()
            wantParametric10Band = saved.useParametric10BandEq && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            val initialBands = buildInitialBands(
                tenBand = wantParametric10Band,
                savedLevels = saved.equalizerBandLevelsMb
            )
            updateDspParameters(
                preampGainDb = saved.preampGainDb,
                channelBalance = saved.channelBalance,
                vocalCutEnabled = saved.vocalCutEnabled
            )

            _state.value = _state.value.copy(
                enabled = saved.equalizerEnabled,
                selectedPreset = saved.equalizerPreset,
                bands = initialBands,
                bassBoostStrength = saved.bassBoostStrength,
                virtualizerStrength = saved.virtualizerStrength,
                reverbPreset = saved.reverbPreset,
                isParametric10Band = wantParametric10Band,
                preampGainDb = saved.preampGainDb,
                channelBalance = saved.channelBalance,
                vocalCutEnabled = saved.vocalCutEnabled
            )
            bindEqualizerIfEnabled()
            applyAllToHardware()
            attachedPlayer?.let { applyReverbToPlayer(it, saved.reverbPreset) }
        }
    }

    private fun buildInitialBands(tenBand: Boolean, savedLevels: List<Int>): List<EqualizerBandState> {
        val base = EqualizerState.defaultBands(tenBand = tenBand)
        val adaptedLevels = if (savedLevels.isNotEmpty() && savedLevels.size != base.size) {
            EqualizerState.resampleCurve(savedLevels, base.size)
        } else {
            savedLevels
        }
        return base.mapIndexed { idx, band ->
            val level = adaptedLevels.getOrElse(idx) { band.currentLevelMb }
            band.copy(currentLevelMb = level.coerceIn(band.minLevelMb, band.maxLevelMb))
        }
    }

    fun attachToPlayer(player: ExoPlayer, audioSessionId: Int) {
        if (audioSessionId == AudioManager.AUDIO_SESSION_ID_GENERATE) return
        if (player === attachedPlayer && audioSessionId == currentSessionId) return
        releaseEffects()
        attachedPlayer = player
        currentSessionId = audioSessionId
        bindEqualizerIfEnabled()
        applyAllToHardware()
        applyReverbToPlayer(player, _state.value.reverbPreset)
    }

    private fun bindEqualizerIfEnabled() {
        if (!_state.value.enabled || currentSessionId == AudioManager.AUDIO_SESSION_ID_GENERATE) return
        if (dynamicsProcessing != null || equalizer != null || bassBoost != null || virtualizer != null) return
        val audioSessionId = currentSessionId

        val bass = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
        val virt = runCatching { Virtualizer(0, audioSessionId) }.getOrNull()
        bassBoost = bass
        virtualizer = virt

        var attached10Band = false
        if (wantParametric10Band && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dp = runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    1,
                    true,
                    TEN_BAND_CUTOFFS.size,
                    false,
                    0,
                    false,
                    0,
                    false
                ).build()
                DynamicsProcessing(0, audioSessionId, cfg)
            }.getOrNull()
            if (dp != null) {
                dynamicsProcessing = dp
                attached10Band = true
                val existingLevels = _state.value.bands.map { it.currentLevelMb }
                val resampled = if (existingLevels.size == TEN_BAND_CUTOFFS.size) {
                    existingLevels
                } else {
                    EqualizerState.resampleCurve(existingLevels, TEN_BAND_CUTOFFS.size)
                }
                val tenBands = EqualizerState.TEN_BAND_FREQS.mapIndexed { idx, freq ->
                    EqualizerBandState(
                        index = idx,
                        centerFreqHz = freq,
                        minLevelMb = -1500,
                        maxLevelMb = 1500,
                        currentLevelMb = resampled.getOrElse(idx) { 0 }.coerceIn(-1500, 1500)
                    )
                }
                _state.value = _state.value.copy(
                    bands = tenBands,
                    isHardwareAttached = true,
                    isParametric10Band = true
                )
            }
        }

        if (!attached10Band) {
            val eq = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
            equalizer = eq
            if (eq != null) {
                val numBands = eq.numberOfBands.toInt().coerceAtLeast(0)
                val range = eq.bandLevelRange
                val minMb = range.getOrNull(0)?.toInt() ?: -1500
                val maxMb = range.getOrNull(1)?.toInt() ?: 1500
                val existingLevels = _state.value.bands.map { it.currentLevelMb }
                val adapted = if (existingLevels.size != numBands && numBands > 0) {
                    EqualizerState.resampleCurve(existingLevels, numBands)
                } else {
                    existingLevels
                }

                val hwBands = (0 until numBands).map { idx ->
                    val bandShort = idx.toShort()
                    val freqHz = (eq.getCenterFreq(bandShort) / 1000).coerceAtLeast(20)
                    val targetLevel = adapted.getOrElse(idx) { 0 }.coerceIn(minMb, maxMb)
                    EqualizerBandState(
                        index = idx,
                        centerFreqHz = freqHz,
                        minLevelMb = minMb,
                        maxLevelMb = maxMb,
                        currentLevelMb = targetLevel
                    )
                }

                _state.value = _state.value.copy(
                    bands = if (hwBands.isNotEmpty()) hwBands else _state.value.bands,
                    isHardwareAttached = true,
                    isParametric10Band = false
                )
            } else {
                _state.value = _state.value.copy(
                    isHardwareAttached = false,
                    isParametric10Band = false
                )
            }
        }
    }

    fun setReverbPreset(preset: ReverbPreset, activePlayer: ExoPlayer?) {
        attachedPlayer = activePlayer ?: attachedPlayer
        _state.value = _state.value.copy(reverbPreset = preset)
        attachedPlayer?.let { applyReverbToPlayer(it, preset) }
        scope.launch {
            settingsRepository.setReverbPreset(preset)
        }
    }

    private fun applyReverbToPlayer(player: ExoPlayer, preset: ReverbPreset) {
        runCatching {
            if (preset == ReverbPreset.NONE) {
                if (presetReverb != null) {
                    player.clearAuxEffectInfo()
                    presetReverb?.enabled = false
                }
                return
            }

            val sessionId = player.audioSessionId
            val reverb = presetReverb ?: run {
                val created = runCatching { PresetReverb(0, 0) }.getOrNull()
                    ?: runCatching { PresetReverb(0, sessionId) }.getOrNull()
                presetReverb = created
                created
            }

            reverb?.let { effect ->
                effect.preset = preset.androidPreset
                effect.enabled = true
                player.setAuxEffectInfo(AuxEffectInfo(effect.id, 0.85f))
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(enabled = enabled)
        if (enabled) bindEqualizerIfEnabled()
        applyAllToHardware()
        scope.launch {
            settingsRepository.setEqualizerEnabled(enabled)
        }
    }

    fun setUseParametric10Band(use10Band: Boolean) {
        val allowed = use10Band && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        if (wantParametric10Band == allowed) return
        wantParametric10Band = allowed
        val currentLevels = _state.value.bands.map { it.currentLevelMb }
        val newBands = buildInitialBands(tenBand = allowed, savedLevels = currentLevels)
        _state.value = _state.value.copy(
            bands = newBands,
            isParametric10Band = allowed
        )
        releaseEffectsOnlyEq()
        bindEqualizerIfEnabled()
        applyAllToHardware()
        scope.launch {
            settingsRepository.setUseParametric10BandEq(allowed)
            settingsRepository.setEqualizerPreset(_state.value.selectedPreset, newBands.map { it.currentLevelMb })
        }
    }

    fun applyPreset(presetName: String) {
        val count = _state.value.bands.size.coerceAtLeast(5)
        val template = EqualizerState.presetsForBandCount(count)[presetName] ?: return
        val updatedBands = _state.value.bands.mapIndexed { idx, band ->
            val level = template.getOrElse(idx) { 0 }.coerceIn(band.minLevelMb, band.maxLevelMb)
            band.copy(currentLevelMb = level)
        }
        _state.value = _state.value.copy(
            selectedPreset = presetName,
            bands = updatedBands
        )
        applyAllToHardware()
        scope.launch {
            settingsRepository.setEqualizerPreset(presetName, updatedBands.map { it.currentLevelMb })
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val updatedBands = _state.value.bands.map { band ->
            if (band.index == bandIndex) {
                band.copy(currentLevelMb = levelMb.coerceIn(band.minLevelMb, band.maxLevelMb))
            } else {
                band
            }
        }
        _state.value = _state.value.copy(
            selectedPreset = "Custom",
            bands = updatedBands
        )
        applyAllToHardware()
        scope.launch {
            settingsRepository.setEqualizerPreset("Custom", updatedBands.map { it.currentLevelMb })
        }
    }

    fun setPreampGainDb(gainDb: Float) {
        val clamped = gainDb.coerceIn(-12f, 12f)
        updateDspParameters(preampGainDb = clamped)
        _state.value = _state.value.copy(preampGainDb = clamped)
        scope.launch {
            settingsRepository.setPreampGainDb(clamped)
        }
    }

    fun setChannelBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        updateDspParameters(channelBalance = clamped)
        _state.value = _state.value.copy(channelBalance = clamped)
        scope.launch {
            settingsRepository.setChannelBalance(clamped)
        }
    }

    fun setVocalCutEnabled(enabled: Boolean) {
        updateDspParameters(vocalCutEnabled = enabled)
        _state.value = _state.value.copy(vocalCutEnabled = enabled)
        scope.launch {
            settingsRepository.setVocalCutEnabled(enabled)
        }
    }

    fun setBassBoost(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.value = _state.value.copy(bassBoostStrength = clamped)
        applyAllToHardware()
        scope.launch {
            settingsRepository.setBassBoostStrength(clamped)
        }
    }

    fun setVirtualizer(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.value = _state.value.copy(virtualizerStrength = clamped)
        applyAllToHardware()
        scope.launch {
            settingsRepository.setVirtualizerStrength(clamped)
        }
    }

    suspend fun applyDeviceProfile(profile: AudioDeviceProfile, activePlayer: ExoPlayer?) {
        val targetBands = buildInitialBands(_state.value.isParametric10Band, profile.bandLevelsMb)
        updateDspParameters(
            preampGainDb = profile.preampGainDb.coerceIn(-12f, 12f),
            channelBalance = profile.channelBalance.coerceIn(-1f, 1f)
        )
        val reverb = runCatching { ReverbPreset.valueOf(profile.reverbPresetName) }.getOrDefault(ReverbPreset.NONE)
        val bitPerfect = runCatching { BitPerfectMode.valueOf(profile.bitPerfectModeName) }.getOrDefault(BitPerfectMode.OFF)

        _state.value = _state.value.copy(
            enabled = profile.equalizerEnabled,
            selectedPreset = profile.presetName,
            bands = targetBands,
            preampGainDb = profile.preampGainDb.coerceIn(-12f, 12f),
            channelBalance = profile.channelBalance.coerceIn(-1f, 1f),
            bassBoostStrength = profile.bassBoostStrength.coerceIn(0, 1000),
            virtualizerStrength = profile.virtualizerStrength.coerceIn(0, 1000),
            reverbPreset = reverb
        )
        if (profile.equalizerEnabled) bindEqualizerIfEnabled()
        applyAllToHardware()
        (activePlayer ?: attachedPlayer)?.let { applyReverbToPlayer(it, reverb) }

        settingsRepository.setEqualizerEnabled(profile.equalizerEnabled)
        settingsRepository.setEqualizerPreset(profile.presetName, targetBands.map { it.currentLevelMb })
        settingsRepository.setPreampGainDb(profile.preampGainDb)
        settingsRepository.setChannelBalance(profile.channelBalance)
        settingsRepository.setBassBoostStrength(profile.bassBoostStrength)
        settingsRepository.setVirtualizerStrength(profile.virtualizerStrength)
        settingsRepository.setReverbPreset(reverb)
        settingsRepository.setBitPerfectMode(bitPerfect)
        settingsRepository.setSpatialAtmosEnabled(profile.spatialAtmosEnabled)
        AppLogger.d("EqualizerManager", "Applied device profile for ${profile.deviceLabel}")
    }

    fun exportProfile(
        deviceKey: String,
        deviceLabel: String,
        routeCategoryName: String,
        bitPerfectMode: BitPerfectMode,
        spatialAtmosEnabled: Boolean
    ): AudioDeviceProfile {
        val st = _state.value
        return AudioDeviceProfile(
            deviceKey = deviceKey,
            deviceLabel = deviceLabel,
            routeCategoryName = routeCategoryName,
            equalizerEnabled = st.enabled,
            presetName = st.selectedPreset,
            bandLevelsMb = st.bands.map { it.currentLevelMb },
            preampGainDb = st.preampGainDb,
            channelBalance = st.channelBalance,
            bassBoostStrength = st.bassBoostStrength,
            virtualizerStrength = st.virtualizerStrength,
            reverbPresetName = st.reverbPreset.name,
            bitPerfectModeName = bitPerfectMode.name,
            spatialAtmosEnabled = spatialAtmosEnabled,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun applyAllToHardware() {
        val current = _state.value
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                dynamicsProcessing?.let { dp ->
                    dp.enabled = current.enabled
                    val eq = DynamicsProcessing.Eq(true, current.enabled, TEN_BAND_CUTOFFS.size)
                    current.bands.take(TEN_BAND_CUTOFFS.size).forEachIndexed { idx, band ->
                        eq.getBand(idx).apply {
                            isEnabled = true
                            cutoffFrequency = TEN_BAND_CUTOFFS[idx]
                            gain = band.currentLevelMb / 100f
                        }
                    }
                    dp.setPreEqAllChannelsTo(eq)
                }
            }
        }
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = current.enabled
                current.bands.forEach { band ->
                    if (band.index < eq.numberOfBands) {
                        eq.setBandLevel(band.index.toShort(), band.currentLevelMb.toShort())
                    }
                }
            }
        }
        runCatching {
            bassBoost?.let { bass ->
                bass.enabled = current.enabled && current.bassBoostStrength > 0
                if (bass.strengthSupported) {
                    bass.setStrength(current.bassBoostStrength.toShort())
                }
            }
        }
        runCatching {
            virtualizer?.let { virt ->
                virt.enabled = current.enabled && current.virtualizerStrength > 0
                if (virt.strengthSupported) {
                    virt.setStrength(current.virtualizerStrength.toShort())
                }
            }
        }
    }

    fun release() {
        releaseEffects()
        attachedPlayer = null
        currentSessionId = AudioManager.AUDIO_SESSION_ID_GENERATE
    }

    private fun releaseEffectsOnlyEq() {
        runCatching { dynamicsProcessing?.release() }
        runCatching { equalizer?.release() }
        dynamicsProcessing = null
        equalizer = null
    }

    private fun releaseEffects() {
        if (presetReverb != null) runCatching { attachedPlayer?.clearAuxEffectInfo() }
        runCatching { dynamicsProcessing?.release() }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { presetReverb?.release() }
        dynamicsProcessing = null
        equalizer = null
        bassBoost = null
        virtualizer = null
        presetReverb = null
        _state.value = _state.value.copy(isHardwareAttached = false)
    }

    companion object {
        private val TEN_BAND_CUTOFFS = floatArrayOf(
            45f, 90f, 180f, 360f, 720f, 1400f, 2800f, 5600f, 11200f, 20000f
        )
    }
}
