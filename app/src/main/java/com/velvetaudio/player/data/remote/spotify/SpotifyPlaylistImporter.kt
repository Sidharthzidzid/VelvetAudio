package com.velvetaudio.player.data.remote.spotify

import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.SearchFilter
import com.velvetaudio.player.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

data class SpotifyTrackSeed(
    val title: String,
    val artist: String,
    val durationMs: Long
)

data class SpotifyPlaylistMetadata(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val tracks: List<SpotifyTrackSeed>
)

data class SpotifyImportProgress(
    val isImporting: Boolean = false,
    val playlistTitle: String = "",
    val matchedCount: Int = 0,
    val totalCount: Int = 0,
    val errorMessage: String? = null,
    val importedPlaylistId: Long? = null
)

class SpotifyPlaylistImporter(
    private val httpClient: OkHttpClient,
    private val innertubeClient: InnertubeClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun extractSpotifyPlaylistId(input: String): String? {
        val trimmed = input.trim()
        val urlRegex = Regex("""open\.spotify\.com/(?:embed/)?playlist/([a-zA-Z0-9]+)""")
        urlRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }

        val uriRegex = Regex("""spotify:playlist:([a-zA-Z0-9]+)""")
        uriRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }

        if (trimmed.matches(Regex("""^[a-zA-Z0-9]{18,26}$"""))) {
            return trimmed
        }
        return null
    }

    suspend fun fetchSpotifyPlaylist(inputUrlOrId: String): Result<SpotifyPlaylistMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val playlistId = extractSpotifyPlaylistId(inputUrlOrId)
                    ?: throw IllegalArgumentException("Enter a valid public Spotify playlist URL or ID")

                val embedHtml = fetchHtml("https://open.spotify.com/embed/playlist/$playlistId")
                val nextDataJson = Regex(
                    """<script\s+id="__NEXT_DATA__"\s+type="application/json">(.*?)</script>""",
                    setOf(RegexOption.DOT_MATCHES_ALL)
                ).find(embedHtml)?.groupValues?.getOrNull(1)
                    ?: throw IllegalStateException("Could not parse Spotify playlist embed data")

                val root = json.parseToJsonElement(nextDataJson).jsonObject
                val entity = root["props"]?.jsonObject
                    ?.get("pageProps")?.jsonObject
                    ?.get("state")?.jsonObject
                    ?.get("data")?.jsonObject
                    ?.get("entity")?.jsonObject
                    ?: throw IllegalStateException("Playlist is private or unavailable")

                val title = entity["name"]?.jsonPrimitive?.contentOrNull
                    ?: entity["title"]?.jsonPrimitive?.contentOrNull
                    ?: "Imported Spotify Mix"
                val subtitle = entity["subtitle"]?.jsonPrimitive?.contentOrNull ?: "Spotify Import"
                val coverUrl = extractEmbedCoverUrl(entity)
                    ?: fetchOgImageCover("https://open.spotify.com/playlist/$playlistId")

                val trackList = entity["trackList"]?.jsonArray ?: JsonArray(emptyList())
                val seeds = trackList.mapNotNull { entry ->
                    val obj = entry.jsonObject
                    val tTitle = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val tArtist = obj["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val tDur = obj["duration"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                    SpotifyTrackSeed(
                        title = tTitle,
                        artist = tArtist,
                        durationMs = tDur
                    )
                }

                if (seeds.isEmpty()) {
                    throw IllegalStateException("No tracks found in this Spotify playlist")
                }

                com.velvetaudio.player.util.AppLogger.i("SpotifyImport", "Parsed playlist=$playlistId title='$title' tracks=${seeds.size}")
                SpotifyPlaylistMetadata(
                    id = playlistId,
                    title = title,
                    subtitle = subtitle,
                    coverUrl = coverUrl,
                    tracks = seeds
                )
            }
        }

    suspend fun matchTracksOnYouTube(
        seeds: List<SpotifyTrackSeed>,
        fallbackCoverUrl: String?,
        onProgress: (matched: Int, total: Int) -> Unit
    ): List<Track> = coroutineScope {
        val semaphore = Semaphore(4)
        var completed = 0
        val lock = Any()

        val deferred = seeds.map { seed ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val query = "${seed.title} ${seed.artist}".trim()
                    val result = innertubeClient.search(query, SearchFilter.SONGS).getOrNull()
                        ?.firstOrNull { it.type == DiscoveryItemType.SONG || it.type == DiscoveryItemType.VIDEO }
                        ?.toTrack()
                        ?.let { matched ->
                            if (matched.artworkUrl.isNullOrBlank()) {
                                matched.copy(artworkUrl = fallbackCoverUrl)
                            } else {
                                matched
                            }
                        }

                    val currentCount = synchronized(lock) {
                        completed += 1
                        completed
                    }
                    onProgress(currentCount, seeds.size)
                    result
                }
            }
        }
        deferred.awaitAll().filterNotNull().distinctBy { it.id }
    }

    private fun extractEmbedCoverUrl(entity: JsonObject): String? {
        val sources = entity["coverArt"]?.jsonObject?.get("sources")?.jsonArray
            ?: entity["visualIdentity"]?.jsonObject?.get("image")?.jsonArray
            ?: return null
        return sources.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
    }

    private fun fetchOgImageCover(playlistUrl: String): String? {
        return runCatching {
            val html = fetchHtml(playlistUrl)
            Regex("""<meta\s+property="og:image"\s+content="([^"]+)"""")
                .find(html)?.groupValues?.getOrNull(1)
        }.getOrNull()
    }

    private fun fetchHtml(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"
            )
            .get()
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Spotify returned HTTP ${res.code}")
            return res.body?.string().orEmpty()
        }
    }
}
