package com.velvetaudio.player.data.remote.sources

import java.util.Base64
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

@Serializable
data class SaavnArtistMapItem(
    val id: String = "",
    val name: String = ""
)

@Serializable
data class SaavnArtistMap(
    @SerialName("primary_artists") val primaryArtists: List<SaavnArtistMapItem> = emptyList()
)

@Serializable
data class SaavnMoreInfo(
    val album_id: String = "",
    val album: String = "",
    @SerialName("encrypted_media_url") val encryptedMediaUrl: String = "",
    val duration: String = "",
    @SerialName("320kbps") val has320: String = "",
    val artistMap: SaavnArtistMap = SaavnArtistMap()
) {
    val supports320: Boolean get() = has320.equals("true", ignoreCase = true)
}

@Serializable
data class SaavnSongItem(
    val id: String = "",
    val title: String = "",
    val image: String = "",
    @SerialName("explicit_content") val explicitContent: String = "",
    @SerialName("more_info") val moreInfo: SaavnMoreInfo = SaavnMoreInfo()
) {
    val isExplicit: Boolean
        get() = explicitContent == "1" || explicitContent.equals("true", ignoreCase = true)
}

@Serializable
data class SaavnSearchResponse(
    val results: List<SaavnSongItem> = emptyList()
)

data class SaavnStream(
    val url: String,
    val kbps: Int?
)

data class SaavnResolvedMatch(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val url: String,
    val kbps: Int?,
    val durationMs: Long
)

class JioSaavnClient(private val httpClient: OkHttpClient) {

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    suspend fun searchSongs(query: String, limit: Int = 10): List<SaavnSongItem> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            runCatching {
                val url = API_BASE.toHttpUrl().newBuilder()
                    .addQueryParameter("__call", "search.getResults")
                    .addQueryParameter("_format", "json")
                    .addQueryParameter("_marker", "0")
                    .addQueryParameter("api_version", "4")
                    .addQueryParameter("ctx", "android")
                    .addQueryParameter("q", query.trim())
                    .addQueryParameter("p", "1")
                    .addQueryParameter("n", limit.coerceIn(1, 20).toString())
                    .build()
                val req = requestBuilder(url.toString()).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val raw = resp.body?.string().orEmpty()
                    prioritizeExplicit(json.decodeFromString(SaavnSearchResponse.serializer(), raw).results)
                }
            }.getOrDefault(emptyList())
        }

    suspend fun searchTracks(query: String, limit: Int = 10): List<Track> =
        searchSongs(query, limit).map { raw ->
            val artist = raw.moreInfo.artistMap.primaryArtists.joinToString(", ") { it.name }
                .ifBlank { "Unknown Artist" }
            val thumb = raw.image
                .replace(Regex("150x150|50x50"), "500x500")
                .replace(Regex("^http://"), "https://")
                .takeIf { it.isNotBlank() }
            val durationMs = (raw.moreInfo.duration.toLongOrNull() ?: 0L) * 1000L
            Track(
                id = "${SAAVN_PREFIX}${raw.id}",
                title = decodeHtmlEntities(raw.title),
                artist = decodeHtmlEntities(artist),
                album = decodeHtmlEntities(raw.moreInfo.album).ifBlank { null },
                durationMs = durationMs,
                artworkUrl = thumb,
                source = TrackSource.JIOSAAVN,
                isExplicit = raw.isExplicit,
                qualityBadge = if (raw.moreInfo.supports320) AudioQualityBadge.AAC else AudioQualityBadge.HIGH_OPUS,
                bitrateKbps = if (raw.moreInfo.supports320) 320 else 160,
                hasVideo = false
            )
        }

    suspend fun getStreamUrl(saavnSongId: String): SaavnStream? = withContext(Dispatchers.IO) {
        val cleanId = saavnSongId.removePrefix(SAAVN_PREFIX)
        if (cleanId.isBlank()) return@withContext null
        runCatching {
            val url = API_BASE.toHttpUrl().newBuilder()
                .addQueryParameter("__call", "song.getDetails")
                .addQueryParameter("_format", "json")
                .addQueryParameter("_marker", "0")
                .addQueryParameter("api_version", "4")
                .addQueryParameter("ctx", "android")
                .addQueryParameter("pids", cleanId)
                .build()
            val req = requestBuilder(url.toString()).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val rawBody = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(rawBody) as? JsonObject ?: return@use null
                val songElem = (root["songs"] as? JsonArray)?.firstOrNull()
                    ?: root.values.firstOrNull { it is JsonObject }
                    ?: return@use null
                val item = json.decodeFromJsonElement(SaavnSongItem.serializer(), songElem)
                bestStreamForItem(item)
            }
        }.getOrNull()
    }

    suspend fun findMatchingStream(
        title: String,
        artist: String,
        durationMs: Long,
        toleranceSeconds: Int
    ): SaavnResolvedMatch? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanTrackQuery(title)
        val cleanArtist = artist.substringBefore(",").substringBefore("&").trim()
        val query = "$cleanTitle $cleanArtist".trim()
        val candidates = searchSongs(query, limit = 8)
        if (candidates.isEmpty()) return@withContext null

        val targetNormTitle = normalizeCompare(cleanTitle)
        val targetNormArtist = normalizeCompare(cleanArtist)

        val picked = candidates.firstOrNull { cand ->
            val candTitle = normalizeCompare(decodeHtmlEntities(cand.title))
            val candArtists = normalizeCompare(
                cand.moreInfo.artistMap.primaryArtists.joinToString(" ") { it.name }
            )
            val titleMatch = candTitle == targetNormTitle ||
                candTitle.contains(targetNormTitle) ||
                targetNormTitle.contains(candTitle)
            val artistMatch = targetNormArtist.isBlank() ||
                candArtists.contains(targetNormArtist) ||
                targetNormArtist.split(" ").any { token -> token.length >= 3 && candArtists.contains(token) }
            val candDurationMs = (cand.moreInfo.duration.toLongOrNull() ?: 0L) * 1000L
            val durationMatch = durationMs <= 0L || candDurationMs <= 0L ||
                abs(candDurationMs - durationMs) <= toleranceSeconds * 1000L
            titleMatch && artistMatch && durationMatch
        } ?: return@withContext null

        val stream = bestStreamForItem(picked) ?: getStreamUrl(picked.id) ?: return@withContext null
        // Skip thin <128 kbps renditions so we never downgrade a crisp Opus YouTube stream.
        if (stream.kbps != null && stream.kbps <= MIN_USABLE_KBPS) return@withContext null

        val primaryArtists = picked.moreInfo.artistMap.primaryArtists.joinToString(", ") { it.name }
        SaavnResolvedMatch(
            trackId = "${SAAVN_PREFIX}${picked.id}",
            title = decodeHtmlEntities(picked.title),
            artist = decodeHtmlEntities(primaryArtists).ifBlank { artist },
            album = decodeHtmlEntities(picked.moreInfo.album).ifBlank { null },
            url = stream.url,
            kbps = stream.kbps,
            durationMs = (picked.moreInfo.duration.toLongOrNull() ?: 0L) * 1000L
        )
    }

    private fun bestStreamForItem(item: SaavnSongItem): SaavnStream? {
        val decrypted = decryptUrl(item.moreInfo.encryptedMediaUrl)
        return selectBestSaavnStream(decrypted, item.moreInfo.supports320)
    }

    private fun requestBuilder(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("User-Agent", CHROME_UA)
        .header("X-Forwarded-For", "49.36.0.1")
        .header("X-Real-IP", "49.36.0.1")
        .header("Accept-Language", "en-IN,en;q=0.9")
        .header("Cookie", "explicit_content=1")

    companion object {
        const val SAAVN_PREFIX = "saavn:"
        private const val API_BASE = "https://www.jiosaavn.com/api.php"
        private const val DES_KEY = "38346591"
        private const val MIN_USABLE_KBPS = 96
        private const val CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        fun isSaavnId(id: String): Boolean = id.startsWith(SAAVN_PREFIX)

        internal fun prioritizeExplicit(songs: List<SaavnSongItem>): List<SaavnSongItem> =
            songs.sortedByDescending { it.isExplicit }

        internal fun decryptUrl(encryptedUrl: String): String {
            if (encryptedUrl.isBlank()) return ""
            return runCatching {
                val secretKey = SecretKeySpec(DES_KEY.toByteArray(Charsets.UTF_8), "DES")
                val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, secretKey)
                val decoded = Base64.getMimeDecoder().decode(encryptedUrl.trim())
                String(cipher.doFinal(decoded), Charsets.UTF_8).trim()
            }.getOrDefault("")
        }

        internal fun selectBestSaavnStream(decryptedUrl: String, supports320: Boolean): SaavnStream? {
            if (decryptedUrl.isBlank()) return null
            val match = Regex("_(48|96|160|320)\\.(mp4|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
                .find(decryptedUrl) ?: return SaavnStream(decryptedUrl, null)
            val offered = match.groupValues[1].toIntOrNull() ?: return SaavnStream(decryptedUrl, null)
            if (!supports320) return SaavnStream(decryptedUrl, offered)
            val ext = match.groupValues[2]
            return SaavnStream(decryptedUrl.replaceRange(match.range, "_320.$ext"), 320)
        }

        private fun decodeHtmlEntities(input: String): String = input
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

        private fun cleanTrackQuery(raw: String): String = raw
            .replace(Regex("""\s*\([^)]*(?:Official|Video|Audio|Lyric|Visualizer)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[[^]]*]"""), "")
            .trim()

        private fun normalizeCompare(raw: String): String = raw
            .lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
