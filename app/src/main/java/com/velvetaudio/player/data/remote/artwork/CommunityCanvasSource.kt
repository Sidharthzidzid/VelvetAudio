package com.velvetaudio.player.data.remote.artwork

import com.velvetaudio.player.util.AppLogger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches community-indexed looping MP4 canvas covers (`song + artist -> url`)
 * to cover back-catalogue tracks missed by streaming provider indexes.
 */
class CommunityCanvasSource(
    private val httpClient: OkHttpClient
) {
    private data class Entry(
        val song: String,
        val artist: String,
        val album: String,
        val url: String
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    @Volatile private var entries: List<Entry> = emptyList()
    @Volatile private var fetchedAtMs = 0L

    fun search(title: String, artist: String, album: String?): ResolvedMotionCandidate? {
        val index = loadManifest().ifEmpty { return null }
        val wantTitle = title.normalizeForMatch()
        val wantArtist = artist.normalizeForMatch()
        val wantAlbum = album?.normalizeForMatch()
        if (wantTitle.isBlank() || wantArtist.isBlank()) return null

        val hit = index.firstOrNull { entry ->
            val song = entry.song.normalizeForMatch()
            val credited = entry.artist.normalizeForMatch()
            val listed = entry.album.normalizeForMatch()
            val titleOk = song.isNotBlank() && (wantTitle.contains(song) || song.contains(wantTitle))
            val artistOk = credited.isNotBlank() && (wantArtist.contains(credited) || credited.contains(wantArtist))
            val albumOk = listed.isBlank() || wantAlbum.isNullOrBlank() || listed == wantAlbum
            titleOk && artistOk && albumOk
        } ?: return null

        AppLogger.d(TAG, "Community canvas hit for '${hit.song}' by '${hit.artist}'")
        return ResolvedMotionCandidate(
            url = hit.url,
            title = hit.song,
            artist = hit.artist,
            album = hit.album.takeIf { it.isNotBlank() },
            source = MotionCoverSource.COMMUNITY
        )
    }

    @Synchronized
    private fun loadManifest(): List<Entry> {
        val now = System.currentTimeMillis()
        if (entries.isNotEmpty() && now - fetchedAtMs < MANIFEST_TTL_MS) return entries

        val req = Request.Builder()
            .url(MANIFEST_URL)
            .header("User-Agent", WEB_UA)
            .build()
        val body = runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            }
        }.getOrNull()

        if (body == null) {
            fetchedAtMs = now
            return entries
        }

        val parsed = runCatching {
            json.parseToJsonElement(body).jsonObject["items"]?.jsonArray?.mapNotNull { item ->
                val obj = item.jsonObject
                val song = obj["song"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val artist = obj["artist"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val album = obj["album"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val url = obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                    ?: return@mapNotNull null
                Entry(song = song, artist = artist, album = album, url = url)
            }
        }.getOrNull().orEmpty()

        if (parsed.isNotEmpty()) {
            entries = parsed
        }
        fetchedAtMs = now
        return entries
    }

    companion object {
        private const val TAG = "CommunityCanvasSource"
        private const val MANIFEST_URL = "https://vivimusicanvas.mkmdevilmi.workers.dev/canvas.json"
        private const val MANIFEST_TTL_MS = 30L * 60L * 1000L
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    }
}
