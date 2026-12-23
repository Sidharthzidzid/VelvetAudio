package com.velvetaudio.player.data.remote.stats

import android.content.Context
import com.velvetaudio.player.domain.model.ArtistStat
import com.velvetaudio.player.domain.model.GenreStat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ArtistGenreClient(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    @Serializable
    private data class StoredArtistGenre(
        val key: String,
        val genres: List<String> = emptyList(),
        val fetchedAtMs: Long = 0L
    )

    @Serializable
    private data class StoredGenreCache(
        val version: Int = 1,
        val artists: List<StoredArtistGenre> = emptyList()
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cacheFile by lazy { File(context.filesDir, "artist_genres.json") }
    private val known = ConcurrentHashMap<String, StoredArtistGenre>()
    @Volatile private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        if (!cacheFile.exists()) return
        runCatching {
            val parsed = json.decodeFromString(StoredGenreCache.serializer(), cacheFile.readText())
            parsed.artists.forEach { known[it.key] = it }
        }
    }

    suspend fun enrichArtists(artistNames: List<String>, enabled: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (!enabled || artistNames.isEmpty()) return@withContext false
            loadIfNeeded()
            val now = System.currentTimeMillis()
            val staleCutoff = 14L * 24 * 60 * 60 * 1000L
            var updatedAny = false

            for (raw in artistNames.distinct().take(12)) {
                val primary = raw.substringBefore(",").substringBefore("&").trim()
                val k = primary.lowercase(Locale.ROOT)
                if (k.length < 2) continue
                val existing = known[k]
                if (existing != null && (existing.genres.isNotEmpty() || (now - existing.fetchedAtMs) < staleCutoff)) {
                    continue
                }
                val genres = fetchGenresForArtist(primary)
                known[k] = StoredArtistGenre(key = k, genres = genres, fetchedAtMs = now)
                updatedAny = true
            }
            if (updatedAny) persist()
            updatedAny
        }

    fun buildGenreBreakdown(topArtists: List<ArtistStat>, enabled: Boolean): List<GenreStat> {
        if (!enabled || topArtists.isEmpty()) return emptyList()
        loadIfNeeded()
        val totals = LinkedHashMap<String, Pair<Int, Int>>() // genre -> (score, artistCount)
        for (stat in topArtists) {
            val primary = stat.artist.substringBefore(",").substringBefore("&").trim()
            val genres = known[primary.lowercase(Locale.ROOT)]?.genres.orEmpty()
            for ((idx, g) in genres.withIndex()) {
                val weight = if (idx == 0) stat.playCount.coerceAtLeast(1) else (stat.playCount / 2).coerceAtLeast(1)
                val prev = totals[g] ?: (0 to 0)
                totals[g] = (prev.first + weight) to (prev.second + 1)
            }
        }
        return totals.entries
            .map { (genre, pair) -> GenreStat(genre = genre, score = pair.first, artistCount = pair.second) }
            .sortedByDescending { it.score }
            .take(8)
    }

    private fun fetchGenresForArtist(artist: String): List<String> {
        val discovered = LinkedHashSet<String>()

        // 1. iTunes Search Artist Genre (fast, reliable, zero API key required)
        runCatching {
            val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                .addQueryParameter("term", artist)
                .addQueryParameter("entity", "musicArtist")
                .addQueryParameter("limit", "1")
                .build()
            val req = Request.Builder().url(url).header("User-Agent", "VelvetAudio/2.0").build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string().orEmpty()
                    val first = json.parseToJsonElement(raw).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject
                    val primary = first?.get("primaryGenreName")?.jsonPrimitive?.contentOrNull
                    primary?.let { canonicalGenre(it) }?.let { discovered += it }
                }
            }
        }

        // 2. MusicBrainz community tags filtered strictly through curated VOCABULARY
        if (discovered.size < 2) {
            runCatching {
                val url = "https://musicbrainz.org/ws/2/artist/".toHttpUrl().newBuilder()
                    .addQueryParameter("query", "artist:\"$artist\"")
                    .addQueryParameter("fmt", "json")
                    .addQueryParameter("limit", "1")
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "VelvetAudio/2.0 (https://velvetaudio.app)")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        val firstArtist = json.parseToJsonElement(raw).jsonObject["artists"]?.jsonArray?.firstOrNull()?.jsonObject
                        val tags = firstArtist?.get("tags")?.jsonArray.orEmpty()
                        for (tag in tags) {
                            val name = tag.jsonObject["name"]?.jsonPrimitive?.contentOrNull ?: continue
                            canonicalGenre(name)?.let { discovered += it }
                            if (discovered.size >= 2) break
                        }
                    }
                }
            }
        }

        return discovered.take(2)
    }

    private fun persist() {
        runCatching {
            val payload = StoredGenreCache(
                version = 1,
                artists = known.values.sortedByDescending { it.fetchedAtMs }.take(2_500)
            )
            cacheFile.writeText(json.encodeToString(payload))
        }
    }

    companion object {
        private val SPELLINGS = mapOf(
            "randb" to "R&B",
            "edm" to "EDM",
            "lo fi" to "Lo-Fi",
            "hip hop" to "Hip-Hop",
            "k pop" to "K-Pop",
            "j pop" to "J-Pop",
            "j rock" to "J-Rock",
            "c pop" to "C-Pop",
            "drum and bass" to "Drum & Bass",
            "singer songwriter" to "Singer-Songwriter",
            "post punk" to "Post-Punk",
            "post rock" to "Post-Rock",
            "bossa nova" to "Bossa Nova"
        )

        private val VOCABULARY: Map<String, String> = listOf(
            "pop", "rock", "hip hop", "rap", "randb", "soul", "funk", "jazz", "blues",
            "country", "folk", "indie", "indie pop", "indie rock", "alternative",
            "alternative rock", "metal", "heavy metal", "punk", "punk rock", "hardcore",
            "electronic", "house", "deep house", "techno", "trance", "dubstep",
            "drum and bass", "edm", "ambient", "lo fi", "synthpop", "disco",
            "classical", "opera", "soundtrack", "instrumental", "acoustic",
            "reggae", "reggaeton", "dancehall", "ska", "latin", "salsa", "bossa nova",
            "afrobeats", "afrobeat", "k pop", "j pop", "j rock", "c pop",
            "bollywood", "punjabi", "desi", "bhangra", "hindi", "sufi", "ghazal",
            "singer songwriter", "emo", "grunge", "shoegaze", "psychedelic",
            "progressive rock", "hard rock", "garage rock", "post punk", "new wave",
            "gospel", "christian", "world", "experimental", "trap", "drill", "grime",
            "phonk", "hyperpop", "chillout", "downtempo", "jungle", "garage"
        ).associateWith { norm ->
            SPELLINGS[norm] ?: norm.split(" ").joinToString(" ") { w ->
                w.replaceFirstChar { it.uppercase(Locale.ROOT) }
            }
        }

        private val ALIASES = mapOf(
            "rnb" to "randb",
            "r and b" to "randb",
            "rhythm and blues" to "randb",
            "hip hop rap" to "hip hop",
            "hiphop" to "hip hop",
            "lofi" to "lo fi",
            "chillhop" to "lo fi",
            "kpop" to "k pop",
            "jpop" to "j pop",
            "electronica" to "electronic",
            "dance" to "electronic",
            "alt rock" to "alternative rock",
            "hindi pop" to "bollywood",
            "filmi" to "bollywood",
            "indian pop" to "bollywood",
            "indian" to "desi",
            "film score" to "soundtrack",
            "ost" to "soundtrack"
        )

        fun canonicalGenre(tag: String): String? {
            val cleaned = tag.trim().lowercase(Locale.ROOT)
                .replace('-', ' ')
                .replace("&", "and")
                .replace(Regex("[^a-z0-9 ]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.isEmpty()) return null
            return VOCABULARY[cleaned] ?: VOCABULARY[ALIASES[cleaned] ?: return null]
        }
    }
}
