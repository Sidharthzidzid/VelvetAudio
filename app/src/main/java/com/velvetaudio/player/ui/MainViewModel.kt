package com.velvetaudio.player.ui

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.velvetaudio.player.BuildConfig
import com.velvetaudio.player.VelvetApplication
import androidx.compose.ui.graphics.toArgb
import com.velvetaudio.player.data.local.db.ListeningSessionEntity
import com.velvetaudio.player.data.local.db.PlaylistEntity
import com.velvetaudio.player.data.local.db.PlaylistSummary
import com.velvetaudio.player.data.local.db.SearchHistoryEntity
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.local.prefs.AddonSourceConfig
import com.velvetaudio.player.data.local.prefs.AppIconVariant
import com.velvetaudio.player.data.local.prefs.AppThemeMode
import com.velvetaudio.player.data.local.prefs.AutomixPerformanceMode
import com.velvetaudio.player.data.local.prefs.BitPerfectMode
import com.velvetaudio.player.data.local.prefs.DriveBackupFrequency
import com.velvetaudio.player.data.local.prefs.PlayerThemeStyle
import com.velvetaudio.player.data.local.prefs.SourceOrderMode
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.artwork.MotionCoverMedia
import com.velvetaudio.player.data.remote.backup.BackupPayloadCodec
import com.velvetaudio.player.data.remote.backup.DriveAuthOutcome
import com.velvetaudio.player.data.remote.lyrics.LyricsRomanizer
import com.velvetaudio.player.data.remote.lyrics.resolveTargetTranslationTag
import com.velvetaudio.player.data.remote.party.ListenTogetherRelayClient
import com.velvetaudio.player.data.remote.party.PartyRelayState
import com.velvetaudio.player.data.remote.party.ServerUrlValidationResult
import com.velvetaudio.player.data.remote.sources.AddonClient
import com.velvetaudio.player.data.remote.sources.SmbConfig
import com.velvetaudio.player.data.remote.sources.WebDavConfig
import com.velvetaudio.player.data.remote.spotify.SpotifyImportProgress
import com.velvetaudio.player.data.remote.update.ApkInstallOutcome
import com.velvetaudio.player.data.remote.update.GitHubReleaseInfo
import com.velvetaudio.player.data.remote.update.UpdateDownloadState
import com.velvetaudio.player.data.remote.youtube.BestPartAnalyzer
import com.velvetaudio.player.data.remote.youtube.BestPartResolution
import com.velvetaudio.player.data.remote.youtube.BestPartSource
import com.velvetaudio.player.data.repository.SmartMix
import com.velvetaudio.player.data.repository.SmartPlaylistEngine
import com.velvetaudio.player.domain.model.AmbientMixState
import com.velvetaudio.player.domain.model.AmbientSoundType
import com.velvetaudio.player.domain.model.ArtistStat
import com.velvetaudio.player.domain.model.AudioDeviceProfile
import com.velvetaudio.player.domain.model.AudioMoodPreset
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.CollectionDetail
import com.velvetaudio.player.domain.model.DiscoveryItem
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.DownloadTaskState
import com.velvetaudio.player.domain.model.EqualizerState
import com.velvetaudio.player.domain.model.HomeSection
import com.velvetaudio.player.domain.model.InsightsSummary
import com.velvetaudio.player.domain.model.LyricsDocument
import com.velvetaudio.player.domain.model.MoodChip
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.domain.model.PlayerViewMode
import com.velvetaudio.player.domain.model.ReverbPreset
import com.velvetaudio.player.domain.model.SearchFilter
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.player.AudioPipelineSnapshot
import com.velvetaudio.player.ui.components.LyricCardExporter
import com.velvetaudio.player.ui.components.StorageStats
import com.velvetaudio.player.ui.theme.ArtworkPalette
import com.velvetaudio.player.util.AppLogger
import com.velvetaudio.player.widget.VelvetWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

data class HomeUiState(
    val isLoading: Boolean = true,
    val sections: List<HomeSection> = emptyList(),
    val errorMessage: String? = null
)

data class ExploreUiState(
    val isLoading: Boolean = true,
    val moods: List<MoodChip> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val errorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val isSearching: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val results: List<DiscoveryItem> = emptyList(),
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VelvetApplication
    val container = app.container

    val playerState: StateFlow<PlayerUiState> = container.playbackEngine.uiState
    val positionMsFlow: StateFlow<Long> = container.playbackEngine.positionMsFlow
    val durationMsFlow: StateFlow<Long> = container.playbackEngine.durationMsFlow
    val isMobileNetworkActive: StateFlow<Boolean> = container.playbackEngine.isMobileNetworkActive
    val isMeteredNetwork: StateFlow<Boolean> = container.playbackEngine.isMeteredNetwork
    val isSpatialAudioSupported: Boolean = container.playbackEngine.isSpatialAudioSupported
    val partyRelayState: StateFlow<PartyRelayState> = container.listenTogetherRelay.relayState
    val audioPipelineSnapshot: StateFlow<AudioPipelineSnapshot> =
        container.playbackEngine.audioPipelineManager.snapshot
    val activeExoPlayer = container.playbackEngine.activePlayerFlow
    val sleepTimerState: StateFlow<SleepTimerState> = container.playbackEngine.sleepTimerState
    val equalizerState: StateFlow<EqualizerState> = container.equalizerManager.state
    val ambientMixState: StateFlow<AmbientMixState> = container.ambientMixerEngine.state
    val downloadStates: StateFlow<Map<String, DownloadTaskState>> = container.downloadManager.downloads
    val artworkPalette: StateFlow<ArtworkPalette> = container.dynamicThemeEngine.palette

    val settings: StateFlow<UserSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val likedSongs: StateFlow<List<Track>> = container.dao.observeLikedSongs()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedSongs: StateFlow<List<Track>> = container.dao.observeDownloadedSongs()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localSongs: StateFlow<List<Track>> = container.dao.observeLocalSongs()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayed: StateFlow<List<Track>> = container.dao.observeRecentlyPlayed(24)
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistSummary>> = container.dao.observePlaylistSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val habitHiddenGems = MutableStateFlow<List<Track>>(emptyList())
    private var lastHabitSignature: String? = null

    val smartMixes: StateFlow<List<SmartMix>> = combine(
        container.dao.observeAllSongs(),
        container.dao.observeAllListeningSessions(),
        habitHiddenGems
    ) { songs, sessions, habitGems ->
        SmartPlaylistEngine.buildSmartMixes(
            songs = songs,
            sessions = sessions,
            habitHiddenGems = habitGems
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hiddenGems: StateFlow<List<Track>> = combine(
        container.dao.observeAllSongs(),
        container.dao.observeAllListeningSessions(),
        habitHiddenGems
    ) { songs, sessions, habitGems ->
        val heavyIds = SmartPlaylistEngine.buildHeavyRotation(songs, sessions, limit = 10)
            .mapTo(HashSet()) { it.id }
        SmartPlaylistEngine.buildHiddenGems(
            songs = songs,
            sessions = sessions,
            habitRecommendations = habitGems,
            excludeIds = heavyIds,
            limit = 24
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lyricOffsetMs: StateFlow<Long> = combine(playerState, settings) { pState, userSettings ->
        val id = pState.currentTrack?.id ?: return@combine 0L
        userSettings.lyricOffsetsMs[id] ?: 0L
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    val searchHistory: StateFlow<List<String>> = container.dao.observeSearchHistory()
        .map { list -> list.map { it.query } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val genreRevision = MutableStateFlow(0)

    val insightsSummary: StateFlow<InsightsSummary> = combine(
        container.dao.observeTotalListeningMs(),
        container.dao.observeTotalSessionCount(),
        container.dao.observeActiveDays(),
        container.dao.observeAllSongs(),
        container.dao.observeTopArtists(8),
        likedSongs,
        downloadedSongs,
        localSongs,
        settings,
        genreRevision,
        container.dao.observeAllListeningSessions()
    ) { values ->
        val totalMs = values[0] as Long
        val totalSessions = values[1] as Int
        @Suppress("UNCHECKED_CAST")
        val days = values[2] as List<String>
        @Suppress("UNCHECKED_CAST")
        val allSongs = values[3] as List<SongEntity>
        @Suppress("UNCHECKED_CAST")
        val topArtistsRaw = values[4] as List<com.velvetaudio.player.data.local.db.ArtistPlayAggregate>
        @Suppress("UNCHECKED_CAST")
        val liked = values[5] as List<Track>
        @Suppress("UNCHECKED_CAST")
        val downloaded = values[6] as List<Track>
        @Suppress("UNCHECKED_CAST")
        val local = values[7] as List<Track>
        val userSettings = values[8] as UserSettings
        @Suppress("UNCHECKED_CAST")
        val allSessions = values[10] as List<ListeningSessionEntity>

        val topSongs = SmartPlaylistEngine.buildHeavyRotation(
            songs = allSongs,
            sessions = allSessions,
            limit = 15
        )
        val topPlayCounts = SmartPlaylistEngine.buildHeavyRotationPlayCounts(
            songs = allSongs,
            sessions = allSessions
        )

        val topArtists = topArtistsRaw.map { ArtistStat(it.artist, it.playCount, it.totalMs) }
        val genres = container.artistGenreClient.buildGenreBreakdown(
            topArtists = topArtists,
            enabled = userSettings.workOutGenresEnabled
        )

        InsightsSummary(
            totalListeningMs = totalMs,
            totalSessions = totalSessions,
            activeStreakDays = days.size,
            topTracks = topSongs,
            topTrackPlayCounts = topPlayCounts,
            topArtists = topArtists,
            topGenres = genres,
            downloadedCount = downloaded.size,
            localCount = local.size,
            likedCount = liked.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsSummary())

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _lyricsState = MutableStateFlow<LyricsDocument?>(null)
    val lyricsState: StateFlow<LyricsDocument?> = _lyricsState.asStateFlow()

    private val _isLyricsLoading = MutableStateFlow(false)
    val isLyricsLoading: StateFlow<Boolean> = _isLyricsLoading.asStateFlow()

    private val _isRomanizeEnabled = MutableStateFlow(false)
    val isRomanizeEnabled: StateFlow<Boolean> = _isRomanizeEnabled.asStateFlow()

    private val _isRomanizingLyrics = MutableStateFlow(false)
    val isRomanizingLyrics: StateFlow<Boolean> = _isRomanizingLyrics.asStateFlow()

    private val _isTranslateEnabled = MutableStateFlow(false)
    val isTranslateEnabled: StateFlow<Boolean> = _isTranslateEnabled.asStateFlow()

    private val _isTranslatingLyrics = MutableStateFlow(false)
    val isTranslatingLyrics: StateFlow<Boolean> = _isTranslatingLyrics.asStateFlow()

    private val _webDavTracks = MutableStateFlow<List<Track>>(emptyList())
    val webDavTracks: StateFlow<List<Track>> = _webDavTracks.asStateFlow()

    private val _smbTracks = MutableStateFlow<List<Track>>(emptyList())
    val smbTracks: StateFlow<List<Track>> = _smbTracks.asStateFlow()

    private val _sourceActionStatus = MutableStateFlow<String?>(null)
    val sourceActionStatus: StateFlow<String?> = _sourceActionStatus.asStateFlow()

    private val _availableUpdate = MutableStateFlow<GitHubReleaseInfo?>(null)
    val availableUpdate: StateFlow<GitHubReleaseInfo?> = _availableUpdate.asStateFlow()

    private val _isCheckingForUpdate = MutableStateFlow(false)
    val isCheckingForUpdate: StateFlow<Boolean> = _isCheckingForUpdate.asStateFlow()

    private val _updateCheckStatus = MutableStateFlow<String?>(null)
    val updateCheckStatus: StateFlow<String?> = _updateCheckStatus.asStateFlow()

    private val _updateDownloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val updateDownloadState: StateFlow<UpdateDownloadState> = _updateDownloadState.asStateFlow()

    private val _isScanningRemote = MutableStateFlow(false)
    val isScanningRemote: StateFlow<Boolean> = _isScanningRemote.asStateFlow()

    private var pendingDriveRestore = false

    private val _collectionDetail = MutableStateFlow<CollectionDetail?>(null)
    val collectionDetail: StateFlow<CollectionDetail?> = _collectionDetail.asStateFlow()

    private val _motionCoverMedia = MutableStateFlow<MotionCoverMedia?>(null)
    val motionCoverMedia: StateFlow<MotionCoverMedia?> = _motionCoverMedia.asStateFlow()

    private val _bestPartTarget = MutableStateFlow<BestPartResolution?>(null)
    val bestPartTarget: StateFlow<BestPartResolution?> = _bestPartTarget.asStateFlow()

    fun motionCoverHttpClient(): okhttp3.OkHttpClient = container.streamResolver.activeOkHttpClient()

    private val _isCollectionLoading = MutableStateFlow(false)
    val isCollectionLoading: StateFlow<Boolean> = _isCollectionLoading.asStateFlow()

    private val _isScanningLocal = MutableStateFlow(false)
    val isScanningLocal: StateFlow<Boolean> = _isScanningLocal.asStateFlow()

    private val _isSyncingYt = MutableStateFlow(false)
    val isSyncingYt: StateFlow<Boolean> = _isSyncingYt.asStateFlow()

    private val _ytSyncStatus = MutableStateFlow<String?>(null)
    val ytSyncStatus: StateFlow<String?> = _ytSyncStatus.asStateFlow()

    private val _spotifyImportProgress = MutableStateFlow(SpotifyImportProgress())
    val spotifyImportProgress: StateFlow<SpotifyImportProgress> = _spotifyImportProgress.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _backupStatus = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _backupStatus.asStateFlow()

    private var suggestionJob: Job? = null
    private var autoSearchJob: Job? = null
    private var searchJob: Job? = null
    private var lyricsJob: Job? = null
    private var motionCoverJob: Job? = null
    private var bestPartJob: Job? = null
    private var lastLyricsTrackId: String? = null
    private var lastBestPartTrackId: String? = null
    private var lastMotionTrackKey: String? = null
    private var lastNowPlayingScrobbleId: String? = null
    private var lastCompletedScrobbleId: String? = null
    private var lastWidgetSnippet: String? = null
    private val resolvedArtistBrowseCache = HashMap<String, String>()

    init {
        viewModelScope.launch {
            runCatching {
                // Wait for saved YT cookies & locale BEFORE querying YouTube Music Home so personalized recommendations load on boot
                val saved = container.settingsRepository.settingsFlow.first()
                if (saved.romanizedOnlyLyrics) {
                    _isRomanizeEnabled.value = true
                }
                com.velvetaudio.player.util.AppLogger.setEnabled(saved.appLoggingEnabled)
                container.innertubeClient.setSessionCookie(saved.ytGoogleAccount?.takeIf { it.contains("=") })
                container.innertubeClient.setLocale(saved.contentLanguageCode, saved.contentRegionCode)
                container.spotifyCanvasClient.onTokenRefreshed = { accessToken, expiresAtMs ->
                    container.settingsRepository.updateSpotifyToken(accessToken, expiresAtMs)
                }
                container.spotifyCanvasClient.setSession(
                    spDc = saved.spotifySpDcCookie,
                    accessToken = saved.spotifyAccessToken,
                    expiresAtMs = saved.spotifyTokenExpiryMs
                )
                refreshHome()
                refreshExplore()
                refreshStorageStats()
                if (saved.songCacheLimitMb < 4096) {
                    enforceCacheLimitMb(saved.songCacheLimitMb)
                }
                if (saved.isYtConnected && (System.currentTimeMillis() - saved.lastYtSyncAt > 15 * 60_000L)) {
                    syncYouTubeLibraryInternal()
                }
                if (saved.keepPlaylistsUpdated) {
                    autoUpdateDownloadedPlaylists()
                }
                if (saved.downloadLikedSongs) {
                    enqueueMissingLikedDownloads()
                }
                if (saved.webDavEnabled && WebDavConfig.isConfigured(saved.webDavUrl)) {
                    scanWebDavLibraryInternal(saved)
                }
                if (saved.smbEnabled && SmbConfig.isConfigured(saved.smbHost, saved.smbShare)) {
                    scanSmbLibraryInternal()
                }
                if (saved.workOutGenresEnabled) {
                    refreshArtistGenresBackground()
                }
                if (saved.customPartyServerUrl.isNotBlank()) {
                    container.listenTogetherRelay.probeHealth(saved.customPartyServerUrl)
                }
                if (saved.autoCheckUpdatesEnabled) {
                    launch {
                        delay(1_800L)
                        checkForUpdates(manual = false)
                    }
                }
            }
        }

        // Auto-refresh habit-based Hidden Gems when listening sessions or top tracks evolve
        viewModelScope.launch {
            combine(
                container.dao.observeAllListeningSessions(),
                container.dao.observeAllSongs(),
                settings.map { it.hideExplicitContent }.distinctUntilChanged()
            ) { sessions, songs, hideExplicit ->
                Triple(sessions, songs, hideExplicit)
            }.collectLatest { (sessions, songs, hideExplicit) ->
                val topArtists = sessions
                    .groupBy { it.artist }
                    .entries
                    .sortedByDescending { (_, list) -> list.sumOf { s -> s.listenedMs } }
                    .map { it.key }
                    .take(4)
                    .ifEmpty {
                        songs.filter { it.playCount >= 1 || it.isLiked }
                            .sortedByDescending { it.playCount }
                            .map { it.artist }
                            .distinct()
                            .take(4)
                    }
                val seedTracks = songs
                    .filter { (it.playCount >= 1 || it.isLiked) && it.source == TrackSource.YOUTUBE.name }
                    .sortedByDescending { it.lastPlayedAt ?: it.likedAt ?: 0L }
                    .take(4)
                    .map { it.toDomain() }
                val signature = "${sessions.size}|${topArtists.joinToString(",")}|${seedTracks.joinToString(",") { it.id }}|$hideExplicit"
                if (signature == lastHabitSignature && habitHiddenGems.value.isNotEmpty()) return@collectLatest
                if (topArtists.isEmpty() && seedTracks.isEmpty()) return@collectLatest

                delay(if (lastHabitSignature == null) 350L else 1800L)
                lastHabitSignature = signature
                val heavyIds = SmartPlaylistEngine.buildHeavyRotation(songs, sessions, limit = 10)
                    .mapTo(HashSet()) { it.id }
                val fresh = runCatching {
                    container.innertubeClient.discoverHiddenGemsForHabits(
                        seedTracks = seedTracks,
                        topArtists = topArtists,
                        excludeIds = heavyIds,
                        hideExplicit = hideExplicit,
                        limit = 20
                    )
                }.getOrDefault(emptyList())
                if (fresh.isNotEmpty()) {
                    habitHiddenGems.value = fresh
                }
            }
        }

        viewModelScope.launch {
            combine(playerState, settings, isMeteredNetwork) { pState, userSettings, metered ->
                Triple(pState.currentTrack, userSettings, metered)
            }.collectLatest { (track, userSettings, metered) ->
                viewModelScope.launch {
                    container.dynamicThemeEngine.updateFromArtwork(
                        track?.artworkUrl,
                        userSettings.dynamicArtworkTheme
                    )
                }
                if (track != null && track.id != lastLyricsTrackId) {
                    lastLyricsTrackId = track.id
                    fetchLyricsForTrack(track)
                } else if (track == null) {
                    lastLyricsTrackId = null
                    _lyricsState.value = null
                }

                if (track != null && track.id != lastBestPartTrackId) {
                    lastBestPartTrackId = track.id
                    bestPartJob?.cancel()
                    _bestPartTarget.value = null
                    val ytId = track.id.takeIf { track.source == TrackSource.YOUTUBE && it.isNotBlank() }
                    if (ytId != null) {
                        bestPartJob = viewModelScope.launch {
                            val dur = maxOf(track.durationMs, durationMsFlow.value)
                            val peakMs = container.innertubeClient.getMostReplayedPeakMs(ytId, dur)
                            if (peakMs != null && playerState.value.currentTrack?.id == track.id) {
                                _bestPartTarget.value = BestPartResolution(
                                    trackId = track.id,
                                    positionMs = peakMs,
                                    source = BestPartSource.MOST_REPLAYED
                                )
                            }
                        }
                    }
                } else if (track == null) {
                    lastBestPartTrackId = null
                    bestPartJob?.cancel()
                    _bestPartTarget.value = null
                }

                val allowMotionCover = track != null &&
                    userSettings.animatedCoverArt &&
                    !userSettings.reduceAnimation &&
                    (!metered || userSettings.canvasOverCellular)
                if (track == null || !allowMotionCover) {
                    motionCoverJob?.cancel()
                    lastMotionTrackKey = null
                    _motionCoverMedia.value = null
                } else {
                    val key = "${track.id}:${track.title}:${track.artist}:${track.album.orEmpty()}:sp=${userSettings.isSpotifyConnected}:pri=${userSettings.prioritizeSpotifyCanvas}:dis=${userSettings.disableSpotifyCanvas}"
                    if (key != lastMotionTrackKey) {
                        lastMotionTrackKey = key
                        _motionCoverMedia.value = null
                        motionCoverJob?.cancel()
                        motionCoverJob = viewModelScope.launch {
                            val resolved = container.motionCoverClient.resolveMotionCoverMedia(
                                track = track,
                                prioritizeSpotify = userSettings.prioritizeSpotifyCanvas,
                                disableSpotify = userSettings.disableSpotifyCanvas
                            )
                            com.velvetaudio.player.util.AppLogger.d(
                                "VelvetMotionCover",
                                "Resolved cover video [${resolved?.source?.name ?: "NONE"}] for '${track.title}' (${track.artist}): ${resolved?.url?.take(80)}"
                            )
                            if (playerState.value.currentTrack?.id == track.id) {
                                _motionCoverMedia.value = resolved
                            }
                        }
                    }
                }
            }
        }

        // Sync active lyric line & artwork accent into Home Screen Widgets (Expanded Widget + Tint)
        viewModelScope.launch {
            combine(
                playerState.map { Triple(it.currentTrack?.id, it.isPlaying, it.currentTrack) }.distinctUntilChanged(),
                positionMsFlow,
                lyricsState,
                lyricOffsetMs,
                artworkPalette.map { it.primaryAccent.toArgb() }.distinctUntilChanged(),
                settings.map { Pair(it.widgetDynamicTint, it.romanizedOnlyLyrics) }.distinctUntilChanged()
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val trackTriple = values[0] as Triple<String?, Boolean, Track?>
                val posMs = values[1] as Long
                val lyrDoc = values[2] as LyricsDocument?
                val offsetMs = values[3] as Long
                val accentArgb = values[4] as Int
                @Suppress("UNCHECKED_CAST")
                val cfgPair = values[5] as Pair<Boolean, Boolean>

                val line = if (lyrDoc == null || lyrDoc.syncedLines.isEmpty()) {
                    null
                } else {
                    val effectivePos = (posMs + offsetMs).coerceAtLeast(0L)
                    lyrDoc.syncedLines
                        .lastOrNull { it.timeMs <= effectivePos }
                        ?.let { l ->
                            if (cfgPair.second && !l.romanizedText.isNullOrBlank()) l.romanizedText else l.text
                        }
                }
                WidgetSyncSnapshot(
                    trackId = trackTriple.first,
                    isPlaying = trackTriple.second,
                    lyricLine = line,
                    accentArgb = accentArgb,
                    dynamicTint = cfgPair.first,
                    playerStateSnapshot = playerState.value
                )
            }
                .distinctUntilChanged { old, new ->
                    old.trackId == new.trackId &&
                        old.isPlaying == new.isPlaying &&
                        old.lyricLine == new.lyricLine &&
                        old.accentArgb == new.accentArgb &&
                        old.dynamicTint == new.dynamicTint
                }
                .flowOn(Dispatchers.Default)
                .collectLatest { snap ->
                    VelvetWidgetUpdater.updateWidgetMetadataContext(
                        lyricSnippet = snap.lyricLine,
                        accentColorArgb = snap.accentArgb,
                        useDynamicTint = snap.dynamicTint
                    )
                    if (snap.trackId != null && snap.lyricLine != lastWidgetSnippet) {
                        lastWidgetSnippet = snap.lyricLine
                        VelvetWidgetUpdater.updateAllWidgets(app, snap.playerStateSnapshot, snap.lyricLine, snap.accentArgb)
                    }
                }
        }

        // Automatic ListenBrainz & Last.fm Now Playing + 50% / 4min scrobbling
        viewModelScope.launch {
            var lastScrobbleCheckMs = 0L
            combine(playerState, positionMsFlow, durationMsFlow) { pState, pos, dur ->
                Triple(pState, pos, dur)
            }.collectLatest { (pState, pos, dur) ->
                val track = pState.currentTrack ?: return@collectLatest
                val s = settings.value
                val hasLb = !s.listenBrainzToken.isNullOrBlank()
                val hasLfm = !s.lastFmApiKey.isNullOrBlank() &&
                    !s.lastFmApiSecret.isNullOrBlank() &&
                    !s.lastFmSessionKey.isNullOrBlank()
                if (!hasLb && !hasLfm) return@collectLatest

                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                if (nowElapsed - lastScrobbleCheckMs < 1_500L && track.id == lastNowPlayingScrobbleId) {
                    return@collectLatest
                }
                lastScrobbleCheckMs = nowElapsed

                if (pState.isPlaying && track.id != lastNowPlayingScrobbleId) {
                    lastNowPlayingScrobbleId = track.id
                    lastCompletedScrobbleId = null
                    AppLogger.i("Scrobble", "Submitting NowPlaying id=${track.id} title='${track.title}' lb=$hasLb lfm=$hasLfm")
                    viewModelScope.launch(Dispatchers.IO) {
                        if (hasLb) {
                            container.scrobbleClient.submitListenBrainz(s.listenBrainzToken!!, track, isNowPlaying = true)
                        }
                        if (hasLfm) {
                            container.scrobbleClient.submitLastFm(
                                s.lastFmApiKey!!, s.lastFmApiSecret!!, s.lastFmSessionKey!!, track, isNowPlaying = true
                            )
                        }
                    }
                }

                val effectiveDur = maxOf(dur, track.durationMs)
                val thresholdMs = if (effectiveDur > 30_000L) {
                    minOf(effectiveDur / 2L, 240_000L)
                } else {
                    15_000L
                }
                if (pState.isPlaying && pos >= thresholdMs && track.id != lastCompletedScrobbleId) {
                    lastCompletedScrobbleId = track.id
                    AppLogger.i("Scrobble", "Submitting Listen id=${track.id} pos=${pos}ms threshold=${thresholdMs}ms lb=$hasLb lfm=$hasLfm")
                    viewModelScope.launch(Dispatchers.IO) {
                        if (hasLb) {
                            container.scrobbleClient.submitListenBrainz(s.listenBrainzToken!!, track, isNowPlaying = false)
                        }
                        if (hasLfm) {
                            container.scrobbleClient.submitLastFm(
                                s.lastFmApiKey!!, s.lastFmApiSecret!!, s.lastFmSessionKey!!, track, isNowPlaying = false
                            )
                        }
                    }
                }
            }
        }
    }

    fun refreshHome() {
        viewModelScope.launch {
            _homeState.value = _homeState.value.copy(isLoading = true, errorMessage = null)
            container.innertubeClient.getHomeSections()
                .onSuccess { sections ->
                    _homeState.value = HomeUiState(isLoading = false, sections = sections)
                }
                .onFailure { err ->
                    _homeState.value = HomeUiState(
                        isLoading = false,
                        sections = _homeState.value.sections,
                        errorMessage = err.localizedMessage ?: "Failed to load Home feed"
                    )
                }
        }
    }

    fun refreshExplore() {
        viewModelScope.launch {
            _exploreState.value = _exploreState.value.copy(isLoading = true, errorMessage = null)
            container.innertubeClient.getExploreSections()
                .onSuccess { (moods, sections) ->
                    _exploreState.value = ExploreUiState(
                        isLoading = false,
                        moods = moods,
                        sections = sections
                    )
                }
                .onFailure { err ->
                    _exploreState.value = _exploreState.value.copy(
                        isLoading = false,
                        errorMessage = err.localizedMessage ?: "Failed to load Explore"
                    )
                }
        }
    }

    // YouTube Music Account Connection & Sync
    fun connectYouTubeAccount(cookies: String) {
        viewModelScope.launch {
            _isSyncingYt.value = true
            _ytSyncStatus.value = "Verifying YouTube Music account..."
            container.innertubeClient.setSessionCookie(cookies)

            val accountInfo = container.innertubeClient.fetchAccountInfo().getOrNull()
            container.settingsRepository.saveYouTubeAccount(
                account = cookies,
                name = accountInfo?.name ?: "YouTube Music",
                handle = accountInfo?.handle,
                avatarUrl = accountInfo?.avatarUrl
            )
            syncYouTubeLibraryInternal()
            refreshHome()
        }
    }

    fun syncYouTubeLibrary() {
        viewModelScope.launch {
            if (_isSyncingYt.value) return@launch
            _isSyncingYt.value = true
            syncYouTubeLibraryInternal()
        }
    }

    private suspend fun syncYouTubeLibraryInternal() {
        _ytSyncStatus.value = "Syncing playlists & liked songs..."
        container.innertubeClient.syncYouTubeLibrary(container.dao)
            .onSuccess { res ->
                container.settingsRepository.updateYouTubeSyncTimestamp()
                _ytSyncStatus.value = "Synced ${res.playlistsSynced} playlists & ${res.likedSongsSynced} liked tracks"
                if (settings.value.keepPlaylistsUpdated) {
                    autoUpdateDownloadedPlaylists()
                }
                if (settings.value.downloadLikedSongs) {
                    enqueueMissingLikedDownloads()
                }
            }
            .onFailure { err ->
                _ytSyncStatus.value = err.localizedMessage ?: "Could not sync YouTube library"
            }
        _isSyncingYt.value = false
    }

    fun disconnectYouTubeAccount() {
        viewModelScope.launch {
            container.innertubeClient.setSessionCookie(null)
            container.settingsRepository.clearYouTubeAccount()
            _ytSyncStatus.value = null
            refreshHome()
        }
    }

    fun connectSpotifyAccount(spDcCookie: String, accessToken: String?, expiryMs: Long) {
        viewModelScope.launch {
            container.spotifyCanvasClient.setSession(spDcCookie, accessToken, expiryMs)
            val profile = if (!accessToken.isNullOrBlank()) {
                container.spotifyCanvasClient.fetchUserProfile(accessToken)
            } else {
                null
            }
            container.settingsRepository.saveSpotifyAccount(
                spDcCookie = spDcCookie,
                displayName = profile?.displayName ?: "Spotify",
                avatarUrl = profile?.avatarUrl,
                accessToken = accessToken,
                tokenExpiryMs = expiryMs
            )
            refreshMotionCoverForCurrentTrack()
        }
    }

    fun disconnectSpotifyAccount() {
        viewModelScope.launch {
            container.spotifyCanvasClient.setSession(null)
            container.settingsRepository.clearSpotifyAccount()
            refreshMotionCoverForCurrentTrack()
        }
    }

    private fun refreshMotionCoverForCurrentTrack() {
        val current = playerState.value.currentTrack ?: return
        val s = settings.value
        val allow = s.animatedCoverArt && !s.reduceAnimation && (!isMeteredNetwork.value || s.canvasOverCellular)
        if (!allow) return
        lastMotionTrackKey = null
        motionCoverJob?.cancel()
        motionCoverJob = viewModelScope.launch {
            val resolved = container.motionCoverClient.resolveMotionCoverMedia(
                track = current,
                prioritizeSpotify = s.prioritizeSpotifyCanvas,
                disableSpotify = s.disableSpotifyCanvas
            )
            if (playerState.value.currentTrack?.id == current.id) {
                _motionCoverMedia.value = resolved
            }
        }
    }

    fun dismissConnectPrompt() {
        viewModelScope.launch {
            container.settingsRepository.dismissConnectPrompt()
        }
    }

    // Spotify Playlist Importer
    fun startSpotifyImport(urlOrId: String) {
        viewModelScope.launch {
            _spotifyImportProgress.value = SpotifyImportProgress(isImporting = true)
            val metadataResult = container.spotifyImporter.fetchSpotifyPlaylist(urlOrId)
            val meta = metadataResult.getOrElse { err ->
                _spotifyImportProgress.value = SpotifyImportProgress(
                    isImporting = false,
                    errorMessage = err.localizedMessage ?: "Failed to read Spotify playlist"
                )
                return@launch
            }

            _spotifyImportProgress.value = SpotifyImportProgress(
                isImporting = true,
                playlistTitle = meta.title,
                matchedCount = 0,
                totalCount = meta.tracks.size
            )

            val matchedTracks = container.spotifyImporter.matchTracksOnYouTube(
                seeds = meta.tracks,
                fallbackCoverUrl = meta.coverUrl
            ) { completed, total ->
                _spotifyImportProgress.value = _spotifyImportProgress.value.copy(
                    matchedCount = completed,
                    totalCount = total
                )
            }

            if (matchedTracks.isEmpty()) {
                _spotifyImportProgress.value = SpotifyImportProgress(
                    isImporting = false,
                    playlistTitle = meta.title,
                    errorMessage = "Could not match any tracks from this playlist"
                )
                return@launch
            }

            val playlistId = container.dao.insertPlaylist(
                PlaylistEntity(
                    name = meta.title,
                    description = "Imported from Spotify • ${meta.subtitle}",
                    customCoverUri = meta.coverUrl
                )
            )
            matchedTracks.forEach { track ->
                container.dao.addTrackToPlaylist(playlistId, SongEntity.fromDomain(track))
            }

            _spotifyImportProgress.value = SpotifyImportProgress(
                isImporting = false,
                playlistTitle = meta.title,
                matchedCount = matchedTracks.size,
                totalCount = meta.tracks.size,
                importedPlaylistId = playlistId
            )
        }
    }

    fun resetSpotifyImportState() {
        _spotifyImportProgress.value = SpotifyImportProgress()
    }

    fun updateSearchQuery(newQuery: String) {
        val trimmed = newQuery.trim()
        suggestionJob?.cancel()
        autoSearchJob?.cancel()
        if (trimmed.isBlank()) {
            searchJob?.cancel()
            _searchState.value = _searchState.value.copy(
                query = newQuery,
                suggestions = emptyList(),
                results = emptyList(),
                isSearching = false,
                errorMessage = null
            )
            return
        }
        _searchState.value = _searchState.value.copy(query = newQuery, errorMessage = null)
        suggestionJob = viewModelScope.launch {
            delay(120L)
            val suggestions = container.innertubeClient.getSearchSuggestions(trimmed)
            if (_searchState.value.query.trim() == trimmed) {
                _searchState.value = _searchState.value.copy(suggestions = suggestions)
            }
        }
        if (trimmed.length >= 2) {
            autoSearchJob = viewModelScope.launch {
                delay(380L)
                if (_searchState.value.query.trim() == trimmed) {
                    executeSearchInternal(
                        targetQuery = trimmed,
                        targetFilter = _searchState.value.filter,
                        saveHistory = false,
                        clearSuggestions = false
                    )
                }
            }
        } else {
            searchJob?.cancel()
            _searchState.value = _searchState.value.copy(results = emptyList(), isSearching = false)
        }
    }

    fun setSearchFilter(filter: SearchFilter) {
        _searchState.value = _searchState.value.copy(filter = filter)
        if (_searchState.value.query.isNotBlank()) {
            executeSearch(_searchState.value.query, filter)
        }
    }

    fun executeSearch(
        queryOverride: String? = null,
        filterOverride: SearchFilter? = null
    ) {
        val targetQuery = (queryOverride ?: _searchState.value.query).trim()
        val targetFilter = filterOverride ?: _searchState.value.filter
        if (targetQuery.isBlank()) return
        suggestionJob?.cancel()
        autoSearchJob?.cancel()
        executeSearchInternal(
            targetQuery = targetQuery,
            targetFilter = targetFilter,
            saveHistory = true,
            clearSuggestions = true
        )
    }

    private fun executeSearchInternal(
        targetQuery: String,
        targetFilter: SearchFilter,
        saveHistory: Boolean,
        clearSuggestions: Boolean
    ) {
        searchJob?.cancel()
        val previousState = _searchState.value
        _searchState.value = previousState.copy(
            query = if (clearSuggestions) targetQuery else previousState.query,
            filter = targetFilter,
            isSearching = clearSuggestions || previousState.results.isEmpty(),
            suggestions = if (clearSuggestions) emptyList() else previousState.suggestions,
            errorMessage = null
        )

        searchJob = viewModelScope.launch {
            val startedMs = android.os.SystemClock.elapsedRealtime()
            if (saveHistory) {
                launch { container.dao.saveSearchQuery(SearchHistoryEntity(query = targetQuery)) }
            }

            val s = settings.value
            val ytDeferred = async {
                container.innertubeClient.search(
                    query = targetQuery,
                    filter = targetFilter,
                    hideExplicit = s.hideExplicitContent
                )
            }
            val extrasDeferred = if (targetFilter == SearchFilter.ALL || targetFilter == SearchFilter.SONGS) {
                async {
                    coroutineScope {
                        val addonJobs = s.addons.filter { it.enabled }.map { addonCfg ->
                            async {
                                withTimeoutOrNull(2_800L) {
                                    container.addonClient.searchTracks(addonCfg, targetQuery, s.wifiAudioQuality)
                                        .take(4)
                                        .map { t ->
                                            DiscoveryItem(
                                                id = t.id,
                                                title = t.title,
                                                subtitle = "${t.artist} • ${addonCfg.name.ifBlank { "Addon" }}",
                                                artworkUrl = t.artworkUrl,
                                                type = DiscoveryItemType.SONG,
                                                durationMs = t.durationMs,
                                                isExplicit = t.isExplicit
                                            )
                                        }
                                } ?: emptyList()
                            }
                        }
                        val jioJob = if (s.jiosaavnSourceEnabled) {
                            async {
                                withTimeoutOrNull(2_800L) {
                                    container.jioSaavnClient.searchTracks(targetQuery, limit = 5).map { t ->
                                        DiscoveryItem(
                                            id = t.id,
                                            title = t.title,
                                            subtitle = "${t.artist} • JioSaavn",
                                            artworkUrl = t.artworkUrl,
                                            type = DiscoveryItemType.SONG,
                                            durationMs = t.durationMs,
                                            isExplicit = t.isExplicit
                                        )
                                    }
                                } ?: emptyList()
                            }
                        } else {
                            null
                        }
                        val out = ArrayList<DiscoveryItem>()
                        addonJobs.awaitAll().forEach { out += it }
                        jioJob?.await()?.let { out += it }
                        out
                    }
                }
            } else {
                null
            }

            // Publish YouTube Music results immediately without blocking on slower third-party addons
            val ytResult = ytDeferred.await()
            if (_searchState.value.query.trim() != targetQuery || _searchState.value.filter != targetFilter) {
                return@launch
            }
            val ytItems = ytResult.getOrNull()
            if (ytItems != null) {
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    results = ytItems,
                    errorMessage = null
                )
            }

            val extraSongs = extrasDeferred?.await().orEmpty()
            if (_searchState.value.query.trim() != targetQuery || _searchState.value.filter != targetFilter) {
                return@launch
            }
            val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedMs
            if (extraSongs.isNotEmpty()) {
                val base = ytItems.orEmpty()
                val merged = (extraSongs + base).distinctBy { it.id }
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    results = merged,
                    errorMessage = null
                )
                AppLogger.i("Search", "query='$targetQuery' filter=$targetFilter auto=${!saveHistory} count=${merged.size} extras=${extraSongs.size} ms=$elapsedMs")
            } else if (ytItems == null) {
                val err = ytResult.exceptionOrNull()
                AppLogger.w("Search", "query='$targetQuery' filter=$targetFilter auto=${!saveHistory} failed ms=$elapsedMs msg=${err?.message}")
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    errorMessage = err?.localizedMessage ?: "Search failed"
                )
            } else {
                AppLogger.i("Search", "query='$targetQuery' filter=$targetFilter auto=${!saveHistory} count=${ytItems.size} ms=$elapsedMs")
            }
        }
    }

    fun deleteSearchHistoryQuery(query: String) {
        viewModelScope.launch { container.dao.deleteSearchQuery(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { container.dao.clearSearchHistory() }
    }

    fun loadCollectionDetail(browseId: String) {
        viewModelScope.launch {
            _isCollectionLoading.value = true
            _collectionDetail.value = null
            container.innertubeClient.getCollectionDetail(browseId)
                .onSuccess { detail ->
                    _collectionDetail.value = detail
                    _isCollectionLoading.value = false
                }
                .onFailure {
                    _isCollectionLoading.value = false
                }
        }
    }

    fun openArtistForTrack(
        track: Track,
        onOpenCollection: (String) -> Unit,
        onFallbackSearch: (String) -> Unit
    ) {
        val primary = com.velvetaudio.player.domain.model.splitArtistCredits(track.artist, track.title)
            .firstOrNull()
            ?: track.artist
        openArtistByName(
            artistName = primary,
            sourceTrack = track,
            onOpenCollection = onOpenCollection,
            onFallbackSearch = onFallbackSearch
        )
    }

    fun openArtistByName(
        artistName: String,
        sourceTrack: Track? = null,
        onOpenCollection: (String) -> Unit,
        onFallbackSearch: (String) -> Unit
    ) {
        val cleanName = artistName
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (com.velvetaudio.player.domain.model.isPlaceholderArtistName(cleanName)) return

        if (sourceTrack != null) {
            val firstCredit = com.velvetaudio.player.domain.model
                .splitArtistCredits(sourceTrack.artist, sourceTrack.title)
                .firstOrNull()
            val directId = sourceTrack.artistId?.takeIf { it.startsWith("UC") }
            if (directId != null && (firstCredit == null || firstCredit.equals(cleanName, ignoreCase = true))) {
                onOpenCollection(directId)
                return
            }
        }

        resolvedArtistBrowseCache[cleanName.lowercase()]?.let { cachedId ->
            onOpenCollection(cachedId)
            return
        }

        viewModelScope.launch {
            val matches = container.innertubeClient
                .search(cleanName, SearchFilter.ARTISTS, hideExplicit = false)
                .getOrDefault(emptyList())
            val best = matches.firstOrNull {
                it.type == DiscoveryItemType.ARTIST &&
                    !it.browseId.isNullOrBlank() &&
                    it.title.equals(cleanName, ignoreCase = true)
            } ?: matches.firstOrNull {
                it.type == DiscoveryItemType.ARTIST && !it.browseId.isNullOrBlank()
            }
            val browseId = best?.browseId
            if (!browseId.isNullOrBlank()) {
                resolvedArtistBrowseCache[cleanName.lowercase()] = browseId
                onOpenCollection(browseId)
            } else {
                onFallbackSearch(cleanName)
            }
        }
    }

    fun scanLocalLibrary() {
        viewModelScope.launch {
            _isScanningLocal.value = true
            container.localScanner.scanDeviceAudio(settings.value.minLocalDurationSeconds)
            _isScanningLocal.value = false
        }
    }

    fun importLocalAudioUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            var displayName = "Local Audio"
            app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameCol >= 0 && cursor.moveToFirst()) {
                    displayName = cursor.getString(nameCol) ?: displayName
                }
            }
            val cleanTitle = displayName.substringBeforeLast(".")
            val track = Track(
                id = "doc_${uri.toString().hashCode()}",
                title = cleanTitle,
                artist = "Local File",
                source = TrackSource.LOCAL,
                localUri = uri.toString(),
                qualityBadge = if (displayName.endsWith(".flac", true)) {
                    AudioQualityBadge.LOSSLESS
                } else {
                    AudioQualityBadge.LOCAL
                },
                hasVideo = false
            )
            container.dao.upsertSong(SongEntity.fromDomain(track))
            container.playbackEngine.playTrack(track)
        }
    }

    private fun fetchLyricsForTrack(track: Track) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _isLyricsLoading.value = true
            _isRomanizingLyrics.value = false
            _isTranslatingLyrics.value = false
            _lyricsState.value = null
            var fetched = container.lrclibClient.getLyrics(track)
            _lyricsState.value = fetched
            _isLyricsLoading.value = false
            if (fetched != null && fetched.hasSyncedLyrics &&
                _bestPartTarget.value?.trackId != track.id &&
                playerState.value.currentTrack?.id == track.id
            ) {
                val dur = maxOf(track.durationMs, durationMsFlow.value)
                BestPartAnalyzer.findChorusHookMs(fetched.syncedLines, dur)?.let { chorusMs ->
                    _bestPartTarget.value = BestPartResolution(
                        trackId = track.id,
                        positionMs = chorusMs,
                        source = BestPartSource.CHORUS_HOOK
                    )
                }
            }
            val shouldRomanize = _isRomanizeEnabled.value || settings.value.romanizedOnlyLyrics
            if (shouldRomanize && fetched != null &&
                !fetched.hasRomanizedLyrics && LyricsRomanizer.documentNeedsRomanization(fetched)
            ) {
                _isRomanizeEnabled.value = true
                _isRomanizingLyrics.value = true
                val romanized = container.lyricsRomanizer.romanizeDocument(fetched)
                if (_lyricsState.value?.trackId == fetched.trackId) {
                    _lyricsState.value = romanized
                    fetched = romanized
                }
                _isRomanizingLyrics.value = false
            }
            if (_isTranslateEnabled.value && fetched != null && !fetched.isInstrumental) {
                val targetTag = resolveTargetTranslationTag(
                    configuredCode = settings.value.translationLanguageCode,
                    contentLanguageCode = settings.value.contentLanguageCode
                )
                _isTranslatingLyrics.value = true
                val translated = container.lyricsTranslator.translateDocument(fetched, targetTag)
                if (_lyricsState.value?.trackId == fetched.trackId) {
                    _lyricsState.value = translated
                }
                _isTranslatingLyrics.value = false
            }
        }
    }

    fun toggleLyricsTranslation() {
        val nextEnabled = !_isTranslateEnabled.value
        _isTranslateEnabled.value = nextEnabled
        if (!nextEnabled) return
        val currentDoc = _lyricsState.value ?: return
        if (currentDoc.isInstrumental) return
        val targetTag = resolveTargetTranslationTag(
            configuredCode = settings.value.translationLanguageCode,
            contentLanguageCode = settings.value.contentLanguageCode
        )
        if (currentDoc.hasTranslatedLyrics &&
            currentDoc.translatedLanguageTag.equals(targetTag, ignoreCase = true)
        ) return
        viewModelScope.launch {
            _isTranslatingLyrics.value = true
            val translated = container.lyricsTranslator.translateDocument(currentDoc, targetTag)
            if (_lyricsState.value?.trackId == currentDoc.trackId) {
                _lyricsState.value = translated
            }
            _isTranslatingLyrics.value = false
        }
    }

    fun toggleLyricsRomanization() {
        val nextEnabled = !_isRomanizeEnabled.value
        _isRomanizeEnabled.value = nextEnabled
        if (!nextEnabled) {
            if (settings.value.romanizedOnlyLyrics) {
                viewModelScope.launch { container.settingsRepository.setRomanizedOnlyLyrics(false) }
            }
            return
        }
        ensureCurrentLyricsRomanized()
    }

    fun setRomanizedOnlyLyrics(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setRomanizedOnlyLyrics(enabled)
        }
        if (enabled) {
            _isRomanizeEnabled.value = true
            ensureCurrentLyricsRomanized()
        }
    }

    fun toggleRomanizedOnlyLyrics() {
        setRomanizedOnlyLyrics(!settings.value.romanizedOnlyLyrics)
    }

    private fun ensureCurrentLyricsRomanized() {
        val currentDoc = _lyricsState.value ?: return
        if (currentDoc.hasRomanizedLyrics || !LyricsRomanizer.documentNeedsRomanization(currentDoc)) return
        viewModelScope.launch {
            _isRomanizingLyrics.value = true
            val romanized = container.lyricsRomanizer.romanizeDocument(currentDoc)
            if (_lyricsState.value?.trackId == currentDoc.trackId) {
                _lyricsState.value = romanized
            }
            _isRomanizingLyrics.value = false
        }
    }

    fun refreshAudioPipeline() {
        container.playbackEngine.audioPipelineManager.refreshHardwareRoute()
    }

    fun exportLyricQuoteCard(track: Track, lines: List<String>) {
        viewModelScope.launch {
            LyricCardExporter.exportAndShare(
                context = app,
                track = track,
                lyricLines = lines,
                palette = artworkPalette.value
            )
        }
    }

    // Playback actions — tapping a song from Search or Discovery seeds Up-Next Radio rather than queueing siblings
    fun playDiscoveryItem(item: DiscoveryItem, contextTracks: List<Track> = emptyList()) {
        if (item.type == DiscoveryItemType.SONG || item.type == DiscoveryItemType.VIDEO) {
            val clickedTrack = when {
                AddonClient.decodeAddonTrackId(item.id) != null -> item.toTrack().copy(
                    source = TrackSource.ADDON,
                    artist = item.subtitle.substringBefore(" • ").ifBlank { "Addon" },
                    hasVideo = false
                )
                item.id.startsWith("saavn:") -> item.toTrack().copy(
                    source = TrackSource.JIOSAAVN,
                    artist = item.subtitle.substringBefore(" • ").ifBlank { "JioSaavn" },
                    hasVideo = false
                )
                else -> item.toTrack()
            }
            val allowVideo = clickedTrack.source == TrackSource.YOUTUBE &&
                item.type == DiscoveryItemType.VIDEO &&
                !settings.value.preferMusicOnlyVersion
            container.playbackEngine.playSingleTrackSeeded(
                track = clickedTrack,
                startInVideoMode = allowVideo
            )
        }
    }

    fun playSingleTrack(track: Track) =
        container.playbackEngine.playSingleTrackSeeded(track)

    fun playQueue(tracks: List<Track>, startIndex: Int = 0) =
        container.playbackEngine.playQueue(tracks, startIndex)

    fun playNext(track: Track) = container.playbackEngine.playNext(track)
    fun addToQueue(track: Track) = container.playbackEngine.addToQueue(track)
    fun removeFromQueue(index: Int) = container.playbackEngine.removeFromQueue(index)
    fun moveQueueItem(from: Int, to: Int) = container.playbackEngine.moveQueueItem(from, to)
    fun jumpToQueueIndex(index: Int) = container.playbackEngine.jumpToQueueIndex(index)
    fun togglePlayPause() = container.playbackEngine.togglePlayPause()
    fun seekTo(posMs: Long) = container.playbackEngine.seekTo(posMs)
    fun skipToNext() = container.playbackEngine.skipToNext()
    fun skipToPrevious() = container.playbackEngine.skipToPrevious()
    fun mixNow() = container.playbackEngine.mixNow()
    fun hasNext(): Boolean = container.playbackEngine.hasNext()
    fun toggleShuffle() = container.playbackEngine.toggleShuffle()
    fun cycleRepeatMode() = container.playbackEngine.cycleRepeatMode()
    fun setPlayerViewMode(mode: PlayerViewMode) = container.playbackEngine.setViewMode(mode)
    fun setPlaybackSpeed(speed: Float) = container.playbackEngine.setPlaybackSpeed(speed)
    fun setPlaybackPitch(pitch: Float) = container.playbackEngine.setPlaybackPitch(pitch)
    fun setReverbPreset(preset: ReverbPreset) = container.playbackEngine.setReverbPreset(preset)
    fun applyAudioMoodPreset(preset: AudioMoodPreset) = container.playbackEngine.applyAudioMoodPreset(preset)
    fun setSkipSilence(enabled: Boolean) = container.playbackEngine.setSkipSilence(enabled)
    fun setSleepTimer(minutes: Int?, endOfTrack: Boolean = false) =
        container.playbackEngine.setSleepTimer(minutes, endOfTrack)

    // Ambient Soundscape Mixer
    fun setAmbientEnabled(enabled: Boolean) = container.ambientMixerEngine.setEnabled(enabled)
    fun setAmbientMasterVolume(vol: Float) = container.ambientMixerEngine.setMasterVolume(vol)
    fun setAmbientLayerLevel(type: AmbientSoundType, level: Float) =
        container.ambientMixerEngine.setLayerLevel(type, level)

    // Library / Favorites / Playlists / Downloads
    fun toggleLike(track: Track) {
        viewModelScope.launch {
            val existing = container.dao.getSongById(track.id)
            val newLiked = !(existing?.isLiked ?: track.isLiked)
            if (existing == null) {
                container.dao.upsertSong(
                    SongEntity.fromDomain(
                        track.copy(isLiked = newLiked),
                        likedAt = if (newLiked) System.currentTimeMillis() else null
                    )
                )
            } else {
                container.dao.updateLiked(
                    songId = track.id,
                    liked = newLiked,
                    likedAt = if (newLiked) System.currentTimeMillis() else null
                )
            }
            if (playerState.value.currentTrack?.id == track.id) {
                container.playbackEngine.refreshCurrentTrackLikeState(newLiked)
            }
            if (newLiked && settings.value.downloadLikedSongs && track.downloadedPath.isNullOrBlank()) {
                val s = settings.value
                if (!(s.wifiOnlyDownloads && isMobileNetworkActive.value)) {
                    container.downloadManager.enqueueDownload(
                        track = track,
                        qualityPreference = s.downloadQuality,
                        exportCompatible = s.exportCompatibleDownloads,
                        autoCacheLyrics = s.autoCacheOfflineLyrics
                    )
                }
            }
        }
    }

    fun toggleDownload(track: Track) {
        if (track.source == TrackSource.LOCAL) return
        if (!track.downloadedPath.isNullOrBlank()) {
            container.downloadManager.cancelOrDeleteDownload(track)
        } else {
            val s = settings.value
            if (s.wifiOnlyDownloads && isMobileNetworkActive.value) return
            container.downloadManager.enqueueDownload(
                track = track,
                qualityPreference = s.downloadQuality,
                exportCompatible = s.exportCompatibleDownloads,
                autoCacheLyrics = s.autoCacheOfflineLyrics
            )
        }
        viewModelScope.launch {
            delay(500L)
            refreshStorageStats()
        }
    }

    fun createPlaylist(name: String, description: String = "", initialTrack: Track? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = container.dao.insertPlaylist(
                PlaylistEntity(name = name.trim(), description = description.trim())
            )
            if (initialTrack != null) {
                container.dao.addTrackToPlaylist(id, SongEntity.fromDomain(initialTrack))
            }
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        viewModelScope.launch {
            container.dao.addTrackToPlaylist(playlistId, SongEntity.fromDomain(track))
            val s = settings.value
            if (s.keepPlaylistsUpdated &&
                track.source == TrackSource.YOUTUBE &&
                track.downloadedPath.isNullOrBlank() &&
                !(s.wifiOnlyDownloads && isMobileNetworkActive.value)
            ) {
                val existingOffline = withContext(Dispatchers.IO) {
                    container.dao.observePlaylistSongs(playlistId).first().any { !it.downloadedPath.isNullOrBlank() }
                }
                if (existingOffline) {
                    container.downloadManager.enqueueDownload(
                        track = track,
                        qualityPreference = s.downloadQuality,
                        exportCompatible = s.exportCompatibleDownloads,
                        autoCacheLyrics = s.autoCacheOfflineLyrics
                    )
                }
            }
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            container.dao.removeSongFromPlaylist(playlistId, trackId)
        }
    }

    fun updatePlaylistCover(playlistId: Long, coverUri: Uri?) {
        viewModelScope.launch {
            if (coverUri != null) {
                runCatching {
                    app.contentResolver.takePersistableUriPermission(
                        coverUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            container.dao.updatePlaylistCover(
                playlistId = playlistId,
                coverUri = coverUri?.toString(),
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            container.dao.deletePlaylist(playlistId)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            container.dao.renamePlaylist(playlistId, clean, System.currentTimeMillis())
        }
    }

    fun reorderPlaylistTracks(playlistId: Long, orderedSongIds: List<String>) {
        if (orderedSongIds.isEmpty()) return
        viewModelScope.launch {
            container.dao.reorderPlaylistSongs(playlistId, orderedSongIds)
        }
    }

    fun updateTrackMetadata(trackId: String, title: String, artist: String, album: String?) {
        val cleanTitle = title.trim().ifBlank { return }
        val cleanArtist = artist.trim().ifBlank { "Unknown Artist" }
        val cleanAlbum = album?.trim()?.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.dao.updateTrackMetadata(trackId, cleanTitle, cleanArtist, cleanAlbum)
            }
            container.playbackEngine.updateTrackMetadataInQueue(trackId, cleanTitle, cleanArtist, cleanAlbum)
        }
    }

    fun saveSmartMixAsPlaylist(mix: SmartMix) {
        if (mix.tracks.isEmpty()) return
        viewModelScope.launch {
            val newId = container.dao.insertPlaylist(
                PlaylistEntity(name = mix.title, description = mix.subtitle)
            )
            mix.tracks.forEach { tr ->
                container.dao.addTrackToPlaylist(newId, SongEntity.fromDomain(tr))
            }
        }
    }

    private val rewindAudioController by lazy {
        com.velvetaudio.player.player.RewindStoryAudioController(
            context = app,
            innertubeClient = container.innertubeClient,
            lrclibClient = container.lrclibClient,
            streamResolver = container.streamResolver,
            sourceCoordinator = container.sourceCoordinator
        )
    }

    val rewindAudioState: StateFlow<com.velvetaudio.player.player.RewindStoryAudioState>
        get() = rewindAudioController.state

    private var rewindPausedMainPlayback = false

    fun onRewindStoryOpened() {
        val wasPlaying = playerState.value.isPlaying
        rewindPausedMainPlayback = wasPlaying
        if (wasPlaying) {
            container.playbackEngine.pause()
        }
        AppLogger.i("RewindStory", "Opened Velvet Rewind story session (pausedMain=$wasPlaying)")
    }

    fun onRewindSlideSelected(pageIndex: Int) {
        val insights = insightsSummary.value
        val gems = hiddenGems.value
        val recents = recentlyPlayed.value
        val liked = likedSongs.value
        val (selectedTrack, preferBestPart) = when (pageIndex) {
            0 -> (insights.topTracks.firstOrNull() ?: recents.firstOrNull() ?: playerState.value.currentTrack) to false
            1 -> (insights.topTracks.firstOrNull() ?: recents.firstOrNull()) to true
            2 -> (insights.topTracks.getOrNull(1) ?: insights.topTracks.firstOrNull() ?: recents.firstOrNull()) to true
            3 -> {
                val topArtistName = insights.topArtists.firstOrNull()?.artist
                val artistTrack = if (!topArtistName.isNullOrBlank()) {
                    (insights.topTracks + recents + liked + gems).firstOrNull {
                        it.artist.contains(topArtistName, ignoreCase = true)
                    }
                } else {
                    null
                }
                (artistTrack ?: insights.topTracks.firstOrNull() ?: recents.firstOrNull()) to true
            }
            4 -> (gems.firstOrNull() ?: insights.topTracks.lastOrNull() ?: recents.firstOrNull()) to true
            else -> (liked.firstOrNull() ?: insights.topTracks.firstOrNull() ?: recents.firstOrNull()) to true
        }
        AppLogger.i(
            "RewindStory",
            "Slide $pageIndex -> track='${selectedTrack?.title}' (${selectedTrack?.id}) bestPart=$preferBestPart"
        )
        rewindAudioController.playTrackForSlide(
            track = selectedTrack,
            preferBestPart = preferBestPart,
            settings = settings.value
        )
    }

    fun setRewindStoryHoldPaused(paused: Boolean) {
        rewindAudioController.setHoldPaused(paused)
    }

    fun toggleRewindStoryMute() {
        rewindAudioController.toggleMute()
    }

    fun onRewindStoryClosed() {
        AppLogger.i("RewindStory", "Closed Velvet Rewind story session (resumeMain=$rewindPausedMainPlayback)")
        rewindAudioController.stopAndRelease()
        if (rewindPausedMainPlayback) {
            rewindPausedMainPlayback = false
            container.playbackEngine.play()
        }
    }

    override fun onCleared() {
        super.onCleared()
        rewindAudioController.stopAndRelease()
    }

    fun saveRewindTopMixAsPlaylist() {
        val tracks = insightsSummary.value.topTracks.take(20)
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val newId = container.dao.insertPlaylist(
                PlaylistEntity(name = "Velvet Rewind · Heavy Rotation", description = "Saved from your VelvetAudio Insights")
            )
            tracks.forEach { tr ->
                container.dao.addTrackToPlaylist(newId, SongEntity.fromDomain(tr))
            }
        }
    }

    fun observePlaylist(playlistId: Long): Flow<PlaylistEntity?> =
        container.dao.observePlaylist(playlistId)

    fun observePlaylistSongs(playlistId: Long): Flow<List<Track>> =
        container.dao.observePlaylistSongs(playlistId).map { list -> list.map { it.toDomain() } }

    // Equalizer & Multi-Band DSP + Auto Device Profiles
    fun setEqualizerEnabled(enabled: Boolean) = container.equalizerManager.setEnabled(enabled)
    fun setUseParametric10Band(enabled: Boolean) = container.equalizerManager.setUseParametric10Band(enabled)
    fun applyEqualizerPreset(preset: String) = container.equalizerManager.applyPreset(preset)
    fun setEqualizerBandLevel(bandIndex: Int, levelMb: Int) =
        container.equalizerManager.setBandLevel(bandIndex, levelMb)
    fun setPreampGainDb(gainDb: Float) = container.equalizerManager.setPreampGainDb(gainDb)
    fun setChannelBalance(balance: Float) = container.playbackEngine.setChannelBalance(balance)
    fun setVocalCutEnabled(enabled: Boolean) = container.playbackEngine.setVocalCutEnabled(enabled)

    fun setBassBoost(strength: Int) = container.equalizerManager.setBassBoost(strength)
    fun setVirtualizer(strength: Int) = container.equalizerManager.setVirtualizer(strength)

    fun setAbLoopPointA() = container.playbackEngine.setAbLoopPointA()
    fun setAbLoopPointB() = container.playbackEngine.setAbLoopPointB()
    fun clearAbLoop() = container.playbackEngine.clearAbLoop()
    fun toggleAbLoopQuick() = container.playbackEngine.toggleAbLoopQuick()

    fun setAutoDeviceProfilesEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setAutoDeviceProfilesEnabled(enabled) }

    fun saveCurrentDeviceAudioProfile() {
        val snap = audioPipelineSnapshot.value
        val s = settings.value
        val profile = container.equalizerManager.exportProfile(
            deviceKey = snap.deviceKey,
            deviceLabel = snap.deviceName,
            routeCategoryName = snap.routeCategory.name,
            bitPerfectMode = s.bitPerfectMode,
            spatialAtmosEnabled = s.spatialAtmosEnabled
        )
        viewModelScope.launch {
            container.settingsRepository.upsertDeviceProfile(profile)
        }
    }

    fun deleteDeviceAudioProfile(deviceKey: String) =
        viewModelScope.launch { container.settingsRepository.deleteDeviceProfile(deviceKey) }

    fun adjustLyricOffset(deltaMs: Long) {
        val trackId = playerState.value.currentTrack?.id ?: return
        val currentOffset = settings.value.lyricOffsetsMs[trackId] ?: 0L
        viewModelScope.launch {
            container.settingsRepository.setLyricOffsetMs(trackId, currentOffset + deltaMs)
        }
    }

    fun resetLyricOffset() {
        val trackId = playerState.value.currentTrack?.id ?: return
        viewModelScope.launch {
            container.settingsRepository.setLyricOffsetMs(trackId, 0L)
        }
    }

    fun setAutoCacheOfflineLyrics(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setAutoCacheOfflineLyrics(enabled) }

    fun setWidgetDynamicTint(enabled: Boolean) =
        viewModelScope.launch {
            container.settingsRepository.setWidgetDynamicTint(enabled)
            VelvetWidgetUpdater.updateWidgetMetadataContext(
                VelvetWidgetUpdater.lastLyricSnippet,
                VelvetWidgetUpdater.lastAccentColorArgb,
                enabled
            )
            VelvetWidgetUpdater.updateAllWidgets(app, playerState.value)
        }

    fun connectListenBrainz(token: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            container.scrobbleClient.validateListenBrainzToken(token)
                .onSuccess { user ->
                    container.settingsRepository.saveListenBrainzCredentials(token, user)
                    onResult(true, "Connected ListenBrainz as $user")
                }
                .onFailure { err ->
                    onResult(false, err.localizedMessage ?: "Invalid ListenBrainz token")
                }
        }
    }

    fun disconnectListenBrainz() =
        viewModelScope.launch { container.settingsRepository.saveListenBrainzCredentials(null, null) }

    fun connectLastFm(
        apiKey: String,
        apiSecret: String,
        username: String,
        password: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            container.scrobbleClient.getLastFmMobileSession(apiKey, apiSecret, username, password)
                .onSuccess { (sessionKey, name) ->
                    container.settingsRepository.saveLastFmCredentials(apiKey, apiSecret, sessionKey, name)
                    onResult(true, "Connected Last.fm as $name")
                }
                .onFailure { err ->
                    onResult(false, err.localizedMessage ?: "Could not sign in to Last.fm")
                }
        }
    }

    fun disconnectLastFm() =
        viewModelScope.launch { container.settingsRepository.saveLastFmCredentials("", "", "", "") }

    fun toggleShuffleLikedAndPlay() {
        val list = likedSongs.value
        if (list.isNotEmpty()) {
            playQueue(list.shuffled(), 0)
        }
    }

    fun resumeLastQueueOrRecent() {
        val pState = playerState.value
        if (pState.currentTrack != null) {
            if (!pState.isPlaying) togglePlayPause()
            return
        }
        val fallback = recentlyPlayed.value.ifEmpty { likedSongs.value }.ifEmpty { localSongs.value }
        if (fallback.isNotEmpty()) playQueue(fallback, 0)
    }

    fun setCrossfadeSeconds(seconds: Int) =
        viewModelScope.launch { container.settingsRepository.setCrossfadeSeconds(seconds) }

    fun setAutomixEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setAutomixEnabled(enabled) }

    fun setAutomixPerformanceMode(mode: AutomixPerformanceMode) =
        viewModelScope.launch { container.settingsRepository.setAutomixPerformanceMode(mode) }

    fun setSmartAudioAlignment(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setSmartAudioAlignment(enabled) }

    fun setProgressiveBlurEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setProgressiveBlurEnabled(enabled) }

    fun setCanvasOverCellular(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setCanvasOverCellular(enabled) }

    fun setTranslationLanguageCode(code: String) {
        viewModelScope.launch {
            container.settingsRepository.setTranslationLanguageCode(code)
            if (_isTranslateEnabled.value) {
                val doc = _lyricsState.value ?: return@launch
                if (!doc.isInstrumental) {
                    val resolved = resolveTargetTranslationTag(code, settings.value.contentLanguageCode)
                    _isTranslatingLyrics.value = true
                    val translated = container.lyricsTranslator.translateDocument(doc, resolved)
                    if (_lyricsState.value?.trackId == doc.trackId) {
                        _lyricsState.value = translated
                    }
                    _isTranslatingLyrics.value = false
                }
            }
        }
    }

    fun setWorkOutGenresEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setWorkOutGenresEnabled(enabled)
            if (enabled) refreshArtistGenresBackground()
        }
    }

    fun refreshArtistGenresBackground() {
        viewModelScope.launch {
            val artists = container.dao.observeTopArtists(12).first().map { it.artist }
            val updated = container.artistGenreClient.enrichArtists(
                artistNames = artists,
                enabled = settings.value.workOutGenresEnabled
            )
            if (updated) genreRevision.value += 1
        }
    }

    fun setJiosaavnSourceEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setJiosaavnSourceEnabled(enabled) }

    fun setTrackLengthToleranceSeconds(seconds: Int) =
        viewModelScope.launch { container.settingsRepository.setTrackLengthToleranceSeconds(seconds) }

    fun addOrTestAddon(rawUrl: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val normalized = AddonClient.normalizeBaseUrl(rawUrl)
            val result = container.addonClient.fetchManifest(normalized)
            result.onSuccess { manifest ->
                val list = settings.value.addons.toMutableList()
                val existingIdx = list.indexOfFirst { it.baseUrl.equals(normalized, true) }
                val entry = AddonSourceConfig(
                    id = manifest.id.ifBlank { normalized.hashCode().toString() },
                    baseUrl = normalized,
                    name = manifest.displayName,
                    pickedQuality = manifest.qualityOptions.firstOrNull()?.first,
                    enabled = true
                )
                if (existingIdx >= 0) list[existingIdx] = entry else list.add(0, entry)
                container.settingsRepository.setAddons(list)
                onDone(true, "Connected: ${manifest.displayName}")
            }.onFailure { err ->
                onDone(false, err.localizedMessage ?: "Could not connect to addon")
            }
        }
    }

    fun toggleAddonEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = settings.value.addons.map { if (it.id == id) it.copy(enabled = enabled) else it }
            container.settingsRepository.setAddons(updated)
        }
    }

    fun setAddonQuality(id: String, quality: String) {
        viewModelScope.launch {
            val updated = settings.value.addons.map { if (it.id == id) it.copy(pickedQuality = quality) else it }
            container.settingsRepository.setAddons(updated)
        }
    }

    fun removeAddon(id: String) {
        viewModelScope.launch {
            val updated = settings.value.addons.filterNot { it.id == id }
            container.settingsRepository.setAddons(updated)
        }
    }

    suspend fun fetchAddonManifest(baseUrl: String) = container.addonClient.fetchManifest(baseUrl)

    fun saveAndTestWebDav(
        enabled: Boolean,
        url: String,
        username: String,
        password: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            if (!enabled || url.isBlank()) {
                container.settingsRepository.setWebDavConfig(enabled, url, username, password)
                if (!enabled) _webDavTracks.value = emptyList()
                onResult(true, if (enabled) "Saved WebDAV config" else "WebDAV disabled")
                return@launch
            }
            val test = container.webDavClient.testConnection(url, username, password)
            test.onSuccess {
                container.settingsRepository.setWebDavConfig(true, WebDavConfig.normalizeUrl(url), username, password)
                onResult(true, "WebDAV connected!")
                scanWebDavLibraryInternal(settings.value.copy(webDavEnabled = true, webDavUrl = WebDavConfig.normalizeUrl(url), webDavUsername = username, webDavPassword = password))
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "WebDAV connection failed")
            }
        }
    }

    fun scanWebDavLibrary() {
        viewModelScope.launch {
            scanWebDavLibraryInternal(settings.value)
        }
    }

    private suspend fun scanWebDavLibraryInternal(s: UserSettings) {
        if (!s.webDavEnabled || !WebDavConfig.isConfigured(s.webDavUrl)) return
        _isScanningRemote.value = true
        _sourceActionStatus.value = "Scanning WebDAV library..."
        container.webDavClient.listLibrary(s.webDavUrl, s.webDavUsername, s.webDavPassword)
            .onSuccess { list ->
                _webDavTracks.value = list
                _sourceActionStatus.value = "WebDAV: ${list.size} audio tracks indexed"
            }
            .onFailure { err ->
                _sourceActionStatus.value = "WebDAV scan failed: ${err.localizedMessage}"
            }
        _isScanningRemote.value = false
    }

    fun saveAndTestSmb(
        enabled: Boolean,
        host: String,
        share: String,
        basePath: String,
        username: String,
        password: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            if (!enabled || host.isBlank() || share.isBlank()) {
                container.settingsRepository.setSmbConfig(enabled, host, share, basePath, username, password)
                if (!enabled) _smbTracks.value = emptyList()
                onResult(true, if (enabled) "Saved SMB config" else "SMB disabled")
                return@launch
            }
            val test = container.smbClient.testConnection(host, share, basePath, username, password)
            test.onSuccess {
                container.settingsRepository.setSmbConfig(true, host, share, basePath, username, password)
                onResult(true, "SMB share connected!")
                scanSmbLibraryInternal()
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "SMB connection failed")
            }
        }
    }

    fun scanSmbLibrary() {
        viewModelScope.launch { scanSmbLibraryInternal() }
    }

    private suspend fun scanSmbLibraryInternal() {
        val s = settings.value
        if (!s.smbEnabled || !SmbConfig.isConfigured(s.smbHost, s.smbShare)) return
        _isScanningRemote.value = true
        _sourceActionStatus.value = "Scanning SMB share..."
        container.smbClient.listLibrary()
            .onSuccess { list ->
                _smbTracks.value = list
                _sourceActionStatus.value = "SMB: ${list.size} audio tracks indexed"
            }
            .onFailure { err ->
                _sourceActionStatus.value = "SMB scan failed: ${err.localizedMessage}"
            }
        _isScanningRemote.value = false
    }

    fun setGaplessEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setGaplessEnabled(enabled) }

    fun setAudioQuality(quality: AudioQualityPreference) =
        viewModelScope.launch { container.settingsRepository.setAudioQuality(quality) }

    fun setDynamicArtworkTheme(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setDynamicArtworkTheme(enabled) }

    fun setAutoRadioQueue(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setAutoRadioQueue(enabled) }

    fun setSourceOrderMode(mode: SourceOrderMode) =
        viewModelScope.launch { container.settingsRepository.setSourceOrderMode(mode) }

    fun setWifiAudioQuality(quality: AudioQualityPreference) =
        viewModelScope.launch { container.settingsRepository.setWifiAudioQuality(quality) }

    fun setMobileAudioQuality(quality: AudioQualityPreference) =
        viewModelScope.launch { container.settingsRepository.setMobileAudioQuality(quality) }

    fun setDirectSourceStream(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setDirectSourceStream(enabled) }

    fun setSpatialAtmosEnabled(enabled: Boolean) {
        if (enabled) {
            container.equalizerManager.setEnabled(true)
            container.equalizerManager.setVirtualizer(750)
        } else {
            container.equalizerManager.setVirtualizer(0)
        }
        viewModelScope.launch { container.settingsRepository.setSpatialAtmosEnabled(enabled) }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setWifiOnlyDownloads(enabled) }

    fun setHideExplicitContent(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideExplicitContent(enabled) }

    fun setPreferMusicVideoMode(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setPreferMusicVideoMode(enabled) }

    fun setContentRegion(regionCode: String) {
        viewModelScope.launch {
            container.settingsRepository.setContentRegion(regionCode)
            container.innertubeClient.setLocale(settings.value.contentLanguageCode, regionCode)
            refreshHome()
            refreshExplore()
        }
    }

    fun setContentLanguage(languageCode: String) {
        viewModelScope.launch {
            container.settingsRepository.setContentLanguage(languageCode)
            container.innertubeClient.setLocale(languageCode, settings.value.contentRegionCode)
            refreshHome()
            refreshExplore()
        }
    }

    fun setLiquidGlassEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setLiquidGlassEnabled(enabled) }

    fun setPrefetchNextTrack(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setPrefetchNextTrack(enabled) }

    fun setLowPowerBackdrop(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setLowPowerBackdrop(enabled) }

    fun setMinLocalDurationSeconds(seconds: Int) =
        viewModelScope.launch { container.settingsRepository.setMinLocalDurationSeconds(seconds) }

    fun setDownloadQuality(quality: AudioQualityPreference) =
        viewModelScope.launch { container.settingsRepository.setDownloadQuality(quality) }

    fun setOutputPrecision32Bit(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setOutputPrecision32Bit(enabled) }

    fun setPreferUsbDac(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setPreferUsbDac(enabled) }

    fun setBitPerfectMode(mode: BitPerfectMode) =
        viewModelScope.launch { container.settingsRepository.setBitPerfectMode(mode) }

    fun setLoudnessNormalization(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setLoudnessNormalization(enabled) }

    fun setDisableNormalizationOnSpeaker(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setDisableNormalizationOnSpeaker(enabled) }

    fun setArtTransitionEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setArtTransitionEnabled(enabled) }

    fun setMiniPlayerArtTransitionEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setMiniPlayerArtTransitionEnabled(enabled) }

    fun setFadeOutBeforePausing(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setFadeOutBeforePausing(enabled) }

    fun setExportCompatibleDownloads(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setExportCompatibleDownloads(enabled) }

    fun setKeepPlaylistsUpdated(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setKeepPlaylistsUpdated(enabled)
            if (enabled) autoUpdateDownloadedPlaylists()
        }
    }

    private suspend fun autoUpdateDownloadedPlaylists() {
        val s = settings.value
        if (s.wifiOnlyDownloads && isMobileNetworkActive.value) return
        withContext(Dispatchers.IO) {
            val allPlaylists = container.dao.getAllPlaylistsSnapshot()
            for (pl in allPlaylists) {
                val tracks = container.dao.observePlaylistSongs(pl.id).first().map { it.toDomain() }
                val hasOffline = tracks.any { !it.downloadedPath.isNullOrBlank() }
                if (hasOffline) {
                    tracks.filter { it.source == TrackSource.YOUTUBE && it.downloadedPath.isNullOrBlank() }
                        .take(150)
                        .forEach { track ->
                            container.downloadManager.enqueueDownload(
                                track = track,
                                qualityPreference = s.downloadQuality,
                                exportCompatible = s.exportCompatibleDownloads
                            )
                        }
                }
            }
        }
    }

    fun setDownloadLikedSongs(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setDownloadLikedSongs(enabled)
            if (enabled) {
                enqueueMissingLikedDownloads()
            }
        }
    }

    private suspend fun enqueueMissingLikedDownloads() {
        val s = settings.value
        if (!s.downloadLikedSongs || (s.wifiOnlyDownloads && isMobileNetworkActive.value)) return
        val pending = likedSongs.value
            .ifEmpty { withContext(Dispatchers.IO) { container.dao.observeLikedSongs().first().map { it.toDomain() } } }
            .filter { it.source == TrackSource.YOUTUBE && it.downloadedPath.isNullOrBlank() }
            .take(150)
        pending.forEach {
            container.downloadManager.enqueueDownload(
                track = it,
                qualityPreference = s.downloadQuality,
                exportCompatible = s.exportCompatibleDownloads
            )
        }
    }

    fun setShowCachedSongsFolder(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setShowCachedSongsFolder(enabled) }

    fun setSongCacheLimitMb(mb: Int) {
        viewModelScope.launch {
            container.settingsRepository.setSongCacheLimitMb(mb)
            enforceCacheLimitMb(mb)
        }
    }

    private suspend fun enforceCacheLimitMb(limitMb: Int) = withContext(Dispatchers.IO) {
        if (limitMb >= 4096) return@withContext
        val maxBytes = limitMb.toLong() * 1024L * 1024L
        var total = folderSize(app.cacheDir)
        if (total <= maxBytes) return@withContext
        val files = app.cacheDir.walkTopDown().filter { it.isFile }.sortedBy { it.lastModified() }.toList()
        for (f in files) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
        refreshStorageStats()
    }

    fun setPreferMusicOnlyVersion(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setPreferMusicOnlyVersion(enabled) }

    fun setHideRecents(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideRecents(enabled) }

    fun setHideVideosFromHome(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideVideosFromHome(enabled) }

    fun setHideTopPicksForYou(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideTopPicksForYou(enabled) }

    fun setHideFindYourMood(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideFindYourMood(enabled) }

    fun setSquareVideoThumbnails(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setSquareVideoThumbnails(enabled) }

    fun setAppThemeMode(mode: AppThemeMode) =
        viewModelScope.launch { container.settingsRepository.setAppThemeMode(mode) }

    fun setAppFontStyle(font: String) =
        viewModelScope.launch { container.settingsRepository.setAppFontStyle(font) }

    fun setReduceAnimation(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setReduceAnimation(enabled) }

    fun setReduceDynamicBlur(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setReduceDynamicBlur(enabled) }

    fun setDisableBlendEffects(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setDisableBlendEffects(enabled) }

    fun setSeasonalEffectsEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setSeasonalEffectsEnabled(enabled) }

    fun setFullScreenCoverArt(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setFullScreenCoverArt(enabled) }

    fun setFullScreenCollectionCover(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setFullScreenCollectionCover(enabled) }

    fun setShowTotalDuration(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setShowTotalDuration(enabled) }

    fun setPlayerThemeStyle(style: PlayerThemeStyle) =
        viewModelScope.launch { container.settingsRepository.setPlayerThemeStyle(style) }

    fun setAnimatedCoverArt(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setAnimatedCoverArt(enabled) }

    fun setPrioritizeSpotifyCanvas(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setPrioritizeSpotifyCanvas(enabled) }

    fun setDisableSpotifyCanvas(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setDisableSpotifyCanvas(enabled) }

    fun setHideLyricsPreview(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideLyricsPreview(enabled) }

    fun setBlurUnfocusedLyrics(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setBlurUnfocusedLyrics(enabled) }

    fun setHighPerformanceMode(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHighPerformanceMode(enabled) }

    fun setRefreshRateHz(hz: Int) =
        viewModelScope.launch { container.settingsRepository.setRefreshRateHz(hz) }

    fun setAppLanguage(lang: String) {
        viewModelScope.launch {
            container.settingsRepository.setAppLanguage(lang)
            val tag = when (lang) {
                "Spanish" -> "es"
                "French" -> "fr"
                "German" -> "de"
                "Polish" -> "pl"
                "Portuguese" -> "pt"
                "Indonesian" -> "id"
                "Hindi" -> "hi"
                "Malayalam" -> "ml"
                "Tamil" -> "ta"
                else -> "en"
            }
            Locale.setDefault(Locale.forLanguageTag(tag))
            container.settingsRepository.setContentLanguage(tag)
            container.innertubeClient.setLocale(tag, settings.value.contentRegionCode)
            refreshHome()
            refreshExplore()
        }
    }

    fun setPlayNextOnSwipe(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setPlayNextOnSwipe(enabled) }

    fun setDontRepeatInSession(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setDontRepeatInSession(enabled) }

    fun setStopMusicOnCloseFromRecents(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setStopMusicOnCloseFromRecents(enabled) }

    fun setHideVolumeBar(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideVolumeBar(enabled) }

    fun setShowListenTogetherButton(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setShowListenTogetherButton(enabled) }

    fun setHideStatusBarInPlayer(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideStatusBarInPlayer(enabled) }

    fun setShowQueueHistory(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setShowQueueHistory(enabled) }

    fun setHideSongStatus(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setHideSongStatus(enabled) }

    fun setBestPartButton(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setBestPartButton(enabled) }

    fun setShowStatsForNerds(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setShowStatsForNerds(enabled) }

    fun setAppLoggingEnabled(enabled: Boolean) {
        com.velvetaudio.player.util.AppLogger.setEnabled(enabled)
        viewModelScope.launch { container.settingsRepository.setAppLoggingEnabled(enabled) }
    }

    fun setAutoCheckUpdatesEnabled(enabled: Boolean) =
        viewModelScope.launch { container.settingsRepository.setAutoCheckUpdatesEnabled(enabled) }

    fun checkForUpdates(manual: Boolean = true) {
        if (_isCheckingForUpdate.value) return
        viewModelScope.launch {
            _isCheckingForUpdate.value = true
            if (manual) {
                _updateCheckStatus.value = "Checking GitHub releases..."
            }
            container.updateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
                .onSuccess { release ->
                    if (release == null) {
                        if (manual) {
                            _updateCheckStatus.value = "Up to date (v${BuildConfig.VERSION_NAME})"
                        }
                    } else if (!manual && release.tagName == settings.value.skippedUpdateTag) {
                        AppLogger.d("UpdateCheck", "Skipping update dialog for user-skipped tag=${release.tagName}")
                    } else {
                        if (_availableUpdate.value?.tagName != release.tagName) {
                            _updateDownloadState.value = UpdateDownloadState.Idle
                        }
                        _availableUpdate.value = release
                        _updateCheckStatus.value = "Update ${release.tagName} available"
                    }
                }
                .onFailure { err ->
                    AppLogger.w("UpdateCheck", "Update check failed: ${err.message}")
                    if (manual) {
                        _updateCheckStatus.value = err.localizedMessage ?: "Could not check for updates"
                    }
                }
            _isCheckingForUpdate.value = false
        }
    }

    fun dismissUpdateDialog() {
        _availableUpdate.value = null
    }

    fun skipUpdateVersion(tagName: String) {
        viewModelScope.launch {
            container.settingsRepository.setSkippedUpdateTag(tagName)
        }
        _availableUpdate.value = null
    }

    fun downloadAndInstallUpdate(release: GitHubReleaseInfo) {
        val currentState = _updateDownloadState.value
        when (currentState) {
            is UpdateDownloadState.Downloading -> return
            is UpdateDownloadState.ReadyToInstall -> {
                triggerApkInstall(currentState.apkFile)
                return
            }
            is UpdateDownloadState.NeedsInstallPermission -> {
                triggerApkInstall(currentState.apkFile)
                return
            }
            else -> Unit
        }
        viewModelScope.launch {
            _updateDownloadState.value = UpdateDownloadState.Downloading(0L, release.apkSizeBytes ?: -1L, 0f)
            container.updateChecker.downloadReleaseApk(
                context = app,
                release = release,
                onProgress = { downloaded, total ->
                    val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _updateDownloadState.value = UpdateDownloadState.Downloading(downloaded, total, frac)
                }
            ).onSuccess { apkFile ->
                triggerApkInstall(apkFile)
            }.onFailure { err ->
                _updateDownloadState.value = UpdateDownloadState.Error(
                    err.localizedMessage ?: "Download failed"
                )
            }
        }
    }

    private fun triggerApkInstall(apkFile: File) {
        when (val outcome = container.updateChecker.launchApkInstaller(app, apkFile)) {
            is ApkInstallOutcome.LaunchedInstaller -> {
                _updateDownloadState.value = UpdateDownloadState.ReadyToInstall(apkFile)
            }
            is ApkInstallOutcome.NeedsPermission -> {
                _updateDownloadState.value = UpdateDownloadState.NeedsInstallPermission(apkFile, outcome.settingsIntent)
                runCatching { app.startActivity(outcome.settingsIntent) }
            }
            is ApkInstallOutcome.Failed -> {
                _updateDownloadState.value = UpdateDownloadState.Error(outcome.message)
            }
        }
    }

    fun setAppIconVariant(variant: AppIconVariant) {
        viewModelScope.launch {
            container.settingsRepository.setAppIconVariant(variant)
            val pkg = app.packageName
            val aliasMap = mapOf(
                AppIconVariant.DEFAULT to "$pkg.LauncherDefault",
                AppIconVariant.MONOCHROME to "$pkg.LauncherMonochrome",
                AppIconVariant.LIQUID_GLASS to "$pkg.LauncherLiquidGlass",
                AppIconVariant.LIQUID_GLASS_DARK to "$pkg.LauncherLiquidGlassDark"
            )
            val pm = app.packageManager
            aliasMap.forEach { (key, className) ->
                val state = if (key == variant) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                runCatching {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, className),
                        state,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch(Dispatchers.IO) {
            val downloadsDir = File(app.filesDir, "downloads")
            val dlBytes = folderSize(downloadsDir)
            val cacheBytes = folderSize(app.cacheDir)
            val dlCount = downloadedSongs.value.size
            _storageStats.value = StorageStats(
                downloadsBytes = dlBytes,
                cacheBytes = cacheBytes,
                downloadedCount = dlCount
            )
        }
    }

    fun clearStreamAndImageCache() {
        container.playbackEngine.clearStreamCache()
        viewModelScope.launch(Dispatchers.IO) {
            app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            refreshStorageStats()
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch(Dispatchers.IO) {
            container.dao.clearLyricsCache()
        }
    }

    fun clearAllDownloads() {
        val list = downloadedSongs.value
        list.forEach { track ->
            container.downloadManager.cancelOrDeleteDownload(track)
        }
        viewModelScope.launch(Dispatchers.IO) {
            File(app.filesDir, "downloads").listFiles()?.forEach { it.deleteRecursively() }
            refreshStorageStats()
        }
    }

    fun exportJamQueueCode(): String {
        val state = playerState.value
        if (state.queue.isEmpty()) return ""
        val slice = state.queue.drop(state.currentIndex.coerceAtLeast(0)).take(20)
        val payload = buildJsonObject {
            put("v", 1)
            put("tracks", buildJsonArray {
                slice.forEach { t ->
                    add(buildJsonObject {
                        put("id", t.id)
                        put("title", t.title)
                        put("artist", t.artist)
                        t.artworkUrl?.let { put("art", it) }
                        put("dur", t.durationMs)
                    })
                }
            })
        }
        val encoded = Base64.encodeToString(
            payload.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "VELVET-JAM-$encoded"
    }

    fun joinJamQueueCode(rawCode: String): Boolean {
        val clean = rawCode.trim().removePrefix("VELVET-JAM-")
        return runCatching {
            val jsonStr = String(Base64.decode(clean, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8)
            val root = Json.parseToJsonElement(jsonStr).jsonObject
            val tracks = root["tracks"]?.jsonArray.orEmpty().mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                Track(
                    id = id,
                    title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Track",
                    artist = obj["artist"]?.jsonPrimitive?.contentOrNull ?: "VelvetAudio",
                    artworkUrl = obj["art"]?.jsonPrimitive?.contentOrNull,
                    durationMs = obj["dur"]?.jsonPrimitive?.longOrNull ?: 0L,
                    source = TrackSource.YOUTUBE,
                    qualityBadge = AudioQualityBadge.HIGH_OPUS,
                    hasVideo = true
                )
            }
            if (tracks.isEmpty()) return false
            playQueue(tracks, 0)
            true
        }.getOrDefault(false)
    }

    fun exportBackupJson(uri: Uri) {
        viewModelScope.launch {
            _backupStatus.value = "Exporting VelvetAudio backup..."
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val songs = container.dao.getAllSongsSnapshot()
                    val playlists = container.dao.getAllPlaylistsSnapshot()
                    val refs = container.dao.getAllPlaylistRefsSnapshot()
                    val encoded = BackupPayloadCodec.encode(songs, playlists, refs)
                    app.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(encoded.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output file")
                    "${songs.size} songs and ${playlists.size} playlists exported"
                }
            }
            _backupStatus.value = result.fold(
                onSuccess = { "Backup saved: $it" },
                onFailure = { it.localizedMessage ?: "Export failed" }
            )
        }
    }

    fun importBackupJson(uri: Uri) {
        viewModelScope.launch {
            _backupStatus.value = "Restoring VelvetAudio backup..."
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Cannot read backup file")
                    BackupPayloadCodec.restoreIntoDao(raw, container.dao)
                }
            }
            result.onSuccess { summary ->
                _backupStatus.value = "Restore complete: $summary"
                refreshStorageStats()
            }.onFailure { err ->
                _backupStatus.value = err.localizedMessage ?: "Restore failed"
            }
        }
    }

    fun connectOrSyncGoogleDrive(
        restoreInstead: Boolean = false,
        onNeedConsent: (PendingIntent) -> Unit
    ) {
        viewModelScope.launch {
            if (!container.driveBackupClient.isPlayServicesAvailable(app)) {
                _backupStatus.value = "Google Play Services is required for Drive AppData backup"
                return@launch
            }
            val account = settings.value.driveBackupAccount
            pendingDriveRestore = restoreInstead
            _backupStatus.value = if (restoreInstead) "Checking Google Drive backup..." else "Authorizing Google Drive..."
            runCatching {
                when (val outcome = container.driveBackupClient.authorize(app, account)) {
                    is DriveAuthOutcome.NeedsConsent -> onNeedConsent(outcome.pendingIntent)
                    is DriveAuthOutcome.Granted -> {
                        executeDriveOperationWithToken(outcome.accessToken, restoreInstead)
                    }
                }
            }.onFailure { err ->
                _backupStatus.value = err.localizedMessage ?: "Google Drive operation failed"
            }
        }
    }

    fun handleDriveConsentIntent(data: Intent?) {
        viewModelScope.launch {
            val restoreInstead = pendingDriveRestore
            pendingDriveRestore = false
            runCatching {
                when (val outcome = container.driveBackupClient.parseConsentIntent(app, data)) {
                    is DriveAuthOutcome.Granted -> {
                        val profile = container.driveBackupClient.fetchProfile(outcome.accessToken)
                        container.settingsRepository.setDriveBackupAccount(
                            email = profile.email ?: settings.value.ytGoogleAccount ?: "Google Drive",
                            displayName = profile.name
                        )
                        executeDriveOperationWithToken(outcome.accessToken, restoreInstead = restoreInstead)
                    }
                    is DriveAuthOutcome.NeedsConsent -> {
                        _backupStatus.value = "Drive sign-in was cancelled"
                    }
                }
            }.onFailure { err ->
                _backupStatus.value = err.localizedMessage ?: "Drive authorization failed"
            }
        }
    }

    private suspend fun executeDriveOperationWithToken(token: String, restoreInstead: Boolean) {
        val profile = runCatching { container.driveBackupClient.fetchProfile(token) }.getOrNull()
        if (profile?.email != null || settings.value.driveBackupAccount == null) {
            container.settingsRepository.setDriveBackupAccount(
                email = profile?.email ?: settings.value.ytGoogleAccount ?: "Google Drive Account",
                displayName = profile?.name
            )
        }
        if (restoreInstead) {
            _backupStatus.value = "Downloading backup from Google Drive..."
            val fetched = container.driveBackupClient.downloadLatestBackupJson(token)
                ?: run {
                    _backupStatus.value = "No backup file found in Google Drive app folder"
                    return
                }
            val summary = withContext(Dispatchers.IO) {
                BackupPayloadCodec.restoreIntoDao(fetched.second, container.dao)
            }
            _backupStatus.value = "Drive restore complete: $summary"
            refreshStorageStats()
        } else {
            _backupStatus.value = "Uploading gzipped backup to Google Drive..."
            val payload = withContext(Dispatchers.IO) {
                BackupPayloadCodec.encode(
                    songs = container.dao.getAllSongsSnapshot(),
                    playlists = container.dao.getAllPlaylistsSnapshot(),
                    refs = container.dao.getAllPlaylistRefsSnapshot()
                )
            }
            val remote = container.driveBackupClient.uploadGzipBackup(token, payload)
            val now = System.currentTimeMillis()
            container.settingsRepository.updateLastDriveBackupTimestamp(now)
            container.driveBackupClient.schedulePeriodicSync(
                context = app,
                frequency = settings.value.driveBackupFrequency,
                overCellular = settings.value.driveBackupOverCellular
            )
            _backupStatus.value = "Backed up to Drive (${(remote.sizeBytes / 1024L).coerceAtLeast(1L)} KB)"
        }
    }

    fun disconnectGoogleDrive() {
        viewModelScope.launch {
            val email = settings.value.driveBackupAccount
            container.driveBackupClient.revokeGrant(app, email)
            container.settingsRepository.setDriveBackupAccount(null, null)
            container.driveBackupClient.schedulePeriodicSync(app, DriveBackupFrequency.OFF, false)
            _backupStatus.value = "Google Drive disconnected"
        }
    }

    fun setDriveBackupFrequency(freq: DriveBackupFrequency) {
        viewModelScope.launch {
            container.settingsRepository.setDriveBackupFrequency(freq)
            if (settings.value.driveBackupAccount != null) {
                container.driveBackupClient.schedulePeriodicSync(
                    context = app,
                    frequency = freq,
                    overCellular = settings.value.driveBackupOverCellular
                )
            }
        }
    }

    fun setDriveBackupOverCellular(overCellular: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setDriveBackupOverCellular(overCellular)
            if (settings.value.driveBackupAccount != null) {
                container.driveBackupClient.schedulePeriodicSync(
                    context = app,
                    frequency = settings.value.driveBackupFrequency,
                    overCellular = overCellular
                )
            }
        }
    }

    fun probeCustomPartyServer(rawUrl: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = container.listenTogetherRelay.probeHealth(rawUrl)
            onResult(res.isOnline, res.message)
        }
    }

    fun saveCustomPartyServerUrl(rawUrl: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            when (val check = ListenTogetherRelayClient.parseAndNormalizeServerUrl(rawUrl)) {
                is ServerUrlValidationResult.Invalid -> onResult(false, check.errorMessage)
                is ServerUrlValidationResult.Valid -> {
                    container.settingsRepository.setCustomPartyServerUrl(check.normalizedUrl)
                    if (check.normalizedUrl.isBlank()) {
                        onResult(true, "Switched back to offline Velvet-Jam party codes")
                    } else {
                        val probe = container.listenTogetherRelay.probeHealth(check.normalizedUrl)
                        onResult(probe.isOnline, probe.message)
                    }
                }
            }
        }
    }

    fun createPartyWithRelayOrCode(onCodeReady: (String, Boolean) -> Unit) {
        viewModelScope.launch {
            val customUrl = settings.value.customPartyServerUrl
            if (customUrl.isNotBlank()) {
                val res = container.listenTogetherRelay.createRemoteParty(
                    serverBaseUrl = customUrl,
                    displayName = settings.value.ytAccountName ?: "Velvet Host",
                    avatarUrl = settings.value.ytAccountAvatarUrl
                )
                if (res.isSuccess) {
                    val code = res.getOrThrow()
                    playerState.value.currentTrack?.let { tr ->
                        container.listenTogetherRelay.sendPlaybackSync(
                            trackId = tr.id,
                            positionMs = positionMsFlow.value,
                            isPlaying = playerState.value.isPlaying
                        )
                    }
                    onCodeReady(code, true)
                    return@launch
                }
            }
            onCodeReady(exportJamQueueCode(), false)
        }
    }

    fun joinPartyWithRelayOrCode(rawInput: String, onResult: (Boolean, String) -> Unit) {
        val trimmed = rawInput.trim()
        if (trimmed.startsWith("VELVET-JAM-")) {
            val ok = joinJamQueueCode(trimmed)
            onResult(ok, if (ok) "Joined party queue!" else "Invalid party code")
            return
        }
        val customUrl = settings.value.customPartyServerUrl
        if (customUrl.isBlank()) {
            onResult(false, "Configure a party relay server or paste a VELVET-JAM-... code")
            return
        }
        viewModelScope.launch {
            val res = container.listenTogetherRelay.joinRemoteParty(
                serverBaseUrl = customUrl,
                code = trimmed,
                displayName = settings.value.ytAccountName ?: "Velvet Listener",
                avatarUrl = settings.value.ytAccountAvatarUrl
            )
            res.onSuccess { code ->
                onResult(true, "Connected to live relay party $code")
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "Could not join relay party")
            }
        }
    }

    fun leaveRemoteParty() = container.listenTogetherRelay.leaveParty()

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { folderSize(it) } ?: 0L
    }
}

private data class WidgetSyncSnapshot(
    val trackId: String?,
    val isPlaying: Boolean,
    val lyricLine: String?,
    val accentArgb: Int,
    val dynamicTint: Boolean,
    val playerStateSnapshot: PlayerUiState
)
