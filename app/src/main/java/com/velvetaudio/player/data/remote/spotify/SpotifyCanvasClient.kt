package com.velvetaudio.player.data.remote.spotify

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import com.velvetaudio.player.data.remote.artwork.MotionCoverMatcher
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.isPlaceholderArtistName
import com.velvetaudio.player.domain.model.splitArtistCredits
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

data class SpotifyCanvasResult(
    val id: String,
    val url: String,
    val trackUri: String,
    val artistName: String? = null,
    val title: String? = null,
    val album: String? = null
)

data class SpotifyUserProfile(
    val displayName: String,
    val avatarUrl: String? = null
)

data class SpotifySessionToken(
    val accessToken: String,
    val expiresAtMs: Long,
    val clientToken: String? = null,
    val clientId: String? = null
)

/**
 * Fetches official looping vertical Spotify Canvas videos (`.cnvs.mp4` / GraphQL MP4)
 * via Spotify's `canvas` Pathfinder GraphQL query with `canvaz-cache/v0/canvases` Protobuf
 * fallback, backed by WebView `/api/token` harvesting and WebPlayer `clienttoken` auth.
 */
class SpotifyCanvasClient(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    private data class CachedCanvasEntry(
        val canvas: SpotifyCanvasResult?,
        val fetchedAtMs: Long
    )

    private data class SessionInfo(
        val clientVersion: String,
        val deviceId: String
    )

    private data class TrackHit(
        val uri: String,
        val title: String?,
        val artist: String?,
        val album: String?
    )

    internal sealed interface CanvasQueryAnswer {
        data class Found(val url: String, val type: String?) : CanvasQueryAnswer
        data class NoCanvas(val detail: String) : CanvasQueryAnswer
        data class Failed(val reason: String, val staleHash: Boolean = false) : CanvasQueryAnswer
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val tokenMutex = Mutex()
    private val trackUriCache = ConcurrentHashMap<String, TrackHit>()
    private val canvasCache = ConcurrentHashMap<String, CachedCanvasEntry>()

    @Volatile private var spDcCookie: String? = null
    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedTokenExpiryMs: Long = 0L
    @Volatile private var cachedClientId: String? = null
    @Volatile private var cachedSessionInfo: SessionInfo? = null
    @Volatile private var cachedClientToken: String? = null
    @Volatile private var cachedClientTokenExpiryMs: Long = 0L
    @Volatile private var cachedCanvasHash: String? = null
    @Volatile private var canvasHashCheckedAtMs: Long = 0L
    @Volatile private var lastAuthRejected = false
    @Volatile var onTokenRefreshed: (suspend (accessToken: String, expiresAtMs: Long) -> Unit)? = null

    fun setSession(
        spDc: String?,
        accessToken: String? = null,
        expiresAtMs: Long = 0L
    ) {
        val cleanSpDc = spDc?.trim()?.takeIf { it.isNotBlank() }
        val changed = cleanSpDc != spDcCookie
        spDcCookie = cleanSpDc
        if (cleanSpDc == null) {
            cachedToken = null
            cachedTokenExpiryMs = 0L
            cachedClientId = null
            cachedClientToken = null
            cachedClientTokenExpiryMs = 0L
            trackUriCache.clear()
            canvasCache.clear()
        } else {
            if (!accessToken.isNullOrBlank() && expiresAtMs > cachedTokenExpiryMs) {
                cachedToken = accessToken
                cachedTokenExpiryMs = expiresAtMs
            }
            if (changed) {
                trackUriCache.clear()
                canvasCache.clear()
            }
        }
    }

    fun isConnected(): Boolean = !spDcCookie.isNullOrBlank() || !cachedToken.isNullOrBlank()

    suspend fun fetchUserProfile(accessToken: String): SpotifyUserProfile? = withContext(Dispatchers.IO) {
        runCatching {
            val clientTok = ensureWebPlayerClientToken(forceRefresh = false)
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me")
                .header("Authorization", "Bearer $accessToken")
                .apply { if (!clientTok.isNullOrBlank()) header("Client-Token", clientTok) }
                .header("User-Agent", CANVAS_UA)
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
                val name = root["display_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: root["id"]?.jsonPrimitive?.contentOrNull
                    ?: return@use null
                val avatar = root["images"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("url")?.jsonPrimitive?.contentOrNull
                SpotifyUserProfile(displayName = name, avatarUrl = avatar)
            }
        }.getOrNull()
    }

    suspend fun resolveCanvas(
        title: String,
        artist: String,
        album: String? = null,
        durationMs: Long = 0L,
        cacheId: String? = null
    ): SpotifyCanvasResult? = withContext(Dispatchers.IO) {
        if (!isConnected()) return@withContext null
        val cleanTitle = MotionCoverMatcher.cleanReleaseTitle(title)
        val credits = splitArtistCredits(artist, title)
        val primaryArtist = credits.firstOrNull()
            ?: cleanPrimaryArtist(artist).takeUnless { isPlaceholderArtistName(it) }.orEmpty()
        if (cleanTitle.length < 2) return@withContext null

        val cleanAlbum = album?.let { MotionCoverMatcher.cleanReleaseTitle(it) }?.takeIf { it.isNotBlank() }
        val cacheKey = "${cacheId.orEmpty()}|${cleanTitle.lowercase(Locale.ROOT)}|${primaryArtist.lowercase(Locale.ROOT)}|${cleanAlbum.orEmpty().lowercase(Locale.ROOT)}"
        val now = System.currentTimeMillis()
        canvasCache[cacheKey]?.let { entry ->
            val ttl = if (entry.canvas != null) 6 * 60 * 60 * 1000L else 10 * 60 * 1000L
            if (now - entry.fetchedAtMs < ttl) return@withContext entry.canvas
        }

        val session = ensureSessionToken(forceRefresh = false) ?: run {
            AppLogger.w(TAG, "Spotify Canvas skipped for '$cleanTitle': no usable session token")
            return@withContext null
        }
        var clientTok = ensureWebPlayerClientToken(forceRefresh = false)
        var trackHit = trackUriCache[cacheKey]
            ?: searchSpotifyTrack(
                token = session.accessToken,
                clientToken = clientTok,
                cleanTitle = cleanTitle,
                artistCredits = credits,
                primaryArtist = primaryArtist,
                album = cleanAlbum,
                durationMs = durationMs
            )?.also { trackUriCache[cacheKey] = it }

        if (trackHit == null && lastAuthRejected) {
            AppLogger.w(TAG, "Spotify token rejected during track search; re-harvesting via WebView")
            val refreshed = ensureSessionToken(forceRefresh = true)
            if (refreshed != null) {
                clientTok = ensureWebPlayerClientToken(forceRefresh = true)
                trackHit = searchSpotifyTrack(
                    token = refreshed.accessToken,
                    clientToken = clientTok,
                    cleanTitle = cleanTitle,
                    artistCredits = credits,
                    primaryArtist = primaryArtist,
                    album = cleanAlbum,
                    durationMs = durationMs
                )?.also { trackUriCache[cacheKey] = it }
            }
        }

        if (trackHit == null) {
            AppLogger.d(TAG, "No Spotify track match for '$cleanTitle' by '$primaryArtist'")
            cacheResult(cacheKey, null, now)
            return@withContext null
        }

        val activeToken = cachedToken ?: session.accessToken
        var canvasResult = fetchCanvasForHit(activeToken, trackHit, fallbackArtist = artist, fallbackTitle = cleanTitle, fallbackAlbum = cleanAlbum)
        if (canvasResult == null && lastAuthRejected) {
            val refreshed = ensureSessionToken(forceRefresh = true)
            if (refreshed != null) {
                ensureWebPlayerClientToken(forceRefresh = true)
                canvasResult = fetchCanvasForHit(refreshed.accessToken, trackHit, fallbackArtist = artist, fallbackTitle = cleanTitle, fallbackAlbum = cleanAlbum)
            }
        }

        if (canvasResult != null) {
            AppLogger.i(TAG, "Spotify Canvas hit for '$cleanTitle' -> ${canvasResult.url}")
        } else {
            AppLogger.d(TAG, "Spotify track ${trackHit.uri} had no Canvas clip")
        }
        cacheResult(cacheKey, canvasResult, now)
        canvasResult
    }

    suspend fun resolveCanvasForTrack(track: Track): SpotifyCanvasResult? = resolveCanvas(
        title = track.title,
        artist = track.artist,
        album = track.album,
        durationMs = track.durationMs,
        cacheId = track.id
    )

    private fun cacheResult(key: String, canvas: SpotifyCanvasResult?, now: Long) {
        if (canvasCache.size > 250) canvasCache.clear()
        canvasCache[key] = CachedCanvasEntry(canvas, now)
    }

    private suspend fun ensureSessionToken(forceRefresh: Boolean): SpotifySessionToken? = tokenMutex.withLock {
        val now = System.currentTimeMillis()
        val currentToken = cachedToken
        if (!forceRefresh && !currentToken.isNullOrBlank() && now < cachedTokenExpiryMs - 30_000L) {
            return@withLock SpotifySessionToken(
                accessToken = currentToken,
                expiresAtMs = cachedTokenExpiryMs,
                clientToken = cachedClientToken,
                clientId = cachedClientId
            )
        }
        val cookie = spDcCookie ?: return@withLock null

        // Harvest from a real WebView page load with Spotify origins cleared first so
        // `/api/token` yields a downstream-honored Bearer + exact `clientId`.
        val webViewSession = refreshSessionViaWebView(cookie)
        if (webViewSession != null && webViewSession.accessToken.isNotBlank()) {
            cachedToken = webViewSession.accessToken
            cachedTokenExpiryMs = webViewSession.expiresAtMs
            if (!webViewSession.clientId.isNullOrBlank()) {
                cachedClientId = webViewSession.clientId
            }
            if (!webViewSession.clientToken.isNullOrBlank()) {
                cachedClientToken = webViewSession.clientToken
            }
            onTokenRefreshed?.invoke(webViewSession.accessToken, webViewSession.expiresAtMs)
            return@withLock webViewSession
        }

        val direct = fetchTokenFromOpenSpotifyHtml(cookie)
        if (direct != null && direct.accessToken.isNotBlank()) {
            cachedToken = direct.accessToken
            cachedTokenExpiryMs = direct.expiresAtMs
            if (!direct.clientId.isNullOrBlank()) {
                cachedClientId = direct.clientId
            }
            onTokenRefreshed?.invoke(direct.accessToken, direct.expiresAtMs)
            return@withLock direct
        }

        null
    }

    private fun fetchTokenFromOpenSpotifyHtml(spDc: String): SpotifySessionToken? = runCatching {
        val req = Request.Builder()
            .url("https://open.spotify.com/")
            .header("User-Agent", CANVAS_UA)
            .header("Cookie", "sp_dc=$spDc")
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val html = res.body?.string().orEmpty()
            val match = Regex("""<script[^>]*id="session"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                .find(html) ?: return@use null
            val obj = json.parseToJsonElement(match.groupValues[1].trim()).jsonObject
            val isAnon = obj["isAnonymous"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true
            val token = obj["accessToken"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val expires = obj["accessTokenExpirationTimestampMs"]?.jsonPrimitive?.longOrNull
                ?: (System.currentTimeMillis() + 50 * 60_000L)
            val clientId = obj["clientId"]?.jsonPrimitive?.contentOrNull
            if (isAnon || token.isBlank()) null else SpotifySessionToken(token, expires, clientId = clientId)
        }
    }.getOrNull()

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun refreshSessionViaWebView(spDc: String): SpotifySessionToken? =
        withTimeoutOrNull(20_000L) {
            withContext(Dispatchers.Main) {
                val deferred = CompletableDeferred<SpotifySessionToken?>()
                val cookieManager = CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setCookie("https://open.spotify.com/", "sp_dc=$spDc; Domain=.spotify.com; Path=/; Secure")
                    setCookie("https://accounts.spotify.com/", "sp_dc=$spDc; Domain=.spotify.com; Path=/; Secure")
                    flush()
                }
                // Clear Spotify web-player origins so Spotify JS mints a fresh `/api/token`
                // instead of reusing a stale localStorage entry.
                runCatching {
                    val storage = WebStorage.getInstance()
                    SPOTIFY_ORIGINS.forEach { storage.deleteOrigin(it) }
                }

                val pageUrl = AtomicReference<String?>(null)
                var capturedClientToken: String? = null
                var webView: WebView? = null

                val bridge = object {
                    @JavascriptInterface
                    fun onTokenPayload(payload: String?) {
                        if (payload.isNullOrBlank() || deferred.isCompleted) return
                        if (!isAllowedSpotifyWebUrl(pageUrl.get())) return
                        runCatching {
                            val root = json.parseToJsonElement(payload).jsonObject
                            val token = root["accessToken"]?.jsonPrimitive?.contentOrNull
                            val anonymous = root["isAnonymous"]?.jsonPrimitive?.contentOrNull
                                ?.toBooleanStrictOrNull() ?: false
                            if (token.isNullOrBlank() || anonymous) return
                            val expiresAt = root["accessTokenExpirationTimestampMs"]?.jsonPrimitive?.longOrNull
                                ?.takeIf { it > System.currentTimeMillis() }
                                ?: (System.currentTimeMillis() + 50 * 60_000L)
                            val clientId = root["clientId"]?.jsonPrimitive?.contentOrNull
                            deferred.complete(
                                SpotifySessionToken(
                                    accessToken = token,
                                    expiresAtMs = expiresAt,
                                    clientToken = capturedClientToken,
                                    clientId = clientId
                                )
                            )
                        }
                    }

                    @JavascriptInterface
                    fun onTokenFound(token: String?, expiryMs: Long) {
                        val t = token?.trim().orEmpty()
                        if (t.isNotBlank() && !deferred.isCompleted && isAllowedSpotifyWebUrl(pageUrl.get())) {
                            val exp = if (expiryMs > System.currentTimeMillis()) expiryMs
                            else System.currentTimeMillis() + 50 * 60_000L
                            deferred.complete(
                                SpotifySessionToken(
                                    accessToken = t,
                                    expiresAtMs = exp,
                                    clientToken = capturedClientToken,
                                    clientId = cachedClientId
                                )
                            )
                        }
                    }
                }

                try {
                    val wv = WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = CANVAS_UA
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        addJavascriptInterface(bridge, BRIDGE_NAME)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val hdrs = request?.requestHeaders
                                val ct = hdrs?.get("client-token") ?: hdrs?.get("Client-Token")
                                if (!ct.isNullOrBlank()) capturedClientToken = ct
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                                !isAllowedSpotifyWebUrl(url)

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                pageUrl.set(url)
                                view?.evaluateJavascript(SESSION_HOOK_JS, null)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                pageUrl.set(url)
                                view?.evaluateJavascript(SESSION_HOOK_JS, null)
                                view?.evaluateJavascript(SESSION_READ_JS, null)
                            }
                        }
                        loadUrl("https://open.spotify.com/")
                    }
                    webView = wv
                    deferred.await()
                } catch (err: Throwable) {
                    AppLogger.w(TAG, "Spotify WebView harvest failed: ${err.message}")
                    null
                } finally {
                    val destroyHandler = Handler(Looper.getMainLooper())
                    destroyHandler.post {
                        runCatching {
                            webView?.removeJavascriptInterface(BRIDGE_NAME)
                            webView?.stopLoading()
                            webView?.destroy()
                            webView = null
                        }
                    }
                }
            }
        }

    private fun ensureSessionInfo(forceRefresh: Boolean = false): SessionInfo? {
        if (!forceRefresh) cachedSessionInfo?.let { return it }
        val req = Request.Builder()
            .url("https://open.spotify.com/")
            .header("User-Agent", CANVAS_UA)
            .build()
        val (html, spT) = runCatching {
            httpClient.newCall(req).execute().use { res ->
                val body = if (res.isSuccessful) res.body?.string() else null
                val cookieSpT = res.headers("Set-Cookie").firstNotNullOfOrNull { hdr ->
                    Regex("""sp_t=([^;]+)""").find(hdr)?.groupValues?.get(1)
                }
                body to cookieSpT
            }
        }.getOrNull() ?: (null to null)

        var clientVersion = DEFAULT_CLIENT_VERSION
        if (!html.isNullOrBlank()) {
            val cfgMatch = Regex("""<script[^>]*id="appServerConfig"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                .find(html)
            if (cfgMatch != null) {
                runCatching {
                    val decoded = String(Base64.getMimeDecoder().decode(cfgMatch.groupValues[1].trim()), StandardCharsets.UTF_8)
                    json.parseToJsonElement(decoded).jsonObject["clientVersion"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?.let { clientVersion = it }
                }
            }
        }

        val info = SessionInfo(
            clientVersion = clientVersion,
            deviceId = spT ?: cachedSessionInfo?.deviceId ?: UUID.randomUUID().toString()
        )
        cachedSessionInfo = info
        return info
    }

    @Synchronized
    private fun ensureWebPlayerClientToken(forceRefresh: Boolean): String? {
        val now = System.currentTimeMillis()
        val existing = cachedClientToken
        if (!forceRefresh && !existing.isNullOrBlank() && now < cachedClientTokenExpiryMs - 30_000L) {
            return existing
        }

        val session = ensureSessionInfo(forceRefresh = forceRefresh) ?: return null
        val clientId = cachedClientId?.takeIf { it.isNotBlank() } ?: WEB_PLAYER_CLIENT_ID
        val payload = buildJsonObject {
            putJsonObject("client_data") {
                put("client_version", session.clientVersion)
                put("client_id", clientId)
                putJsonObject("js_sdk_data") {
                    put("device_brand", "unknown")
                    put("device_model", "unknown")
                    put("os", "android")
                    put("os_version", Build.VERSION.RELEASE.orEmpty().ifBlank { "14" })
                    put("device_id", session.deviceId)
                    put("device_type", "smartphone")
                }
            }
        }.toString()

        // ByteArray overload deliberately: String.toRequestBody appends `; charset=utf-8` which clienttoken 400s on.
        val req = Request.Builder()
            .url("https://clienttoken.spotify.com/v1/clienttoken")
            .post(payload.toByteArray(StandardCharsets.UTF_8).toRequestBody("application/json".toMediaType()))
            .header("Accept", "application/json")
            .header("User-Agent", CANVAS_UA)
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    AppLogger.w(TAG, "clienttoken HTTP ${res.code}")
                    return@use null
                }
                val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
                if (root["response_type"]?.jsonPrimitive?.contentOrNull != "RESPONSE_GRANTED_TOKEN_RESPONSE") {
                    AppLogger.w(TAG, "clienttoken rejected: ${root["response_type"]}")
                    return@use null
                }
                val granted = root["granted_token"]?.jsonObject
                val tok = granted?.get("token")?.jsonPrimitive?.contentOrNull
                val expiresSec = granted?.get("expires_after_seconds")?.jsonPrimitive?.longOrNull ?: 3600L
                if (!tok.isNullOrBlank()) {
                    cachedClientToken = tok
                    cachedClientTokenExpiryMs = System.currentTimeMillis() + (expiresSec.coerceAtLeast(300L) - 120L) * 1000L
                    AppLogger.d(TAG, "Minted Spotify client-token (ttl=${expiresSec}s)")
                }
                tok
            }
        }.getOrNull()
    }

    private fun searchSpotifyTrack(
        token: String,
        clientToken: String?,
        cleanTitle: String,
        artistCredits: List<String>,
        primaryArtist: String,
        album: String?,
        durationMs: Long
    ): TrackHit? {
        lastAuthRejected = false
        val queries = buildList {
            if (primaryArtist.isNotBlank() && !album.isNullOrBlank()) {
                add("$cleanTitle $primaryArtist $album")
            }
            if (primaryArtist.isNotBlank()) {
                add("$cleanTitle $primaryArtist")
            }
            add(cleanTitle)
        }.distinct()

        val normTitle = normalizeTokens(cleanTitle)
        val allCreditTokens = artistCredits
            .flatMap { normalizeTokens(it) }
            .ifEmpty { normalizeTokens(primaryArtist) }
            .toSet()

        for (query in queries) {
            // 1. Pathfinder v1 GET searchTracks
            searchTracksPathfinderV1(token, clientToken, query)?.let { candidates ->
                val uri = pickBestTrackUri(candidates, normTitle, allCreditTokens, durationMs)
                    ?: candidates.firstOrNull()?.uri
                val matched = candidates.firstOrNull { it.uri == uri } ?: candidates.firstOrNull()
                if (!uri.isNullOrBlank() && matched != null) {
                    AppLogger.d(TAG, "Pathfinder v1 track hit for '$cleanTitle' -> $uri")
                    return TrackHit(
                        uri = uri,
                        title = matched.name.ifBlank { cleanTitle },
                        artist = matched.artists.joinToString(", ").ifBlank { primaryArtist },
                        album = matched.album
                    )
                }
            }
            if (lastAuthRejected) return null

            // 2. Pathfinder v2 POST searchDesktop fallback
            val v2Candidates = searchTracksPathfinderV2(token, clientToken, query)
            if (v2Candidates.isNotEmpty()) {
                val uri = pickBestTrackUri(v2Candidates, normTitle, allCreditTokens, durationMs)
                if (!uri.isNullOrBlank()) {
                    val matched = v2Candidates.firstOrNull { it.uri == uri }
                    AppLogger.d(TAG, "Pathfinder v2 track hit for '$cleanTitle' -> $uri")
                    return TrackHit(
                        uri = uri,
                        title = matched?.name ?: cleanTitle,
                        artist = matched?.artists?.joinToString(", ") ?: primaryArtist,
                        album = matched?.album
                    )
                }
            }
            if (lastAuthRejected) return null

            // 3. REST /v1/search fallback
            val restCandidates = searchTracksPublicApiFallback(token, clientToken, query)
            if (restCandidates.isNotEmpty()) {
                val uri = pickBestTrackUri(restCandidates, normTitle, allCreditTokens, durationMs)
                if (!uri.isNullOrBlank()) {
                    val matched = restCandidates.firstOrNull { it.uri == uri }
                    AppLogger.d(TAG, "REST search hit for '$cleanTitle' -> $uri")
                    return TrackHit(
                        uri = uri,
                        title = matched?.name ?: cleanTitle,
                        artist = matched?.artists?.joinToString(", ") ?: primaryArtist,
                        album = matched?.album
                    )
                }
            }
            if (lastAuthRejected) return null
        }
        return null
    }

    private fun searchTracksPathfinderV1(
        token: String,
        clientToken: String?,
        query: String
    ): List<SpotifyTrackCandidate>? {
        if (clientToken.isNullOrBlank()) return null
        val variables = buildJsonObject {
            put("searchTerm", query)
            put("offset", 0)
            put("limit", 10)
            put("numberOfTopResults", 5)
            put("includeAudiobooks", false)
            put("includePreReleases", false)
        }.toString()
        val extensions = buildJsonObject {
            putJsonObject("persistedQuery") {
                put("version", 1)
                put("sha256Hash", SEARCH_TRACKS_V1_HASH)
            }
        }.toString()

        val url = "https://api-partner.spotify.com/pathfinder/v1/query".toHttpUrl().newBuilder()
            .addQueryParameter("operationName", "searchTracks")
            .addQueryParameter("variables", variables)
            .addQueryParameter("extensions", extensions)
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Client-Token", clientToken)
            .header("App-platform", "WebPlayer")
            .header("Accept", "application/json")
            .header("User-Agent", CANVAS_UA)
            .build()

        val body = runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 401 || res.code == 429) {
                    lastAuthRejected = true
                    AppLogger.w(TAG, "Pathfinder v1 HTTP ${res.code} for '$query'")
                    return@use ""
                }
                if (!res.isSuccessful) {
                    AppLogger.w(TAG, "Pathfinder v1 search HTTP ${res.code} for '$query'")
                    return@use ""
                }
                res.body?.string().orEmpty()
            }
        }.getOrDefault("")
        if (body.isBlank()) return null

        return runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val parsed = ArrayList<SpotifyTrackCandidate>()
            val items = root["data"]?.jsonObject
                ?.get("searchV2")?.jsonObject
                ?.get("tracksV2")?.jsonObject
                ?.get("items")?.jsonArray
            items?.forEach { el ->
                val data = el.jsonObject["item"]?.jsonObject?.get("data")?.jsonObject ?: return@forEach
                val uri = data["uri"]?.jsonPrimitive?.contentOrNull
                    ?: data["id"]?.jsonPrimitive?.contentOrNull?.let { "spotify:track:$it" }
                    ?: return@forEach
                val name = data["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val durMs = data["duration"]?.jsonObject?.get("totalMilliseconds")?.jsonPrimitive?.longOrNull ?: 0L
                val arts = data["artists"]?.jsonObject?.get("items")?.jsonArray
                    ?.mapNotNull { a -> a.jsonObject["profile"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull }
                    .orEmpty()
                val albName = data["albumOfTrack"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                parsed.add(SpotifyTrackCandidate(uri = uri, name = name, artists = arts, durationMs = durMs, album = albName))
            }
            parsed.ifEmpty { extractPathfinderTrackCandidates(root) }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun searchTracksPathfinderV2(
        token: String,
        clientToken: String?,
        query: String
    ): List<SpotifyTrackCandidate> {
        if (clientToken.isNullOrBlank()) return emptyList()
        val payload = buildJsonObject {
            putJsonObject("variables") {
                put("searchTerm", query)
                put("offset", 0)
                put("limit", 8)
                put("numberOfTopResults", 5)
                put("includeAudiobooks", false)
                put("includeArtistHasConcertsField", false)
                put("includePreReleases", false)
                put("includeAuthors", false)
            }
            put("operationName", "searchDesktop")
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", SEARCH_DESKTOP_V2_HASH)
                }
            }
        }.toString()

        val req = Request.Builder()
            .url(PATHFINDER_V2_URL)
            .post(payload.toByteArray(StandardCharsets.UTF_8).toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $token")
            .header("Client-Token", clientToken)
            .header("App-platform", "WebPlayer")
            .header("Accept", "application/json")
            .header("User-Agent", CANVAS_UA)
            .build()

        val body = runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 401 || res.code == 429) {
                    lastAuthRejected = true
                    AppLogger.w(TAG, "Pathfinder v2 HTTP ${res.code} for '$query'")
                    return@use ""
                }
                if (!res.isSuccessful) {
                    AppLogger.w(TAG, "Pathfinder v2 search HTTP ${res.code} for '$query'")
                    return@use ""
                }
                res.body?.string().orEmpty()
            }
        }.getOrDefault("")
        if (body.isBlank()) return emptyList()

        return runCatching {
            extractPathfinderTrackCandidates(json.parseToJsonElement(body))
        }.getOrDefault(emptyList())
    }

    private fun searchTracksPublicApiFallback(
        token: String,
        clientToken: String?,
        query: String
    ): List<SpotifyTrackCandidate> {
        val url = "https://api.spotify.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "track")
            .addQueryParameter("limit", "6")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .apply { if (!clientToken.isNullOrBlank()) header("Client-Token", clientToken) }
            .header("User-Agent", CANVAS_UA)
            .build()
        val body = runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 401) {
                    lastAuthRejected = true
                    return@use ""
                }
                if (!res.isSuccessful) return@use ""
                res.body?.string().orEmpty()
            }
        }.getOrDefault("")
        if (body.isBlank()) return emptyList()
        return runCatching {
            val items = json.parseToJsonElement(body).jsonObject["tracks"]?.jsonObject?.get("items")?.jsonArray
                ?: return@runCatching emptyList()
            items.mapNotNull { el ->
                val obj = el.jsonObject
                val uri = obj["uri"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val dur = obj["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L
                val arts = obj["artists"]?.jsonArray
                    ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
                    .orEmpty()
                val albName = obj["album"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                SpotifyTrackCandidate(uri = uri, name = name, artists = arts, durationMs = dur, album = albName)
            }
        }.getOrDefault(emptyList())
    }

    private fun pickBestTrackUri(
        candidates: List<SpotifyTrackCandidate>,
        normTitle: Set<String>,
        allCreditTokens: Set<String>,
        durationMs: Long
    ): String? {
        var bestUri: String? = null
        var bestScore = Int.MIN_VALUE
        for (cand in candidates) {
            if (cand.name.isBlank()) continue
            val cleanedName = MotionCoverMatcher.cleanReleaseTitle(cand.name)
            val candTitleTokens = normalizeTokens(cleanedName).ifEmpty { normalizeTokens(cand.name) }
            val titleHits = normTitle.count { t -> candTitleTokens.any { it.contains(t) || t.contains(it) } }
            if (normTitle.isNotEmpty() && titleHits == 0) continue

            val candArtistTokens = normalizeTokens(cand.artists.joinToString(" "))
            val artistHits = allCreditTokens.count { a -> candArtistTokens.any { it.contains(a) || a.contains(it) } }
            if (allCreditTokens.isNotEmpty() && candArtistTokens.isNotEmpty() && artistHits == 0) continue

            var score = titleHits * 10 + artistHits * 7
            if (candTitleTokens == normTitle) score += 8
            if (durationMs > 0L && cand.durationMs > 0L) {
                val diffMs = abs(durationMs - cand.durationMs)
                if (diffMs <= 6_000L) score += 6
                else if (diffMs > 45_000L) score -= 8
            }
            if (score > bestScore) {
                bestScore = score
                bestUri = cand.uri
            }
        }
        return bestUri
    }

    private fun fetchCanvasForHit(
        token: String,
        hit: TrackHit,
        fallbackTitle: String,
        fallbackArtist: String,
        fallbackAlbum: String?
    ): SpotifyCanvasResult? {
        lastAuthRejected = false
        val answer = fetchCanvasViaGraphQl(hit.uri, token)
        val canvasUrl = when (answer) {
            is CanvasQueryAnswer.Found -> {
                AppLogger.d(TAG, "GraphQL canvas (${answer.type ?: "mp4"}) for ${hit.uri}")
                answer.url
            }
            is CanvasQueryAnswer.NoCanvas -> {
                AppLogger.d(TAG, "GraphQL canvas returned ${answer.detail}; trying canvaz-cache")
                fetchCanvazProtobuf(token, hit.uri)
            }
            is CanvasQueryAnswer.Failed -> {
                AppLogger.w(TAG, "GraphQL canvas query failed (${answer.reason}); trying canvaz-cache")
                fetchCanvazProtobuf(token, hit.uri)
            }
        } ?: return null

        return SpotifyCanvasResult(
            id = "${hit.uri}_canvas",
            url = canvasUrl,
            trackUri = hit.uri,
            artistName = hit.artist ?: fallbackArtist,
            title = hit.title ?: fallbackTitle,
            album = hit.album ?: fallbackAlbum
        )
    }

    private fun fetchCanvasViaGraphQl(
        trackUri: String,
        token: String,
        isRetry: Boolean = false
    ): CanvasQueryAnswer {
        val clientTok = ensureWebPlayerClientToken(forceRefresh = isRetry)
        val hash = resolveCanvasQueryHash(forceRefresh = isRetry)
        val payload = buildJsonObject {
            put("operationName", CANVAS_OPERATION)
            putJsonObject("variables") { put("trackUri", trackUri) }
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }.toString()

        val req = Request.Builder()
            .url(PATHFINDER_V2_URL)
            .post(payload.toByteArray(StandardCharsets.UTF_8).toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $token")
            .apply { if (!clientTok.isNullOrBlank()) header("Client-Token", clientTok) }
            .header("App-platform", "WebPlayer")
            .header("Accept", "application/json")
            .header("Accept-Language", "en")
            .header("User-Agent", CANVAS_UA)
            .build()

        val (code, body) = runCatching {
            httpClient.newCall(req).execute().use { res ->
                res.code to if (res.isSuccessful) res.body?.string() else null
            }
        }.getOrElse { return CanvasQueryAnswer.Failed("request threw: ${it.message}") }

        if (code == 401 || code == 429) {
            lastAuthRejected = true
            return CanvasQueryAnswer.Failed("http $code")
        }
        if (body == null) return CanvasQueryAnswer.Failed("http $code")

        val answer = parseCanvasGraphQlResponse(body)
        if (answer is CanvasQueryAnswer.Failed && answer.staleHash && !isRetry) {
            return fetchCanvasViaGraphQl(trackUri, token, isRetry = true)
        }
        return answer
    }

    @Synchronized
    private fun resolveCanvasQueryHash(forceRefresh: Boolean): String {
        val now = System.currentTimeMillis()
        val current = cachedCanvasHash
        val age = now - canvasHashCheckedAtMs
        val ttl = if (current != null) 12 * 60 * 60 * 1000L else 30 * 60 * 1000L
        if (!forceRefresh && canvasHashCheckedAtMs != 0L && age < ttl) {
            return current ?: KNOWN_CANVAS_QUERY_HASH
        }
        canvasHashCheckedAtMs = now
        val html = plainGet("https://open.spotify.com/")
        if (!html.isNullOrBlank()) {
            for (scriptUrl in extractWebPlayerScriptUrls(html).take(8)) {
                val js = plainGet(scriptUrl) ?: continue
                findCanvasQueryHash(js)?.let { found ->
                    cachedCanvasHash = found
                    return found
                }
            }
        }
        return cachedCanvasHash ?: KNOWN_CANVAS_QUERY_HASH
    }

    private fun plainGet(url: String): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", CANVAS_UA).build()
        httpClient.newCall(req).execute().use { res ->
            if (res.isSuccessful) res.body?.string() else null
        }
    }.getOrNull()

    private fun fetchCanvazProtobuf(
        token: String,
        trackUri: String
    ): String? {
        val clientTok = cachedClientToken
        val bodyBytes = encodeCanvasRequestProto(listOf(trackUri))

        fun executeRequest(withClientToken: Boolean): Pair<Int, ByteArray?> {
            val req = Request.Builder()
                .url(CANVAZ_CACHE_URL)
                .post(bodyBytes.toRequestBody("application/protobuf".toMediaType()))
                .header("Accept", "application/protobuf")
                .header("Authorization", "Bearer $token")
                .apply {
                    if (withClientToken && !clientTok.isNullOrBlank()) {
                        header("Client-Token", clientTok)
                    }
                }
                .header("Accept-Language", "en")
                .header("User-Agent", SPOTIFY_APP_UA)
                .build()
            return runCatching {
                httpClient.newCall(req).execute().use { res ->
                    res.code to if (res.isSuccessful) res.body?.bytes() else null
                }
            }.getOrDefault(-1 to null)
        }

        var (code, bytes) = executeRequest(withClientToken = !clientTok.isNullOrBlank())
        if (code == 400 && !clientTok.isNullOrBlank()) {
            // Desktop WebPlayer client-token causes HTTP 400 on iOS spclient canvaz-cache; retry bare Bearer.
            val retry = executeRequest(withClientToken = false)
            code = retry.first
            bytes = retry.second
        }
        if (code == 401 || code == 403 || code == 429) {
            lastAuthRejected = true
            AppLogger.w(TAG, "canvaz-cache auth HTTP $code")
            return null
        }
        if (bytes == null) {
            AppLogger.w(TAG, "canvaz-cache HTTP $code for $trackUri")
            return null
        }

        val hits = decodeCanvasResponseProto(bytes)
        val structured = hits.firstOrNull { it.trackUri == trackUri }?.url ?: hits.firstOrNull()?.url
        if (!structured.isNullOrBlank()) return structured

        val rawFallback = CANVAS_URL_REGEX.find(String(bytes, StandardCharsets.ISO_8859_1))?.value
        if (!rawFallback.isNullOrBlank()) {
            AppLogger.d(TAG, "canvaz-cache recovered URL via regex fallback")
        }
        return rawFallback
    }

    internal data class SpotifyTrackCandidate(
        val uri: String,
        val name: String,
        val artists: List<String>,
        val durationMs: Long,
        val album: String? = null
    )

    companion object {
        private const val TAG = "SpotifyCanvasClient"
        private const val BRIDGE_NAME = "VelvetSpotifyBridge"
        private const val WEB_PLAYER_CLIENT_ID = "d8a5ed958d274c2e8ee717e6a4b0971d"
        private const val DEFAULT_CLIENT_VERSION = "1.3.16.722.g70666a16401e"
        private const val SEARCH_TRACKS_V1_HASH = "bc1ca2fcd0ba1013a0fc88e6cc4f190af501851e3dafd3e1ef85840297694428"
        private const val SEARCH_DESKTOP_V2_HASH = "75bbf6bfcfdf85b8fc828417bfad92b7cd66bf7f556d85670f4da8292373ebec"
        private const val KNOWN_CANVAS_QUERY_HASH = "575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f"
        private const val CANVAS_OPERATION = "canvas"
        private const val PATHFINDER_V2_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
        private const val CANVAZ_CACHE_URL = "https://spclient.wg.spotify.com/canvaz-cache/v0/canvases"
        private const val SPOTIFY_APP_UA = "Spotify/9.0.34.593 iOS/18.4 (iPhone15,3)"
        private const val CANVAS_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"

        private val SPOTIFY_ORIGINS = listOf(
            "https://open.spotify.com",
            "https://accounts.spotify.com"
        )
        private val CANVAS_URL_REGEX = Regex("""https://[^"'\s\x00-\x1F]+\.cnvs\.mp4""")
        private val VIDEO_MP4_REGEX = Regex("""\.mp4(?:[?#]|$)""", RegexOption.IGNORE_CASE)
        private val OPERATION_DECLARATION_REGEX =
            Regex("""["'](\w+)["']\s*,\s*["']query["']\s*,\s*["']([0-9a-f]{64})["']""")
        private val WEB_PLAYER_SCRIPT_REGEX =
            Regex("""https://open\.spotifycdn\.com/cdn/build/web-player/[A-Za-z0-9._~-]+\.js""")

        private val parserJson = Json { ignoreUnknownKeys = true; isLenient = true }

        internal fun isAllowedSpotifyWebUrl(url: String?): Boolean {
            val host = runCatching { URI(url ?: return false).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return false
            return host == "open.spotify.com" || host == "accounts.spotify.com" || host.endsWith(".spotify.com")
        }

        internal fun parseCanvasGraphQlResponse(body: String): CanvasQueryAnswer {
            val root = runCatching { parserJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: return CanvasQueryAnswer.Failed("not JSON")
            val errors = (root["errors"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.text("message") }
                .orEmpty()
            val data = root["data"] as? JsonObject
            if (data == null) {
                val reason = errors.joinToString("; ").ifBlank { "no data" }
                return CanvasQueryAnswer.Failed(
                    reason = reason,
                    staleHash = errors.any { it.contains("PersistedQueryNotFound", ignoreCase = true) }
                )
            }
            val canvas = (data["trackUnion"] as? JsonObject)?.get("canvas") as? JsonObject
                ?: return CanvasQueryAnswer.NoCanvas("canvas null")
            val detail = "type=${canvas.text("type")} fileId=${canvas.text("fileId")} url=${canvas.text("url")}"
            val url = canvas.text("url")?.takeIf { it.startsWith("https://") }
                ?: return CanvasQueryAnswer.NoCanvas(detail)
            if (!VIDEO_MP4_REGEX.containsMatchIn(url)) return CanvasQueryAnswer.NoCanvas(detail)
            return CanvasQueryAnswer.Found(url, canvas.text("type"))
        }

        internal fun findCanvasQueryHash(script: String, operation: String = CANVAS_OPERATION): String? =
            OPERATION_DECLARATION_REGEX.findAll(script)
                .firstOrNull { it.groupValues[1] == operation }
                ?.groupValues?.get(2)

        internal fun extractWebPlayerScriptUrls(html: String): List<String> =
            WEB_PLAYER_SCRIPT_REGEX.findAll(html).map { it.value }.distinct().toList()

        internal fun extractPathfinderTrackCandidates(root: JsonElement): List<SpotifyTrackCandidate> {
            val out = ArrayList<SpotifyTrackCandidate>()
            val seenUris = HashSet<String>()
            fun walk(el: JsonElement) {
                when (el) {
                    is JsonObject -> {
                        val uri = el["uri"]?.jsonPrimitive?.contentOrNull
                        val name = el["name"]?.jsonPrimitive?.contentOrNull
                        if (uri != null && uri.startsWith("spotify:track:") && !name.isNullOrBlank() && seenUris.add(uri)) {
                            val durMs = el["duration"]?.jsonObject?.get("totalMilliseconds")?.jsonPrimitive?.longOrNull
                                ?: el["duration_ms"]?.jsonPrimitive?.longOrNull
                                ?: 0L
                            val artists = el["artists"]?.jsonObject?.get("items")?.jsonArray
                                ?.mapNotNull { itemEl ->
                                    itemEl.jsonObject["profile"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                                        ?: itemEl.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                                }
                                .orEmpty()
                            val albumName = el["albumOfTrack"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                            out.add(
                                SpotifyTrackCandidate(
                                    uri = uri,
                                    name = name,
                                    artists = artists,
                                    durationMs = durMs,
                                    album = albumName
                                )
                            )
                        }
                        el.values.forEach { walk(it) }
                    }
                    is JsonArray -> el.forEach { walk(it) }
                    else -> Unit
                }
            }
            walk(root)
            return out
        }

        private fun JsonObject.text(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

        const val SESSION_HOOK_JS = """
            (function() {
              if (window.__velvetHooked) return;
              window.__velvetHooked = true;
              var report = function(body) {
                try {
                  if (window.VelvetSpotifyBridge) {
                    if (window.VelvetSpotifyBridge.onTokenPayload) {
                      window.VelvetSpotifyBridge.onTokenPayload(body);
                    }
                    var d = JSON.parse(body);
                    if (d && d.accessToken && d.isAnonymous === false && window.VelvetSpotifyBridge.onTokenFound) {
                      window.VelvetSpotifyBridge.onTokenFound(d.accessToken, d.accessTokenExpirationTimestampMs || 0);
                    }
                  }
                } catch (e) {}
              };
              var isTokUrl = function(u) {
                try {
                  var s = String(u);
                  return s.indexOf('/api/token') !== -1 || s.indexOf('get_access_token') !== -1;
                } catch (e) { return false; }
              };
              var origFetch = window.fetch;
              if (origFetch) {
                window.fetch = function(input) {
                  var u = (input && input.url) ? input.url : input;
                  var resPromise = origFetch.apply(this, arguments);
                  if (isTokUrl(u)) {
                    resPromise.then(function(resp) {
                      resp.clone().text().then(report).catch(function(){});
                    }).catch(function(){});
                  }
                  return resPromise;
                };
              }
              var origOpen = XMLHttpRequest.prototype.open;
              XMLHttpRequest.prototype.open = function(method, url) {
                this.__velvetUrl = url;
                return origOpen.apply(this, arguments);
              };
              var origSend = XMLHttpRequest.prototype.send;
              XMLHttpRequest.prototype.send = function() {
                var xhr = this;
                try {
                  xhr.addEventListener('load', function() {
                    if (isTokUrl(xhr.__velvetUrl)) {
                      report(xhr.responseText);
                    }
                  });
                } catch (e) {}
                return origSend.apply(this, arguments);
              };
            })();
        """

        const val SESSION_READ_JS = """
            (function() {
              try {
                var s = document.getElementById('session');
                if (s && s.textContent && window.VelvetSpotifyBridge) {
                  if (window.VelvetSpotifyBridge.onTokenPayload) {
                    window.VelvetSpotifyBridge.onTokenPayload(s.textContent);
                  }
                  var d = JSON.parse(s.textContent);
                  if (d && d.accessToken && d.isAnonymous === false && window.VelvetSpotifyBridge.onTokenFound) {
                    window.VelvetSpotifyBridge.onTokenFound(d.accessToken, d.accessTokenExpirationTimestampMs || 0);
                  }
                }
              } catch (e) {}
            })();
        """

        internal fun encodeCanvasRequestProto(trackUris: List<String>): ByteArray {
            val outer = ByteArrayOutputStream()
            for (uri in trackUris) {
                val uriBytes = uri.toByteArray(StandardCharsets.UTF_8)
                val entity = ByteArrayOutputStream()
                writeStringField(entity, 1, uriBytes)
                val entityBytes = entity.toByteArray()
                writeTag(outer, 1, 2)
                writeVarint(outer, entityBytes.size.toLong())
                outer.write(entityBytes)
            }
            return outer.toByteArray()
        }

        internal fun decodeCanvasResponseProto(bytes: ByteArray): List<SpotifyCanvasResult> {
            val out = ArrayList<SpotifyCanvasResult>()
            var pos = 0
            while (pos < bytes.size) {
                val (tag, nextPos) = readVarint(bytes, pos)
                pos = nextPos
                val field = (tag ushr 3).toInt()
                val wireType = (tag and 0x7).toInt()
                if (field == 1 && wireType == 2) {
                    val (len, contentStart) = readVarint(bytes, pos)
                    val end = (contentStart + len.toInt()).coerceAtMost(bytes.size)
                    parseCanvasEntry(bytes, contentStart, end)?.let { out.add(it) }
                    pos = end
                } else {
                    pos = skipField(bytes, pos, wireType)
                }
            }
            return out
        }

        private fun parseCanvasEntry(bytes: ByteArray, start: Int, end: Int): SpotifyCanvasResult? {
            var pos = start
            var id = ""
            var url = ""
            var trackUri = ""
            var artistName: String? = null
            var canvasType = -1

            while (pos < end) {
                val (tag, nextPos) = readVarint(bytes, pos)
                pos = nextPos
                val field = (tag ushr 3).toInt()
                val wireType = (tag and 0x7).toInt()
                when {
                    field == 1 && wireType == 2 -> {
                        val (str, np) = readString(bytes, pos, end)
                        id = str
                        pos = np
                    }
                    field == 2 && wireType == 2 -> {
                        val (str, np) = readString(bytes, pos, end)
                        url = str
                        pos = np
                    }
                    field == 4 && wireType == 0 -> {
                        val (v, np) = readVarint(bytes, pos)
                        canvasType = v.toInt()
                        pos = np
                    }
                    (field == 3 || field == 5 || field == 8) && wireType == 2 -> {
                        val (str, np) = readString(bytes, pos, end)
                        if (str.startsWith("spotify:track:") || trackUri.isEmpty()) {
                            trackUri = str
                        }
                        pos = np
                    }
                    field == 6 && wireType == 2 -> {
                        val (len, s) = readVarint(bytes, pos)
                        val nestedEnd = (s + len.toInt()).coerceAtMost(end)
                        artistName = parseArtistName(bytes, s, nestedEnd) ?: artistName
                        pos = nestedEnd
                    }
                    else -> pos = skipField(bytes, pos, wireType, end)
                }
            }

            if (url.startsWith("https://") && (url.contains(".mp4", true) || canvasType in 1..4 || url.contains("canvaz", true))) {
                return SpotifyCanvasResult(
                    id = id.ifBlank { url },
                    url = url,
                    trackUri = trackUri,
                    artistName = artistName
                )
            }
            return null
        }

        private fun parseArtistName(bytes: ByteArray, start: Int, end: Int): String? {
            var pos = start
            while (pos < end) {
                val (tag, nextPos) = readVarint(bytes, pos)
                pos = nextPos
                val field = (tag ushr 3).toInt()
                val wireType = (tag and 0x7).toInt()
                if (field == 2 && wireType == 2) {
                    val (str, _) = readString(bytes, pos, end)
                    return str.takeIf { it.isNotBlank() }
                } else {
                    pos = skipField(bytes, pos, wireType, end)
                }
            }
            return null
        }

        private fun writeStringField(out: ByteArrayOutputStream, fieldNumber: Int, data: ByteArray) {
            writeTag(out, fieldNumber, 2)
            writeVarint(out, data.size.toLong())
            out.write(data)
        }

        private fun writeTag(out: ByteArrayOutputStream, fieldNumber: Int, wireType: Int) {
            writeVarint(out, ((fieldNumber shl 3) or wireType).toLong())
        }

        private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                } else {
                    out.write(((v.toInt() and 0x7F) or 0x80))
                    v = v ushr 7
                }
            }
        }

        private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
            var pos = start
            var shift = 0
            var result = 0L
            while (pos < bytes.size && shift < 64) {
                val b = bytes[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            return result to pos
        }

        private fun readString(bytes: ByteArray, start: Int, limit: Int = bytes.size): Pair<String, Int> {
            val (len, contentStart) = readVarint(bytes, start)
            val end = (contentStart + len.toInt()).coerceAtMost(limit)
            val str = if (contentStart <= end) String(bytes, contentStart, end - contentStart, StandardCharsets.UTF_8) else ""
            return str to end
        }

        private fun skipField(bytes: ByteArray, pos: Int, wireType: Int, limit: Int = bytes.size): Int {
            return when (wireType) {
                0 -> readVarint(bytes, pos).second.coerceAtMost(limit)
                1 -> (pos + 8).coerceAtMost(limit)
                2 -> {
                    val (len, contentStart) = readVarint(bytes, pos)
                    (contentStart + len.toInt()).coerceAtMost(limit)
                }
                5 -> (pos + 4).coerceAtMost(limit)
                else -> limit
            }
        }

        private fun cleanPrimaryArtist(raw: String): String = raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .split(",", "&", "•", "·", ";", " feat.", " ft.", " x ")
            .firstOrNull()
            ?.trim()
            .orEmpty()

        private fun normalizeTokens(raw: String): Set<String> = raw
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .split(" ")
            .filter { it.length >= 2 }
            .toSet()
    }
}
