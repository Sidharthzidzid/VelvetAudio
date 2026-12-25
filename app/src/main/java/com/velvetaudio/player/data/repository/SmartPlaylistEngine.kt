package com.velvetaudio.player.data.repository

import com.velvetaudio.player.data.local.db.ListeningSessionEntity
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

    private data class SessionStats(
        val sessionCount: Int,
        val totalListenedMs: Long,
        val latestTimestamp: Long
    )

    private fun aggregateSessionsBySong(
        sessions: List<ListeningSessionEntity>
    ): Map<String, SessionStats> {
        if (sessions.isEmpty()) return emptyMap()
        val counts = HashMap<String, Int>()
        val durations = HashMap<String, Long>()
        val latest = HashMap<String, Long>()
        sessions.forEach { session ->
            counts[session.songId] = (counts[session.songId] ?: 0) + 1
            durations[session.songId] = (durations[session.songId] ?: 0L) + session.listenedMs.coerceAtLeast(0L)
            latest[session.songId] = maxOf(latest[session.songId] ?: 0L, session.timestamp)
        }
        return counts.keys.associateWith { id ->
            SessionStats(
                sessionCount = counts[id] ?: 0,
                totalListenedMs = durations[id] ?: 0L,
                latestTimestamp = latest[id] ?: 0L
            )
        }
    }

    private fun primaryArtistKey(artist: String): String =
        artist.lowercase()
            .split(",", "&", "feat.", "ft.")
            .firstOrNull()
            .orEmpty()
            .trim()

    private fun dedupTrackKey(track: Track): String {
        val cleanTitle = track.title.lowercase().replace(Regex("[^a-z0-9]"), "")
        return "$cleanTitle|${primaryArtistKey(track.artist)}"
    }

    /**
     * Ranks tracks for Heavy Rotation using play counts, listening session durations,
     * and recency so Heavy Rotation updates immediately as the user listens.
     */
    fun buildHeavyRotation(
        songs: List<SongEntity>,
        sessions: List<ListeningSessionEntity> = emptyList(),
        limit: Int = 30,
        nowMs: Long = System.currentTimeMillis()
    ): List<Track> {
        if (songs.isEmpty() && sessions.isEmpty()) return emptyList()
        val sessionMap = aggregateSessionsBySong(sessions)
        val songMap = songs.associateBy { it.id }

        // Synthesize lightweight SongEntity entries if sessions exist before song entity update settles
        val mergedSongs = LinkedHashMap<String, SongEntity>(songMap)
        sessions.forEach { s ->
            if (!mergedSongs.containsKey(s.songId)) {
                mergedSongs[s.songId] = SongEntity(
                    id = s.songId,
                    title = s.title,
                    artist = s.artist,
                    durationMs = s.listenedMs,
                    playCount = 1,
                    lastPlayedAt = s.timestamp
                )
            }
        }

        val candidates = mergedSongs.values.mapNotNull { song ->
            val stats = sessionMap[song.id]
            val effectivePlays = maxOf(song.playCount, stats?.sessionCount ?: 0)
            val totalMs = stats?.totalListenedMs ?: 0L
            val latestAt = maxOf(song.lastPlayedAt ?: 0L, stats?.latestTimestamp ?: 0L)
            if (effectivePlays <= 0 && totalMs <= 0L && song.lastPlayedAt == null) return@mapNotNull null

            val ageDays = if (latestAt > 0L) ((nowMs - latestAt).coerceAtLeast(0L) / 86_400_000.0) else 365.0
            val recencyBoost = when {
                ageDays <= 3.0 -> 6.0
                ageDays <= 14.0 -> 4.0
                ageDays <= 30.0 -> 2.0
                else -> 0.5
            }
            val score = (effectivePlays * 10.0) +
                ((totalMs / 60_000.0) * 3.5) +
                recencyBoost +
                (if (song.isLiked) 2.5 else 0.0)
            Triple(song, effectivePlays, score)
        }

        val strictRepeat = candidates.filter { (song, effectivePlays, _) ->
            val totalMs = sessionMap[song.id]?.totalListenedMs ?: 0L
            effectivePlays >= 2 || totalMs >= 90_000L
        }
        val pool = strictRepeat.ifEmpty { candidates }

        return pool
            .sortedWith(
                compareByDescending<Triple<SongEntity, Int, Double>> { it.third }
                    .thenByDescending { it.first.lastPlayedAt ?: 0L }
            )
            .take(limit)
            .map { (song, _, _) -> song.toDomain() }
    }

    /**
     * Computes effective play counts per track by taking the maximum of stored `playCount`
     * and recorded `ListeningSessionEntity` occurrences.
     */
    fun buildHeavyRotationPlayCounts(
        songs: List<SongEntity>,
        sessions: List<ListeningSessionEntity> = emptyList()
    ): Map<String, Int> {
        val sessionCounts = sessions.groupingBy { it.songId }.eachCount()
        val result = HashMap<String, Int>(songs.size + sessionCounts.size)
        songs.forEach { song ->
            result[song.id] = maxOf(song.playCount, sessionCounts[song.id] ?: 0)
        }
        sessionCounts.forEach { (songId, count) ->
            val current = result[songId] ?: 0
            if (count > current) result[songId] = count
        }
        return result
    }

    /**
     * Builds Hidden Gems dynamically from the listener's taste profile:
     * blends habit-matched fresh recommendations with under-played library/saved tracks
     * matching top listened artists while excluding Heavy Rotation favorites.
     */
    fun buildHiddenGems(
        songs: List<SongEntity>,
        sessions: List<ListeningSessionEntity> = emptyList(),
        habitRecommendations: List<Track> = emptyList(),
        excludeIds: Set<String> = emptySet(),
        limit: Int = 30
    ): List<Track> {
        val artistAffinity = HashMap<String, Double>()
        sessions.forEach { s ->
            val key = primaryArtistKey(s.artist)
            if (key.isNotBlank()) {
                artistAffinity[key] = (artistAffinity[key] ?: 0.0) + 1.0 + (s.listenedMs / 60_000.0)
            }
        }
        songs.forEach { song ->
            if (song.playCount >= 1 || song.isLiked) {
                val key = primaryArtistKey(song.artist)
                if (key.isNotBlank()) {
                    val weight = (song.playCount * 1.2) + (if (song.isLiked) 2.5 else 0.0)
                    artistAffinity[key] = (artistAffinity[key] ?: 0.0) + weight
                }
            }
        }

        val sessionCounts = sessions.groupingBy { it.songId }.eachCount()
        val libraryGems = songs
            .asSequence()
            .filter { song ->
                val effectivePlays = maxOf(song.playCount, sessionCounts[song.id] ?: 0)
                val artistScore = artistAffinity[primaryArtistKey(song.artist)] ?: 0.0
                song.id !in excludeIds &&
                    effectivePlays in 0..2 &&
                    (song.isLiked || song.source == TrackSource.LOCAL.name || !song.downloadedPath.isNullOrBlank() || artistScore > 0.0)
            }
            .sortedWith(
                compareByDescending<SongEntity> { song ->
                    val artistScore = artistAffinity[primaryArtistKey(song.artist)] ?: 0.0
                    val unplayedBonus = if (song.playCount == 0) 6.0 else if (song.playCount == 1) 4.0 else 1.5
                    val likedBonus = if (song.isLiked) 5.0 else 0.0
                    artistScore * 2.0 + unplayedBonus + likedBonus
                }.thenByDescending { it.likedAt ?: 0L }
            )
            .map { it.toDomain() }
            .toList()

        val result = ArrayList<Track>(limit)
        val seenIds = HashSet<String>(excludeIds)
        val seenKeys = HashSet<String>()

        fun tryAdd(track: Track) {
            if (result.size >= limit || track.id.isBlank() || !seenIds.add(track.id)) return
            if (seenKeys.add(dedupTrackKey(track))) {
                result += track
            }
        }

        // Interleave fresh habit discoveries with saved under-played gems so list feels alive & personal
        val maxLen = maxOf(habitRecommendations.size, libraryGems.size)
        for (i in 0 until maxLen) {
            if (i < habitRecommendations.size) tryAdd(habitRecommendations[i])
            if (i < libraryGems.size) tryAdd(libraryGems[i])
            if (result.size >= limit) break
        }
        return result
    }

    fun buildSmartMixes(
        songs: List<SongEntity>,
        sessions: List<ListeningSessionEntity> = emptyList(),
        habitHiddenGems: List<Track> = emptyList()
    ): List<SmartMix> {
        if (songs.isEmpty() && sessions.isEmpty() && habitHiddenGems.isEmpty()) return emptyList()
        val mixes = ArrayList<SmartMix>()

        val heavyRotation = buildHeavyRotation(songs, sessions, limit = 30)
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

        val heavyIds = heavyRotation.take(10).mapTo(HashSet()) { it.id }
        val hiddenGems = buildHiddenGems(
            songs = songs,
            sessions = sessions,
            habitRecommendations = habitHiddenGems,
            excludeIds = heavyIds,
            limit = 30
        )
        if (hiddenGems.isNotEmpty()) {
            mixes += SmartMix(
                id = "smart_hidden_gems",
                title = "Hidden Gems",
                subtitle = if (habitHiddenGems.isNotEmpty()) {
                    "Fresh gems tailored to your listening habits"
                } else {
                    "Underplayed picks matching your taste"
                },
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
