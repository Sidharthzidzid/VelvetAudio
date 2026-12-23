package com.velvetaudio.player.data.remote.artwork

import com.velvetaudio.player.util.AppLogger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale

/**
 * Fetches Apple Music editorial motion artwork (`.m3u8`, both square and 3:4 tall portrait)
 * via Apple Music's catalog API (`editorialVideo`) using the anonymous web-player JWT.
 */
class AppleMusicCanvasSource(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val storefront: String by lazy {
        Locale.getDefault().country.takeIf { it.length == 2 }?.lowercase(Locale.ROOT) ?: "us"
    }

    @Volatile private var cachedToken: String? = null
    @Volatile private var tokenExpiresAtMs = 0L
    @Volatile private var retryTokenAfterMs = 0L
    private val rejectedTokens = HashSet<String>()

    fun search(title: String, artist: String, album: String?): ResolvedMotionCandidate? {
        val bearer = ensureWebPlayerToken() ?: return null
        val term = buildString {
            if (!title.contains(artist, ignoreCase = true)) append(artist).append(' ')
            append(title)
            if (!album.isNullOrBlank() && !title.contains(album, ignoreCase = true)) {
                append(' ').append(album)
            }
        }

        val url = "$AMP_BASE/$storefront/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", term)
            .addQueryParameter("types", "songs")
            .addQueryParameter("limit", "10")
            .addQueryParameter("extend", "editorialVideo")
            .addQueryParameter("include", "albums")
            .build()
            .toString()

        val body = catalogGet(url, bearer) ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val hits = root["results"]?.jsonObject
            ?.get("songs")?.jsonObject
            ?.get("data")?.jsonArray
            ?: return null

        val ranked = hits.mapNotNull { hit ->
            val song = hit as? JsonObject ?: return@mapNotNull null
            val sc = scoreCandidate(song, title, artist, album) ?: return@mapNotNull null
            sc to song
        }.sortedByDescending { it.first }

        for ((sc, song) in ranked) {
            if (sc < MIN_SCORE) break
            val attributes = song["attributes"]?.jsonObject ?: continue
            val songName = attributes["name"]?.jsonPrimitive?.contentOrNull
            val songArtist = attributes["artistName"]?.jsonPrimitive?.contentOrNull
            val albumName = attributes["albumName"]?.jsonPrimitive?.contentOrNull

            attributes["editorialVideo"]?.jsonObject?.let { video ->
                extractMotionUrls(video)?.let { (primary, alternate) ->
                    AppLogger.d(TAG, "Inline editorial motion artwork hit for '$songName'")
                    return ResolvedMotionCandidate(
                        url = primary,
                        fallbackUrl = alternate,
                        portraitUrl = extractTallUrl(video),
                        title = songName,
                        artist = songArtist,
                        album = albumName,
                        source = MotionCoverSource.APPLE
                    )
                }
            }

            val albumId = extractAlbumId(song) ?: continue
            fetchAlbumMotion(albumId, bearer, songName, songArtist)?.let { return it }
        }
        return null
    }

    private fun fetchAlbumMotion(
        albumId: String,
        bearer: String,
        songTitle: String?,
        songArtist: String?
    ): ResolvedMotionCandidate? {
        val url = "$AMP_BASE/$storefront/albums/$albumId".toHttpUrl().newBuilder()
            .addQueryParameter("extend", "editorialVideo")
            .build()
            .toString()

        val body = catalogGet(url, bearer) ?: return null
        val album = runCatching {
            json.parseToJsonElement(body).jsonObject["data"]?.jsonArray?.firstOrNull()?.jsonObject
        }.getOrNull() ?: return null

        val attributes = album["attributes"]?.jsonObject ?: return null
        val albumName = attributes["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (isCompilation(albumName)) return null

        val video = attributes["editorialVideo"]?.jsonObject ?: return null
        val (primary, alternate) = extractMotionUrls(video) ?: return null

        AppLogger.d(TAG, "Album editorial motion artwork hit for '$albumName' ($albumId)")
        return ResolvedMotionCandidate(
            url = primary,
            fallbackUrl = alternate,
            portraitUrl = extractTallUrl(video),
            title = songTitle,
            artist = songArtist ?: attributes["artistName"]?.jsonPrimitive?.contentOrNull,
            album = albumName,
            source = MotionCoverSource.APPLE
        )
    }

    private fun scoreCandidate(
        song: JsonObject,
        title: String,
        artist: String,
        album: String?
    ): Int? {
        val attributes = song["attributes"]?.jsonObject ?: return null
        val hitName = attributes["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val hitArtist = attributes["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val hitAlbum = attributes["albumName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (isCompilation(hitName) || isCompilation(hitAlbum)) return null

        val wanted = splitArtistsForMatch(artist)
        val credited = splitArtistsForMatch(hitArtist)
        if (!MotionCoverMatcher.artistsCompatible(wanted, credited)) return null

        var score = 10
        val wantTitle = MotionCoverMatcher.cleanReleaseTitle(title).normalizeForMatch()
        val hitTitle = MotionCoverMatcher.cleanReleaseTitle(hitName).normalizeForMatch()
        score += when {
            hitTitle == wantTitle -> 15
            hitTitle.contains(wantTitle) || wantTitle.contains(hitTitle) -> 7
            else -> -10
        }

        if (!album.isNullOrBlank() && hitAlbum.isNotBlank()) {
            val wantAlbum = album.normalizeForMatch()
            val gotAlbum = hitAlbum.normalizeForMatch()
            score += when {
                gotAlbum == wantAlbum -> 20
                gotAlbum.contains(wantAlbum) || wantAlbum.contains(gotAlbum) -> 10
                else -> 0
            }
        }

        for (word in EDITION_WORDS) {
            val inWanted = title.contains(word, ignoreCase = true)
            val inHit = hitName.contains(word, ignoreCase = true)
            if (inWanted && inHit) score += 5 else if (inHit) score -= 3
        }
        return score
    }

    private fun isCompilation(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return COMPILATION_MARKERS.any { lower.contains(it) }
    }

    private fun extractAlbumId(song: JsonObject): String? {
        val fromRel = song["relationships"]?.jsonObject
            ?.get("albums")?.jsonObject
            ?.get("data")?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
        if (fromRel != null) return fromRel.takeUnless { it.startsWith("pl.") }

        val webUrl = song["attributes"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: return null
        return webUrl.substringAfter("/album/", "")
            .substringBefore("?")
            .substringAfterLast("/")
            .takeIf { it.isNotBlank() && it.all(Char::isDigit) }
    }

    private fun link(video: JsonObject, key: String): String? = video[key]?.jsonObject?.let { asset ->
        asset["video"]?.jsonPrimitive?.contentOrNull
            ?: asset["videoUrl"]?.jsonPrimitive?.contentOrNull
            ?: asset["hlsUrl"]?.jsonPrimitive?.contentOrNull
            ?: asset["url"]?.jsonPrimitive?.contentOrNull
    }?.takeIf { it.startsWith("https://") }

    private fun extractTallUrl(video: JsonObject): String? =
        link(video, "motionDetailTall") ?: link(video, "motionTallVideo3x4")

    private fun extractMotionUrls(video: JsonObject): Pair<String, String?>? {
        val square = link(video, "motionDetailSquare") ?: link(video, "motionSquareVideo1x1")
        val raw = link(video, "motionDetailRaw")
        val tall = extractTallUrl(video)
        val primary = square ?: raw ?: tall ?: return null
        val alternate = listOfNotNull(square, raw, tall).firstOrNull { it != primary }
        return primary to alternate
    }

    @Synchronized
    private fun ensureWebPlayerToken(): String? {
        val now = System.currentTimeMillis()
        cachedToken?.let { if (now < tokenExpiresAtMs - 60_000L) return it }
        if (now < retryTokenAfterMs) return null

        val html = plainGet(WEB_PLAYER_URL)
        val scriptPaths = html?.let {
            INDEX_SCRIPT_REGEX.findAll(it).map(MatchResult::value).distinct().toList()
        }.orEmpty()

        for (path in scriptPaths) {
            val script = plainGet("https://music.apple.com$path") ?: continue
            val candidates = JWT_REGEX.findAll(script)
                .map(MatchResult::value)
                .distinct()
                .filter { synchronized(rejectedTokens) { it !in rejectedTokens } }
                .mapNotNull { jwt -> extractJwtExpiryMs(jwt)?.let { jwt to it } }
                .filter { it.second > now }
                .toList()
            if (candidates.isEmpty()) continue

            val (jwt, expMs) = candidates.firstOrNull { isWebPlayerJwt(it.first) } ?: candidates.first()
            cachedToken = jwt
            tokenExpiresAtMs = expMs
            return jwt
        }

        AppLogger.w(TAG, "No usable Apple Music web-player JWT across ${scriptPaths.size} script(s)")
        retryTokenAfterMs = now + TOKEN_RETRY_BACKOFF_MS
        return null
    }

    private fun catalogGet(url: String, bearer: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearer")
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .header("User-Agent", WEB_UA)
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                when {
                    res.isSuccessful -> res.body?.string()
                    res.code == 401 -> {
                        AppLogger.w(TAG, "Apple catalog rejected JWT (401); scheduling re-scrape")
                        synchronized(rejectedTokens) { rejectedTokens += bearer }
                        if (cachedToken == bearer) {
                            cachedToken = null
                            tokenExpiresAtMs = 0L
                        }
                        null
                    }
                    else -> null
                }
            }
        }.getOrNull()
    }

    private fun plainGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WEB_UA)
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            }
        }.getOrNull()
    }

    private fun isWebPlayerJwt(jwt: String): Boolean = runCatching {
        val parts = jwt.split(".")
        val header = String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8)
        val payload = String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
        header.contains("WebPlayKid") || payload.contains("AMPWebPlay")
    }.getOrDefault(false)

    private fun extractJwtExpiryMs(jwt: String): Long? = runCatching {
        val payload = String(Base64.getUrlDecoder().decode(jwt.split(".")[1]), StandardCharsets.UTF_8)
        val sec = Regex(""""exp"\s*:\s*(\d+)""").find(payload)?.groupValues?.get(1)?.toLongOrNull()
        sec?.times(1000L)
    }.getOrNull()

    companion object {
        private const val TAG = "AppleMusicCanvasSource"
        private const val AMP_BASE = "https://amp-api.music.apple.com/v1/catalog"
        private const val WEB_PLAYER_URL = "https://music.apple.com/us/browse"
        private const val MIN_SCORE = 12
        private const val TOKEN_RETRY_BACKOFF_MS = 30L * 60L * 1000L
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

        private val INDEX_SCRIPT_REGEX = Regex("""/assets/index(?:-legacy)?[~-][A-Za-z0-9_-]+\.js""")
        private val JWT_REGEX = Regex("""ey[A-Za-z0-9_-]+\.ey[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
        private val EDITION_WORDS = listOf("deluxe", "expanded", "remastered", "remix", "version", "edit", "mix", "bonus")
        private val COMPILATION_MARKERS = listOf(
            "playlist", "set list", "essentials", "dj mix", "mixed",
            "apple music", "today's hits", "session"
        )
    }
}
