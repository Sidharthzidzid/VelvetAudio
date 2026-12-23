package com.velvetaudio.player.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val source: String = TrackSource.YOUTUBE.name,
    val localUri: String? = null,
    val downloadedPath: String? = null,
    val isExplicit: Boolean = false,
    val qualityBadge: String = AudioQualityBadge.HIGH_OPUS.name,
    val sampleRateHz: Int? = null,
    val bitrateKbps: Int? = null,
    val hasVideo: Boolean = true,
    val bpmEstimate: Int = 118,
    val isLiked: Boolean = false,
    val likedAt: Long? = null,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val downloadedAt: Long? = null
) {
    fun toDomain(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        artistId = artistId,
        album = album,
        albumId = albumId,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.YOUTUBE),
        localUri = localUri,
        downloadedPath = downloadedPath,
        isExplicit = isExplicit,
        qualityBadge = runCatching { AudioQualityBadge.valueOf(qualityBadge) }
            .getOrDefault(AudioQualityBadge.HIGH_OPUS),
        sampleRateHz = sampleRateHz,
        bitrateKbps = bitrateKbps,
        hasVideo = hasVideo,
        bpmEstimate = bpmEstimate,
        isLiked = isLiked
    )

    companion object {
        fun fromDomain(
            track: Track,
            likedAt: Long? = null,
            playCount: Int = 0,
            lastPlayedAt: Long? = null,
            downloadedAt: Long? = null
        ): SongEntity = SongEntity(
            id = track.id,
            title = track.title,
            artist = track.artist,
            artistId = track.artistId,
            album = track.album,
            albumId = track.albumId,
            durationMs = track.durationMs,
            artworkUrl = track.artworkUrl,
            source = track.source.name,
            localUri = track.localUri,
            downloadedPath = track.downloadedPath,
            isExplicit = track.isExplicit,
            qualityBadge = track.qualityBadge.name,
            sampleRateHz = track.sampleRateHz,
            bitrateKbps = track.bitrateKbps,
            hasVideo = track.hasVideo,
            bpmEstimate = track.bpmEstimate,
            isLiked = track.isLiked,
            likedAt = likedAt,
            playCount = playCount,
            lastPlayedAt = lastPlayedAt,
            downloadedAt = downloadedAt
        )
    }
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val customCoverUri: String? = null,
    val ytBrowseId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("songId")]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: String,
    val position: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "lyrics_cache")
data class LyricsEntity(
    @PrimaryKey val trackId: String,
    val syncedLrc: String?,
    val plainLyrics: String?,
    val source: String,
    val isInstrumental: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "listening_sessions")
data class ListeningSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val songId: String,
    val title: String,
    val artist: String,
    val listenedMs: Long,
    val dayKey: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val description: String,
    val customCoverUri: String?,
    val ytBrowseId: String?,
    val songCount: Int,
    val fallbackArtworkUrl: String?,
    val updatedAt: Long
)

data class ArtistPlayAggregate(
    val artist: String,
    val playCount: Int,
    val totalMs: Long
)
