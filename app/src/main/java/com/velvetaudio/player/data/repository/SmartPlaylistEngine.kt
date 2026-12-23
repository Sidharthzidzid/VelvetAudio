package com.velvetaudio.player.data.repository

import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource

data class SmartMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val accentHex: Long,
    val tracks: List<Track>
)

object SmartPlaylistEngine {

    fun buildSmartMixes(songs: List<SongEntity>): List<SmartMix> {
        if (songs.isEmpty()) return emptyList()
        val mixes = ArrayList<SmartMix>()

        val heavyRotation = songs
            .filter { it.playCount >= 2 }
            .sortedWith(compareByDescending<SongEntity> { it.playCount }.thenByDescending { it.lastPlayedAt ?: 0L })
            .take(30)
            .map { it.toDomain() }
        if (heavyRotation.isNotEmpty()) {
            mixes += SmartMix(
                id = "smart_heavy_rotation",
                title = "Heavy Rotation",
                subtitle = "${heavyRotation.size} top replayed tracks",
                accentHex = 0xFFE8A87C,
                tracks = heavyRotation
            )
        }

        val midnightDrift = songs
            .filter { it.bpmEstimate in 50..108 && (it.isLiked || it.playCount > 0 || it.lastPlayedAt != null) }
            .sortedBy { it.bpmEstimate }
            .take(30)
            .map { it.toDomain() }
        if (midnightDrift.isNotEmpty()) {
            mixes += SmartMix(
                id = "smart_midnight_drift",
                title = "Midnight Drift",
                subtitle = "Slow & chill ≤108 BPM",
                accentHex = 0xFF818CF8,
                tracks = midnightDrift
            )
        }

        val highPulse = songs
            .filter { it.bpmEstimate >= 120 && (it.isLiked || it.playCount > 0 || it.lastPlayedAt != null) }
            .sortedByDescending { it.bpmEstimate }
            .take(30)
            .map { it.toDomain() }
        if (highPulse.isNotEmpty()) {
            mixes += SmartMix(
                id = "smart_high_pulse",
                title = "High Pulse Workout",
                subtitle = "Upbeat 120+ BPM energy",
                accentHex = 0xFF34D399,
                tracks = highPulse
            )
        }

        val hiddenGems = songs
            .filter { (it.isLiked || it.source == TrackSource.LOCAL.name) && it.playCount in 0..1 }
            .sortedByDescending { it.likedAt ?: 0L }
            .take(30)
            .map { it.toDomain() }
        if (hiddenGems.isNotEmpty()) {
            mixes += SmartMix(
                id = "smart_hidden_gems",
                title = "Hidden Gems",
                subtitle = "Saved tracks waiting for a spin",
                accentHex = 0xFFF472B6,
                tracks = hiddenGems
            )
        }

        val offlineVault = songs
            .filter { !it.downloadedPath.isNullOrBlank() || it.source == TrackSource.LOCAL.name }
            .sortedByDescending { it.downloadedAt ?: it.lastPlayedAt ?: 0L }
            .take(40)
            .map { it.toDomain() }
        if (offlineVault.isNotEmpty()) {
            mixes += SmartMix(
                id = "smart_offline_vault",
                title = "Offline Vault",
                subtitle = "${offlineVault.size} zero-data tracks",
                accentHex = 0xFF38BDF8,
                tracks = offlineVault
            )
        }

        return mixes
    }
}
