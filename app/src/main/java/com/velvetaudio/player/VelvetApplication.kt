package com.velvetaudio.player

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.service.quicksettings.TileService
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.velvetaudio.player.data.local.db.VelvetDatabase
import com.velvetaudio.player.data.local.media.LocalLibraryScanner
import com.velvetaudio.player.data.local.prefs.SettingsRepository
import com.velvetaudio.player.data.remote.artwork.MotionCoverClient
import com.velvetaudio.player.data.remote.backup.DriveBackupClient
import com.velvetaudio.player.data.remote.lyrics.LrclibClient
import com.velvetaudio.player.data.remote.lyrics.LyricsRomanizer
import com.velvetaudio.player.data.remote.lyrics.LyricsTranslator
import com.velvetaudio.player.data.remote.party.ListenTogetherRelayClient
import com.velvetaudio.player.data.remote.scrobble.ScrobbleClient
import com.velvetaudio.player.data.remote.sources.AddonClient
import com.velvetaudio.player.data.remote.sources.JioSaavnClient
import com.velvetaudio.player.data.remote.sources.SmbClient
import com.velvetaudio.player.data.remote.sources.SourceResolverCoordinator
import com.velvetaudio.player.data.remote.sources.WebDavClient
import com.velvetaudio.player.data.remote.update.GitHubUpdateChecker
import com.velvetaudio.player.data.remote.spotify.SpotifyPlaylistImporter
import com.velvetaudio.player.data.remote.spotify.SpotifyCanvasClient
import com.velvetaudio.player.data.remote.stats.ArtistGenreClient
import com.velvetaudio.player.data.remote.youtube.DownloaderImpl
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.remote.youtube.YouTubeLibraryClient
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import com.velvetaudio.player.data.repository.OfflineDownloadManager
import com.velvetaudio.player.player.AmbientMixerEngine
import com.velvetaudio.player.player.EqualizerManager
import com.velvetaudio.player.player.PlaybackEngine
import com.velvetaudio.player.service.VelvetQuickTileService
import com.velvetaudio.player.ui.theme.DynamicThemeEngine
import com.velvetaudio.player.util.AppLogger
import com.velvetaudio.player.widget.VelvetWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.schabi.newpipe.extractor.NewPipe
import java.io.File

class AppContainer(
    application: Application,
    val httpClient: OkHttpClient = DownloaderImpl.defaultOkHttpClient()
) {
    val database = VelvetDatabase.getInstance(application)
    val dao = database.dao()
    val settingsRepository = SettingsRepository(application)
    val innertubeClient = InnertubeClient(httpClient)
    val youTubeLibrary = YouTubeLibraryClient(httpClient)
    val spotifyImporter = SpotifyPlaylistImporter(httpClient, innertubeClient)
    val spotifyCanvasClient = SpotifyCanvasClient(application, httpClient)
    val streamResolver = YouTubeStreamResolver(httpClient, innertubeClient)
    val jioSaavnClient = JioSaavnClient(httpClient)
    val addonClient = AddonClient(httpClient)
    val webDavClient = WebDavClient(httpClient)
    val smbClient = SmbClient()
    val sourceCoordinator = SourceResolverCoordinator(
        youTubeResolver = streamResolver,
        jioSaavnClient = jioSaavnClient,
        addonClient = addonClient,
        webDavClient = webDavClient,
        smbClient = smbClient
    )
    val lrclibClient = LrclibClient(httpClient, dao)
    val motionCoverClient = MotionCoverClient(httpClient, streamResolver, innertubeClient, spotifyCanvasClient)
    val lyricsRomanizer = LyricsRomanizer(httpClient)
    val lyricsTranslator = LyricsTranslator(httpClient, application.cacheDir)
    val artistGenreClient = ArtistGenreClient(application, httpClient)
    val scrobbleClient = ScrobbleClient(httpClient)
    val driveBackupClient = DriveBackupClient(httpClient)
    val listenTogetherRelay = ListenTogetherRelayClient(httpClient)
    val updateChecker = GitHubUpdateChecker(httpClient)
    val localScanner = LocalLibraryScanner(application, dao)
    val equalizerManager = EqualizerManager(settingsRepository)
    val ambientMixerEngine = AmbientMixerEngine()
    val downloadManager = OfflineDownloadManager(application, httpClient, streamResolver, dao, lrclibClient)
    val dynamicThemeEngine = DynamicThemeEngine(application)
    val playbackEngine = PlaybackEngine(
        context = application,
        dao = dao,
        settingsRepository = settingsRepository,
        streamResolver = streamResolver,
        innertubeClient = innertubeClient,
        sourceCoordinator = sourceCoordinator,
        equalizerManager = equalizerManager
    )
}

class VelvetApplication : Application(), SingletonImageLoader.Factory {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this, initialEnabled = true)
        val verName = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
        AppLogger.i(
            "VelvetApplication",
            "App cold boot version=$verName sdk=${android.os.Build.VERSION.SDK_INT} model=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
        )
        val sharedHttp = DownloaderImpl.defaultOkHttpClient()
        NewPipe.init(DownloaderImpl.getInstance(sharedHttp))
        container = AppContainer(this, sharedHttp)
        registerAppShortcuts()

        appScope.launch {
            container.playbackEngine.uiState
                .distinctUntilChanged { old, new ->
                    old.currentTrack?.id == new.currentTrack?.id &&
                        old.currentTrack?.title == new.currentTrack?.title &&
                        old.currentTrack?.artist == new.currentTrack?.artist &&
                        old.currentTrack?.artworkUrl == new.currentTrack?.artworkUrl &&
                        old.currentTrack?.isLiked == new.currentTrack?.isLiked &&
                        old.currentTrack?.qualityBadge == new.currentTrack?.qualityBadge &&
                        old.isPlaying == new.isPlaying &&
                        old.isBuffering == new.isBuffering
                }
                .collectLatest { state ->
                    VelvetWidgetUpdater.updateAllWidgets(this@VelvetApplication, state)
                    runCatching {
                        TileService.requestListeningState(
                            this@VelvetApplication,
                            ComponentName(this@VelvetApplication, VelvetQuickTileService::class.java)
                        )
                    }.onFailure { err ->
                        AppLogger.w("VelvetApplication", "TileService refresh failed: ${err.message}")
                    }
                }
        }
    }

    private fun registerAppShortcuts() {
        runCatching {
            fun shortcutIntent(actionName: String): Intent =
                Intent(this, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_SHORTCUT_ACTION, actionName)
                }

            val shortcuts = listOf(
                ShortcutInfoCompat.Builder(this, "velvet_search")
                    .setShortLabel("Search")
                    .setLongLabel("Search Songs & Artists")
                    .setIcon(IconCompat.createWithResource(this, R.drawable.ic_launcher_foreground))
                    .setIntent(shortcutIntent(MainActivity.SHORTCUT_SEARCH))
                    .build(),
                ShortcutInfoCompat.Builder(this, "velvet_shuffle_liked")
                    .setShortLabel("Shuffle Liked")
                    .setLongLabel("Shuffle Liked Songs")
                    .setIcon(IconCompat.createWithResource(this, R.drawable.ic_widget_heart_filled))
                    .setIntent(shortcutIntent(MainActivity.SHORTCUT_SHUFFLE_LIKED))
                    .build(),
                ShortcutInfoCompat.Builder(this, "velvet_resume")
                    .setShortLabel("Resume")
                    .setLongLabel("Resume Last Session")
                    .setIcon(IconCompat.createWithResource(this, R.drawable.ic_widget_play))
                    .setIntent(shortcutIntent(MainActivity.SHORTCUT_RESUME))
                    .build(),
                ShortcutInfoCompat.Builder(this, "velvet_ambient")
                    .setShortLabel("Ambient")
                    .setLongLabel("Ambient Soundscape Mixer")
                    .setIcon(IconCompat.createWithResource(this, R.drawable.ic_launcher_foreground))
                    .setIntent(shortcutIntent(MainActivity.SHORTCUT_AMBIENT))
                    .build()
            )
            ShortcutManagerCompat.setDynamicShortcuts(this, shortcuts)
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.httpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(context.cacheDir, "coil_art_cache").toOkioPath())
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
