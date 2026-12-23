package com.velvetaudio.player.domain.model

enum class TrackSource {
    YOUTUBE,
    LOCAL,
    JIOSAAVN,
    ADDON,
    WEBDAV,
    SMB
}

enum class AudioQualityBadge(val label: String) {
    HI_RES("Hi-Res Lossless"),
    LOSSLESS("Lossless"),
    HIGH_OPUS("High · Opus"),
    AAC("AAC"),
    MP3("MP3"),
    LOCAL("Local Audio"),
    VIDEO("Music Video")
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val source: TrackSource = TrackSource.YOUTUBE,
    val localUri: String? = null,
    val downloadedPath: String? = null,
    val isExplicit: Boolean = false,
    val qualityBadge: AudioQualityBadge = AudioQualityBadge.HIGH_OPUS,
    val sampleRateHz: Int? = null,
    val bitrateKbps: Int? = null,
    val hasVideo: Boolean = true,
    val bpmEstimate: Int = 118,
    val isLiked: Boolean = false
) {
    val isOfflineAvailable: Boolean
        get() = source == TrackSource.LOCAL || !downloadedPath.isNullOrBlank()
}
