package com.velvetaudio.player.data.remote.youtube

import androidx.room.withTransaction
import com.velvetaudio.player.data.local.db.PlaylistEntity
import com.velvetaudio.player.data.local.db.PlaylistSongCrossRef
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.local.db.VelvetDatabase
import com.velvetaudio.player.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Duration

data class YouTubeProfile(val name: String, val handle: String?, val artwork: String?)
data class YouTubeSyncResult(val playlists: Int, val likes: Int)
class YouTubeApiException(val status: Int, message: String) : IOException(message)

@Serializable
private data class Page(val items: List<Resource>, val nextPageToken: String? = null)

@Serializable
private data class Resource(
    val id: String,
    val snippet: Snippet? = null,
    val contentDetails: JsonObject? = null
) {
    fun track(): Track? {
        val info = snippet ?: return null
        val duration = contentDetails?.get("duration")?.jsonPrimitive?.contentOrNull
        return Track(
            id = id,
            title = info.title,
            artist = info.channelTitle,
            artworkUrl = info.artwork(),
            durationMs = duration?.let { Duration.parse(it).toMillis() } ?: 0
        )
    }
}

@Serializable
private data class Snippet(
    val title: String,
    val channelTitle: String = "",
    val customUrl: String? = null,
    val thumbnails: Map<String, Thumbnail> = emptyMap()
) {
    fun artwork() = (thumbnails["high"] ?: thumbnails["medium"] ?: thumbnails["default"])?.url
}

@Serializable
private data class Thumbnail(val url: String)

class YouTubeLibraryClient(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun profile(token: String): YouTubeProfile = withContext(Dispatchers.IO) {
        val page = request(token, "channels", "id,snippet", "mine", "true")
        val channel = page.items.firstOrNull()?.snippet
            ?: throw IOException("Create a YouTube channel for this account, then connect again.")
        YouTubeProfile(channel.title, channel.customUrl, channel.artwork())
    }

    suspend fun sync(token: String, database: VelvetDatabase): YouTubeSyncResult = withContext(Dispatchers.IO) {
        val dao = database.dao()
        var likes = 0
        var playlists = 0
        forEachPage(token, "videos", "id,snippet,contentDetails", "myRating", "like") { items ->
            val tracks = items.mapNotNull { it.track() }
            database.withTransaction {
                val now = System.currentTimeMillis()
                for (track in tracks) {
                    dao.insertSongIfMissing(SongEntity.fromDomain(track))
                    if (dao.getSongById(track.id)?.isLiked == false) dao.updateLiked(track.id, true, now)
                }
            }
            likes += tracks.size
        }
        forEachPage(token, "playlists", "id,snippet", "mine", "true") { items ->
            for (playlist in items) {
                val info = playlist.snippet ?: continue
                val tracks = playlistTracks(token, playlist.id)
                val browseId = "VL" + playlist.id
                database.withTransaction {
                    val now = System.currentTimeMillis()
                    val existing = dao.getPlaylistByYtBrowseId(browseId)
                    val id = if (existing == null) {
                        dao.insertPlaylist(PlaylistEntity(name = info.title, description = "Synced from YouTube",
                            customCoverUri = info.artwork(), ytBrowseId = browseId))
                    } else {
                        dao.updatePlaylistSyncedMeta(existing.id, info.title, info.artwork(), now)
                        dao.clearPlaylistSongs(existing.id)
                        existing.id
                    }
                    tracks.forEachIndexed { index, track ->
                        dao.insertSongIfMissing(SongEntity.fromDomain(track))
                        dao.insertPlaylistSongRef(PlaylistSongCrossRef(id, track.id, index))
                    }
                }
                playlists++
            }
        }
        com.velvetaudio.player.util.AppLogger.i("YouTubeLibraryClient", "Synced playlists=$playlists likes=$likes")
        YouTubeSyncResult(playlists, likes)
    }

    internal suspend fun playlistTracks(token: String, playlistId: String): List<Track> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<Track>()
        forEachPage(token, "playlistItems", "id,contentDetails", "playlistId", playlistId) { items ->
            val ids = items.mapNotNull { it.contentDetails?.get("videoId")?.jsonPrimitive?.contentOrNull }
            if (ids.isNotEmpty()) {
                val videos = request(token, "videos", "id,snippet,contentDetails", "id", ids.distinct().joinToString(","))
                    .items.mapNotNull { it.track() }.associateBy { it.id }
                tracks += ids.mapNotNull { videos[it] }
            }
        }
        tracks
    }

    private suspend fun forEachPage(
        token: String, resource: String, part: String, filter: String, value: String,
        consume: suspend (List<Resource>) -> Unit
    ) {
        var next: String? = null
        do {
            currentCoroutineContext().ensureActive()
            val page = request(token, resource, part, filter, value, next)
            consume(page.items)
            next = page.nextPageToken
        } while (!next.isNullOrBlank())
    }

    private fun request(token: String, resource: String, part: String, filter: String, value: String, page: String? = null): Page {
        val url = "https://www.googleapis.com/youtube/v3/".toHttpUrl().newBuilder()
            .addPathSegment(resource).addQueryParameter("part", part).addQueryParameter(filter, value)
        if (filter != "id") url.addQueryParameter("maxResults", "50")
        if (page != null) url.addQueryParameter("pageToken", page)
        val request = Request.Builder().url(url.build()).header("Authorization", "Bearer $token").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val message = when (response.code) {
                    401 -> "Google authorization expired. Tap Sync Library to reconnect."
                    403 -> "YouTube denied access. Check the API, consent settings, and quota in Google Cloud."
                    else -> "YouTube returned HTTP ${response.code}. Try again."
                }
                throw YouTubeApiException(response.code, message)
            }
            return json.decodeFromString(response.body?.string() ?: throw IOException("Empty YouTube response"))
        }
    }
}
