package com.velvetaudio.player.data.remote.artwork

import com.velvetaudio.player.data.remote.spotify.SpotifyCanvasClient
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.domain.model.isPlaceholderArtistName
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

data class MotionCoverMedia(
    val url: String,
    val fallbackUrl: String? = null,
    val portraitUrl: String? = null,
    val source: MotionCoverSource = MotionCoverSource.SPOTIFY,
    val userAgent: String = "",
    val headers: Map<String, String> = emptyMap(),
    val isVideoClipLoop: Boolean = false,
    val clipStartMs: Long = 0L,
    val clipEndMs: Long = 0L,
    val cacheKey: String? = null
)

/**
 * Multi-provider motion artwork repository resolving animated looping covers from 4 sources:
 *
 *  1. Spotify Canvas (when the user has connected their Spotify session and Canvas isn't disabled)
 *  2. Apple Music editorial motion artwork (`editorialVideo`, square + 3:4 portrait `.m3u8`)
 *  3. Tidal animated square video covers (`album.videoCover` 1280x1280 `.mp4`)
 *  4. Community-indexed canvas manifest (`.mp4` back-catalogue coverage)
 *
 * Every response is re-validated against the requested track's title, artists, and (when known)
 * album name via [ResolvedMotionCandidate.matches]. Results and misses are cached with LRU eviction
 * and provisional re-lookup when the track's album metadata arrives after playback begins.
 */
class MotionCoverClient(
    private val httpClient: OkHttpClient,
    @Suppress("unused") private val streamResolver: YouTubeStreamResolver? = null,
    @Suppress("unused") private val innertubeClient: InnertubeClient? = null,
    private val spotifyCanvasClient: SpotifyCanvasClient? = null
) {
    private data class CacheEntry(
        val media: MotionCoverMedia?,
        val withAlbum: Boolean
    ) {
        fun isReusable(nowWithAlbum: Boolean): Boolean =
            media != null || withAlbum || !nowWithAlbum
    }

    private val appleSource = AppleMusicCanvasSource(httpClient)
    private val tidalSource = TidalCanvasSource(httpClient)
    private val communitySource = CommunityCanvasSource(httpClient)

    private val lookupMutex = Mutex()
    private val cache = object : LinkedHashMap<String, CacheEntry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>): Boolean =
            size > CACHE_SIZE
    }

    suspend fun resolveMotionCoverMedia(
        track: Track,
        prioritizeSpotify: Boolean = true,
        disableSpotify: Boolean = false
    ): MotionCoverMedia? = withContext(Dispatchers.IO) {
        if (track.source == TrackSource.LOCAL && track.id.startsWith("local_") && !track.localUri.isNullOrBlank()) {
            return@withContext null
        }

        val cleanTitle = MotionCoverMatcher.cleanReleaseTitle(track.title)
        val cleanArtist = MotionCoverMatcher.cleanArtistCredit(track.artist)
            .takeUnless { isPlaceholderArtistName(it) }
            .orEmpty()
        if (cleanTitle.length < 2 || cleanArtist.isBlank()) return@withContext null

        val cleanAlbum = track.album
            ?.let { MotionCoverMatcher.cleanReleaseTitle(it) }
            ?.takeIf { it.isNotBlank() }

        val spotifyActive = !disableSpotify && spotifyCanvasClient?.isConnected() == true
        val spotifyFirst = spotifyActive && prioritizeSpotify
        val cacheKey = "song|${track.id}|spFirst=$spotifyFirst|spOff=${!spotifyActive}"

        lookupMutex.withLock {
            synchronized(cache) {
                cache[cacheKey]?.let { entry ->
                    if (entry.isReusable(cleanAlbum != null)) {
                        return@withLock entry.media
                    }
                }
            }

            val providers: List<suspend () -> ResolvedMotionCandidate?> = if (spotifyFirst) {
                listOf(
                    { lookupSpotify(cleanTitle, cleanArtist, cleanAlbum, track) },
                    { appleSource.search(cleanTitle, cleanArtist, cleanAlbum) },
                    { tidalSource.search(cleanTitle, cleanArtist, cleanAlbum) },
                    { communitySource.search(cleanTitle, cleanArtist, cleanAlbum) }
                )
            } else {
                buildList {
                    add { appleSource.search(cleanTitle, cleanArtist, cleanAlbum) }
                    add { tidalSource.search(cleanTitle, cleanArtist, cleanAlbum) }
                    add { communitySource.search(cleanTitle, cleanArtist, cleanAlbum) }
                    if (spotifyActive) {
                        add { lookupSpotify(cleanTitle, cleanArtist, cleanAlbum, track) }
                    }
                }
            }

            val winner = firstMatchingCandidate(
                wantTitle = cleanTitle,
                wantArtist = cleanArtist,
                wantAlbum = cleanAlbum,
                sources = providers
            )

            val media = winner?.let { cand ->
                AppLogger.i(
                    TAG,
                    "Motion cover hit [${cand.source.name}] for '$cleanTitle': url=${cand.url} portrait=${cand.portraitUrl != null}"
                )
                MotionCoverMedia(
                    url = cand.url,
                    fallbackUrl = cand.fallbackUrl,
                    portraitUrl = cand.portraitUrl,
                    source = cand.source,
                    isVideoClipLoop = false,
                    cacheKey = "mc_${cand.source.name.lowercase()}_${track.id}_${cand.url.hashCode()}"
                )
            } ?: run {
                AppLogger.d(TAG, "No animated/motion cover available for '$cleanTitle' by '$cleanArtist'")
                null
            }

            synchronized(cache) {
                cache[cacheKey] = CacheEntry(media = media, withAlbum = cleanAlbum != null)
            }
            media
        }
    }

    private suspend fun lookupSpotify(
        cleanTitle: String,
        cleanArtist: String,
        cleanAlbum: String?,
        track: Track
    ): ResolvedMotionCandidate? {
        val sp = spotifyCanvasClient ?: return null
        if (!sp.isConnected()) return null
        val res = sp.resolveCanvas(
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            durationMs = track.durationMs,
            cacheId = track.id
        ) ?: return null
        return ResolvedMotionCandidate(
            url = res.url,
            title = res.title,
            artist = res.artistName,
            album = res.album,
            source = MotionCoverSource.SPOTIFY
        )
    }

    private suspend fun firstMatchingCandidate(
        wantTitle: String,
        wantArtist: String,
        wantAlbum: String?,
        sources: List<suspend () -> ResolvedMotionCandidate?>
    ): ResolvedMotionCandidate? {
        for (source in sources) {
            val cand = runCatching { source() }
                .onFailure { AppLogger.d(TAG, "Motion cover provider failed: ${it.message}") }
                .getOrNull()
                ?: continue
            if (!cand.matches(wantTitle, wantArtist, wantAlbum)) {
                AppLogger.d(
                    TAG,
                    "Rejected mismatched [${cand.source.name}] candidate '${cand.title}' by '${cand.artist}' (wanted '$wantTitle' by '$wantArtist')"
                )
                continue
            }
            return cand
        }
        return null
    }

    internal fun extractMvodUrlFromHtml(html: String): String? {
        val coverTagRegex = Regex(
            """<amp-ambient-video[^>]*class="[^"]*editorial-video--cover[^"]*"[^>]*src="(https://mvod\.itunes\.apple\.com/[^"\\]+\.m3u8)"|<amp-ambient-video[^>]*src="(https://mvod\.itunes\.apple\.com/[^"\\]+\.m3u8)"[^>]*class="[^"]*editorial-video--cover[^"]*"""",
            RegexOption.IGNORE_CASE
        )
        coverTagRegex.find(html)?.let { match ->
            val url = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            if (!url.isNullOrBlank()) return url
        }
        val fallbackRegex = Regex("""https://mvod\.itunes\.apple\.com/[^\s"'<>\\]+\.m3u8""")
        return fallbackRegex.find(html)?.value
    }

    companion object {
        private const val TAG = "MotionCoverClient"
        private const val CACHE_SIZE = 64
    }
}
