package com.velvetaudio.player.data.local.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.velvetaudio.player.data.local.db.VelvetDao
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalLibraryScanner(
    private val context: Context,
    private val dao: VelvetDao
) {
    suspend fun scanDeviceAudio(minDurationSeconds: Int = 10): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.IS_MUSIC
            )

            val minDurationMs = (minDurationSeconds.coerceAtLeast(0) * 1000L)
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= $minDurationMs"
            val tracks = mutableListOf<Track>()

            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Unknown Title"
                    val artist = cursor.getString(artistCol)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: "Unknown Artist"
                    val album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() }
                    val albumId = cursor.getLong(albumIdCol)
                    val durationMs = cursor.getLong(durationCol)
                    val mimeType = cursor.getString(mimeCol).orEmpty()

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        mediaId
                    )
                    val albumArtUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    )

                    val badge = detectQualityBadge(mimeType)
                    val track = Track(
                        id = "local_$mediaId",
                        title = title,
                        artist = artist,
                        album = album,
                        albumId = albumId.toString(),
                        durationMs = durationMs,
                        artworkUrl = albumArtUri.toString(),
                        source = TrackSource.LOCAL,
                        localUri = contentUri.toString(),
                        qualityBadge = badge,
                        hasVideo = false
                    )
                    tracks += track
                }
            }

            if (tracks.isEmpty()) {
                dao.clearAllLocalSongs()
            } else {
                val activeSet = tracks.mapTo(HashSet()) { it.id }
                val staleIds = dao.getAllLocalSongIds().filterNot { it in activeSet }
                staleIds.chunked(500).forEach { chunk ->
                    dao.deleteSongsByIds(chunk)
                }
                tracks.forEach { track ->
                    val existing = dao.getSongById(track.id)
                    if (existing == null) {
                        dao.upsertSong(SongEntity.fromDomain(track))
                    } else {
                        dao.upsertSong(
                            existing.copy(
                                title = track.title,
                                artist = track.artist,
                                album = track.album,
                                durationMs = track.durationMs,
                                artworkUrl = track.artworkUrl,
                                localUri = track.localUri,
                                qualityBadge = track.qualityBadge.name
                            )
                        )
                    }
                }
            }

            tracks
        }
    }

    private fun detectQualityBadge(mimeType: String): AudioQualityBadge {
        return when {
            mimeType.contains("flac", ignoreCase = true) ||
                mimeType.contains("alac", ignoreCase = true) -> AudioQualityBadge.LOSSLESS
            mimeType.contains("wav", ignoreCase = true) ||
                mimeType.contains("x-wav", ignoreCase = true) -> AudioQualityBadge.HI_RES
            mimeType.contains("mp4", ignoreCase = true) ||
                mimeType.contains("aac", ignoreCase = true) -> AudioQualityBadge.AAC
            mimeType.contains("mpeg", ignoreCase = true) -> AudioQualityBadge.MP3
            else -> AudioQualityBadge.LOCAL
        }
    }
}
