package com.velvetaudio.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.velvetaudio.player.MainActivity
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.domain.model.DiscoveryItemType
import com.velvetaudio.player.domain.model.PlayerViewMode
import com.velvetaudio.player.domain.model.SearchFilter
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.ui.components.AmbientMixerBottomSheet
import com.velvetaudio.player.ui.components.AnimatedArtworkBackdrop
import com.velvetaudio.player.ui.components.AppUpdateDialog
import com.velvetaudio.player.ui.components.AudioPipelineSheet
import com.velvetaudio.player.ui.components.BottomNavTab
import com.velvetaudio.player.ui.components.ConnectedAccountsSheet
import com.velvetaudio.player.ui.components.EqualizerBottomSheet
import com.velvetaudio.player.ui.components.KineticGlassDock
import com.velvetaudio.player.ui.components.LiquidGlassIconButton
import com.velvetaudio.player.ui.components.LocalAppBackdrop
import com.velvetaudio.player.ui.components.LocalHazeState
import com.velvetaudio.player.ui.components.LocalLiquidGlassEnabled
import com.velvetaudio.player.ui.components.LocalLowPowerGlass
import com.velvetaudio.player.ui.components.LocalMiniArtTransitionEnabled
import com.velvetaudio.player.ui.components.LocalOnPlayNextTrack
import com.velvetaudio.player.ui.components.LocalPlayNextOnSwipe
import com.velvetaudio.player.ui.components.LocalProgressiveBlurEnabled
import com.velvetaudio.player.ui.components.LocalReduceBlur
import com.velvetaudio.player.ui.components.LocalSquareVideoThumbs
import com.velvetaudio.player.ui.components.LyricCardShareSheet
import com.velvetaudio.player.ui.components.QueueBottomSheet
import com.velvetaudio.player.ui.components.SeasonalEffectsOverlay
import com.velvetaudio.player.ui.components.SeasonalParticleStyle
import com.velvetaudio.player.ui.components.SeasonalSessionManager
import com.velvetaudio.player.ui.components.SettingsSheetCallbacks
import com.velvetaudio.player.ui.components.SoundStudioBottomSheet
import com.velvetaudio.player.ui.components.SpotifyImportSheet
import com.velvetaudio.player.ui.components.SpotifySignInDialog
import com.velvetaudio.player.ui.components.TopProgressiveBlurBar
import com.velvetaudio.player.ui.components.TrackActionsSheet
import com.velvetaudio.player.ui.components.VelvetRewindStoryDialog
import com.velvetaudio.player.ui.components.YouTubeSignInDialog
import com.velvetaudio.player.ui.components.backdrop.backdrops.layerBackdrop
import com.velvetaudio.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.velvetaudio.player.ui.screens.CollectionDetailScreen
import com.velvetaudio.player.ui.screens.ExploreScreen
import com.velvetaudio.player.ui.screens.HomeScreen
import com.velvetaudio.player.ui.screens.InsightsScreen
import com.velvetaudio.player.ui.screens.LibraryScreen
import com.velvetaudio.player.ui.screens.NowPlayingScreen
import com.velvetaudio.player.ui.screens.PlaylistDetailScreen
import com.velvetaudio.player.ui.screens.SearchScreen
import com.velvetaudio.player.ui.screens.SettingsDetailPageHost
import com.velvetaudio.player.ui.screens.SettingsPageRoute
import com.velvetaudio.player.ui.screens.SettingsScreen
import com.velvetaudio.player.ui.screens.SmartMixDetailScreen
import com.velvetaudio.player.ui.screens.SwitchAccountPopup
import com.velvetaudio.player.ui.theme.VelvetTheme
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.net.URLDecoder
import java.net.URLEncoder

@Composable
fun VelvetApp(
    viewModel: MainViewModel,
    incomingSpotifyUrl: String? = null,
    openNowPlayingNonce: Int = 0,
    shortcutActionRequest: Pair<Int, String>? = null,
    onConsumedIncomingSpotifyUrl: () -> Unit = {},
    onConsumedShortcutAction: () -> Unit = {}
) {
    // Only minimal app-shell states collected at root; per-screen flows stay scoped inside each route
    val artworkPalette by viewModel.artworkPalette.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val availableUpdate by viewModel.availableUpdate.collectAsState()

    var showNowPlaying by remember { mutableStateOf(false) }
    var activeTrackForMenu by remember { mutableStateOf<Track?>(null) }
    var activePlaylistContextId by remember { mutableStateOf<Long?>(null) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showAudioPipelineSheet by remember { mutableStateOf(false) }
    var showSoundStudioSheet by remember { mutableStateOf(false) }
    var showAmbientMixerSheet by remember { mutableStateOf(false) }
    var showAccountsSheet by remember { mutableStateOf(false) }
    var showSwitchAccountPopup by remember { mutableStateOf(false) }
    var showYtSignInDialog by remember { mutableStateOf(false) }
    var showSpotifySignInDialog by remember { mutableStateOf(false) }
    var showSpotifyImportSheet by remember { mutableStateOf(false) }
    var showLyricCardSheet by remember { mutableStateOf(false) }
    var showRewindDialog by remember { mutableStateOf(false) }
    var initialLyricCardIndex by remember { mutableIntStateOf(0) }
    var handledOpenNonce by remember { mutableIntStateOf(0) }
    var handledShortcutNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(incomingSpotifyUrl) {
        if (!incomingSpotifyUrl.isNullOrBlank()) {
            showSpotifyImportSheet = true
            viewModel.startSpotifyImport(incomingSpotifyUrl)
            onConsumedIncomingSpotifyUrl()
        }
    }

    LaunchedEffect(openNowPlayingNonce, playerState.currentTrack) {
        if (openNowPlayingNonce > handledOpenNonce && playerState.currentTrack != null) {
            handledOpenNonce = openNowPlayingNonce
            showNowPlaying = true
        }
    }

    VelvetTheme(
        artworkPalette = artworkPalette,
        themeMode = settings.appThemeMode,
        fontStyle = settings.appFontStyle
    ) {
        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val hazeState = rememberHazeState()
        val appBackdrop = rememberLayerBackdrop {
            drawRect(Color(0xFF030305))
            drawContent()
        }

        var isDockCompact by remember { mutableStateOf(false) }
        var accumulatedScrollY by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(currentRoute) {
            isDockCompact = false
            accumulatedScrollY = 0f
        }

        LaunchedEffect(shortcutActionRequest) {
            val req = shortcutActionRequest ?: return@LaunchedEffect
            if (req.first <= handledShortcutNonce) return@LaunchedEffect
            handledShortcutNonce = req.first
            when (req.second) {
                MainActivity.SHORTCUT_SEARCH -> {
                    showNowPlaying = false
                    navController.navigate(BottomNavTab.SEARCH.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                MainActivity.SHORTCUT_SHUFFLE_LIKED -> {
                    viewModel.toggleShuffleLikedAndPlay()
                    showNowPlaying = true
                }
                MainActivity.SHORTCUT_RESUME -> {
                    viewModel.resumeLastQueueOrRecent()
                    showNowPlaying = true
                }
                MainActivity.SHORTCUT_AMBIENT -> {
                    showAmbientMixerSheet = true
                }
            }
            onConsumedShortcutAction()
        }

        val nestedScrollDockConnection = remember {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    val dy = consumed.y
                    if (kotlin.math.abs(dy) < 2f) return Offset.Zero
                    if ((dy < 0f && accumulatedScrollY > 0f) || (dy > 0f && accumulatedScrollY < 0f)) {
                        accumulatedScrollY = 0f
                    }
                    accumulatedScrollY = (accumulatedScrollY + dy).coerceIn(-100f, 100f)
                    if (accumulatedScrollY <= -42f && !isDockCompact) {
                        isDockCompact = true
                    } else if (accumulatedScrollY >= 42f && isDockCompact) {
                        isDockCompact = false
                    }
                    return Offset.Zero
                }
            }
        }

        val showBackOrb = currentRoute == "settings" ||
            currentRoute?.startsWith("settings/") == true ||
            currentRoute?.startsWith("collection/") == true ||
            currentRoute?.startsWith("playlist/") == true ||
            currentRoute?.startsWith("smartmix/") == true

        val showBottomTabs = currentRoute in BottomNavTab.entries.map { it.route } || showBackOrb

        val openCollection: (String) -> Unit = remember(navController) {
            { browseId ->
                val encoded = URLEncoder.encode(browseId, "UTF-8")
                navController.navigate("collection/$encoded")
            }
        }

        val settingsCallbacks = remember(viewModel) {
            SettingsSheetCallbacks(
                onSourceOrderSelect = viewModel::setSourceOrderMode,
                onWifiQualitySelect = viewModel::setWifiAudioQuality,
                onMobileQualitySelect = viewModel::setMobileAudioQuality,
                onCrossfadeChange = viewModel::setCrossfadeSeconds,
                onAutomixToggle = viewModel::setAutomixEnabled,
                onGaplessToggle = viewModel::setGaplessEnabled,
                onSkipSilenceToggle = viewModel::setSkipSilence,
                onAutoRadioToggle = viewModel::setAutoRadioQueue,
                onWifiOnlyDownloadsToggle = viewModel::setWifiOnlyDownloads,
                onHideExplicitToggle = viewModel::setHideExplicitContent,
                onPreferVideoModeToggle = viewModel::setPreferMusicVideoMode,
                onContentRegionSelect = viewModel::setContentRegion,
                onContentLanguageSelect = viewModel::setContentLanguage,
                onDynamicThemeToggle = viewModel::setDynamicArtworkTheme,
                onLiquidGlassToggle = viewModel::setLiquidGlassEnabled,
                onSeasonalEffectsToggle = viewModel::setSeasonalEffectsEnabled,
                onPrefetchNextToggle = viewModel::setPrefetchNextTrack,
                onLowPowerBackdropToggle = viewModel::setLowPowerBackdrop,
                onMinLocalDurationSelect = viewModel::setMinLocalDurationSeconds,
                onOpenEqualizer = { showEqualizerSheet = true },
                onScanLocalAudio = viewModel::scanLocalLibrary,
                onImportLocalAudioFile = viewModel::importLocalAudioUri,
                onClearStreamCache = viewModel::clearStreamAndImageCache,
                onClearLyricsCache = viewModel::clearLyricsCache,
                onClearAllDownloads = viewModel::clearAllDownloads,
                onExportBackup = viewModel::exportBackupJson,
                onRestoreBackup = viewModel::importBackupJson,
                onExportJamCode = viewModel::exportJamQueueCode,
                onJoinJamCode = viewModel::joinJamQueueCode,
                onSetSleepTimer = viewModel::setSleepTimer
            )
        }

        val seasonalVibe = remember { SeasonalSessionManager.currentSeasonalVibe() }

        CompositionLocalProvider(
            LocalHazeState provides hazeState,
            LocalAppBackdrop provides appBackdrop,
            LocalLiquidGlassEnabled provides settings.liquidGlassEnabled,
            LocalLowPowerGlass provides settings.lowPowerBackdrop,
            LocalProgressiveBlurEnabled provides settings.progressiveBlurEnabled,
            LocalReduceBlur provides settings.reduceDynamicBlur,
            LocalSquareVideoThumbs provides settings.squareVideoThumbnails,
            LocalMiniArtTransitionEnabled provides settings.miniPlayerArtTransitionEnabled,
            LocalPlayNextOnSwipe provides settings.playNextOnSwipe,
            LocalOnPlayNextTrack provides viewModel::playNext
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollDockConnection)
            ) {
                // Source layer: only content BEHIND glass overlays sits inside layerBackdrop + hazeSource
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(appBackdrop)
                        .hazeSource(hazeState)
                ) {
                    AnimatedArtworkBackdrop(
                        palette = artworkPalette,
                        animateMotion = false
                    )

                    SeasonalEffectsOverlay(
                        vibe = seasonalVibe,
                        enabled = settings.seasonalEffectsEnabled && !showNowPlaying,
                        reduceAnimation = settings.reduceAnimation
                    )

                    NavHost(
                        navController = navController,
                        startDestination = BottomNavTab.HOME.route,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(BottomNavTab.HOME.route) {
                            val homeState by viewModel.homeState.collectAsState()
                            val exploreState by viewModel.exploreState.collectAsState()
                            val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
                            val homeMoods = remember(exploreState.moods) {
                                exploreState.moods.ifEmpty { InnertubeClient.curatedMoodChipsFallback() }
                            }
                            HomeScreen(
                                homeState = homeState,
                                moods = homeMoods,
                                settings = settings,
                                recentlyPlayed = recentlyPlayed,
                                currentTrackId = playerState.currentTrack?.id,
                                onOpenSettings = { navController.navigate("settings") },
                                onOpenEqualizer = { showEqualizerSheet = true },
                                onOpenAccounts = { showSwitchAccountPopup = true },
                                onOpenYtSignIn = { showYtSignInDialog = true },
                                onOpenSpotifyImport = {
                                    viewModel.resetSpotifyImportState()
                                    showSpotifyImportSheet = true
                                },
                                onOpenSpotifySignIn = { showSpotifySignInDialog = true },
                                onDismissConnectPrompt = viewModel::dismissConnectPrompt,
                                onRefresh = viewModel::refreshHome,
                                onPlaySingleTrack = viewModel::playSingleTrack,
                                onPlayTrackQueue = viewModel::playQueue,
                                onOpenCollection = openCollection,
                                onDiscoveryClick = { item, _ ->
                                    viewModel.playDiscoveryItem(item)
                                },
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = null
                                    activeTrackForMenu = track
                                }
                            )
                        }

                        composable(BottomNavTab.EXPLORE.route) {
                            val exploreState by viewModel.exploreState.collectAsState()
                            ExploreScreen(
                                exploreState = exploreState,
                                hideFindYourMood = settings.hideFindYourMood,
                                currentTrackId = playerState.currentTrack?.id,
                                onRefresh = viewModel::refreshExplore,
                                onOpenCollection = openCollection,
                                onDiscoveryClick = { item, _ ->
                                    viewModel.playDiscoveryItem(item)
                                },
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = null
                                    activeTrackForMenu = track
                                }
                            )
                        }

                        composable(BottomNavTab.INSIGHTS.route) {
                            val insightsSummary by viewModel.insightsSummary.collectAsState()
                            val hiddenGems by viewModel.hiddenGems.collectAsState()
                            InsightsScreen(
                                insights = insightsSummary,
                                hiddenGems = hiddenGems,
                                currentTrackId = playerState.currentTrack?.id,
                                onPlayQueue = viewModel::playQueue,
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = null
                                    activeTrackForMenu = track
                                },
                                onOpenRewind = { showRewindDialog = true }
                            )
                        }

                        composable(BottomNavTab.LIBRARY.route) {
                            val playlists by viewModel.playlists.collectAsState()
                            val smartMixes by viewModel.smartMixes.collectAsState()
                            val likedSongs by viewModel.likedSongs.collectAsState()
                            val downloadedSongs by viewModel.downloadedSongs.collectAsState()
                            val localSongs by viewModel.localSongs.collectAsState()
                            val downloadStates by viewModel.downloadStates.collectAsState()
                            val isScanningLocal by viewModel.isScanningLocal.collectAsState()
                            val isSyncingYt by viewModel.isSyncingYt.collectAsState()
                            val webDavTracks by viewModel.webDavTracks.collectAsState()
                            val smbTracks by viewModel.smbTracks.collectAsState()
                            val isScanningRemote by viewModel.isScanningRemote.collectAsState()
                            LibraryScreen(
                                settings = settings,
                                playlists = playlists,
                                smartMixes = smartMixes,
                                likedSongs = likedSongs,
                                downloadedSongs = downloadedSongs,
                                localSongs = localSongs,
                                remoteNetworkSongs = webDavTracks + smbTracks,
                                isScanningRemote = isScanningRemote,
                                downloadStates = downloadStates,
                                isScanningLocal = isScanningLocal,
                                isSyncingYt = isSyncingYt,
                                currentTrackId = playerState.currentTrack?.id,
                                onScanLocal = viewModel::scanLocalLibrary,
                                onScanRemote = {
                                    viewModel.scanWebDavLibrary()
                                    viewModel.scanSmbLibrary()
                                },
                                onImportAudioFile = viewModel::importLocalAudioUri,
                                onOpenAccounts = { showAccountsSheet = true },
                                onSyncYtLibrary = viewModel::syncYouTubeLibrary,
                                onOpenSpotifyImport = {
                                    viewModel.resetSpotifyImportState()
                                    showSpotifyImportSheet = true
                                },
                                onCreatePlaylist = { name, desc -> viewModel.createPlaylist(name, desc) },
                                onOpenPlaylist = { playlistId -> navController.navigate("playlist/$playlistId") },
                                onOpenSmartMix = { mix -> navController.navigate("smartmix/${mix.id}") },
                                onPlayQueue = viewModel::playQueue,
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = null
                                    activeTrackForMenu = track
                                }
                            )
                        }

                        composable(BottomNavTab.SEARCH.route) {
                            val searchState by viewModel.searchState.collectAsState()
                            val searchHistory by viewModel.searchHistory.collectAsState()
                            SearchScreen(
                                searchState = searchState,
                                searchHistory = searchHistory,
                                currentTrackId = playerState.currentTrack?.id,
                                onQueryChange = viewModel::updateSearchQuery,
                                onSelectFilter = viewModel::setSearchFilter,
                                onSubmitSearch = { viewModel.executeSearch(it) },
                                onDeleteHistoryQuery = viewModel::deleteSearchHistoryQuery,
                                onClearHistory = viewModel::clearSearchHistory,
                                onOpenCollection = openCollection,
                                onPlayDiscoveryItem = { item, results ->
                                    val tracks = results
                                        .filter { it.type == DiscoveryItemType.SONG || it.type == DiscoveryItemType.VIDEO }
                                        .map { it.toTrack() }
                                    viewModel.playDiscoveryItem(item, tracks)
                                },
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = null
                                    activeTrackForMenu = track
                                }
                            )
                        }

                        composable("settings") {
                            val isMobileNetworkActive by viewModel.isMobileNetworkActive.collectAsState()
                            val audioPipelineSnapshot by viewModel.audioPipelineSnapshot.collectAsState()
                            val storageStats by viewModel.storageStats.collectAsState()
                            val sleepTimerState by viewModel.sleepTimerState.collectAsState()
                            val backupStatus by viewModel.backupStatus.collectAsState()
                            val isCheckingForUpdate by viewModel.isCheckingForUpdate.collectAsState()
                            val updateCheckStatus by viewModel.updateCheckStatus.collectAsState()
                            LaunchedEffect(Unit) {
                                viewModel.refreshStorageStats()
                                viewModel.refreshAudioPipeline()
                            }
                            SettingsScreen(
                                settings = settings,
                                isMobileNetworkActive = isMobileNetworkActive,
                                isSpatialAudioSupported = viewModel.isSpatialAudioSupported,
                                audioPipelineSnapshot = audioPipelineSnapshot,
                                storageStats = storageStats,
                                sleepTimerState = sleepTimerState,
                                backupStatus = backupStatus,
                                isCheckingUpdate = isCheckingForUpdate,
                                updateCheckStatus = updateCheckStatus,
                                sheetCallbacks = settingsCallbacks,
                                onBack = { navController.popBackStack() },
                                onOpenAccounts = { showAccountsSheet = true },
                                onOpenSpotifyImport = {
                                    viewModel.resetSpotifyImportState()
                                    showSpotifyImportSheet = true
                                },
                                onOpenAudioPipeline = {
                                    viewModel.refreshAudioPipeline()
                                    showAudioPipelineSheet = true
                                },
                                onNavigatePage = { page ->
                                    navController.navigate(page.route)
                                },
                                onDirectSourceToggle = viewModel::setDirectSourceStream,
                                onSpatialAtmosToggle = viewModel::setSpatialAtmosEnabled,
                                onCheckUpdates = { viewModel.checkForUpdates(manual = true) }
                            )
                        }

                        SettingsPageRoute.entries.forEach { page ->
                            composable(page.route) {
                                val audioPipelineSnapshot by viewModel.audioPipelineSnapshot.collectAsState()
                                val storageStats by viewModel.storageStats.collectAsState()
                                val sleepTimerState by viewModel.sleepTimerState.collectAsState()
                                val backupStatus by viewModel.backupStatus.collectAsState()
                                SettingsDetailPageHost(
                                    page = page,
                                    settings = settings,
                                    audioPipelineSnapshot = audioPipelineSnapshot,
                                    storageStats = storageStats,
                                    sleepTimerState = sleepTimerState,
                                    backupStatus = backupStatus,
                                    viewModel = viewModel,
                                    onNavigatePage = { next -> navController.navigate(next.route) },
                                    onOpenEqualizer = { showEqualizerSheet = true },
                                    onOpenInsights = {
                                        navController.navigate(BottomNavTab.INSIGHTS.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    onOpenAudioPipeline = {
                                        viewModel.refreshAudioPipeline()
                                        showAudioPipelineSheet = true
                                    }
                                )
                            }
                        }

                        composable(
                            route = "collection/{browseId}",
                            arguments = listOf(navArgument("browseId") { type = NavType.StringType })
                        ) { entry ->
                            val collectionDetail by viewModel.collectionDetail.collectAsState()
                            val isCollectionLoading by viewModel.isCollectionLoading.collectAsState()
                            val encodedId = entry.arguments?.getString("browseId").orEmpty()
                            val browseId = remember(encodedId) {
                                runCatching { URLDecoder.decode(encodedId, "UTF-8") }.getOrDefault(encodedId)
                            }
                            LaunchedEffect(browseId) {
                                viewModel.loadCollectionDetail(browseId)
                            }
                            CollectionDetailScreen(
                                detail = collectionDetail,
                                isLoading = isCollectionLoading,
                                currentTrackId = playerState.currentTrack?.id,
                                fullScreenCover = settings.fullScreenCollectionCover,
                                onBack = { navController.popBackStack() },
                                onPlayQueue = viewModel::playQueue,
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = null
                                    activeTrackForMenu = track
                                }
                            )
                        }

                        composable(
                            route = "playlist/{playlistId}",
                            arguments = listOf(navArgument("playlistId") { type = NavType.LongType })
                        ) { entry ->
                            val playlistId = entry.arguments?.getLong("playlistId") ?: 0L
                            val playlist by viewModel.observePlaylist(playlistId).collectAsState(initial = null)
                            val tracks by viewModel.observePlaylistSongs(playlistId).collectAsState(initial = emptyList())

                            PlaylistDetailScreen(
                                playlist = playlist,
                                tracks = tracks,
                                currentTrackId = playerState.currentTrack?.id,
                                fullScreenCover = settings.fullScreenCollectionCover,
                                onBack = { navController.popBackStack() },
                                onPlayQueue = viewModel::playQueue,
                                onUpdateCover = { uri -> viewModel.updatePlaylistCover(playlistId, uri) },
                                onRenamePlaylist = { name -> viewModel.renamePlaylist(playlistId, name) },
                                onReorderTracks = { ids -> viewModel.reorderPlaylistTracks(playlistId, ids) },
                                onDeletePlaylist = { viewModel.deletePlaylist(playlistId) },
                                onTrackMoreClick = { track ->
                                    activePlaylistContextId = playlistId
                                    activeTrackForMenu = track
                                }
                            )
                        }

                        composable(
                            route = "smartmix/{mixId}",
                            arguments = listOf(navArgument("mixId") { type = NavType.StringType })
                        ) { entry ->
                            val mixId = entry.arguments?.getString("mixId").orEmpty()
                            val smartMixes by viewModel.smartMixes.collectAsState()
                            val mix = smartMixes.firstOrNull { it.id == mixId }
                            if (mix != null) {
                                SmartMixDetailScreen(
                                    mix = mix,
                                    currentTrackId = playerState.currentTrack?.id,
                                    onPlayQueue = viewModel::playQueue,
                                    onSaveAsPlaylist = {
                                        viewModel.saveSmartMixAsPlaylist(mix)
                                        navController.popBackStack()
                                    },
                                    onTrackMoreClick = { track ->
                                        activePlaylistContextId = null
                                        activeTrackForMenu = track
                                    }
                                )
                            }
                        }
                    }
                }

                // Progressive Top Scroll Blur under the status bar & top orbs
                if (!showNowPlaying && settings.progressiveBlurEnabled && !settings.reduceDynamicBlur) {
                    TopProgressiveBlurBar(
                        hazeState = hazeState,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                // Floating Top-Left Refractive Liquid Glass Back Orb (sibling overlay outside hazeSource)
                if (showBackOrb && !showNowPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                            )
                            .padding(start = 16.dp, top = 10.dp)
                    ) {
                        LiquidGlassIconButton(
                            onClick = { navController.popBackStack() },
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Back",
                            hazeState = hazeState,
                            size = 44.dp
                        )
                    }
                }

                // Floating Refractive Liquid Glass MiniPlayer & Navigation Pill Dock (sibling overlay)
                if (showBottomTabs && !showNowPlaying) {
                    KineticGlassDock(
                        playerState = playerState,
                        positionMsFlow = viewModel.positionMsFlow,
                        durationMsFlow = viewModel.durationMsFlow,
                        currentRoute = currentRoute,
                        hazeState = hazeState,
                        isCompact = isDockCompact,
                        reduceAnimation = settings.reduceAnimation,
                        snowEnabled = settings.seasonalEffectsEnabled &&
                            seasonalVibe.style == SeasonalParticleStyle.SNOW,
                        onOpenNowPlaying = { showNowPlaying = true },
                        onPlayPause = viewModel::togglePlayPause,
                        onSkipNext = viewModel::skipToNext,
                        onSelectTab = { tab ->
                            isDockCompact = false
                            accumulatedScrollY = 0f
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                // Full-Screen Immersive Now Playing Overlay
                AnimatedVisibility(
                    visible = showNowPlaying && playerState.currentTrack != null,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    BackHandler(enabled = showNowPlaying) {
                        showNowPlaying = false
                    }
                    val currentTrack = playerState.currentTrack
                    val activeExoPlayer by viewModel.activeExoPlayer.collectAsState()
                    val lyricsState by viewModel.lyricsState.collectAsState()
                    val isLyricsLoading by viewModel.isLyricsLoading.collectAsState()
                    val isRomanizeEnabled by viewModel.isRomanizeEnabled.collectAsState()
                    val isRomanizingLyrics by viewModel.isRomanizingLyrics.collectAsState()
                    val isTranslateEnabled by viewModel.isTranslateEnabled.collectAsState()
                    val isTranslatingLyrics by viewModel.isTranslatingLyrics.collectAsState()
                    val isMeteredNetwork by viewModel.isMeteredNetwork.collectAsState()
                    val ambientMixState by viewModel.ambientMixState.collectAsState()
                    val downloadStates by viewModel.downloadStates.collectAsState()
                    val sleepTimerState by viewModel.sleepTimerState.collectAsState()
                    val audioPipelineSnapshot by viewModel.audioPipelineSnapshot.collectAsState()
                    val motionCoverMedia by viewModel.motionCoverMedia.collectAsState()
                    val bestPartTarget by viewModel.bestPartTarget.collectAsState()
                    val lyricOffsetMs by viewModel.lyricOffsetMs.collectAsState()
                    val navigateToArtistSearch: (String) -> Unit = { artistQuery ->
                        isDockCompact = false
                        accumulatedScrollY = 0f
                        viewModel.executeSearch(
                            queryOverride = artistQuery,
                            filterOverride = SearchFilter.ARTISTS
                        )
                        navController.navigate(BottomNavTab.SEARCH.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }

                    NowPlayingScreen(
                        playerState = playerState,
                        positionMsFlow = viewModel.positionMsFlow,
                        durationMsFlow = viewModel.durationMsFlow,
                        lowPowerBackdrop = settings.lowPowerBackdrop,
                        isMeteredCellular = isMeteredNetwork,
                        settings = settings,
                        activePlayer = activeExoPlayer,
                        lyricsDocument = lyricsState,
                        isLyricsLoading = isLyricsLoading,
                        isRomanizeEnabled = isRomanizeEnabled,
                        isRomanizingLyrics = isRomanizingLyrics,
                        isTranslationEnabled = isTranslateEnabled,
                        isTranslatingLyrics = isTranslatingLyrics,
                        audioPipelineSnapshot = audioPipelineSnapshot,
                        ambientMixState = ambientMixState,
                        downloadState = currentTrack?.let { downloadStates[it.id] },
                        sleepTimerState = sleepTimerState,
                        canMixNow = viewModel.hasNext(),
                        motionCoverMedia = motionCoverMedia,
                        bestPartTarget = bestPartTarget?.takeIf { it.trackId == currentTrack?.id },
                        lyricOffsetMs = lyricOffsetMs,
                        motionHttpClientProvider = viewModel::motionCoverHttpClient,
                        onCollapse = { showNowPlaying = false },
                        onOpenArtist = { track ->
                            showNowPlaying = false
                            viewModel.openArtistForTrack(
                                track = track,
                                onOpenCollection = openCollection,
                                onFallbackSearch = navigateToArtistSearch
                            )
                        },
                        onOpenArtistName = { track, artistName ->
                            showNowPlaying = false
                            viewModel.openArtistByName(
                                artistName = artistName,
                                sourceTrack = track,
                                onOpenCollection = openCollection,
                                onFallbackSearch = navigateToArtistSearch
                            )
                        },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSeekTo = viewModel::seekTo,
                        onSkipNext = viewModel::skipToNext,
                        onSkipPrevious = viewModel::skipToPrevious,
                        onMixNow = viewModel::mixNow,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onCycleRepeat = viewModel::cycleRepeatMode,
                        onSetViewMode = viewModel::setPlayerViewMode,
                        onToggleLike = viewModel::toggleLike,
                        onToggleDownload = viewModel::toggleDownload,
                        onToggleRomanizeLyrics = viewModel::toggleLyricsRomanization,
                        onToggleRomanizedOnlyLyrics = viewModel::toggleRomanizedOnlyLyrics,
                        onToggleTranslateLyrics = viewModel::toggleLyricsTranslation,
                        onAdjustLyricOffset = viewModel::adjustLyricOffset,
                        onResetLyricOffset = viewModel::resetLyricOffset,
                        onToggleAbLoopQuick = { viewModel.toggleAbLoopQuick() },
                        onToggleVocalCutQuick = { viewModel.setVocalCutEnabled(!playerState.vocalCutEnabled) },
                        onOpenAudioPipelineSheet = {
                            viewModel.refreshAudioPipeline()
                            showAudioPipelineSheet = true
                        },
                        onOpenListenTogether = {
                            showNowPlaying = false
                            navController.navigate(SettingsPageRoute.LISTEN_TOGETHER.route)
                        },
                        onOpenQueueSheet = { showQueueSheet = true },
                        onOpenEqualizerSheet = { showEqualizerSheet = true },
                        onOpenSoundStudioSheet = { showSoundStudioSheet = true },
                        onOpenAmbientMixerSheet = { showAmbientMixerSheet = true },
                        onOpenLyricCardSheet = { idx ->
                            initialLyricCardIndex = idx
                            showLyricCardSheet = true
                        },
                        onOpenMoreSheet = {
                            activePlaylistContextId = null
                            activeTrackForMenu = it
                        }
                    )
                }
            }

            // Modals & Feature Sheets (states scoped cleanly inside each active sheet)
            activeTrackForMenu?.let { track ->
                val playlists by viewModel.playlists.collectAsState()
                val playlistContextId = activePlaylistContextId
                val isCurrentVideoCapable = track.id == playerState.currentTrack?.id && playerState.isVideoAvailable
                TrackActionsSheet(
                    track = track,
                    playlists = playlists,
                    onDismiss = {
                        activeTrackForMenu = null
                        activePlaylistContextId = null
                    },
                    onPlayNext = { viewModel.playNext(track) },
                    onAddToQueue = { viewModel.addToQueue(track) },
                    onToggleLike = { viewModel.toggleLike(track) },
                    onToggleDownload = { viewModel.toggleDownload(track) },
                    onAddToPlaylist = { playlistId -> viewModel.addTrackToPlaylist(playlistId, track) },
                    onCreatePlaylistWithTrack = { name -> viewModel.createPlaylist(name, initialTrack = track) },
                    onRemoveFromPlaylist = playlistContextId?.let { plId ->
                        { viewModel.removeTrackFromPlaylist(plId, track.id) }
                    },
                    isVideoAvailable = isCurrentVideoCapable,
                    isVideoActive = isCurrentVideoCapable && playerState.viewMode == PlayerViewMode.VIDEO,
                    onToggleVideoMode = if (isCurrentVideoCapable) {
                        {
                            val targetMode = if (playerState.viewMode == PlayerViewMode.VIDEO) {
                                PlayerViewMode.ARTWORK
                            } else {
                                PlayerViewMode.VIDEO
                            }
                            viewModel.setPlayerViewMode(targetMode)
                        }
                    } else null,
                    onOpenArtistName = { artistName ->
                        showNowPlaying = false
                        viewModel.openArtistByName(
                            artistName = artistName,
                            sourceTrack = track,
                            onOpenCollection = openCollection,
                            onFallbackSearch = { artistQuery ->
                                isDockCompact = false
                                accumulatedScrollY = 0f
                                viewModel.executeSearch(
                                    queryOverride = artistQuery,
                                    filterOverride = SearchFilter.ARTISTS
                                )
                                navController.navigate(BottomNavTab.SEARCH.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    },
                    isSpotifyConnected = settings.isSpotifyConnected,
                    onOpenSpotifyConnect = {
                        showNowPlaying = false
                        showSpotifySignInDialog = true
                    },
                    onEditTrackMetadata = { title, artist, album ->
                        viewModel.updateTrackMetadata(track.id, title, artist, album)
                    }
                )
            }

            if (showQueueSheet) {
                QueueBottomSheet(
                    playerState = playerState,
                    showQueueHistory = settings.showQueueHistory,
                    onDismiss = { showQueueSheet = false },
                    onJumpToIndex = viewModel::jumpToQueueIndex,
                    onMoveItem = viewModel::moveQueueItem,
                    onRemoveItem = viewModel::removeFromQueue
                )
            }

            if (showEqualizerSheet) {
                val equalizerState by viewModel.equalizerState.collectAsState()
                EqualizerBottomSheet(
                    state = equalizerState,
                    onDismiss = { showEqualizerSheet = false },
                    onToggleEnabled = viewModel::setEqualizerEnabled,
                    onToggleParametric10Band = viewModel::setUseParametric10Band,
                    onSelectPreset = viewModel::applyEqualizerPreset,
                    onBandLevelChange = viewModel::setEqualizerBandLevel,
                    onPreampChange = viewModel::setPreampGainDb,
                    onBalanceChange = viewModel::setChannelBalance,
                    onBassBoostChange = viewModel::setBassBoost,
                    onVirtualizerChange = viewModel::setVirtualizer
                )
            }

            if (showAudioPipelineSheet) {
                val audioPipelineSnapshot by viewModel.audioPipelineSnapshot.collectAsState()
                AudioPipelineSheet(
                    snapshot = audioPipelineSnapshot,
                    directSourceEnabled = settings.directSourceStream,
                    spatialEnabled = settings.spatialAtmosEnabled,
                    autoDeviceProfilesEnabled = settings.autoDeviceProfilesEnabled,
                    savedDeviceProfiles = settings.savedDeviceProfiles,
                    onToggleAutoDeviceProfiles = viewModel::setAutoDeviceProfilesEnabled,
                    onSaveCurrentDeviceProfile = viewModel::saveCurrentDeviceAudioProfile,
                    onDeleteDeviceProfile = viewModel::deleteDeviceAudioProfile,
                    onDismiss = { showAudioPipelineSheet = false },
                    onOpenEqualizer = {
                        showAudioPipelineSheet = false
                        showEqualizerSheet = true
                    }
                )
            }

            if (showSoundStudioSheet) {
                val sleepTimerState by viewModel.sleepTimerState.collectAsState()
                SoundStudioBottomSheet(
                    playbackSpeed = playerState.playbackSpeed,
                    playbackPitch = playerState.playbackPitch,
                    reverbPreset = playerState.reverbPreset,
                    activeMoodPreset = playerState.activeMoodPreset,
                    skipSilence = playerState.skipSilence,
                    vocalCutEnabled = playerState.vocalCutEnabled,
                    abLoopState = playerState.abLoopState,
                    sleepTimerState = sleepTimerState,
                    onDismiss = { showSoundStudioSheet = false },
                    onApplyMoodPreset = viewModel::applyAudioMoodPreset,
                    onSpeedChange = viewModel::setPlaybackSpeed,
                    onPitchChange = viewModel::setPlaybackPitch,
                    onReverbChange = viewModel::setReverbPreset,
                    onSkipSilenceChange = viewModel::setSkipSilence,
                    onVocalCutChange = viewModel::setVocalCutEnabled,
                    onSetLoopA = { viewModel.setAbLoopPointA() },
                    onSetLoopB = { viewModel.setAbLoopPointB() },
                    onClearLoop = viewModel::clearAbLoop,
                    onSetSleepTimer = viewModel::setSleepTimer
                )
            }

            if (showAmbientMixerSheet) {
                val ambientMixState by viewModel.ambientMixState.collectAsState()
                AmbientMixerBottomSheet(
                    state = ambientMixState,
                    onDismiss = { showAmbientMixerSheet = false },
                    onToggleEnabled = viewModel::setAmbientEnabled,
                    onMasterVolumeChange = viewModel::setAmbientMasterVolume,
                    onLayerLevelChange = viewModel::setAmbientLayerLevel
                )
            }

            if (showLyricCardSheet) {
                val lyricsState by viewModel.lyricsState.collectAsState()
                val isRomanizeEnabled by viewModel.isRomanizeEnabled.collectAsState()
                val currentTrack = playerState.currentTrack
                val syncedLines = lyricsState?.syncedLines.orEmpty()
                if (currentTrack != null && syncedLines.isNotEmpty()) {
                    LyricCardShareSheet(
                        lines = syncedLines,
                        initialSelectedIndex = initialLyricCardIndex,
                        preferRomanized = isRomanizeEnabled && settings.romanizedOnlyLyrics,
                        onDismiss = { showLyricCardSheet = false },
                        onExportLines = { chosenLines ->
                            viewModel.exportLyricQuoteCard(currentTrack, chosenLines)
                        }
                    )
                }
            }

            if (showSwitchAccountPopup) {
                SwitchAccountPopup(
                    settings = settings,
                    onDismiss = { showSwitchAccountPopup = false },
                    onAddAccount = { showYtSignInDialog = true },
                    onManageAccounts = { showAccountsSheet = true },
                    onOpenSettings = { navController.navigate("settings") }
                )
            }

            if (showAccountsSheet) {
                val isSyncingYt by viewModel.isSyncingYt.collectAsState()
                val ytSyncStatus by viewModel.ytSyncStatus.collectAsState()
                ConnectedAccountsSheet(
                    settings = settings,
                    isSyncingYt = isSyncingYt,
                    ytSyncStatus = ytSyncStatus,
                    onDismiss = { showAccountsSheet = false },
                    onOpenYtSignIn = { showYtSignInDialog = true },
                    onSyncYtLibrary = viewModel::syncYouTubeLibrary,
                    onDisconnectYt = viewModel::disconnectYouTubeAccount,
                    onOpenSpotifyImport = {
                        viewModel.resetSpotifyImportState()
                        showSpotifyImportSheet = true
                    },
                    onOpenSpotifySignIn = { showSpotifySignInDialog = true },
                    onDisconnectSpotify = viewModel::disconnectSpotifyAccount,
                    onConnectListenBrainz = viewModel::connectListenBrainz,
                    onDisconnectListenBrainz = viewModel::disconnectListenBrainz,
                    onConnectLastFm = viewModel::connectLastFm,
                    onDisconnectLastFm = viewModel::disconnectLastFm
                )
            }

            if (showRewindDialog) {
                val insightsSummary by viewModel.insightsSummary.collectAsState()
                val hiddenGems by viewModel.hiddenGems.collectAsState()
                val rewindAudioState by viewModel.rewindAudioState.collectAsState()
                VelvetRewindStoryDialog(
                    insights = insightsSummary,
                    hiddenGems = hiddenGems,
                    audioState = rewindAudioState,
                    onOpen = viewModel::onRewindStoryOpened,
                    onClose = viewModel::onRewindStoryClosed,
                    onSlideChanged = viewModel::onRewindSlideSelected,
                    onHoldPausedChanged = viewModel::setRewindStoryHoldPaused,
                    onToggleMute = viewModel::toggleRewindStoryMute,
                    onDismiss = { showRewindDialog = false },
                    onSaveTopMix = viewModel::saveRewindTopMixAsPlaylist
                )
            }

            if (showYtSignInDialog) {
                YouTubeSignInDialog(
                    onDismiss = { showYtSignInDialog = false },
                    onCookiesCaptured = { cookies ->
                        showYtSignInDialog = false
                        viewModel.connectYouTubeAccount(cookies)
                    }
                )
            }

            if (showSpotifySignInDialog) {
                SpotifySignInDialog(
                    onDismiss = { showSpotifySignInDialog = false },
                    onSessionCaptured = { spDc, token, expiryMs ->
                        showSpotifySignInDialog = false
                        viewModel.connectSpotifyAccount(spDc, token, expiryMs)
                    }
                )
            }

            if (showSpotifyImportSheet) {
                val spotifyImportProgress by viewModel.spotifyImportProgress.collectAsState()
                SpotifyImportSheet(
                    progress = spotifyImportProgress,
                    onDismiss = { showSpotifyImportSheet = false },
                    onStartImport = viewModel::startSpotifyImport,
                    onOpenImportedPlaylist = { playlistId ->
                        navController.navigate("playlist/$playlistId")
                    }
                )
            }

            availableUpdate?.let { release ->
                val downloadState by viewModel.updateDownloadState.collectAsState()
                AppUpdateDialog(
                    release = release,
                    downloadState = downloadState,
                    onDownloadAndInstall = { viewModel.downloadAndInstallUpdate(release) },
                    onSkipVersion = { viewModel.skipUpdateVersion(release.tagName) },
                    onDismiss = viewModel::dismissUpdateDialog
                )
            }
        }
    }
}
