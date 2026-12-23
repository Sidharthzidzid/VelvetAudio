package com.velvetaudio.player.data.remote.youtube

import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ResolvedStreamResult(
    val videoId: String,
    val audioUrl: String,
    val audioBitrateKbps: Int,
    val audioMimeType: String?,
    val audioSampleRateHz: Int? = null,
    val loudnessDb: Double? = null,
    val userAgent: String = YouTubeStreamResolver.DEFAULT_IOS_UA,
    val streamHeaders: Map<String, String> = emptyMap(),
    val muxedVideoUrl: String? = null,
    val adaptiveVideoOnlyUrl: String? = null,
    val videoHeight: Int = 0,
    val durationMs: Long = 0L,
    val title: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val resolvedAtMs: Long = System.currentTimeMillis()
)

data class CoverVideoResult(
    val videoId: String,
    val url: String,
    val userAgent: String,
    val headers: Map<String, String> = emptyMap(),
    val durationMs: Long = 0L,
    val resolvedAtMs: Long = System.currentTimeMillis()
)

class YouTubeStreamResolver(
    private val httpClient: OkHttpClient = DownloaderImpl.defaultOkHttpClient(),
    private val innertubeClient: InnertubeClient? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private enum class ProbeOutcome {
        OK,
        FORBIDDEN_403,
        FAILED
    }

    private data class PlayerClientProfile(
        val clientName: String,
        val clientId: String,
        val clientVersion: String,
        val userAgent: String,
        val apiHost: String = "https://www.youtube.com",
        val osName: String? = null,
        val osVersion: String? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val androidSdkVersion: Int? = null,
        val origin: String? = null,
        val supportsCookies: Boolean = false,
        val useThirdPartyEmbed: Boolean = false,
        val supportsSignatureCipher: Boolean = false
    ) {
        fun mediaHeaders(url: String): Map<String, String> = buildMap {
            val resolvedUa = userAgentForStreamUrl(url, fallback = userAgent)
            put("User-Agent", resolvedUa)
            origin?.let { orig ->
                put("Origin", orig)
                put("Referer", "$orig/")
            }
        }
    }

    private data class FormatCandidate(
        val url: String,
        val mimeType: String,
        val bitrateKbps: Int,
        val sampleRateHz: Int?,
        val height: Int,
        val hasAudio: Boolean,
        val hasVideo: Boolean,
        val approxDurationMs: Long
    )

    private data class CacheEntry(
        val quality: AudioQualityPreference,
        val result: ResolvedStreamResult
    )

    private data class VisitorEntry(
        val visitorData: String,
        val fetchedAtMs: Long
    )

    private data class CachedCoverVideo(
        val result: CoverVideoResult?,
        val fetchedAtMs: Long
    )

    private val streamCache = ConcurrentHashMap<String, CacheEntry>()
    private val coverVideoCache = ConcurrentHashMap<String, CachedCoverVideo>()
    private val demotedClients = ConcurrentHashMap<String, Long>()
    private val extractionGate = Mutex()
    private val visitorMutex = Mutex()
    @Volatile
    private var cachedVisitor: VisitorEntry? = null
    @Volatile
    private var preferIpv4: Boolean = false

    private val ipv4HttpClient: OkHttpClient by lazy {
        val ipv4FirstDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val all = Dns.SYSTEM.lookup(hostname)
                val v4 = all.filterIsInstance<Inet4Address>()
                return if (v4.isNotEmpty()) v4 else all
            }
        }
        httpClient.newBuilder()
            .dns(ipv4FirstDns)
            .connectionPool(okhttp3.ConnectionPool(12, 90, TimeUnit.SECONDS))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val probeClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private val ipv4ProbeClient: OkHttpClient by lazy {
        ipv4HttpClient.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    suspend fun resolve(
        videoId: String,
        qualityPreference: AudioQualityPreference
    ): Result<ResolvedStreamResult> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        streamCache[videoId]?.let { cached ->
            val fresh = (now - cached.result.resolvedAtMs) < CACHE_TTL_MS
            if (fresh && cached.quality == qualityPreference) {
                return@withContext Result.success(cached.result)
            }
        }

        val (sessionCookie, lang, region) = innertubeClient?.currentSessionState()
            ?: Triple(null, Locale.getDefault().language.ifBlank { "en" }, Locale.getDefault().country.ifBlank { "US" })
        val visitorData = ensureVisitorData(lang, region)
        var lastPlayabilityReason: String? = null
        var bestPartialCandidate: ResolvedStreamResult? = null

        val rawProfiles = buildList {
            addAll(ANONYMOUS_DIRECT_CLIENTS)
            if (!sessionCookie.isNullOrBlank()) {
                addAll(AUTHENTICATED_FALLBACK_CLIENTS)
            }
        }
        val (freshProfiles, staleProfiles) = rawProfiles.partition { !isClientDemoted(it.clientName) }
        val profiles = freshProfiles + staleProfiles

        // Strategy 1: Direct InnerTube /player with valid visitorData, probing across codecs/bitrates
        var refreshedEarlyVisitor = false
        for ((idx, clientProfile) in profiles.withIndex()) {
            val activeClient = if (preferIpv4) ipv4HttpClient else httpClient
            val attempt = resolveViaInnerTubePlayer(
                videoId = videoId,
                preference = qualityPreference,
                profile = clientProfile,
                visitorData = visitorData,
                language = lang,
                region = region,
                cookie = sessionCookie.takeIf { clientProfile.supportsCookies },
                client = activeClient
            )
            if (!attempt.failureReason.isNullOrBlank()) {
                AppLogger.w(TAG, "resolve($videoId) client=${clientProfile.clientName} failed: ${attempt.failureReason}")
                if (lastPlayabilityReason == null) {
                    lastPlayabilityReason = attempt.failureReason
                }
                val r = attempt.failureReason
                if (r.contains("Sign in", true) ||
                    r.contains("403", true) ||
                    r.contains("reloaded", true) ||
                    r.contains("no audio url", true)
                ) {
                    demoteClient(clientProfile.clientName)
                }
            }
            var clientSaw403 = false
            for (candidate in attempt.candidates) {
                if (clientSaw403 && candidate.audioBitrateKbps < 96) {
                    continue
                }
                when (probeUrlReachable(candidate.audioUrl, candidate.streamHeaders, forceIpv4 = preferIpv4, checkFullTrackBoundary = true)) {
                    ProbeOutcome.OK -> {
                        clearClientDemotion(clientProfile.clientName)
                        AppLogger.i(TAG, "Resolved($videoId) client=${clientProfile.clientName} mime=${candidate.audioMimeType} bitrate=${candidate.audioBitrateKbps}kbps ipv4=$preferIpv4")
                        streamCache[videoId] = CacheEntry(qualityPreference, candidate)
                        return@withContext Result.success(candidate)
                    }
                    ProbeOutcome.FORBIDDEN_403 -> {
                        clientSaw403 = true
                    }
                    ProbeOutcome.FAILED -> {
                        if (bestPartialCandidate == null &&
                            candidate.audioBitrateKbps >= 96 &&
                            probeUrlReachable(candidate.audioUrl, candidate.streamHeaders, forceIpv4 = preferIpv4, checkFullTrackBoundary = false) == ProbeOutcome.OK
                        ) {
                            bestPartialCandidate = candidate
                        }
                    }
                }
            }
            if (clientSaw403) {
                demoteClient(clientProfile.clientName)
            }

            // Dual-stack IPv6/IPv4 mismatch on cellular carriers can cause googlevideo 403; retry once forced on IPv4
            if (!preferIpv4 && attempt.candidates.isNotEmpty()) {
                val ipv4Attempt = resolveViaInnerTubePlayer(
                    videoId = videoId,
                    preference = qualityPreference,
                    profile = clientProfile,
                    visitorData = visitorData,
                    language = lang,
                    region = region,
                    cookie = sessionCookie.takeIf { clientProfile.supportsCookies },
                    client = ipv4HttpClient
                )
                var ipv4Saw403 = false
                for (candidate in ipv4Attempt.candidates) {
                    if (ipv4Saw403 && candidate.audioBitrateKbps < 96) {
                        continue
                    }
                    when (probeUrlReachable(candidate.audioUrl, candidate.streamHeaders, forceIpv4 = true, checkFullTrackBoundary = true)) {
                        ProbeOutcome.OK -> {
                            preferIpv4 = true
                            clearClientDemotion(clientProfile.clientName)
                            AppLogger.i(TAG, "Resolved($videoId) IPv4 fallback client=${clientProfile.clientName} mime=${candidate.audioMimeType}")
                            streamCache[videoId] = CacheEntry(qualityPreference, candidate)
                            return@withContext Result.success(candidate)
                        }
                        ProbeOutcome.FORBIDDEN_403 -> {
                            ipv4Saw403 = true
                        }
                        ProbeOutcome.FAILED -> {
                            if (bestPartialCandidate == null &&
                                candidate.audioBitrateKbps >= 96 &&
                                probeUrlReachable(candidate.audioUrl, candidate.streamHeaders, forceIpv4 = true, checkFullTrackBoundary = false) == ProbeOutcome.OK
                            ) {
                                preferIpv4 = true
                                bestPartialCandidate = candidate
                            }
                        }
                    }
                }
            }

            if (idx == 0 && !refreshedEarlyVisitor && !clientSaw403 && attempt.candidates.isNotEmpty()) {
                refreshedEarlyVisitor = true
                val freshEarly = ensureVisitorData(lang, region, forceRefresh = true)
                if (!freshEarly.isNullOrBlank() && freshEarly != visitorData) {
                    val freshClient = if (preferIpv4) ipv4HttpClient else httpClient
                    val earlyRetried = resolveViaInnerTubePlayer(
                        videoId = videoId,
                        preference = qualityPreference,
                        profile = clientProfile,
                        visitorData = freshEarly,
                        language = lang,
                        region = region,
                        cookie = null,
                        client = freshClient
                    )
                    for (candidate in earlyRetried.candidates) {
                        if (probeUrlReachable(candidate.audioUrl, candidate.streamHeaders, forceIpv4 = preferIpv4, checkFullTrackBoundary = true) == ProbeOutcome.OK) {
                            AppLogger.i(TAG, "Resolved($videoId) early fresh visitor client=${clientProfile.clientName} mime=${candidate.audioMimeType}")
                            streamCache[videoId] = CacheEntry(qualityPreference, candidate)
                            return@withContext Result.success(candidate)
                        }
                    }
                }
            }
        }

        // Refresh visitorData once if every direct client failed due to stale session token
        if (!refreshedEarlyVisitor) {
            val freshVisitor = ensureVisitorData(lang, region, forceRefresh = true)
            if (!freshVisitor.isNullOrBlank() && freshVisitor != visitorData) {
                for (clientProfile in profiles.take(2)) {
                    val activeClient = if (preferIpv4) ipv4HttpClient else httpClient
                    val retried = resolveViaInnerTubePlayer(
                        videoId = videoId,
                        preference = qualityPreference,
                        profile = clientProfile,
                        visitorData = freshVisitor,
                        language = lang,
                        region = region,
                        cookie = null,
                        client = activeClient
                    )
                    for (candidate in retried.candidates) {
                        if (probeUrlReachable(candidate.audioUrl, candidate.streamHeaders, forceIpv4 = preferIpv4, checkFullTrackBoundary = true) == ProbeOutcome.OK) {
                            AppLogger.i(TAG, "Resolved($videoId) fresh visitor client=${clientProfile.clientName}")
                            streamCache[videoId] = CacheEntry(qualityPreference, candidate)
                            return@withContext Result.success(candidate)
                        }
                    }
                }
            }
        }

        // Strategy 2: Mutex-serialized NewPipe StreamExtractor failsafe (handles cipher/n-param decryption)
        val newPipeResult = extractionGate.withLock {
            runCatching {
                val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                val extractor = ServiceList.YouTube.getStreamExtractor(watchUrl)
                extractor.fetchPage()

                val audioStreams = runCatching { extractor.audioStreams }.getOrDefault(emptyList())
                val videoStreams = runCatching { extractor.videoStreams }.getOrDefault(emptyList())
                val videoOnlyStreams = runCatching { extractor.videoOnlyStreams }.getOrDefault(emptyList())

                val audioCandidates = selectAudioStreamCandidates(audioStreams, qualityPreference)
                val muxedVideo = selectBestMuxedVideo(videoStreams)
                val adaptiveVideo = selectBestAdaptiveVideo(videoOnlyStreams)

                val lengthSec = runCatching { extractor.length }.getOrDefault(0L)
                val thumbUrl = runCatching {
                    extractor.thumbnails.maxByOrNull { it.width * it.height }?.url
                }.getOrNull()
                val title = runCatching { extractor.name }.getOrNull()?.takeIf { it.isNotBlank() }
                val artist = runCatching { extractor.uploaderName }.getOrNull()?.takeIf { it.isNotBlank() }

                val urlCandidates = buildList {
                    audioCandidates.forEach { stream ->
                        val url = stream.content.takeIf { it.isNotBlank() } ?: return@forEach
                        add(Triple(url, stream.averageBitrate.takeIf { it > 0 } ?: 128, stream.format?.mimeType))
                    }
                    muxedVideo?.content?.let { url ->
                        add(Triple(url, 128, muxedVideo.format?.mimeType))
                    }
                }
                if (urlCandidates.isEmpty()) {
                    throw IllegalStateException("No playable audio stream available")
                }

                var chosenResult: ResolvedStreamResult? = null
                for ((audioUrl, bitrateKbps, mime) in urlCandidates) {
                    val ua = userAgentForStreamUrl(audioUrl, fallback = DownloaderImpl.DEFAULT_USER_AGENT)
                    val headers = buildHeadersForUrl(audioUrl, ua)
                    val candidate = ResolvedStreamResult(
                        videoId = videoId,
                        audioUrl = audioUrl,
                        audioBitrateKbps = bitrateKbps,
                        audioMimeType = mime,
                        audioSampleRateHz = 48_000,
                        loudnessDb = null,
                        userAgent = ua,
                        streamHeaders = headers,
                        muxedVideoUrl = muxedVideo?.content,
                        adaptiveVideoOnlyUrl = adaptiveVideo?.content,
                        videoHeight = adaptiveVideo?.height ?: muxedVideo?.height ?: 0,
                        durationMs = if (lengthSec > 0L) lengthSec * 1000L else 0L,
                        title = title,
                        artist = artist,
                        artworkUrl = thumbUrl
                    )
                    val probeRes = probeUrlReachable(audioUrl, headers, forceIpv4 = preferIpv4, checkFullTrackBoundary = true)
                    if (probeRes == ProbeOutcome.OK) {
                        AppLogger.i(TAG, "Resolved($videoId) via NewPipe Strategy 2 mime=$mime")
                        chosenResult = candidate
                        break
                    }
                    if (bestPartialCandidate == null &&
                        probeRes != ProbeOutcome.FORBIDDEN_403 &&
                        probeUrlReachable(audioUrl, headers, forceIpv4 = preferIpv4, checkFullTrackBoundary = false) == ProbeOutcome.OK
                    ) {
                        bestPartialCandidate = candidate
                    }
                }

                val result = chosenResult
                    ?: bestPartialCandidate
                    ?: throw IllegalStateException("No playable audio stream passed probe")
                streamCache[videoId] = CacheEntry(qualityPreference, result)
                result
            }.recoverCatching { err ->
                AppLogger.w(TAG, "NewPipe Strategy 2 failed ($videoId): ${err.message}", err)
                if (err is LinkageError) {
                    throw IOException("Extractor unsupported on this Android build", err)
                }
                throw err
            }
        }

        if (newPipeResult.isSuccess) {
            return@withContext newPipeResult
        }

        if (bestPartialCandidate != null) {
            AppLogger.w(TAG, "Using 0-16KB verified fallback stream for $videoId after full-boundary probe failure")
            streamCache[videoId] = CacheEntry(qualityPreference, bestPartialCandidate)
            return@withContext Result.success(bestPartialCandidate)
        }

        val err = newPipeResult.exceptionOrNull()
        val combinedReason = listOfNotNull(lastPlayabilityReason, err?.message).joinToString(" | ")
        AppLogger.e(TAG, "All stream resolution strategies failed for $videoId: $combinedReason", err)
        val friendly = when {
            err is AgeRestrictedContentException || combinedReason.contains("age", ignoreCase = true) ->
                "This track may be age-restricted. Connect your YouTube Music account in Settings."
            err is GeographicRestrictionException ||
                combinedReason.contains("country", ignoreCase = true) ||
                combinedReason.contains("geographic", ignoreCase = true) ->
                "This track is region-restricted by the publisher."
            err is PaidContentException || err is YoutubeMusicPremiumContentException ->
                "This track requires a paid YouTube membership."
            err is PrivateContentException || combinedReason.contains("private", ignoreCase = true) ->
                "This track is private or unavailable."
            combinedReason.contains("bot", ignoreCase = true) ->
                "YouTube temporarily requested verification. Try signing in under Settings -> Accounts or skipping."
            combinedReason.contains("error variable", ignoreCase = true) || combinedReason.isBlank() ->
                "Track stream temporarily unavailable from YouTube. Try skipping or checking your connection."
            else -> lastPlayabilityReason ?: err?.message ?: "Unable to load audio stream for this track."
        }
        Result.failure(IllegalStateException(friendly, err))
    }

    fun invalidateCache(videoId: String) {
        streamCache.remove(videoId)
    }

    fun clearCache() {
        streamCache.clear()
        coverVideoCache.clear()
        demotedClients.clear()
        cachedVisitor = null
    }

    private fun demoteClient(clientName: String) {
        demotedClients[clientName] = System.currentTimeMillis()
        AppLogger.w(TAG, "Demoted 403-gated YouTube client '$clientName' for ${CLIENT_COOLDOWN_MS / 1000L}s")
    }

    private fun clearClientDemotion(clientName: String) {
        demotedClients.remove(clientName)
    }

    private fun isClientDemoted(clientName: String): Boolean {
        val ts = demotedClients[clientName] ?: return false
        if (System.currentTimeMillis() - ts > CLIENT_COOLDOWN_MS) {
            demotedClients.remove(clientName)
            return false
        }
        return true
    }

    fun markUrlClientForbidden(videoId: String?, url: String?) {
        val cParam = url?.toHttpUrlOrNull()?.queryParameter("c")?.uppercase(Locale.ROOT)
        if (!cParam.isNullOrBlank()) {
            val mapped = when {
                cParam.startsWith("ANDROID_VR") -> "ANDROID_VR"
                cParam.startsWith("TVHTML5_SIMPLY") -> "TVHTML5_SIMPLY_EMBEDDED_PLAYER"
                cParam.startsWith("TVHTML5") -> "TVHTML5"
                cParam.startsWith("WEB_EMBEDDED") -> "WEB_EMBEDDED_PLAYER"
                cParam == "ANDROID_MUSIC" -> "ANDROID_MUSIC"
                cParam.startsWith("ANDROID") -> "ANDROID"
                cParam.startsWith("VISIONOS") -> "VISIONOS"
                cParam == "WEB_REMIX" -> "WEB_REMIX"
                cParam.startsWith("IOS") -> "IOS"
                else -> cParam
            }
            demoteClient(mapped)
        }
        if (!videoId.isNullOrBlank()) {
            streamCache.remove(videoId)
        }
    }

    /**
     * Resolves a lightweight H.264 MP4 video stream (360p/480p/240p) for short muted animated cover
     * loops on tracks without native Apple Music editorial motion cover art.
     */
    suspend fun resolveCoverVideoClip(videoId: String): CoverVideoResult? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        coverVideoCache[videoId]?.let { cached ->
            val ttl = if (cached.result != null) CACHE_TTL_MS else 5 * 60 * 1000L
            if (now - cached.fetchedAtMs < ttl) return@withContext cached.result
        }

        val (sessionCookie, lang, region) = innertubeClient?.currentSessionState()
            ?: Triple(null, Locale.getDefault().language.ifBlank { "en" }, Locale.getDefault().country.ifBlank { "US" })
        var visitorData = ensureVisitorData(lang, region)

        for (refreshPass in 0..1) {
            for (clientProfile in ANONYMOUS_DIRECT_CLIENTS.take(3)) {
                val activeClient = if (preferIpv4) ipv4HttpClient else httpClient
                val attempt = resolveViaInnerTubePlayer(
                    videoId = videoId,
                    preference = AudioQualityPreference.MEDIUM,
                    profile = clientProfile,
                    visitorData = visitorData,
                    language = lang,
                    region = region,
                    cookie = sessionCookie.takeIf { clientProfile.supportsCookies },
                    client = activeClient
                )
                val candidateUrl = attempt.candidates.firstOrNull()?.let { c ->
                    c.adaptiveVideoOnlyUrl ?: c.muxedVideoUrl
                }
                if (!candidateUrl.isNullOrBlank()) {
                    val headers = buildHeadersForUrl(candidateUrl, clientProfile.userAgent)
                    val prober = if (preferIpv4) ipv4ProbeClient else probeClient
                    if (executeProbeRange(prober, candidateUrl, headers, "bytes=0-16383") == ProbeOutcome.OK &&
                        executeProbeRange(prober, candidateUrl, headers, "bytes=0-524287") == ProbeOutcome.OK
                    ) {
                        val base = attempt.candidates.first()
                        val result = CoverVideoResult(
                            videoId = videoId,
                            url = candidateUrl,
                            userAgent = clientProfile.userAgent,
                            headers = headers,
                            durationMs = base.durationMs
                        )
                        if (coverVideoCache.size > 150) coverVideoCache.clear()
                        coverVideoCache[videoId] = CachedCoverVideo(result, now)
                        AppLogger.d(TAG, "Resolved fallback cover video ($videoId) via ${clientProfile.clientName} (pass=$refreshPass)")
                        return@withContext result
                    }
                }
            }
            if (refreshPass == 0) {
                val refreshed = ensureVisitorData(lang, region, forceRefresh = true)
                if (refreshed.isNullOrBlank() || refreshed == visitorData) break
                visitorData = refreshed
            }
        }
        coverVideoCache[videoId] = CachedCoverVideo(null, now)
        null
    }

    fun activeOkHttpClient(): OkHttpClient = if (preferIpv4) ipv4HttpClient else httpClient

    fun isPreferringIpv4(): Boolean = preferIpv4

    fun forceIpv4AndInvalidate(videoId: String? = null) {
        val wasIpv4 = preferIpv4
        preferIpv4 = true
        if (!videoId.isNullOrBlank()) {
            streamCache.remove(videoId)
        }
        runCatching { httpClient.connectionPool.evictAll() }
        runCatching { ipv4HttpClient.connectionPool.evictAll() }
        runCatching { probeClient.connectionPool.evictAll() }
        runCatching { ipv4ProbeClient.connectionPool.evictAll() }
        AppLogger.w(
            TAG,
            "Stream watchdog invalidated cache & forced IPv4 (wasIpv4=$wasIpv4, videoId=$videoId)"
        )
    }

    private suspend fun ensureVisitorData(
        language: String,
        region: String,
        forceRefresh: Boolean = false
    ): String? {
        val now = System.currentTimeMillis()
        val current = cachedVisitor
        if (!forceRefresh && current != null && (now - current.fetchedAtMs) < VISITOR_TTL_MS) {
            return current.visitorData
        }
        return visitorMutex.withLock {
            val recheck = cachedVisitor
            if (!forceRefresh && recheck != null && (now - recheck.fetchedAtMs) < VISITOR_TTL_MS) {
                return@withLock recheck.visitorData
            }
            val fetched = runCatching { fetchVisitorIdFromInnertube(language, region, httpClient) }
                .getOrNull()
                ?: runCatching { fetchVisitorIdFromInnertube(language, region, ipv4HttpClient) }.getOrNull()
            if (!fetched.isNullOrBlank()) {
                cachedVisitor = VisitorEntry(fetched, System.currentTimeMillis())
            }
            fetched ?: cachedVisitor?.visitorData
        }
    }

    private fun fetchVisitorIdFromInnertube(
        language: String,
        region: String,
        client: OkHttpClient
    ): String? {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20260708.00.00")
                    put("hl", language)
                    put("gl", region)
                }
            }
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Content-Type", "application/json")
            .header("User-Agent", WEB_UA)
            .build()
        return client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val raw = res.body?.string().orEmpty()
            val root = json.parseToJsonElement(raw).jsonObject
            root["responseContext"]?.jsonObject
                ?.get("visitorData")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
        }
    }

    private data class PlayerAttempt(
        val candidates: List<ResolvedStreamResult> = emptyList(),
        val failureReason: String? = null
    )

    private fun resolveViaInnerTubePlayer(
        videoId: String,
        preference: AudioQualityPreference,
        profile: PlayerClientProfile,
        visitorData: String?,
        language: String,
        region: String,
        cookie: String?,
        client: OkHttpClient
    ): PlayerAttempt = runCatching {
        val sigTimestamp = if (profile.supportsSignatureCipher) {
            runCatching { YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }.getOrNull()
        } else {
            null
        }
        val payload = buildJsonObject {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", profile.clientName)
                    put("clientVersion", profile.clientVersion)
                    put("hl", language)
                    put("gl", region)
                    visitorData?.takeIf { it.isNotBlank() }?.let { put("visitorData", it) }
                    profile.osName?.let { put("osName", it) }
                    profile.osVersion?.let { put("osVersion", it) }
                    profile.deviceMake?.let { put("deviceMake", it) }
                    profile.deviceModel?.let { put("deviceModel", it) }
                    profile.androidSdkVersion?.let { put("androidSdkVersion", it) }
                }
                if (profile.useThirdPartyEmbed) {
                    putJsonObject("thirdParty") {
                        put("embedUrl", "https://www.youtube.com/")
                    }
                }
                putJsonObject("request") { put("useSsl", true) }
            }
            if (sigTimestamp != null) {
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") {
                        put("signatureTimestamp", sigTimestamp)
                    }
                }
            }
        }

        val builder = Request.Builder()
            .url("${profile.apiHost}/youtubei/v1/player?prettyPrint=false")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Content-Type", "application/json")
            .header("User-Agent", profile.userAgent)
            .header("X-YouTube-Client-Name", profile.clientId)
            .header("X-YouTube-Client-Version", profile.clientVersion)

        visitorData?.takeIf { it.isNotBlank() }?.let {
            builder.header("X-Goog-Visitor-Id", it)
        }
        profile.origin?.let { orig ->
            builder.header("Origin", orig)
            builder.header("X-Origin", orig)
            builder.header("Referer", "$orig/")
        }
        if (profile.supportsCookies && !cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
            innertubeClient?.computeSapisidHeader(cookie, profile.origin ?: profile.apiHost)?.let { auth ->
                builder.header("Authorization", auth)
            }
        }

        val root = client.newCall(builder.build()).execute().use { res ->
            if (!res.isSuccessful) {
                return PlayerAttempt(failureReason = "HTTP ${res.code} from ${profile.clientName}")
            }
            val raw = res.body?.string() ?: return PlayerAttempt()
            json.parseToJsonElement(raw).jsonObject
        }

        val statusObj = root["playabilityStatus"]?.jsonObject
        val playStatus = statusObj?.get("status")?.jsonPrimitive?.contentOrNull
        if (playStatus != "OK") {
            val reason = statusObj?.get("reason")?.jsonPrimitive?.contentOrNull
            return PlayerAttempt(failureReason = reason ?: playStatus)
        }

        val streamingData = root["streamingData"]?.jsonObject
            ?: return PlayerAttempt(failureReason = "missing streamingData (status=$playStatus)")
        val adaptive = parseFormats(
            arr = streamingData["adaptiveFormats"]?.jsonArray.orEmpty(),
            isAdaptive = true,
            videoId = videoId,
            allowSignatureCipher = profile.supportsSignatureCipher
        )
        val muxed = parseFormats(
            arr = streamingData["formats"]?.jsonArray.orEmpty(),
            isAdaptive = false,
            videoId = videoId,
            allowSignatureCipher = profile.supportsSignatureCipher
        )

        val audioFormats = (adaptive + muxed).filter { it.hasAudio && !it.hasVideo }
        val maxCap = preference.targetMaxBitrateKbps
        val eligibleAudio = audioFormats.filter { it.bitrateKbps <= maxCap }.ifEmpty { audioFormats }
        val codecRank = { cand: FormatCandidate ->
            when {
                cand.mimeType.contains("opus", true) || cand.mimeType.contains("webm", true) -> 2
                cand.mimeType.contains("mp4", true) || cand.mimeType.contains("m4a", true) -> 1
                else -> 0
            }
        }
        val sortedEligible = eligibleAudio.sortedWith(
            compareByDescending(codecRank).thenByDescending { it.bitrateKbps }
        )
        // Always include top distinct codecs (e.g., opus 251 AND m4a 140) plus muxed fallback so 403 on opus tries m4a immediately
        val orderedCandidates = buildList<FormatCandidate> {
            sortedEligible.firstOrNull { codecRank(it) == 2 }?.let { add(it) }
            sortedEligible.firstOrNull { codecRank(it) == 1 }?.let { add(it) }
            sortedEligible.filter { it !in this }.take(2).forEach { add(it) }
            if (isEmpty()) {
                audioFormats.sortedByDescending { it.bitrateKbps }.take(2).forEach { add(it) }
            }
            muxed.filter { it.hasAudio && it !in this }.maxByOrNull { it.bitrateKbps }?.let { add(it) }
        }
        if (orderedCandidates.isEmpty()) {
            return PlayerAttempt(failureReason = "no audio url candidates (adaptive=${adaptive.size}, muxed=${muxed.size})")
        }

        val chosenMuxedVideo = muxed.filter { it.hasVideo }.minByOrNull { kotlin.math.abs(it.height - 480) }
        val adaptiveVideoPool = adaptive.filter { it.hasVideo && !it.hasAudio && it.height in 240..720 }
            .ifEmpty { adaptive.filter { it.hasVideo && !it.hasAudio } }
        val decodableVideo = adaptiveVideoPool.filter {
            it.mimeType.contains("avc1", ignoreCase = true) || it.mimeType.contains("mp4", ignoreCase = true)
        }.ifEmpty {
            adaptiveVideoPool.filterNot { it.mimeType.contains("av01", true) }.ifEmpty { adaptiveVideoPool }
        }
        val chosenAdaptiveVideo = decodableVideo.maxWithOrNull(
            compareBy<FormatCandidate> { if (it.height in 360..480) 2 else if (it.height == 720) 1 else 0 }
                .thenBy { if (it.mimeType.contains("avc1", true)) 2 else 1 }
                .thenBy { it.height }
        )

        val audioCfg = root["playerConfig"]?.jsonObject?.get("audioConfig")?.jsonObject
        val loudnessDb = audioCfg?.get("loudnessDb")?.jsonPrimitive?.doubleOrNull
            ?: audioCfg?.get("perceptualLoudnessDb")?.jsonPrimitive?.doubleOrNull
        val videoDetails = root["videoDetails"]?.jsonObject
        val baseDurMs = (videoDetails?.get("lengthSeconds")?.jsonPrimitive?.longOrNull ?: 0L) * 1000L
        val title = videoDetails?.get("title")?.jsonPrimitive?.contentOrNull
        val artist = videoDetails?.get("author")?.jsonPrimitive?.contentOrNull
        val artwork = videoDetails?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray?.lastOrNull()?.jsonObject
            ?.get("url")?.jsonPrimitive?.contentOrNull

        val builtCandidates = orderedCandidates.map { chosenAudio ->
            val durMs = baseDurMs.takeIf { it > 0L } ?: chosenAudio.approxDurationMs
            val mediaHeaders = profile.mediaHeaders(chosenAudio.url)
            ResolvedStreamResult(
                videoId = videoId,
                audioUrl = chosenAudio.url,
                audioBitrateKbps = chosenAudio.bitrateKbps,
                audioMimeType = chosenAudio.mimeType,
                audioSampleRateHz = chosenAudio.sampleRateHz,
                loudnessDb = loudnessDb,
                userAgent = mediaHeaders["User-Agent"] ?: profile.userAgent,
                streamHeaders = mediaHeaders,
                muxedVideoUrl = chosenMuxedVideo?.url,
                adaptiveVideoOnlyUrl = chosenAdaptiveVideo?.url,
                videoHeight = chosenAdaptiveVideo?.height ?: chosenMuxedVideo?.height ?: 0,
                durationMs = durMs,
                title = title,
                artist = artist,
                artworkUrl = artwork
            )
        }
        PlayerAttempt(candidates = builtCandidates)
    }.getOrElse { PlayerAttempt(failureReason = it.message) }

    private fun parseFormats(
        arr: List<kotlinx.serialization.json.JsonElement>,
        isAdaptive: Boolean,
        videoId: String,
        allowSignatureCipher: Boolean
    ): List<FormatCandidate> {
        return arr.mapNotNull { el ->
            val obj = el.jsonObject
            var url = obj["url"]?.jsonPrimitive?.contentOrNull
            if (url.isNullOrBlank() && allowSignatureCipher) {
                val cipherRaw = obj["signatureCipher"]?.jsonPrimitive?.contentOrNull
                    ?: obj["cipher"]?.jsonPrimitive?.contentOrNull
                if (!cipherRaw.isNullOrBlank()) {
                    url = decipherSignatureCipherUrl(videoId, cipherRaw)
                }
            }
            if (url.isNullOrBlank()) return@mapNotNull null
            if (allowSignatureCipher && (url.contains("&n=", ignoreCase = true) || url.contains("?n=", ignoreCase = true))) {
                url = runCatching {
                    YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, url)
                }.getOrDefault(url)
            }
            val mime = obj["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val bitrateBps = obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                ?: obj["bitrate"]?.jsonPrimitive?.intOrNull
                ?: 128_000
            val sampleRate = obj["audioSampleRate"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val height = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
            val durMs = obj["approxDurationMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            val isAudio = mime.startsWith("audio/", ignoreCase = true) || (!isAdaptive && obj.containsKey("audioSampleRate"))
            val isVideo = mime.startsWith("video/", ignoreCase = true) || height > 0
            FormatCandidate(
                url = url,
                mimeType = mime,
                bitrateKbps = (bitrateBps / 1000).coerceAtLeast(32),
                sampleRateHz = sampleRate,
                height = height,
                hasAudio = isAudio,
                hasVideo = isVideo,
                approxDurationMs = durMs
            )
        }
    }

    private fun decipherSignatureCipherUrl(videoId: String, cipherRaw: String): String? {
        return runCatching {
            val dummy = "https://example.com?$cipherRaw".toHttpUrlOrNull() ?: return@runCatching null
            val baseUrl = dummy.queryParameter("url") ?: return@runCatching null
            val sp = dummy.queryParameter("sp")?.takeIf { it.isNotBlank() } ?: "signature"
            val encSig = dummy.queryParameter("s") ?: return@runCatching baseUrl
            val plainSig = YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, encSig)
            val parsedBase = baseUrl.toHttpUrlOrNull() ?: return@runCatching null
            parsedBase.newBuilder()
                .setQueryParameter(sp, plainSig)
                .build()
                .toString()
        }.getOrNull()
    }

    private fun probeUrlReachable(
        url: String,
        headers: Map<String, String>,
        forceIpv4: Boolean = false,
        checkFullTrackBoundary: Boolean = true
    ): ProbeOutcome {
        val activeProber = if (forceIpv4) ipv4ProbeClient else probeClient
        val step1Outcome = executeProbeRange(activeProber, url, headers, "bytes=0-16383")
        if (step1Outcome != ProbeOutcome.OK) return step1Outcome
        if (!checkFullTrackBoundary) return ProbeOutcome.OK

        val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull() ?: return ProbeOutcome.OK
        if (length <= 524_288L) return ProbeOutcome.OK

        // For short tracks (512 KB .. 1.25 MiB) verify beyond chunk 0 (512 KB) to catch short-track VISIONOS 403s
        if (length <= AUTH_BOUNDARY_BYTES + FULL_VERIFY_CHUNK_BYTES) {
            val chunk2End = minOf(length - 1L, 786_431L)
            return executeProbeRange(activeProber, url, headers, "bytes=524288-$chunk2End")
        }

        // Verify a 256 KB window across the 1 MiB PO-Token enforcement wall after byte 0 succeeds.
        val boundaryRange = "bytes=$AUTH_BOUNDARY_BYTES-${AUTH_BOUNDARY_BYTES + FULL_VERIFY_CHUNK_BYTES - 1}"
        return executeProbeRange(activeProber, url, headers, boundaryRange)
    }

    private fun executeProbeRange(
        prober: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        range: String
    ): ProbeOutcome {
        return runCatching {
            val builder = Request.Builder().url(url).header("Range", range).get()
            headers.forEach { (k, v) -> builder.header(k, v) }
            prober.newCall(builder.build()).execute().use { res ->
                if (res.code !in 200..299 && res.code != 416) {
                    val host = url.toHttpUrlOrNull()?.host.orEmpty()
                    val clientTag = url.toHttpUrlOrNull()?.queryParameter("c").orEmpty()
                    val itag = url.toHttpUrlOrNull()?.queryParameter("itag").orEmpty()
                    AppLogger.w(TAG, "Probe rejected HTTP ${res.code} host=$host c=$clientTag itag=$itag range=$range")
                    return@use if (res.code == 403 || res.code == 410) ProbeOutcome.FORBIDDEN_403 else ProbeOutcome.FAILED
                }
                val ct = res.header("Content-Type").orEmpty()
                if (ct.contains("text/html", ignoreCase = true)) return@use ProbeOutcome.FAILED
                if (res.body?.source()?.request(4096L) == true) ProbeOutcome.OK else ProbeOutcome.FAILED
            }
        }.getOrDefault(ProbeOutcome.FAILED)
    }

    private fun selectAudioStreamCandidates(
        streams: List<AudioStream>,
        preference: AudioQualityPreference
    ): List<AudioStream> {
        val progressive = streams.filter {
            !it.content.isNullOrBlank() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        val valid = progressive.ifEmpty { streams.filter { !it.content.isNullOrBlank() } }
        if (valid.isEmpty()) return emptyList()

        val maxTarget = preference.targetMaxBitrateKbps
        val withinCap = valid.filter { it.averageBitrate <= maxTarget }
        val pool = withinCap.ifEmpty { valid }
        val codecRank = { stream: AudioStream ->
            val mime = stream.format?.mimeType.orEmpty()
            when {
                mime.contains("opus", ignoreCase = true) || mime.contains("webm", ignoreCase = true) -> 2
                mime.contains("mp4", ignoreCase = true) || mime.contains("m4a", ignoreCase = true) -> 1
                else -> 0
            }
        }
        val sorted = pool.sortedWith(
            compareByDescending(codecRank).thenByDescending { it.averageBitrate }
        )
        return buildList {
            sorted.firstOrNull { codecRank(it) == 2 }?.let { add(it) }
            sorted.firstOrNull { codecRank(it) == 1 }?.let { add(it) }
            sorted.filter { it !in this }.take(2).forEach { add(it) }
        }
    }

    private fun selectBestMuxedVideo(streams: List<VideoStream>): VideoStream? {
        return streams
            .filter { !it.content.isNullOrBlank() }
            .maxByOrNull { it.height }
    }

    private fun selectBestAdaptiveVideo(streams: List<VideoStream>): VideoStream? {
        val valid = streams.filter { !it.content.isNullOrBlank() }
        val capped = valid.filter { it.height in 360..1080 }
        val pool = capped.ifEmpty { valid }
        val decodable = pool.filterNot { it.format?.mimeType?.contains("av01", true) == true }.ifEmpty { pool }
        return decodable.maxWithOrNull(
            compareBy<VideoStream> { it.height }
                .thenBy { stream ->
                    if (stream.format?.mimeType?.contains("mp4", ignoreCase = true) == true) 1 else 0
                }
        )
    }

    companion object {
        private const val TAG = "YouTubeStreamResolver"
        private const val CACHE_TTL_MS = 25 * 60 * 1000L
        private const val VISITOR_TTL_MS = 6 * 60 * 60 * 1000L
        private const val CLIENT_COOLDOWN_MS = 5 * 60 * 1000L
        private const val PROBE_TIMEOUT_SECONDS = 6L
        private const val AUTH_BOUNDARY_BYTES = 1024L * 1024L
        private const val FULL_VERIFY_CHUNK_BYTES = 256L * 1024L
        private const val PROBE_READ_BYTES = 16L * 1024L

        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
        private const val TV_UA =
            "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"

        const val DEFAULT_ANDROID_VR_UA =
            "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        const val DEFAULT_IOS_UA =
            "com.google.ios.youtube/21.03.2 (iPhone16,2; U; CPU iOS 18_7_2 like Mac OS X;)"
        const val DEFAULT_ANDROID_MUSIC_UA =
            "com.google.android.apps.youtube.music/8.39.42 (Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002) gzip"
        const val DEFAULT_ANDROID_UA =
            "com.google.android.youtube/21.03.36 (Linux; U; Android 16; en_US; Pixel 9 Pro; Build/BP2A.250605.031; Cronet/133.0.6943.50) gzip"
        const val DEFAULT_VISIONOS_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"

        private val ANONYMOUS_DIRECT_CLIENTS = listOf(
            PlayerClientProfile(
                clientName = "ANDROID_VR",
                clientId = "28",
                clientVersion = "1.65.10",
                userAgent = DEFAULT_ANDROID_VR_UA,
                apiHost = "https://www.youtube.com",
                osName = "Android",
                osVersion = "12L",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                androidSdkVersion = 32
            ),
            PlayerClientProfile(
                clientName = "VISIONOS",
                clientId = "101",
                clientVersion = "1.02",
                userAgent = DEFAULT_VISIONOS_UA,
                apiHost = "https://www.youtube.com"
            ),
            PlayerClientProfile(
                clientName = "WEB_EMBEDDED_PLAYER",
                clientId = "56",
                clientVersion = "1.20260122.01.00",
                userAgent = WEB_UA,
                apiHost = "https://www.youtube.com",
                origin = "https://www.youtube.com",
                useThirdPartyEmbed = true,
                supportsSignatureCipher = true
            ),
            PlayerClientProfile(
                clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                clientId = "85",
                clientVersion = "2.0",
                userAgent = WEB_UA,
                apiHost = "https://www.youtube.com",
                origin = "https://www.youtube.com",
                useThirdPartyEmbed = true,
                supportsSignatureCipher = true
            ),
            PlayerClientProfile(
                clientName = "TVHTML5",
                clientId = "7",
                clientVersion = "7.20250923.13.00",
                userAgent = TV_UA,
                apiHost = "https://www.youtube.com",
                origin = "https://www.youtube.com",
                supportsSignatureCipher = true
            ),
            PlayerClientProfile(
                clientName = "IOS",
                clientId = "5",
                clientVersion = "21.03.2",
                userAgent = DEFAULT_IOS_UA,
                apiHost = "https://www.youtube.com",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iOS",
                osVersion = "18.7.2.22H124"
            ),
            PlayerClientProfile(
                clientName = "ANDROID",
                clientId = "3",
                clientVersion = "21.03.36",
                userAgent = DEFAULT_ANDROID_UA,
                apiHost = "https://www.youtube.com",
                osName = "Android",
                osVersion = "16",
                androidSdkVersion = 36
            )
        )

        private val AUTHENTICATED_FALLBACK_CLIENTS = listOf(
            PlayerClientProfile(
                clientName = "WEB_REMIX",
                clientId = "67",
                clientVersion = "1.20260707.12.00",
                userAgent = WEB_UA,
                apiHost = "https://music.youtube.com",
                origin = "https://music.youtube.com",
                supportsCookies = true,
                supportsSignatureCipher = true
            ),
            PlayerClientProfile(
                clientName = "ANDROID_MUSIC",
                clientId = "21",
                clientVersion = "8.39.42",
                userAgent = DEFAULT_ANDROID_MUSIC_UA,
                apiHost = "https://music.youtube.com",
                osName = "Android",
                osVersion = "15",
                androidSdkVersion = 35,
                supportsCookies = true
            )
        )

        fun buildHeadersForUrl(url: String, userAgent: String = userAgentForStreamUrl(url)): Map<String, String> =
            buildMap {
                put("User-Agent", userAgent)
                val cParam = url.toHttpUrlOrNull()?.queryParameter("c")?.uppercase(Locale.ROOT)
                if (cParam == "WEB_REMIX") {
                    put("Origin", "https://music.youtube.com")
                    put("Referer", "https://music.youtube.com/")
                } else if (cParam != null && (cParam.startsWith("WEB") || cParam.startsWith("TVHTML5"))) {
                    put("Origin", "https://www.youtube.com")
                    put("Referer", "https://www.youtube.com/")
                }
            }

        fun userAgentForStreamUrl(url: String, fallback: String = DEFAULT_IOS_UA): String {
            val clientParam = url.toHttpUrlOrNull()?.queryParameter("c")?.uppercase(Locale.ROOT)
                ?: return fallback
            return when {
                clientParam.startsWith("ANDROID_VR") -> DEFAULT_ANDROID_VR_UA
                clientParam == "ANDROID_MUSIC" -> DEFAULT_ANDROID_MUSIC_UA
                clientParam.startsWith("ANDROID") -> DEFAULT_ANDROID_UA
                clientParam.startsWith("VISIONOS") -> DEFAULT_VISIONOS_UA
                clientParam == "TVHTML5" -> TV_UA
                clientParam.startsWith("TVHTML5") -> WEB_UA
                clientParam == "WEB_REMIX" || clientParam.startsWith("WEB") -> WEB_UA
                clientParam.startsWith("IOS") -> DEFAULT_IOS_UA
                else -> fallback
            }
        }
    }
}
