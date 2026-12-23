package com.velvetaudio.player.data.remote.lyrics

import com.velvetaudio.player.data.local.db.VelvetDao
import com.velvetaudio.player.data.local.db.LyricsEntity
import com.velvetaudio.player.domain.model.LyricsDocument
import com.velvetaudio.player.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class LrclibClient(
    private val httpClient: OkHttpClient,
    private val dao: VelvetDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class LrclibApiResponse(
        val id: Long = 0L,
        val trackName: String? = null,
        val artistName: String? = null,
        val albumName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null
    )

    suspend fun getLyrics(track: Track): LyricsDocument? = withContext(Dispatchers.IO) {
        dao.getCachedLyrics(track.id)?.let { cached ->
            return@withContext LyricsDocument(
                trackId = track.id,
                syncedLines = LrcParser.parse(cached.syncedLrc, track.durationMs),
                plainLyrics = cached.plainLyrics,
                source = cached.source,
                isInstrumental = cached.isInstrumental
            )
        }

        val cleanTitle = cleanTrackMetadata(track.title)
        val cleanArtist = track.artist
            .substringBefore(",")
            .substringBefore("&")
            .substringBefore("feat.")
            .trim()
            .ifBlank { track.artist }

        val durationSeconds = (track.durationMs / 1000L).takeIf { it > 0L }

        val exactMatch = fetchExact(cleanTitle, cleanArtist, track.album, durationSeconds)
        val candidate = exactMatch ?: fetchFromSearch(cleanTitle, cleanArtist)

        if (candidate != null) {
            com.velvetaudio.player.util.AppLogger.d(
                "LrclibClient",
                "Resolved lyrics track=${track.id} exact=${exactMatch != null} synced=${!candidate.syncedLyrics.isNullOrBlank()}"
            )
            dao.cacheLyrics(
                LyricsEntity(
                    trackId = track.id,
                    syncedLrc = candidate.syncedLyrics,
                    plainLyrics = candidate.plainLyrics,
                    source = "LRCLIB",
                    isInstrumental = candidate.instrumental
                )
            )
            return@withContext LyricsDocument(
                trackId = track.id,
                syncedLines = LrcParser.parse(candidate.syncedLyrics, track.durationMs),
                plainLyrics = candidate.plainLyrics,
                source = "LRCLIB",
                isInstrumental = candidate.instrumental
            )
        }

        com.velvetaudio.player.util.AppLogger.d("LrclibClient", "No lyrics found track=${track.id} query='$cleanTitle' artist='$cleanArtist'")
        null
    }

    private fun fetchExact(
        trackName: String,
        artistName: String,
        albumName: String?,
        durationSeconds: Long?
    ): LrclibApiResponse? {
        val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName)
            .addQueryParameter("artist_name", artistName)
        if (!albumName.isNullOrBlank()) {
            urlBuilder.addQueryParameter("album_name", albumName)
        }
        if (durationSeconds != null) {
            urlBuilder.addQueryParameter("duration", durationSeconds.toString())
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                json.decodeFromString<LrclibApiResponse>(body)
            }
        }.getOrNull()
    }

    private fun fetchFromSearch(trackName: String, artistName: String): LrclibApiResponse? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", "$artistName $trackName")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val results = json.decodeFromString<List<LrclibApiResponse>>(body)
                results.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
                    ?: results.firstOrNull { !it.plainLyrics.isNullOrBlank() }
            }
        }.getOrNull()
    }

    private fun cleanTrackMetadata(raw: String): String {
        return raw
            .replace(Regex("""\s*\((?:Official\s*(?:Music\s*)?Video|Official\s*Audio|Lyric\s*Video|Visualizer|Audio|HD|4K)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[(?:Official\s*(?:Music\s*)?Video|Official\s*Audio|Lyrics|HD|4K)[^]]*]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*(?:ft\.|feat\.)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    companion object {
        private const val USER_AGENT = "Velvet/1.0.0 (https://github.com/Velvet-android)"
    }
}
