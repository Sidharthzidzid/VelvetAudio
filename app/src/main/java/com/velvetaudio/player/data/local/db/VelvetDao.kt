package com.velvetaudio.player.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface VelvetDao {

    @Query("SELECT * FROM songs WHERE id = :id LIMIT 1")
    suspend fun getSongById(id: String): SongEntity?

    @Query("SELECT * FROM songs")
    suspend fun getAllSongsSnapshot(): List<SongEntity>

    @Query("SELECT * FROM songs")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Query("UPDATE songs SET title = :title, artist = :artist, album = :album WHERE id = :songId")
    suspend fun updateTrackMetadata(songId: String, title: String, artist: String, album: String?)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongIfMissing(song: SongEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSong(song: SongEntity)

    @Query("SELECT * FROM songs WHERE isLiked = 1 ORDER BY likedAt DESC")
    fun observeLikedSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE downloadedPath IS NOT NULL AND downloadedPath != '' ORDER BY downloadedAt DESC")
    fun observeDownloadedSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentlyPlayed(limit: Int = 30): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM songs WHERE downloadedPath IS NOT NULL AND downloadedPath != ''")
    suspend fun countDownloadedSongs(): Int

    @Query("SELECT * FROM songs WHERE source = 'YOUTUBE' AND isLiked = 1 ORDER BY likedAt DESC LIMIT 8")
    fun observeHomeYouTubeLikes(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE source = 'LOCAL' ORDER BY title ASC")
    fun observeLocalSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE playCount > 0 ORDER BY playCount DESC, lastPlayedAt DESC LIMIT :limit")
    fun observeTopPlayedSongs(limit: Int = 10): Flow<List<SongEntity>>

    @Query("UPDATE songs SET isLiked = :liked, likedAt = :likedAt WHERE id = :songId")
    suspend fun updateLiked(songId: String, liked: Boolean, likedAt: Long?)

    @Query("UPDATE songs SET playCount = playCount + 1, lastPlayedAt = :playedAt WHERE id = :songId")
    suspend fun recordPlay(songId: String, playedAt: Long)

    @Query("UPDATE songs SET downloadedPath = :path, downloadedAt = :downloadedAt, qualityBadge = :qualityBadge WHERE id = :songId")
    suspend fun updateDownloadPath(songId: String, path: String?, downloadedAt: Long?, qualityBadge: String)

    @Query("SELECT id FROM songs WHERE source = 'LOCAL'")
    suspend fun getAllLocalSongIds(): List<String>

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteSongsByIds(ids: List<String>)

    @Query("DELETE FROM songs WHERE source = 'LOCAL'")
    suspend fun clearAllLocalSongs()

    // Playlists
    @Query(
        """
        SELECT p.id, p.name, p.description, p.customCoverUri, p.ytBrowseId, p.updatedAt,
               COUNT(ps.songId) AS songCount,
               (SELECT s.artworkUrl FROM playlist_songs ps2
                INNER JOIN songs s ON s.id = ps2.songId
                WHERE ps2.playlistId = p.id
                ORDER BY ps2.position ASC LIMIT 1) AS fallbackArtworkUrl
        FROM playlists p
        LEFT JOIN playlist_songs ps ON p.id = ps.playlistId
        GROUP BY p.id
        ORDER BY p.updatedAt DESC
        """
    )
    fun observePlaylistSummaries(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlists")
    suspend fun getAllPlaylistsSnapshot(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_songs")
    suspend fun getAllPlaylistRefsSnapshot(): List<PlaylistSongCrossRef>

    @Query("SELECT * FROM playlists WHERE ytBrowseId = :ytBrowseId LIMIT 1")
    suspend fun getPlaylistByYtBrowseId(ytBrowseId: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    fun observePlaylist(playlistId: Long): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """
    )
    fun observePlaylistSongs(playlistId: Long): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """
    )
    suspend fun getPlaylistSongsSnapshot(playlistId: Long): List<SongEntity>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, customCoverUri = :coverUri, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun updatePlaylistSyncedMeta(playlistId: Long, name: String, coverUri: String?, updatedAt: Long)

    @Query("UPDATE playlists SET customCoverUri = :coverUri, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun updatePlaylistCover(playlistId: Long, coverUri: String?, updatedAt: Long)

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String, updatedAt: Long)

    @Query("UPDATE playlist_songs SET position = :position WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun updatePlaylistSongPosition(playlistId: Long, songId: String, position: Int)

    @Transaction
    suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<String>) {
        orderedSongIds.forEachIndexed { idx, songId ->
            updatePlaylistSongPosition(playlistId, songId, idx)
        }
    }

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun getNextPlaylistPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistSongRef(ref: PlaylistSongCrossRef)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: Long)

    @Transaction
    suspend fun addTrackToPlaylist(playlistId: Long, song: SongEntity) {
        insertSongIfMissing(song)
        val pos = getNextPlaylistPosition(playlistId)
        insertPlaylistSongRef(
            PlaylistSongCrossRef(
                playlistId = playlistId,
                songId = song.id,
                position = pos
            )
        )
    }

    // Lyrics Cache
    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId LIMIT 1")
    suspend fun getCachedLyrics(trackId: String): LyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun cacheLyrics(entity: LyricsEntity)

    @Query("DELETE FROM lyrics_cache")
    suspend fun clearLyricsCache()

    // Search History
    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT 15")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSearchQuery(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun deleteSearchQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    // Listening Insights
    @Insert
    suspend fun insertListeningSession(session: ListeningSessionEntity)

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM listening_sessions")
    fun observeTotalListeningMs(): Flow<Long>

    @Query("SELECT COUNT(*) FROM listening_sessions")
    fun observeTotalSessionCount(): Flow<Int>

    @Query("SELECT DISTINCT dayKey FROM listening_sessions ORDER BY dayKey DESC")
    fun observeActiveDays(): Flow<List<String>>

    @Query(
        """
        SELECT artist, COUNT(*) AS playCount, COALESCE(SUM(listenedMs), 0) AS totalMs
        FROM listening_sessions
        GROUP BY artist
        ORDER BY totalMs DESC, playCount DESC
        LIMIT :limit
        """
    )
    fun observeTopArtists(limit: Int = 6): Flow<List<ArtistPlayAggregate>>

    @Query("SELECT * FROM listening_sessions ORDER BY timestamp DESC")
    fun observeAllListeningSessions(): Flow<List<ListeningSessionEntity>>
}
