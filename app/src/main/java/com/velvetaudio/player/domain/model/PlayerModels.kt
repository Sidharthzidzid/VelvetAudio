package com.velvetaudio.player.domain.model

import android.media.audiofx.PresetReverb
import kotlinx.serialization.Serializable

enum class PlayerViewMode {
    ARTWORK,
    VINYL,
    VIDEO,
    LYRICS
}

enum class ReverbPreset(val label: String, val androidPreset: Short) {
    NONE("Dry Studio", PresetReverb.PRESET_NONE),
    SMALL_ROOM("Intimate Room", PresetReverb.PRESET_SMALLROOM),
    MEDIUM_ROOM("Warm Lounge", PresetReverb.PRESET_MEDIUMROOM),
    LARGE_HALL("Concert Hall", PresetReverb.PRESET_LARGEHALL),
    PLATE("Lush Plate", PresetReverb.PRESET_PLATE)
}

enum class AudioMoodPreset(
    val label: String,
    val subtitle: String,
    val speed: Float,
    val pitch: Float,
    val reverb: ReverbPreset
) {
    ORIGINAL("Original", "1.0x · Pure output", 1.0f, 1.0f, ReverbPreset.NONE),
    SLOWED_REVERB("Slowed + Reverb", "0.85x · Deep dream hall", 0.85f, 0.88f, ReverbPreset.LARGE_HALL),
    NIGHTCORE("Nightcore", "1.22x · High-energy lift", 1.22f, 1.18f, ReverbPreset.NONE),
    VINYL_WARM("Tape Warmth", "0.96x · Analog lounge", 0.96f, 0.97f, ReverbPreset.SMALL_ROOM),
    SPATIAL_PLATE("Velvet Plate", "1.0x · Lush vocal space", 1.0f, 1.0f, ReverbPreset.PLATE)
}

enum class AmbientSoundType(val label: String, val subtitle: String) {
    RAIN("Midnight Rain", "Soft filtered rainfall"),
    VINYL_CRACKLE("Vinyl Crackle", "Warm analog pops & hiss"),
    BROWN_NOISE("Deep Drift", "Low-pass brown ocean noise"),
    NIGHT_CAFE("Velvet Lounge", "Gentle low room shimmer")
}

data class AmbientMixState(
    val enabled: Boolean = false,
    val masterVolume: Float = 0.35f,
    val layerLevels: Map<AmbientSoundType, Float> = mapOf(
        AmbientSoundType.RAIN to 0.55f,
        AmbientSoundType.VINYL_CRACKLE to 0.35f,
        AmbientSoundType.BROWN_NOISE to 0.0f,
        AmbientSoundType.NIGHT_CAFE to 0.0f
    )
)

enum class DownloadStatus {
    NONE,
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class DownloadTaskState(
    val trackId: String,
    val title: String,
    val progress: Float = 0f,
    val status: DownloadStatus = DownloadStatus.NONE
)

data class EqualizerBandState(
    val index: Int,
    val centerFreqHz: Int,
    val minLevelMb: Int,
    val maxLevelMb: Int,
    val currentLevelMb: Int
)

data class EqualizerState(
    val enabled: Boolean = false,
    val selectedPreset: String = "Velvet Warm",
    val bands: List<EqualizerBandState> = defaultBands(),
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val reverbPreset: ReverbPreset = ReverbPreset.NONE,
    val isHardwareAttached: Boolean = false,
    val isParametric10Band: Boolean = false,
    val preampGainDb: Float = 0f,
    val channelBalance: Float = 0f,
    val vocalCutEnabled: Boolean = false
) {
    companion object {
        val TEN_BAND_FREQS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

        private val BUILTIN_10_BAND_CURVES: Map<String, List<Int>> = linkedMapOf(
            "Flat" to listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            "Velvet Warm" to listOf(300, 240, 160, 80, 30, 50, 110, 150, 190, 140),
            "Harman In-Ear" to listOf(420, 360, 180, -40, -110, 120, 320, 280, 120, 60),
            "Harman Over-Ear" to listOf(380, 300, 140, 20, 0, 80, 220, 240, 140, 80),
            "Studio Neutral" to listOf(60, 40, 0, -40, 0, 20, 80, 100, 60, 40),
            "Sub Bass" to listOf(640, 540, 380, 180, 60, 0, 20, 60, 80, 40),
            "Vocal Silk" to listOf(-160, -100, 20, 110, 220, 340, 320, 240, 140, 80),
            "Club Energy" to listOf(460, 380, 240, 60, -60, 40, 180, 280, 380, 300),
            "Acoustic" to listOf(200, 160, 120, 80, 140, 180, 220, 200, 160, 120),
            "Late Night" to listOf(-220, -140, 40, 120, 160, 160, 120, 40, -80, -140)
        )

        val BUILTIN_PRESETS: Map<String, List<Int>> = BUILTIN_10_BAND_CURVES.mapValues { (_, curve10) ->
            resampleCurve(curve10, 5)
        }

        fun presetsForBandCount(bandCount: Int): Map<String, List<Int>> {
            val safeCount = bandCount.coerceAtLeast(5)
            return BUILTIN_10_BAND_CURVES.mapValues { (_, curve10) ->
                if (safeCount == 10) curve10 else resampleCurve(curve10, safeCount)
            }
        }

        fun resampleCurve(curve10: List<Int>, targetCount: Int): List<Int> {
            if (targetCount <= 0) return emptyList()
            if (targetCount == curve10.size) return curve10
            if (targetCount == 1) return listOf(curve10.firstOrNull() ?: 0)
            return (0 until targetCount).map { idx ->
                val mapped = idx.toFloat() * (curve10.lastIndex.toFloat() / (targetCount - 1).toFloat())
                val lo = mapped.toInt().coerceIn(0, curve10.lastIndex)
                val hi = (lo + 1).coerceIn(0, curve10.lastIndex)
                val frac = mapped - lo
                (curve10[lo] + (curve10[hi] - curve10[lo]) * frac).toInt()
            }
        }

        fun defaultBands(tenBand: Boolean = false): List<EqualizerBandState> {
            val freqs = if (tenBand) TEN_BAND_FREQS else listOf(60, 230, 910, 3600, 14000)
            return freqs.mapIndexed { idx, freq ->
                EqualizerBandState(
                    index = idx,
                    centerFreqHz = freq,
                    minLevelMb = -1500,
                    maxLevelMb = 1500,
                    currentLevelMb = 0
                )
            }
        }
    }
}

data class AbLoopState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val enabled: Boolean = false
) {
    val isRangeComplete: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs
}

@Serializable
data class AudioDeviceProfile(
    val deviceKey: String,
    val deviceLabel: String,
    val routeCategoryName: String,
    val equalizerEnabled: Boolean = true,
    val presetName: String = "Velvet Warm",
    val bandLevelsMb: List<Int> = emptyList(),
    val preampGainDb: Float = 0f,
    val channelBalance: Float = 0f,
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val reverbPresetName: String = ReverbPreset.NONE.name,
    val bitPerfectModeName: String = "OFF",
    val spatialAtmosEnabled: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class SleepTimerState(
    val active: Boolean = false,
    val remainingMs: Long = 0L,
    val stopAtEndOfTrack: Boolean = false
)

data class GenreStat(
    val genre: String,
    val score: Int,
    val artistCount: Int
)

data class InsightsSummary(
    val totalListeningMs: Long = 0L,
    val totalSessions: Int = 0,
    val activeStreakDays: Int = 0,
    val topTracks: List<Track> = emptyList(),
    val topTrackPlayCounts: Map<String, Int> = emptyMap(),
    val topArtists: List<ArtistStat> = emptyList(),
    val topGenres: List<GenreStat> = emptyList(),
    val downloadedCount: Int = 0,
    val localCount: Int = 0,
    val likedCount: Int = 0
)

data class ArtistStat(
    val artist: String,
    val playCount: Int,
    val totalMs: Long
)

data class PlayerUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val autoplayStartIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val viewMode: PlayerViewMode = PlayerViewMode.ARTWORK,
    val isVideoAvailable: Boolean = false,
    val isCrossfading: Boolean = false,
    val automixActiveLabel: String? = null,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val reverbPreset: ReverbPreset = ReverbPreset.NONE,
    val activeMoodPreset: AudioMoodPreset = AudioMoodPreset.ORIGINAL,
    val skipSilence: Boolean = false,
    val abLoopState: AbLoopState = AbLoopState(),
    val vocalCutEnabled: Boolean = false,
    val channelBalance: Float = 0f,
    val errorMessage: String? = null
)
