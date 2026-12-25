package com.velvetaudio.player.data.remote.youtube

import com.velvetaudio.player.data.local.db.PlaylistEntity
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.local.db.VelvetDao
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.CollectionDetail
import com.velvetaudio.player.domain.model.DiscoveryItem
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.HomeSection
import com.velvetaudio.player.domain.model.MoodChip
import com.velvetaudio.player.domain.model.SearchFilter
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.domain.model.isPlaceholderArtistName
import com.velvetaudio.player.domain.model.parseDiscoverySubtitle
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class YouTubeAccountInfo(
    val name: String,
    val handle: String?,
    val avatarUrl: String?
)

data class InnertubeSyncResult(
    val playlistsSynced: Int,
    val likedSongsSynced: Int
)

private data class YtRuntimeConfig(
    val apiKey: String?,
    val clientVersion: String,
    val visitorData: String,
    val sessionIndex: String,
    val delegatedPageId: String?,
    val loggedIn: Boolean,
    val cookieHash: Int
)

class InnertubeClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Volatile
    private var preferIpv4: Boolean = false

    private val fastApiClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .build()

    private val ipv4FastApiClient: OkHttpClient by lazy {
        val ipv4Dns = object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> {
                val all = okhttp3.Dns.SYSTEM.lookup(hostname)
                val v4 = all.filterIsInstance<java.net.Inet4Address>()
                return v4.ifEmpty { all }
            }
        }
        httpClient.newBuilder()
            .dns(ipv4Dns)
            .connectionPool(okhttp3.ConnectionPool(8, 60, TimeUnit.SECONDS))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun executeWithIpv4Fallback(client: OkHttpClient, req: Request): okhttp3.Response {
        val active = if (preferIpv4) ipv4FastApiClient else client
        return try {
            active.newCall(req).execute()
        } catch (e: java.io.IOException) {
            if (!preferIpv4) {
                preferIpv4 = true
                AppLogger.w("InnertubeClient", "Switching Innertube calls to IPv4 after ${e.javaClass.simpleName}: ${e.message}")
                ipv4FastApiClient.newCall(req).execute()
            } else {
                throw e
            }
        }
    }

    private val configLock = Any()
    private val searchCacheLock = Any()
    private val searchCache = object : LinkedHashMap<String, Pair<Long, List<DiscoveryItem>>>(40, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<DiscoveryItem>>>?): Boolean =
            size > 32
    }
    private val suggestionCache = object : LinkedHashMap<String, Pair<Long, List<String>>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<String>>>?): Boolean =
            size > 40
    }
    private val mostReplayedCache = object : LinkedHashMap<String, Long>(96, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > 80
    }

    @Volatile
    private var runtimeConfig: YtRuntimeConfig? = null

    @Volatile
    private var sessionCookie: String? = null

    @Volatile
    private var languageCode: String = Locale.getDefault().language.ifBlank { "en" }

    @Volatile
    private var regionCode: String = Locale.getDefault().country.ifBlank { "US" }

    fun setSessionCookie(cookie: String?) {
        val normalized = cookie?.takeIf { it.isNotBlank() }
        if (normalized != sessionCookie) {
            sessionCookie = normalized
            runtimeConfig = null
        }
    }

    fun setLocale(language: String, region: String) {
        val cleanLang = language.trim().ifBlank { "en" }
        val cleanRegion = region.trim().uppercase().ifBlank { "US" }
        languageCode = cleanLang
        regionCode = cleanRegion
    }

    internal fun currentSessionState(): Triple<String?, String, String> =
        Triple(sessionCookie, languageCode, regionCode)

    internal fun computeSapisidHeader(cookieHeader: String, origin: String = "https://music.youtube.com"): String? =
        buildSapisidAuthHeader(cookieHeader, origin)

    suspend fun fetchAccountInfo(): Result<YouTubeAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            runtimeConfig = null
            val config = ensureRuntimeConfig(forceRefresh = true)
            val payload = buildJsonObject {
                put("context", buildClientContext(config))
            }
            val root = postInnertube("account/account_menu", payload, config)
            val header = collectNodes(root, "activeAccountHeaderRenderer").firstOrNull()
                ?: throw IllegalStateException("Could not verify YouTube Music session")
            val name = header["accountName"]?.extractRunsText() ?: "YouTube Music User"
            val handle = header["channelHandle"]?.extractRunsText()
                ?: header["email"]?.extractRunsText()
            val avatar = header["accountPhoto"]?.jsonObject?.get("thumbnails")?.jsonArray
                ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            YouTubeAccountInfo(name = name, handle = handle, avatarUrl = avatar)
        }
    }

    suspend fun getHomeSections(): Result<List<HomeSection>> = withContext(Dispatchers.IO) {
        runCatching {
            val config = ensureRuntimeConfig(forceRefresh = !sessionCookie.isNullOrBlank() && runtimeConfig?.loggedIn != true)
            val root = postInnertube("browse", buildBrowsePayload("FEmusic_home", config = config), config)
            val sections = parseBrowseSections(root).toMutableList()

            // Follow first home continuation once for richer personalized shelves
            val continuation = extractContinuationToken(root)
            if (!continuation.isNullOrBlank() && sections.size < 4) {
                val contRoot = postInnertube(
                    endpoint = "browse",
                    body = buildJsonObject { put("context", buildClientContext(config)) },
                    configOverride = config,
                    queryParams = mapOf("continuation" to continuation, "type" to "next")
                )
                sections += parseBrowseSections(contRoot)
            }

            if (sections.isNotEmpty()) sections.distinctBy { it.title } else buildExploreFallback()
        }
    }

    suspend fun getExploreSections(): Result<Pair<List<MoodChip>, List<HomeSection>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val config = ensureRuntimeConfig()
                coroutineScope {
                    val exploreDeferred = async {
                        postInnertube("browse", buildBrowsePayload("FEmusic_explore", config = config), config)
                    }
                    val moodsDeferred = async {
                        runCatching {
                            postInnertube("browse", buildBrowsePayload("FEmusic_moods_and_genres", config = config), config)
                        }.getOrNull()
                    }
                    val root = exploreDeferred.await()
                    val moodsRoot = moodsDeferred.await()
                    val sections = parseBrowseSections(root)
                    val liveMoods = buildList {
                        moodsRoot?.let { addAll(parseMoodChips(it)) }
                        addAll(parseMoodChips(root))
                    }.distinctBy { it.title.lowercase(Locale.ROOT) }
                    val moods = liveMoods.ifEmpty { curatedMoodChipsFallback() }.take(20)
                    AppLogger.d("InnertubeClient", "explore sections=${sections.size} moods=${moods.size} live=${liveMoods.size}")
                    moods to sections
                }
            }
        }

    suspend fun getUserLibraryPlaylists(): Result<List<DiscoveryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val config = ensureRuntimeConfig(forceRefresh = !sessionCookie.isNullOrBlank() && runtimeConfig?.loggedIn != true)
            val collected = mutableListOf<DiscoveryItem>()

            // Query primary YT Music playlists browse endpoint + fallback library landing
            for (browseEndpoint in listOf("FEmusic_liked_playlists", "FEmusic_library_landing")) {
                val root = runCatching {
                    postInnertube("browse", buildBrowsePayload(browseEndpoint, config = config), config)
                }.getOrNull() ?: continue

                extractPlaylistItemsFromTree(root, collected)

                val continuation = extractContinuationToken(root)
                if (!continuation.isNullOrBlank()) {
                    val nextRoot = runCatching {
                        postInnertube(
                            endpoint = "browse",
                            body = buildJsonObject { put("context", buildClientContext(config)) },
                            configOverride = config,
                            queryParams = mapOf("continuation" to continuation, "type" to "next")
                        )
                    }.getOrNull()
                    if (nextRoot != null) {
                        extractPlaylistItemsFromTree(nextRoot, collected)
                    }
                }
            }

            collected
                .filter { item ->
                    val bid = item.browseId.orEmpty()
                    bid.isNotBlank() &&
                        bid != "FEmusic_liked_videos" &&
                        bid != "VLSE" &&
                        bid != "SE"
                }
                .distinctBy { it.browseId ?: it.playlistId ?: it.id }
        }
    }

    suspend fun getUserLikedTracks(): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val tracks = mutableListOf<Track>()
            val config = ensureRuntimeConfig(forceRefresh = !sessionCookie.isNullOrBlank() && runtimeConfig?.loggedIn != true)
            val firstRoot = postInnertube(
                "browse",
                buildBrowsePayload("FEmusic_liked_videos", config = config),
                config
            )
            tracks += parseCollectionDetail("FEmusic_liked_videos", firstRoot).tracks

            val continuation = extractContinuationToken(firstRoot)
            if (!continuation.isNullOrBlank()) {
                val nextRoot = runCatching {
                    postInnertube(
                        endpoint = "browse",
                        body = buildJsonObject { put("context", buildClientContext(config)) },
                        configOverride = config,
                        queryParams = mapOf("continuation" to continuation, "type" to "next")
                    )
                }.getOrNull()
                if (nextRoot != null) {
                    tracks += parseCollectionDetail("FEmusic_liked_videos", nextRoot).tracks
                }
            }
            tracks.distinctBy { it.id }
        }
    }

    suspend fun syncYouTubeLibrary(dao: VelvetDao): Result<InnertubeSyncResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (sessionCookie.isNullOrBlank()) {
                    throw IllegalStateException("YouTube Music account is not connected")
                }

                // Always refresh ytcfg before syncing user library so cookies/pageId are fresh
                ensureRuntimeConfig(forceRefresh = true)

                var likedSynced = 0
                val likedTracks = getUserLikedTracks().getOrDefault(emptyList())
                val now = System.currentTimeMillis()
                likedTracks.forEach { track ->
                    val existing = dao.getSongById(track.id)
                    if (existing == null) {
                        dao.upsertSong(
                            SongEntity.fromDomain(
                                track.copy(isLiked = true),
                                likedAt = now
                            )
                        )
                    } else {
                        if (isPlaceholderArtistName(existing.artist) && !isPlaceholderArtistName(track.artist)) {
                            dao.upsertSong(
                                SongEntity.fromDomain(
                                    track.copy(
                                        downloadedPath = existing.downloadedPath,
                                        isLiked = true
                                    ),
                                    playCount = existing.playCount,
                                    lastPlayedAt = existing.lastPlayedAt,
                                    likedAt = existing.likedAt ?: now
                                )
                            )
                        } else if (!existing.isLiked) {
                            dao.updateLiked(track.id, true, now)
                        }
                    }
                    likedSynced += 1
                }

                var playlistsSynced = 0
                val ytPlaylists = getUserLibraryPlaylists().getOrDefault(emptyList())
                ytPlaylists.take(35).forEach { playlistItem ->
                    val rawBrowseId = playlistItem.browseId
                        ?: playlistItem.playlistId?.let { if (it.startsWith("VL")) it else "VL$it" }
                        ?: return@forEach
                    val detail = getCollectionDetail(rawBrowseId).getOrNull() ?: return@forEach
                    if (detail.tracks.isEmpty()) return@forEach

                    val normalizedBrowseId = detail.browseId
                    val resolvedTitle = detail.title
                        .takeIf { it != "Collection" && it.isNotBlank() }
                        ?: playlistItem.title
                    val resolvedArtwork = detail.artworkUrl ?: playlistItem.artworkUrl

                    val existingPlaylist = dao.getPlaylistByYtBrowseId(normalizedBrowseId)
                    val playlistId = if (existingPlaylist != null) {
                        dao.updatePlaylistSyncedMeta(
                            playlistId = existingPlaylist.id,
                            name = resolvedTitle,
                            coverUri = resolvedArtwork,
                            updatedAt = now
                        )
                        dao.clearPlaylistSongs(existingPlaylist.id)
                        existingPlaylist.id
                    } else {
                        dao.insertPlaylist(
                            PlaylistEntity(
                                name = resolvedTitle,
                                description = "Synced from YouTube Music",
                                customCoverUri = resolvedArtwork,
                                ytBrowseId = normalizedBrowseId,
                                createdAt = now,
                                updatedAt = now
                            )
                        )
                    }

                    detail.tracks.forEach { track ->
                        dao.addTrackToPlaylist(playlistId, SongEntity.fromDomain(track))
                    }
                    playlistsSynced += 1
                }

                InnertubeSyncResult(
                    playlistsSynced = playlistsSynced,
                    likedSongsSynced = likedSynced
                )
            }
        }

    suspend fun search(
        query: String,
        filter: SearchFilter,
        hideExplicit: Boolean = false
    ): Result<List<DiscoveryItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanQuery = query.trim()
                val cacheKey = "${filter.name}|$hideExplicit|${cleanQuery.lowercase(Locale.ROOT)}"
                val now = System.currentTimeMillis()
                synchronized(searchCacheLock) {
                    searchCache[cacheKey]?.let { (ts, items) ->
                        if (now - ts <= SEARCH_CACHE_TTL_MS) return@runCatching items
                    }
                }

                val config = runtimeConfig ?: if (sessionCookie.isNullOrBlank()) {
                    defaultUnauthConfig()
                } else {
                    ensureRuntimeConfig()
                }
                val payload = buildJsonObject {
                    put("context", buildClientContext(config))
                    put("query", cleanQuery)
                    filter.innertubeParams?.let { encoded ->
                        put("params", URLDecoder.decode(encoded, "UTF-8"))
                    }
                }
                val root = postInnertube("search", payload, config, clientOverride = fastApiClient)
                val parsed = parseSearchResults(root, filter)
                    .filterNot { hideExplicit && it.isExplicit }
                if (parsed.isNotEmpty()) {
                    synchronized(searchCacheLock) {
                        searchCache[cacheKey] = System.currentTimeMillis() to parsed
                    }
                }
                AppLogger.d("InnertubeClient", "search(q='$cleanQuery', filter=$filter) -> ${parsed.size} items")
                parsed
            }
        }

    suspend fun getSearchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()
        val cacheKey = cleanQuery.lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        synchronized(searchCacheLock) {
            suggestionCache[cacheKey]?.let { (ts, items) ->
                if (now - ts <= SEARCH_CACHE_TTL_MS) return@withContext items
            }
        }
        runCatching {
            val config = runtimeConfig ?: if (sessionCookie.isNullOrBlank()) {
                defaultUnauthConfig()
            } else {
                ensureRuntimeConfig()
            }
            val payload = buildJsonObject {
                put("context", buildClientContext(config))
                put("input", cleanQuery)
            }
            val root = postInnertube("music/get_search_suggestions", payload, config, clientOverride = fastApiClient)
            val suggestions = mutableListOf<String>()
            val contents = root["contents"]?.jsonArray ?: return@runCatching emptyList()
            contents.forEach { sectionObj ->
                val shelf = sectionObj.jsonObject["searchSuggestionsSectionRenderer"]?.jsonObject
                shelf?.get("contents")?.jsonArray?.forEach { entry ->
                    val renderer = entry.jsonObject["searchSuggestionRenderer"]?.jsonObject
                    val text = renderer?.get("suggestion")?.extractRunsText()
                    if (!text.isNullOrBlank()) suggestions += text
                }
            }
            val resolved = suggestions.distinct().take(8)
            if (resolved.isNotEmpty()) {
                synchronized(searchCacheLock) {
                    suggestionCache[cacheKey] = System.currentTimeMillis() to resolved
                }
            }
            AppLogger.d("InnertubeClient", "suggestions(q='$cleanQuery') -> ${resolved.size}")
            resolved
        }.getOrDefault(emptyList())
    }

    suspend fun getMostReplayedPeakMs(videoId: String, durationMs: Long = 0L): Long? = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return@withContext null
        synchronized(searchCacheLock) {
            mostReplayedCache[cleanId]?.let { cached ->
                return@withContext if (cached >= 0L) cached else null
            }
        }

        val peakMs = runCatching {
            val config = runtimeConfig ?: defaultUnauthConfig()
            val payload = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", WEB_MAIN_VERSION)
                        put("hl", languageCode)
                        put("gl", regionCode)
                        put("visitorData", config.visitorData)
                    }
                }
                put("videoId", cleanId)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/next?prettyPrint=false")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Content-Type", "application/json")
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/watch?v=$cleanId")
                .header("User-Agent", WEB_USER_AGENT)
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", WEB_MAIN_VERSION)
                .build()
            fastApiClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val raw = res.body?.string().orEmpty()
                if (!raw.contains("HEATMAP", ignoreCase = true) && !raw.contains("heatMarker", ignoreCase = true)) {
                    return@use null
                }
                val root = json.parseToJsonElement(raw).jsonObject
                BestPartAnalyzer.extractMostReplayedPeakMs(root, durationMs)
            }
        }.getOrNull()

        synchronized(searchCacheLock) {
            mostReplayedCache[cleanId] = peakMs ?: -1L
        }
        peakMs
    }

    suspend fun getCollectionDetail(browseId: String, params: String? = null): Result<CollectionDetail> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (browseId.startsWith(MOOD_PREFIX)) {
                    return@runCatching loadMoodCollectionDetail(browseId)
                }
                if (browseId.startsWith(SESSION_PREFIX)) {
                    return@runCatching loadSessionCollectionDetail(browseId)
                }
                val targetBrowseId = normalizeBrowseId(browseId)
                val config = ensureRuntimeConfig()
                val root = postInnertube("browse", buildBrowsePayload(targetBrowseId, params, config), config)
                val initial = parseCollectionDetail(targetBrowseId, root)

                val expandedTracks = LinkedHashMap<String, Track>()
                initial.tracks.forEach { t ->
                    val fixedArtist = if (targetBrowseId.startsWith("UC") && isPlaceholderArtistName(t.artist)) {
                        initial.title
                    } else {
                        t.artist
                    }
                    expandedTracks[t.id] = t.copy(artist = fixedArtist)
                }

                // Follow browse continuations on playlists/albums so large lists aren't truncated
                followCollectionContinuations(
                    firstRoot = root,
                    browseId = targetBrowseId,
                    fallbackArtist = if (targetBrowseId.startsWith("UC")) initial.title else null,
                    albumTitle = if (targetBrowseId.startsWith("MPRE") || targetBrowseId.startsWith("OLAK")) initial.title else null,
                    fallbackArt = initial.artworkUrl,
                    config = config,
                    maxPages = 2,
                    out = expandedTracks
                )

                if (targetBrowseId.startsWith("UC")) {
                    // 1. Expand Artist "Songs" Show-all browse endpoint (VLOLAK... / MPAD...)
                    val songEndpoints = extractArtistSongsEndpoints(root)
                    for ((epBrowseId, epParams) in songEndpoints) {
                        val songsRoot = runCatching {
                            postInnertube("browse", buildBrowsePayload(epBrowseId, epParams, config), config)
                        }.getOrNull() ?: continue
                        val songsPage = parseCollectionDetail(epBrowseId, songsRoot)
                        songsPage.tracks.forEach { t ->
                            val cleanArtist = if (isPlaceholderArtistName(t.artist)) initial.title else t.artist
                            expandedTracks.putIfAbsent(
                                t.id,
                                t.copy(
                                    artist = cleanArtist,
                                    artworkUrl = t.artworkUrl ?: initial.artworkUrl
                                )
                            )
                        }
                        followCollectionContinuations(
                            firstRoot = songsRoot,
                            browseId = epBrowseId,
                            fallbackArtist = initial.title,
                            albumTitle = null,
                            fallbackArt = initial.artworkUrl,
                            config = config,
                            maxPages = 3,
                            out = expandedTracks
                        )
                        if (expandedTracks.size >= 40) break
                    }

                    // 2. Include direct playable two-row song/single items visible on artist page
                    collectNodes(root, "musicTwoRowItemRenderer").forEach { rowObj ->
                        val item = parseTwoRowItem(rowObj) ?: return@forEach
                        val vid = item.videoId ?: return@forEach
                        val t = item.toTrack()
                        val cleanArtist = if (isPlaceholderArtistName(t.artist)) initial.title else t.artist
                        expandedTracks.putIfAbsent(
                            vid,
                            t.copy(artist = cleanArtist, artworkUrl = t.artworkUrl ?: initial.artworkUrl)
                        )
                    }

                    // 3. Ensure a rich catalogue even for newer/smaller artists via targeted song search
                    if (expandedTracks.size < 25 && initial.title.isNotBlank() && initial.title != "Collection") {
                        val normArtist = initial.title.lowercase(Locale.ROOT)
                        val searched = search(initial.title, SearchFilter.SONGS, hideExplicit = false)
                            .getOrDefault(emptyList())
                        searched.forEach { item ->
                            val vid = item.videoId ?: return@forEach
                            val t = item.toTrack()
                            if (t.artist.lowercase(Locale.ROOT).contains(normArtist) ||
                                normArtist.contains(t.artist.lowercase(Locale.ROOT)) ||
                                item.artistId == targetBrowseId
                            ) {
                                expandedTracks.putIfAbsent(
                                    vid,
                                    t.copy(
                                        artist = if (isPlaceholderArtistName(t.artist)) initial.title else t.artist,
                                        artworkUrl = t.artworkUrl ?: initial.artworkUrl
                                    )
                                )
                            }
                        }
                    }
                }

                initial.copy(
                    artworkUrl = initial.artworkUrl ?: expandedTracks.values.firstOrNull()?.artworkUrl,
                    tracks = expandedTracks.values.toList()
                )
            }
        }

    private suspend fun loadMoodCollectionDetail(encodedToken: String): CollectionDetail {
        val parts = encodedToken.split("|")
        val moodTitle = decodeTokenPart(parts.getOrNull(1)).ifBlank { "Mood Mix" }
        val targetBrowseId = decodeTokenPart(parts.getOrNull(2))
        val targetParams = decodeTokenPart(parts.getOrNull(3)).ifBlank { null }

        val expandedTracks = LinkedHashMap<String, Track>()
        var headerArt: String? = null

        if (targetBrowseId.isNotBlank() && !targetBrowseId.startsWith("curated_")) {
            val config = ensureRuntimeConfig()
            val root = runCatching {
                postInnertube("browse", buildBrowsePayload(targetBrowseId, targetParams, config), config)
            }.getOrNull()

            if (root != null) {
                val parsed = parseCollectionDetail(targetBrowseId, root)
                headerArt = parsed.artworkUrl
                parsed.tracks.forEach { expandedTracks[it.id] = it }

                if (expandedTracks.size < 10) {
                    val linkedPlaylists = collectNodes(root, "musicTwoRowItemRenderer")
                        .mapNotNull { parseTwoRowItem(it) }
                        .mapNotNull { item ->
                            val bid = item.browseId ?: item.playlistId?.let { if (it.startsWith("VL")) it else "VL$it" }
                            bid?.takeIf { it.startsWith("VL") || it.startsWith("OLAK") || it.startsWith("RD") }
                        }
                        .distinct()
                        .take(2)
                    for (plBrowseId in linkedPlaylists) {
                        val subDetail = getCollectionDetail(plBrowseId).getOrNull() ?: continue
                        if (headerArt == null) headerArt = subDetail.artworkUrl
                        subDetail.tracks.forEach { expandedTracks.putIfAbsent(it.id, it) }
                        if (expandedTracks.size >= 25) break
                    }
                }
            }
        }

        if (expandedTracks.size < 12) {
            val moodQuery = when (moodTitle.lowercase(Locale.ROOT)) {
                "relax", "chill" -> "chill acoustic relax songs"
                "feeling blue", "sad" -> "sad emotional acoustic songs"
                "energy" -> "upbeat pop dance hits"
                "focus" -> "instrumental lo-fi focus beats"
                "workout" -> "high energy workout music hits"
                "romance" -> "romantic love songs acoustic"
                "party" -> "party dance floor hits"
                "sleep" -> "calm ambient sleep piano"
                else -> "$moodTitle mood music songs"
            }
            val found = search(moodQuery, SearchFilter.SONGS, hideExplicit = false).getOrDefault(emptyList())
            found.forEach { item ->
                if (!item.videoId.isNullOrBlank()) {
                    expandedTracks.putIfAbsent(item.id, item.toTrack())
                }
            }
        }

        val tracks = expandedTracks.values.toList()
        return CollectionDetail(
            browseId = encodedToken,
            title = moodTitle,
            subtitle = "YouTube Music · Mood Mix",
            artworkUrl = headerArt ?: tracks.firstOrNull()?.artworkUrl,
            type = DiscoveryItemType.PLAYLIST,
            tracks = tracks
        )
    }

    private suspend fun loadSessionCollectionDetail(encodedToken: String): CollectionDetail {
        val parts = encodedToken.split("|")
        val title = decodeTokenPart(parts.getOrNull(1)).ifBlank { "Session Mix" }
        val subtitle = decodeTokenPart(parts.getOrNull(2)).ifBlank { "Curated for this moment" }
        val query = decodeTokenPart(parts.getOrNull(3)).ifBlank { "$title music hits" }

        val tracks = LinkedHashMap<String, Track>()
        val songResults = search(query, SearchFilter.SONGS, hideExplicit = false).getOrDefault(emptyList())
        songResults.forEach { item ->
            if (!item.videoId.isNullOrBlank()) {
                tracks.putIfAbsent(item.id, item.toTrack())
            }
        }
        if (tracks.size < 12) {
            val playlistItem = search(query, SearchFilter.PLAYLISTS, hideExplicit = false)
                .getOrDefault(emptyList())
                .firstOrNull { !it.browseId.isNullOrBlank() || !it.playlistId.isNullOrBlank() }
            val plId = playlistItem?.browseId ?: playlistItem?.playlistId
            if (!plId.isNullOrBlank()) {
                getCollectionDetail(plId).getOrNull()?.tracks?.forEach { tracks.putIfAbsent(it.id, it) }
            }
        }
        val list = tracks.values.toList()
        return CollectionDetail(
            browseId = encodedToken,
            title = title,
            subtitle = subtitle,
            artworkUrl = list.firstOrNull()?.artworkUrl,
            type = DiscoveryItemType.PLAYLIST,
            tracks = list
        )
    }

    suspend fun fetchTrackMetadata(videoId: String): Pair<String, String?>? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        runCatching {
            val config = ensureRuntimeConfig()
            val payload = buildJsonObject {
                put("context", buildClientContext(config))
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
            }
            val root = postInnertube("next", payload, config)
            val panelTracks = mutableListOf<Pair<Track, Boolean>>()
            extractWatchQueueTracks(root, preferVideos = false, out = panelTracks)
            val matched = panelTracks.firstOrNull { it.first.id == videoId }?.first
                ?: panelTracks.firstOrNull()?.first
            matched?.takeIf { !isPlaceholderArtistName(it.artist) }?.let { it.artist to it.artistId }
        }.getOrNull()
    }

    private fun extractArtistSongsEndpoints(root: JsonObject): List<Pair<String, String?>> {
        val out = ArrayList<Pair<String, String?>>()
        val seen = HashSet<String>()
        fun addEp(ep: JsonObject?) {
            val bid = ep?.get("browseId")?.jsonPrimitive?.contentOrNull ?: return
            val params = ep["params"]?.jsonPrimitive?.contentOrNull
            if ((bid.startsWith("VL") || bid.startsWith("MPAD")) && seen.add("$bid|$params")) {
                out.add(bid to params)
            }
        }
        collectNodes(root, "musicShelfRenderer").forEach { shelf ->
            addEp(shelf["bottomEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject)
            val titleRuns = shelf["title"]?.jsonObject?.get("runs")?.jsonArray
            titleRuns?.forEach { r ->
                addEp(r.jsonObject["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject)
            }
        }
        if (out.isEmpty()) {
            collectNodes(root, "browseEndpoint").forEach { ep -> addEp(ep) }
        }
        return out
    }

    private fun followCollectionContinuations(
        firstRoot: JsonObject,
        browseId: String,
        fallbackArtist: String?,
        albumTitle: String?,
        fallbackArt: String?,
        config: YtRuntimeConfig,
        maxPages: Int,
        out: LinkedHashMap<String, Track>
    ) {
        var token = extractContinuationToken(firstRoot)
        var page = 0
        while (!token.isNullOrBlank() && page < maxPages) {
            page += 1
            val nextRoot = runCatching {
                postInnertube(
                    endpoint = "browse",
                    body = buildJsonObject { put("context", buildClientContext(config)) },
                    configOverride = config,
                    queryParams = mapOf("continuation" to token!!, "type" to "next")
                )
            }.getOrNull() ?: break
            val parsed = parseCollectionDetail(browseId, nextRoot)
            if (parsed.tracks.isEmpty()) break
            parsed.tracks.forEach { t ->
                val cleanArtist = if (fallbackArtist != null && isPlaceholderArtistName(t.artist)) {
                    fallbackArtist
                } else {
                    t.artist
                }
                out.putIfAbsent(
                    t.id,
                    t.copy(
                        artist = cleanArtist,
                        album = albumTitle ?: t.album,
                        artworkUrl = t.artworkUrl ?: fallbackArt
                    )
                )
            }
            val nextToken = extractContinuationToken(nextRoot)
            if (nextToken == token) break
            token = nextToken
        }
    }

    /**
     * Curated YouTube Music "Up Next" recommendation engine:
     * 1. Queries /next with RDAMVM<videoId> + persistent playlist panel + automix tuner.
     * 2. Resolves `playlistPanelVideoWrapperRenderer` audio (ATV) vs video counterparts.
     * 3. Follows `automixPlaylistVideoRenderer` continuations and related artist fallback.
     * 4. Applies recording-level deduplication (normalized title + overlapping artists)
     *    and per-artist caps (`SEED_ARTIST_LIMIT = 4`, `PER_ARTIST_LIMIT = 2`) for balanced discovery.
     */
    suspend fun getUpNextRadio(
        videoId: String,
        seedTitle: String = "",
        seedArtist: String = "",
        recentlyPlayedIds: Set<String> = emptySet(),
        hideExplicit: Boolean = false,
        preferVideos: Boolean = false,
        preferMusicOnly: Boolean = false
    ): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val config = ensureRuntimeConfig()
            val candidates = mutableListOf<Pair<Track, Boolean>>() // Track + isVideoCut

            val root = fetchNextRadioRoot(
                config = config,
                videoId = videoId,
                playlistId = "RDAMVM$videoId",
                preferVideos = preferVideos
            )
            extractWatchQueueTracks(root, preferVideos = preferVideos, out = candidates)

            // Follow radio continuation token if initial panel returned only a few items
            if (candidates.size < 14) {
                val nextCont = collectNodes(root, "nextRadioContinuationData")
                    .firstOrNull()
                    ?.get("continuation")?.jsonPrimitive?.contentOrNull
                if (!nextCont.isNullOrBlank()) {
                    val contRoot = runCatching {
                        val payload = buildJsonObject {
                            put("context", buildClientContext(config))
                            put("continuation", nextCont)
                        }
                        postInnertube("next", payload, config)
                    }.getOrNull()
                    if (contRoot != null) {
                        extractWatchQueueTracks(contRoot, preferVideos = preferVideos, out = candidates)
                    }
                }
            }

            if (candidates.size < 8) {
                val automixEndpoint = collectNodes(root, "automixPlaylistVideoRenderer")
                    .firstOrNull()
                    ?.get("navigationEndpoint")?.jsonObject
                    ?.get("watchPlaylistEndpoint")?.jsonObject
                val automixPlaylistId = automixEndpoint?.get("playlistId")?.jsonPrimitive?.contentOrNull
                val automixParams = automixEndpoint?.get("params")?.jsonPrimitive?.contentOrNull
                if (!automixPlaylistId.isNullOrBlank()) {
                    val automixRoot = runCatching {
                        fetchNextRadioRoot(
                            config = config,
                            videoId = null,
                            playlistId = automixPlaylistId,
                            params = automixParams,
                            preferVideos = preferVideos
                        )
                    }.getOrNull()
                    if (automixRoot != null) {
                        extractWatchQueueTracks(automixRoot, preferVideos = preferVideos, out = candidates)
                    }
                }
            }

            // Enrich with YouTube Music's "Related" tab (MPTRt_...) just like full Radio Mixes
            if (candidates.count { it.first.id != videoId && it.first.id !in recentlyPlayedIds } < 10) {
                val relatedBrowseId = collectNodes(root, "tabRenderer")
                    .mapNotNull { tab ->
                        tab["endpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject
                            ?.get("browseId")?.jsonPrimitive?.contentOrNull
                    }
                    .firstOrNull { id -> id.startsWith("MPTR") || id.contains("related", ignoreCase = true) }
                if (!relatedBrowseId.isNullOrBlank()) {
                    val relatedRoot = runCatching {
                        postInnertube("browse", buildBrowsePayload(relatedBrowseId, null, config), config)
                    }.getOrNull()
                    if (relatedRoot != null) {
                        extractWatchQueueTracks(relatedRoot, preferVideos = preferVideos, out = candidates)
                    }
                }
            }

            if (candidates.count { it.first.id != videoId && it.first.id !in recentlyPlayedIds } < 6 && seedArtist.isNotBlank()) {
                val primaryArtist = seedArtist.split(",", "&", "•", "feat.").firstOrNull()?.trim().orEmpty()
                if (primaryArtist.isNotBlank()) {
                    val related = search(primaryArtist, SearchFilter.SONGS, hideExplicit)
                        .getOrDefault(emptyList())
                        .mapNotNull { item ->
                            item.videoId?.let { item.toTrack() to (item.type == DiscoveryItemType.VIDEO) }
                        }
                    candidates += related
                }
            }

            // Prefer studio/audio cuts when preferMusicOnly is enabled or outside Music Video stations
            val audioPool = candidates.filterNot { it.second }.map { it.first }
            val videoPool = candidates.filter { it.second }.map { it.first }
            val selectedPool = when {
                preferVideos && !preferMusicOnly && videoPool.size >= 3 -> videoPool
                preferVideos && !preferMusicOnly -> candidates.map { it.first }
                preferMusicOnly -> audioPool
                    .filterNot { isVideoUploadNoise(it.title) }
                    .ifEmpty { audioPool }
                    .ifEmpty { candidates.filterNot { isVideoUploadNoise(it.first.title) }.map { it.first } }
                    .ifEmpty { candidates.map { it.first } }
                else -> audioPool.ifEmpty { candidates.map { it.first } }
            }

            rankAndSpreadRadioQueue(
                seedVideoId = videoId,
                seedTitle = seedTitle,
                seedArtist = seedArtist,
                candidates = selectedPool,
                recentlyPlayedIds = recentlyPlayedIds,
                hideExplicit = hideExplicit
            )
        }.getOrDefault(emptyList())
    }

    private fun isVideoUploadNoise(title: String): Boolean {
        val lower = title.lowercase(Locale.ROOT)
        return (lower.contains("official video") ||
            lower.contains("music video") ||
            lower.contains("lyric video") ||
            lower.contains("live at") ||
            lower.contains("concert") ||
            lower.contains("teaser") ||
            lower.contains("trailer")) && !lower.contains("audio")
    }

    private fun fetchNextRadioRoot(
        config: YtRuntimeConfig,
        videoId: String?,
        playlistId: String,
        params: String? = null,
        preferVideos: Boolean = false
    ): JsonObject {
        val payload = buildJsonObject {
            put("context", buildClientContext(config))
            if (!videoId.isNullOrBlank()) put("videoId", videoId)
            put("playlistId", playlistId)
            if (!params.isNullOrBlank()) put("params", params)
            put("isAudioOnly", !preferVideos)
            put("enablePersistentPlaylistPanel", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
            putJsonObject("watchEndpointMusicSupportedConfigs") {
                putJsonObject("watchEndpointMusicConfig") {
                    put("hasPersistentPlaylistPanel", true)
                    put("musicVideoType", if (preferVideos) "MUSIC_VIDEO_TYPE_OMV" else "MUSIC_VIDEO_TYPE_ATV")
                }
            }
        }
        return postInnertube("next", payload, config)
    }

    private fun extractWatchQueueTracks(
        root: JsonObject,
        preferVideos: Boolean,
        out: MutableList<Pair<Track, Boolean>>
    ) {
        val replacements = HashMap<String, JsonObject>()
        val droppedIds = HashSet<String>()

        collectNodes(root, "playlistPanelVideoWrapperRenderer").forEach { wrapper ->
            val primary = wrapper["primaryRenderer"]?.jsonObject?.get("playlistPanelVideoRenderer")?.jsonObject
                ?: return@forEach
            val counterparts = wrapper["counterpart"]?.jsonArray.orEmpty().mapNotNull {
                it.jsonObject["counterpartRenderer"]?.jsonObject?.get("playlistPanelVideoRenderer")?.jsonObject
            }
            val halves = listOf(primary) + counterparts
            val preferred = halves.firstOrNull {
                val mvType = it.extractMusicVideoType()
                if (preferVideos) mvType != "MUSIC_VIDEO_TYPE_ATV" else mvType == "MUSIC_VIDEO_TYPE_ATV"
            } ?: return@forEach
            val primaryId = primary["videoId"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            replacements[primaryId] = preferred
            halves.filter { it !== primary }
                .mapNotNullTo(droppedIds) { it["videoId"]?.jsonPrimitive?.contentOrNull }
        }

        collectNodes(root, "playlistPanelVideoRenderer").forEach { rawNode ->
            val rawId = rawNode["videoId"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            if (rawId in droppedIds) return@forEach
            val node = replacements[rawId] ?: rawNode
            parsePlaylistPanelVideoWithType(node)?.let { out += it }
        }
        collectNodes(root, "musicResponsiveListItemRenderer").forEach { node ->
            parseResponsiveItem(node)?.takeIf { !it.videoId.isNullOrBlank() }?.let {
                out += it.toTrack() to (it.type == DiscoveryItemType.VIDEO)
            }
        }
    }

    internal fun rankAndSpreadRadioQueue(
        seedVideoId: String,
        seedTitle: String,
        seedArtist: String,
        candidates: List<Track>,
        recentlyPlayedIds: Set<String>,
        hideExplicit: Boolean
    ): List<Track> {
        val seedCleanTitle = normalizeSongKey(seedTitle)
        val seedArtists = artistTokenSet(seedArtist)
        val seedAllowsNoise = listOf("karaoke", "sped up", "nightcore", "8d", "slowed", "instrumental")
            .any { seedTitle.lowercase(Locale.ROOT).contains(it) }
        val noiseKeywords = listOf("karaoke", "type beat", "ringtone", "8d audio", "sped up", "nightcore", "8-bit")

        val takenTracks = mutableListOf<Track>()
        if (seedVideoId.isNotBlank()) {
            takenTracks += Track(id = seedVideoId, title = seedTitle, artist = seedArtist)
        }
        val seenIds = HashSet<String>().apply {
            add(seedVideoId)
            addAll(recentlyPlayedIds)
        }
        val seenTitleKeys = HashSet<String>().apply {
            if (seedCleanTitle.isNotBlank()) add(seedCleanTitle)
        }
        val perArtistCount = HashMap<String, Int>()

        val deduped = candidates.filter { track ->
            if (!seenIds.add(track.id)) return@filter false
            if (hideExplicit && track.isExplicit) return@filter false
            val lowerTitle = track.title.lowercase(Locale.ROOT)
            if (!seedAllowsNoise && noiseKeywords.any { lowerTitle.contains(it) }) return@filter false
            val key = normalizeSongKey(track.title)
            if (key.isNotBlank() && !seenTitleKeys.add(key)) {
                // Only block if same recording / overlapping artist
                val overlap = takenTracks.any { existing ->
                    normalizeSongKey(existing.title) == key &&
                        (artistTokenSet(existing.artist).isEmpty() ||
                            artistTokenSet(track.artist).isEmpty() ||
                            artistTokenSet(existing.artist).any { it in artistTokenSet(track.artist) })
                }
                if (overlap) return@filter false
            }

            val candArtists = artistTokenSet(track.artist)
            val artistBucket = candArtists.minOrNull()
            if (artistBucket != null) {
                val cap = if (candArtists.any { it in seedArtists }) 4 else 2
                val used = perArtistCount[artistBucket] ?: 0
                if (used >= cap) return@filter false
                perArtistCount[artistBucket] = used + 1
            }

            takenTracks += track
            true
        }

        // Balance adjacent transitions so consecutive songs vary artists cleanly
        val ordered = mutableListOf<Track>()
        val remaining = deduped.toMutableList()
        var lastArtist = seedArtists.firstOrNull().orEmpty()
        var sameArtistStreak = if (lastArtist.isNotBlank()) 1 else 0

        while (remaining.isNotEmpty() && ordered.size < 22) {
            val pickIndex = remaining.indexOfFirst { track ->
                val artistKey = artistTokenSet(track.artist).firstOrNull().orEmpty()
                artistKey != lastArtist || sameArtistStreak < 1
            }.let { if (it >= 0) it else 0 }

            val chosen = remaining.removeAt(pickIndex)
            ordered += chosen
            val chosenArtist = artistTokenSet(chosen.artist).firstOrNull().orEmpty()
            if (chosenArtist == lastArtist) {
                sameArtistStreak += 1
            } else {
                lastArtist = chosenArtist
                sameArtistStreak = 0
            }
        }
        return ordered
    }

    private fun artistTokenSet(raw: String): Set<String> = raw.lowercase(Locale.ROOT)
        .replace(Regex("""\s*-\s*topic\b""", RegexOption.IGNORE_CASE), " ")
        .split(",", "&", "·", "•", ";", " feat", " ft.", " ft ", " x ", " with ")
        .map { it.replace(Regex("""[^\p{L}\p{N}]+"""), " ").replace(Regex("""\s+"""), " ").trim() }
        .filter { it.isNotEmpty() }
        .toSet()

    private fun normalizeSongKey(title: String): String {
        return title.lowercase(Locale.ROOT)
            .substringBefore(" | ")
            .replace(
                Regex("""\((?:official|lyric|lyrics|lyrical|audio|video|visuali[sz]er|full song|hd|4k)[^)]*\)|\(from[^)]*\)|\[[^]]*]"""),
                " "
            )
            .replace(Regex("""\b(feat|ft|prod)\.?.*"""), "")
            .replace(Regex("""[^a-z0-9]"""), "")
            .take(36)
    }

    private fun extractPlaylistItemsFromTree(root: JsonObject, out: MutableList<DiscoveryItem>) {
        collectNodes(root, "musicTwoRowItemRenderer").forEach { node ->
            parseTwoRowItem(node)?.let { item ->
                val resolvedBrowse = item.browseId
                    ?: item.playlistId?.let { if (it.startsWith("VL")) it else "VL$it" }
                if (!resolvedBrowse.isNullOrBlank() && item.videoId == null) {
                    out += item.copy(browseId = resolvedBrowse, type = DiscoveryItemType.PLAYLIST)
                }
            }
        }
        collectNodes(root, "musicResponsiveListItemRenderer").forEach { node ->
            parseResponsiveItem(node)?.let { item ->
                val resolvedBrowse = item.browseId
                    ?: item.playlistId?.let { if (it.startsWith("VL")) it else "VL$it" }
                if (!resolvedBrowse.isNullOrBlank() &&
                    (item.type == DiscoveryItemType.PLAYLIST || item.type == DiscoveryItemType.ALBUM ||
                        resolvedBrowse.startsWith("VL") || resolvedBrowse.startsWith("PL"))
                ) {
                    out += item.copy(browseId = resolvedBrowse)
                }
            }
        }
    }

    private fun normalizeBrowseId(browseId: String): String {
        return if (browseId.startsWith("VL") ||
            browseId.startsWith("MPRE") ||
            browseId.startsWith("OLAK") ||
            browseId.startsWith("UC") ||
            browseId.startsWith("FEmusic")
        ) {
            browseId
        } else {
            "VL$browseId"
        }
    }

    private fun buildExploreFallback(): List<HomeSection> {
        return listOf(
            HomeSection(
                id = "moods_curated",
                title = "Explore by Vibe",
                subtitle = "Tap any station or search millions of songs",
                isCarousel = true,
                items = listOf(
                    DiscoveryItem(
                        id = "FEmusic_charts",
                        title = "Top Charts",
                        subtitle = "Global Trending • YouTube Music",
                        artworkUrl = null,
                        type = DiscoveryItemType.PLAYLIST,
                        browseId = "FEmusic_charts"
                    ),
                    DiscoveryItem(
                        id = "FEmusic_new_releases",
                        title = "New Releases",
                        subtitle = "Fresh Albums & Singles",
                        artworkUrl = null,
                        type = DiscoveryItemType.PLAYLIST,
                        browseId = "FEmusic_new_releases"
                    )
                )
            )
        )
    }

    private fun defaultUnauthConfig(cookieHash: Int = sessionCookie?.hashCode() ?: 0): YtRuntimeConfig =
        YtRuntimeConfig(
            apiKey = null,
            clientVersion = WEB_REMIX_VERSION,
            visitorData = DEFAULT_VISITOR_DATA,
            sessionIndex = "0",
            delegatedPageId = null,
            loggedIn = false,
            cookieHash = cookieHash
        )

    private fun ensureRuntimeConfig(forceRefresh: Boolean = false): YtRuntimeConfig {
        val currentCookie = sessionCookie
        val cookieHash = currentCookie?.hashCode() ?: 0
        val cached = runtimeConfig
        if (!forceRefresh && cached != null && cached.cookieHash == cookieHash) {
            return cached
        }

        synchronized(configLock) {
            val refreshedCookie = sessionCookie
            val refreshedHash = refreshedCookie?.hashCode() ?: 0
            val doubleChecked = runtimeConfig
            if (!forceRefresh && doubleChecked != null && doubleChecked.cookieHash == refreshedHash) {
                return doubleChecked
            }

            val fetched = runCatching {
                val reqBuilder = Request.Builder()
                    .url("https://music.youtube.com/")
                    .header("User-Agent", WEB_USER_AGENT)
                    .header("Accept-Language", "$languageCode-$regionCode,$languageCode;q=0.9")
                    .get()

                if (!refreshedCookie.isNullOrBlank()) {
                    reqBuilder.header("Cookie", refreshedCookie)
                }

                executeWithIpv4Fallback(fastApiClient, reqBuilder.build()).use { res ->
                    val html = res.body?.string().orEmpty()
                    val apiKey = extractYtCfgValue(html, "INNERTUBE_API_KEY")
                    val clientVer = extractYtCfgValue(html, "INNERTUBE_CLIENT_VERSION")
                        ?: extractYtCfgValue(html, "INNERTUBE_CONTEXT_CLIENT_VERSION")
                        ?: WEB_REMIX_VERSION
                    val visitorData = extractYtCfgValue(html, "VISITOR_DATA") ?: DEFAULT_VISITOR_DATA
                    val sessionIdx = extractYtCfgValue(html, "SESSION_INDEX") ?: "0"
                    val delegatedPageId = extractYtCfgValue(html, "DELEGATED_SESSION_ID")
                    val loggedIn = html.contains("\"LOGGED_IN\":true") ||
                        (!refreshedCookie.isNullOrBlank() && buildSapisidAuthHeader(refreshedCookie) != null)

                    YtRuntimeConfig(
                        apiKey = apiKey,
                        clientVersion = clientVer,
                        visitorData = visitorData,
                        sessionIndex = sessionIdx,
                        delegatedPageId = delegatedPageId,
                        loggedIn = loggedIn,
                        cookieHash = refreshedHash
                    )
                }
            }.getOrNull()

            val resolved = fetched ?: defaultUnauthConfig(refreshedHash).copy(
                loggedIn = !refreshedCookie.isNullOrBlank()
            )
            runtimeConfig = resolved
            return resolved
        }
    }

    private fun extractYtCfgValue(html: String, key: String): String? {
        return Regex(""""$key"\s*:\s*"([^"]+)"""")
            .find(html)
            ?.groupValues
            ?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
    }

    private fun buildClientContext(config: YtRuntimeConfig = ensureRuntimeConfig()): JsonObject {
        return buildJsonObject {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", config.clientVersion)
                put("hl", languageCode)
                put("gl", regionCode)
                put("visitorData", config.visitorData)
            }
            if (!config.delegatedPageId.isNullOrBlank()) {
                putJsonObject("user") {
                    put("onBehalfOfUser", config.delegatedPageId)
                }
            }
        }
    }

    private fun buildBrowsePayload(
        browseId: String,
        params: String? = null,
        config: YtRuntimeConfig = ensureRuntimeConfig()
    ): JsonObject = buildJsonObject {
        put("context", buildClientContext(config))
        put("browseId", browseId)
        if (!params.isNullOrBlank()) {
            put("params", params)
        }
    }

    private fun postInnertube(
        endpoint: String,
        body: JsonObject,
        configOverride: YtRuntimeConfig? = null,
        queryParams: Map<String, String> = emptyMap(),
        allowRetry: Boolean = true,
        clientOverride: OkHttpClient = httpClient
    ): JsonObject {
        val config = configOverride ?: ensureRuntimeConfig()
        val queryParts = mutableListOf("prettyPrint=false")
        config.apiKey?.let { queryParts.add(0, "key=$it") }
        queryParams.forEach { (k, v) -> queryParts += "$k=$v" }

        val url = "https://music.youtube.com/youtubei/v1/$endpoint?${queryParts.joinToString("&")}"
        val requestBody = body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

        val builder = Request.Builder()
            .url(url)
            .post(requestBody)
            .header("Content-Type", "application/json")
            .header("Origin", "https://music.youtube.com")
            .header("X-Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("User-Agent", WEB_USER_AGENT)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", config.clientVersion)
            .header("X-Goog-Visitor-Id", config.visitorData)

        val cookie = sessionCookie
        if (!cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
            builder.header("X-Goog-AuthUser", config.sessionIndex)
            config.delegatedPageId?.let { builder.header("X-Goog-PageId", it) }
            buildSapisidAuthHeader(cookie)?.let { authHeader ->
                builder.header("Authorization", authHeader)
            }
        }

        executeWithIpv4Fallback(clientOverride, builder.build()).use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (allowRetry && response.code in listOf(400, 401, 403)) {
                    runtimeConfig = null
                    val fresh = ensureRuntimeConfig(forceRefresh = true)
                    return postInnertube(
                        endpoint = endpoint,
                        body = buildJsonObject {
                            body.forEach { (k, v) ->
                                if (k == "context") put("context", buildClientContext(fresh)) else put(k, v)
                            }
                        },
                        configOverride = fresh,
                        queryParams = queryParams,
                        allowRetry = false,
                        clientOverride = clientOverride
                    )
                }
                throw IllegalStateException("InnerTube $endpoint failed with HTTP ${response.code}")
            }
            return json.parseToJsonElement(raw).jsonObject
        }
    }

    private fun buildSapisidAuthHeader(
        cookieHeader: String,
        origin: String = "https://music.youtube.com"
    ): String? {
        val cookies = parseCookieMap(cookieHeader)
        val sapisid = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"]
        val p1 = cookies["__Secure-1PAPISID"]
        val p3 = cookies["__Secure-3PAPISID"]

        if (sapisid.isNullOrBlank() && p1.isNullOrBlank() && p3.isNullOrBlank()) return null

        val timestamp = System.currentTimeMillis() / 1000L
        val tokens = mutableListOf<String>()
        sapisid?.let { tokens += "SAPISIDHASH ${timestamp}_${sha1Hex("$timestamp $it $origin")}" }
        p1?.let { tokens += "SAPISID1PHASH ${timestamp}_${sha1Hex("$timestamp $it $origin")}" }
        p3?.let { tokens += "SAPISID3PHASH ${timestamp}_${sha1Hex("$timestamp $it $origin")}" }
        return tokens.joinToString(" ")
    }

    private fun parseCookieMap(cookieHeader: String): Map<String, String> {
        return cookieHeader.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val name = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                name to value
            }
            .toMap()
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun extractContinuationToken(root: JsonObject): String? {
        return collectNodes(root, "nextContinuationData")
            .firstOrNull()
            ?.get("continuation")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: collectNodes(root, "continuationCommand")
                .firstOrNull()
                ?.get("token")
                ?.jsonPrimitive
                ?.contentOrNull
    }

    private fun parseBrowseSections(root: JsonObject): List<HomeSection> {
        val sections = mutableListOf<HomeSection>()
        val sectionNodes = collectSectionContents(root)

        sectionNodes.forEachIndexed { idx, sectionElement ->
            val sectionObj = sectionElement as? JsonObject ?: return@forEachIndexed
            sectionObj["musicCarouselShelfRenderer"]?.jsonObject?.let { carousel ->
                val headerRenderer = carousel["header"]
                    ?.jsonObject
                    ?.get("musicCarouselShelfBasicHeaderRenderer")
                    ?.jsonObject
                val title = headerRenderer?.get("title")?.extractRunsText()
                    ?: headerRenderer?.get("strapline")?.extractRunsText()
                    ?: "Recommended"
                val subtitle = headerRenderer?.get("strapline")?.extractRunsText()
                    ?.takeIf { it != title }

                val items = carousel["contents"]?.jsonArray.orEmpty().mapNotNull { entry ->
                    val obj = entry.jsonObject
                    obj["musicTwoRowItemRenderer"]?.jsonObject?.let { parseTwoRowItem(it) }
                        ?: obj["musicResponsiveListItemRenderer"]?.jsonObject?.let { parseResponsiveItem(it) }
                }

                if (items.isNotEmpty()) {
                    sections += HomeSection(
                        id = "carousel_${idx}_${title.hashCode()}",
                        title = title,
                        subtitle = subtitle,
                        isCarousel = true,
                        items = items
                    )
                }
            }

            sectionObj["musicShelfRenderer"]?.jsonObject?.let { shelf ->
                val title = shelf["title"]?.extractRunsText() ?: "Top Picks"
                val items = shelf["contents"]?.jsonArray.orEmpty().mapNotNull { entry ->
                    entry.jsonObject["musicResponsiveListItemRenderer"]?.jsonObject?.let {
                        parseResponsiveItem(it)
                    }
                }
                if (items.isNotEmpty()) {
                    sections += HomeSection(
                        id = "shelf_${idx}_${title.hashCode()}",
                        title = title,
                        isCarousel = false,
                        items = items
                    )
                }
            }
        }
        return sections
    }

    private fun parseMoodChips(root: JsonObject): List<MoodChip> {
        val chips = mutableListOf<MoodChip>()
        val paletteAccents = listOf(0xFFE8A87C, 0xFFD9468F, 0xFF00B4D8, 0xFF7B61FF, 0xFF10B981, 0xFFFF6B35)
        val excludedBrowseIds = setOf(
            "FEmusic_new_releases",
            "FEmusic_charts",
            "FEmusic_moods_and_genres",
            "FEmusic_podcasts",
            "FEmusic_home",
            "FEmusic_library_landing"
        )
        val excludedTitles = setOf("new releases", "charts", "moods & genres", "moods and genres", "podcasts", "samples")

        collectNodes(root, "musicNavigationButtonRenderer").forEachIndexed { idx, btn ->
            val label = btn["buttonText"]?.extractRunsText() ?: return@forEachIndexed
            val browseEndpoint = btn["clickCommand"]?.jsonObject?.get("browseEndpoint")?.jsonObject
            val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
            if (browseId in excludedBrowseIds || label.lowercase(Locale.ROOT) in excludedTitles) {
                return@forEachIndexed
            }
            val params = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
            chips += MoodChip(
                title = label,
                browseId = browseId,
                params = params,
                accentHex = paletteAccents[chips.size % paletteAccents.size]
            )
        }
        return chips.distinctBy { it.title.lowercase(Locale.ROOT) }
    }

    private fun parseSearchResults(root: JsonObject, filter: SearchFilter): List<DiscoveryItem> {
        val results = mutableListOf<DiscoveryItem>()
        collectNodes(root, "musicResponsiveListItemRenderer").forEach { itemObj ->
            parseResponsiveItem(itemObj, fallbackFilter = filter)?.let { results += it }
        }
        return results.distinctBy { "${it.type}:${it.id}" }
    }

    private fun parseCollectionDetail(browseId: String, root: JsonObject): CollectionDetail {
        val headerObj = root["header"]?.jsonObject
        val detailHeader = headerObj?.get("musicDetailHeaderRenderer")?.jsonObject
            ?: headerObj?.get("musicImmersiveHeaderRenderer")?.jsonObject
            ?: headerObj?.get("musicVisualHeaderRenderer")?.jsonObject
            ?: collectNodes(root, "musicResponsiveHeaderRenderer").firstOrNull()

        val title = detailHeader?.get("title")?.extractRunsText()
            ?: if (browseId == "FEmusic_liked_videos") "Liked Music" else "Collection"
        val subtitle = detailHeader?.get("subtitle")?.extractRunsText()
            ?: detailHeader?.get("straplineTextOne")?.extractRunsText()
            ?: "YouTube Music"
        val description = detailHeader?.get("description")?.extractRunsText()
        val artworkUrl = detailHeader?.get("thumbnail")?.extractBestThumbnailUrl()
            ?: detailHeader?.get("foregroundThumbnail")?.extractBestThumbnailUrl()

        val tracks = mutableListOf<Track>()
        collectNodes(root, "musicResponsiveListItemRenderer").forEach { node ->
            parseResponsiveItem(node)?.let { item ->
                if (!item.videoId.isNullOrBlank()) {
                    tracks += item.toTrack().copy(
                        album = if (browseId.startsWith("MPRE") || browseId.startsWith("OLAK")) title else item.toTrack().album,
                        artworkUrl = item.artworkUrl ?: artworkUrl
                    )
                }
            }
        }

        val type = when {
            browseId.startsWith("UC") -> DiscoveryItemType.ARTIST
            browseId.startsWith("MPRE") || browseId.startsWith("OLAK") -> DiscoveryItemType.ALBUM
            else -> DiscoveryItemType.PLAYLIST
        }

        return CollectionDetail(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            description = description,
            artworkUrl = artworkUrl,
            type = type,
            tracks = tracks.distinctBy { it.id }
        )
    }

    private fun parseTwoRowItem(obj: JsonObject): DiscoveryItem? {
        val title = obj["title"]?.extractRunsText() ?: return null
        val subtitle = obj["subtitle"]?.extractRunsText().orEmpty()
        val artworkUrl = obj["thumbnailRenderer"]?.extractBestThumbnailUrl()
        val nav = obj["navigationEndpoint"]?.jsonObject
        val watchEndpoint = nav?.get("watchEndpoint")?.jsonObject
        val watchPlaylistEndpoint = nav?.get("watchPlaylistEndpoint")?.jsonObject
        val browseEndpoint = nav?.get("browseEndpoint")?.jsonObject

        val videoId = watchEndpoint?.get("videoId")?.jsonPrimitive?.contentOrNull
        val playlistId = watchEndpoint?.get("playlistId")?.jsonPrimitive?.contentOrNull
            ?: watchPlaylistEndpoint?.get("playlistId")?.jsonPrimitive?.contentOrNull
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull
        val pageType = browseEndpoint?.get("browseEndpointContextSupportedConfigs")
            ?.jsonObject?.get("browseEndpointContextMusicConfig")
            ?.jsonObject?.get("pageType")?.jsonPrimitive?.contentOrNull

        val type = when {
            videoId != null -> DiscoveryItemType.SONG
            pageType == "MUSIC_PAGE_TYPE_ALBUM" || browseId?.startsWith("MPRE") == true -> DiscoveryItemType.ALBUM
            pageType == "MUSIC_PAGE_TYPE_ARTIST" || browseId?.startsWith("UC") == true -> DiscoveryItemType.ARTIST
            else -> DiscoveryItemType.PLAYLIST
        }

        val artistId = extractArtistBrowseId(obj["subtitle"])
        val id = videoId ?: browseId ?: playlistId ?: return null
        return DiscoveryItem(
            id = id,
            title = title,
            subtitle = subtitle.ifBlank { type.name.lowercase().replaceFirstChar { it.uppercase() } },
            artworkUrl = artworkUrl,
            type = type,
            browseId = browseId,
            videoId = videoId,
            playlistId = playlistId,
            artistId = artistId,
            isExplicit = hasExplicitBadge(obj)
        )
    }

    private fun parseResponsiveItem(
        obj: JsonObject,
        fallbackFilter: SearchFilter? = null
    ): DiscoveryItem? {
        val flexColumns = obj["flexColumns"]?.jsonArray ?: return null
        val titleColumn = flexColumns.getOrNull(0)
            ?.jsonObject?.get("musicResponsiveListItemFlexColumnRenderer")
            ?.jsonObject?.get("text")
        val title = titleColumn?.extractRunsText() ?: return null

        val subtitleParts = mutableListOf<String>()
        for (i in 1 until flexColumns.size) {
            val colText = flexColumns[i]
                .jsonObject["musicResponsiveListItemFlexColumnRenderer"]
                ?.jsonObject?.get("text")
                ?.extractRunsText()
            if (!colText.isNullOrBlank()) subtitleParts += colText
        }
        val subtitle = subtitleParts.joinToString(" • ")

        val nav = obj["navigationEndpoint"]?.jsonObject
            ?: obj["overlay"]?.jsonObject?.get("musicItemThumbnailOverlayRenderer")
                ?.jsonObject?.get("content")?.jsonObject?.get("musicPlayButtonRenderer")
                ?.jsonObject?.get("playNavigationEndpoint")?.jsonObject
            ?: (titleColumn as? JsonObject)?.get("runs")?.jsonArray
                ?.firstOrNull()?.jsonObject?.get("navigationEndpoint")?.jsonObject

        val watchEndpoint = nav?.get("watchEndpoint")?.jsonObject
        val watchPlaylistEndpoint = nav?.get("watchPlaylistEndpoint")?.jsonObject
        val browseEndpoint = nav?.get("browseEndpoint")?.jsonObject
        val videoId = watchEndpoint?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: obj["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull
        val playlistId = watchEndpoint?.get("playlistId")?.jsonPrimitive?.contentOrNull
            ?: watchPlaylistEndpoint?.get("playlistId")?.jsonPrimitive?.contentOrNull
        val pageType = browseEndpoint?.get("browseEndpointContextSupportedConfigs")
            ?.jsonObject?.get("browseEndpointContextMusicConfig")
            ?.jsonObject?.get("pageType")?.jsonPrimitive?.contentOrNull

        val type = when {
            fallbackFilter == SearchFilter.VIDEOS && videoId != null -> DiscoveryItemType.VIDEO
            videoId != null && subtitle.contains("video", ignoreCase = true) -> DiscoveryItemType.VIDEO
            videoId != null -> DiscoveryItemType.SONG
            pageType == "MUSIC_PAGE_TYPE_ALBUM" || browseId?.startsWith("MPRE") == true -> DiscoveryItemType.ALBUM
            pageType == "MUSIC_PAGE_TYPE_ARTIST" || browseId?.startsWith("UC") == true -> DiscoveryItemType.ARTIST
            browseId != null || playlistId != null -> DiscoveryItemType.PLAYLIST
            else -> return null
        }

        val durationText = subtitleParts.lastOrNull()?.split("•")?.lastOrNull()?.trim()
            ?: obj["fixedColumns"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("musicResponsiveListItemFixedColumnRenderer")
                ?.jsonObject?.get("text")?.extractRunsText()
        val durationMs = parseDurationMs(durationText)
        val artworkUrl = obj["thumbnail"]?.extractBestThumbnailUrl()

        val artistId = (1 until flexColumns.size).firstNotNullOfOrNull { idx ->
            extractArtistBrowseId(
                flexColumns[idx].jsonObject["musicResponsiveListItemFlexColumnRenderer"]?.jsonObject?.get("text")
            )
        } ?: extractArtistBrowseId(titleColumn)
        val id = videoId ?: browseId ?: playlistId ?: return null
        return DiscoveryItem(
            id = id,
            title = title,
            subtitle = subtitle.ifBlank { "YouTube Music" },
            artworkUrl = artworkUrl,
            type = type,
            browseId = browseId,
            videoId = videoId,
            playlistId = playlistId,
            artistId = artistId,
            durationMs = durationMs,
            isExplicit = hasExplicitBadge(obj)
        )
    }

    private fun JsonObject.extractMusicVideoType(): String? =
        this["navigationEndpoint"]?.jsonObject
            ?.get("watchEndpoint")?.jsonObject
            ?.get("watchEndpointMusicSupportedConfigs")?.jsonObject
            ?.get("watchEndpointMusicConfig")?.jsonObject
            ?.get("musicVideoType")?.jsonPrimitive?.contentOrNull

    private fun parsePlaylistPanelVideoWithType(obj: JsonObject): Pair<Track, Boolean>? {
        val track = parsePlaylistPanelVideo(obj) ?: return null
        val byline = obj["longBylineText"]?.extractRunsText()
            ?: obj["shortBylineText"]?.extractRunsText()
            ?: ""
        val mvType = obj.extractMusicVideoType()
        val isVideo = (mvType != null && mvType != "MUSIC_VIDEO_TYPE_ATV") ||
            byline.contains("views", ignoreCase = true)
        return track to isVideo
    }

    private fun parsePlaylistPanelVideo(obj: JsonObject): Track? {
        val videoId = obj["videoId"]?.jsonPrimitive?.contentOrNull ?: return null
        val title = obj["title"]?.extractRunsText() ?: return null
        val bylineEl = obj["longBylineText"] ?: obj["shortBylineText"]
        val byline = bylineEl?.extractRunsText() ?: "YouTube Music"
        val artist = parseDiscoverySubtitle(byline).first
        val artistId = extractArtistBrowseId(bylineEl)
        val durationText = obj["lengthText"]?.extractRunsText()
        val artworkUrl = obj["thumbnail"]?.extractBestThumbnailUrl()

        return Track(
            id = videoId,
            title = title,
            artist = artist,
            artistId = artistId,
            durationMs = parseDurationMs(durationText),
            artworkUrl = artworkUrl,
            source = TrackSource.YOUTUBE,
            qualityBadge = AudioQualityBadge.HIGH_OPUS,
            hasVideo = true,
            isExplicit = hasExplicitBadge(obj)
        )
    }

    private fun extractArtistBrowseId(textElement: JsonElement?): String? {
        val runs = (textElement as? JsonObject)?.get("runs")?.jsonArray ?: return null
        return runs.firstNotNullOfOrNull { run ->
            val browseEp = run.jsonObject["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject
                ?: return@firstNotNullOfOrNull null
            val bId = browseEp["browseId"]?.jsonPrimitive?.contentOrNull ?: return@firstNotNullOfOrNull null
            val pageType = browseEp["browseEndpointContextSupportedConfigs"]
                ?.jsonObject?.get("browseEndpointContextMusicConfig")
                ?.jsonObject?.get("pageType")?.jsonPrimitive?.contentOrNull
            if (bId.startsWith("UC") || pageType == "MUSIC_PAGE_TYPE_ARTIST") bId else null
        }
    }

    private fun collectSectionContents(root: JsonObject): List<JsonElement> {
        val list = mutableListOf<JsonElement>()
        collectNodes(root, "sectionListRenderer").forEach { sectionList ->
            sectionList["contents"]?.jsonArray?.let { arr -> list.addAll(arr) }
        }
        collectNodes(root, "sectionListContinuation").forEach { cont ->
            cont["contents"]?.jsonArray?.let { arr -> list.addAll(arr) }
        }
        if (list.isEmpty()) {
            collectNodes(root, "gridRenderer").forEach { grid ->
                grid["items"]?.jsonArray?.let { arr ->
                    list.add(buildJsonObject {
                        put("musicCarouselShelfRenderer", buildJsonObject {
                            put("contents", arr)
                        })
                    })
                }
            }
        }
        return list
    }

    private fun collectNodes(
        element: JsonElement,
        key: String,
        out: MutableList<JsonObject> = mutableListOf()
    ): List<JsonObject> {
        when (element) {
            is JsonObject -> {
                element[key]?.let { matched ->
                    if (matched is JsonObject) out += matched
                }
                element.values.forEach { child -> collectNodes(child, key, out) }
            }
            is JsonArray -> element.forEach { child -> collectNodes(child, key, out) }
            is JsonPrimitive -> Unit
        }
        return out
    }

    /**
     * Discovers fresh, under-played tracks tailored to a listener's habits by blending
     * YouTube Music Up Next radio picks from top/recent seeds and deep-cut artist queries.
     */
    suspend fun discoverHiddenGemsForHabits(
        seedTracks: List<Track>,
        topArtists: List<String>,
        excludeIds: Set<String>,
        hideExplicit: Boolean = false,
        limit: Int = 20
    ): List<Track> = withContext(Dispatchers.IO) {
        if (seedTracks.isEmpty() && topArtists.isEmpty()) return@withContext emptyList()
        val seenKeys = HashSet<String>()
        val result = ArrayList<Track>()
        fun accept(track: Track) {
            if (track.id.isBlank() || track.id in excludeIds) return
            val titleKey = track.title.lowercase().replace(Regex("[^a-z0-9]"), "")
            val artistKey = track.artist.lowercase().split(",", "&").firstOrNull().orEmpty().trim()
            val dedupKey = "$titleKey|$artistKey"
            if (titleKey.isNotBlank() && seenKeys.add(dedupKey)) {
                result += track
            }
        }

        coroutineScope {
            val ytSeeds = seedTracks
                .filter { it.source == TrackSource.YOUTUBE && it.id.isNotBlank() }
                .distinctBy { it.id }
                .take(2)
            val radioJobs = ytSeeds.map { seed ->
                async {
                    getUpNextRadio(
                        videoId = seed.id,
                        seedTitle = seed.title,
                        seedArtist = seed.artist,
                        recentlyPlayedIds = excludeIds,
                        hideExplicit = hideExplicit,
                        preferVideos = false,
                        preferMusicOnly = true
                    )
                }
            }
            val artistQueries = topArtists
                .map { it.trim() }
                .filter {
                    it.isNotBlank() &&
                        !it.equals("YouTube Music", ignoreCase = true) &&
                        !it.equals("Unknown Artist", ignoreCase = true)
                }
                .distinctBy { it.lowercase() }
                .take(2)
            val searchJobs = artistQueries.mapIndexed { index, artist ->
                async {
                    val suffix = if (index % 2 == 0) {
                        "acoustic OR unplugged OR deep cuts"
                    } else {
                        "underrated OR similar vibe songs"
                    }
                    search(
                        query = "$artist $suffix",
                        filter = SearchFilter.SONGS,
                        hideExplicit = hideExplicit
                    ).getOrNull().orEmpty()
                        .filter { it.type == DiscoveryItemType.SONG || it.type == DiscoveryItemType.VIDEO }
                        .map { it.toTrack() }
                }
            }

            val radioLists = radioJobs.map { runCatching { it.await() }.getOrDefault(emptyList()) }
            val searchLists = searchJobs.map { runCatching { it.await() }.getOrDefault(emptyList()) }
            (radioLists.flatten() + searchLists.flatten())
                .filter { it.id !in excludeIds }
                .forEach { tr ->
                    if (result.size < limit) accept(tr)
                }
        }
        result.take(limit)
    }

    private fun JsonElement.extractRunsText(): String? {
        val obj = this as? JsonObject ?: return null
        obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
        val runs = obj["runs"]?.jsonArray ?: return null
        return runs.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            .joinToString("")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    private fun JsonElement.extractBestThumbnailUrl(): String? {
        val thumbnails = collectNodes(this, "musicThumbnailRenderer")
            .firstOrNull()
            ?.get("thumbnail")?.jsonObject?.get("thumbnails")?.jsonArray
            ?: (this as? JsonObject)?.get("thumbnails")?.jsonArray
            ?: (this as? JsonObject)?.get("musicThumbnailRenderer")?.jsonObject
                ?.get("thumbnail")?.jsonObject?.get("thumbnails")?.jsonArray
            ?: return null

        val rawUrl = thumbnails.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: return null

        return rawUrl.replace(Regex("=w\\d+-h\\d+"), "=w720-h720")
            .replace(Regex("=s\\d+"), "=s720")
    }

    private fun hasExplicitBadge(obj: JsonObject): Boolean {
        return collectNodes(obj, "musicInlineBadgeRenderer").any { badge ->
            badge["icon"]?.jsonObject?.get("iconType")?.jsonPrimitive?.contentOrNull == "MUSIC_EXPLICIT_BADGE"
        }
    }

    private fun parseDurationMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val clean = raw.trim()
        if (!clean.contains(":")) return 0L
        val parts = clean.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    companion object {
        private const val WEB_REMIX_VERSION = "1.20250602.01.00"
        private const val WEB_MAIN_VERSION = "2.20250602.00.00"
        private const val SEARCH_CACHE_TTL_MS = 5 * 60_000L
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"
        private const val DEFAULT_VISITOR_DATA = "Cgt6X3ZlbHZldF92Mg"
        const val MOOD_PREFIX = "velvet_mood|"
        const val SESSION_PREFIX = "velvet_session|"

        private fun encodeTokenPart(raw: String): String =
            URLEncoder.encode(raw, "UTF-8")

        private fun decodeTokenPart(encoded: String?): String =
            if (encoded.isNullOrBlank()) "" else runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)

        fun encodeMoodBrowseToken(chip: MoodChip): String =
            if (chip.browseId.startsWith(MOOD_PREFIX)) chip.browseId
            else "${MOOD_PREFIX}${encodeTokenPart(chip.title)}|${encodeTokenPart(chip.browseId)}|${encodeTokenPart(chip.params.orEmpty())}"

        fun encodeSessionBrowseToken(title: String, subtitle: String, query: String): String =
            "${SESSION_PREFIX}${encodeTokenPart(title)}|${encodeTokenPart(subtitle)}|${encodeTokenPart(query)}"

        fun curatedMoodChipsFallback(): List<MoodChip> = listOf(
            MoodChip(title = "Energy", browseId = "curated_energy", accentHex = 0xFF22C55E),
            MoodChip(title = "Relax", browseId = "curated_relax", accentHex = 0xFF38BDF8),
            MoodChip(title = "Feeling Blue", browseId = "curated_blue", accentHex = 0xFF6366F1),
            MoodChip(title = "Focus", browseId = "curated_focus", accentHex = 0xFFA855F7),
            MoodChip(title = "Workout", browseId = "curated_workout", accentHex = 0xFFEF4444),
            MoodChip(title = "Romance", browseId = "curated_romance", accentHex = 0xFFEC4899),
            MoodChip(title = "Party", browseId = "curated_party", accentHex = 0xFFF59E0B),
            MoodChip(title = "Sleep", browseId = "curated_sleep", accentHex = 0xFF0EA5E9)
        )
    }
}
