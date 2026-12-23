package com.velvetaudio.player.ui.screens

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.velvetaudio.player.data.local.prefs.PlayerThemeStyle
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.artwork.MotionCoverMedia
import com.velvetaudio.player.data.remote.lyrics.LyricsRomanizer
import com.velvetaudio.player.data.remote.youtube.BestPartResolution
import com.velvetaudio.player.data.remote.youtube.BestPartSource
import com.velvetaudio.player.domain.model.AbLoopState
import com.velvetaudio.player.domain.model.AmbientMixState
import com.velvetaudio.player.domain.model.DownloadStatus
import com.velvetaudio.player.domain.model.DownloadTaskState
import com.velvetaudio.player.domain.model.LyricsDocument
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.domain.model.PlayerViewMode
import com.velvetaudio.player.domain.model.RepeatMode
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.domain.model.splitArtistCredits
import com.velvetaudio.player.player.AudioPipelineSnapshot
import com.velvetaudio.player.player.AudioRouteCategory
import com.velvetaudio.player.player.MotionCoverCache
import com.velvetaudio.player.ui.components.AnimatedArtworkBackdrop
import com.velvetaudio.player.ui.components.AnimatedPlayingBars
import com.velvetaudio.player.ui.components.ArtworkThumbnail
import com.velvetaudio.player.ui.components.CircularPillGhostDot
import com.velvetaudio.player.ui.components.ExplicitBadge
import com.velvetaudio.player.ui.components.GhostShimmerBlock
import com.velvetaudio.player.ui.components.LiquidGlassSurface
import com.velvetaudio.player.ui.components.LocalAppBackdrop
import com.velvetaudio.player.ui.components.LyricsGhostSkeleton
import com.velvetaudio.player.ui.components.QualityBadgePill
import com.velvetaudio.player.ui.components.SpinningVinylTurntable
import com.velvetaudio.player.ui.components.isCompactLandscapeScreen
import com.velvetaudio.player.ui.components.isLandscapeScreen
import com.velvetaudio.player.ui.components.rememberGhostShimmerBrush
import com.velvetaudio.player.ui.components.rememberPressBounceScale
import com.velvetaudio.player.ui.components.backdrop.backdrops.layerBackdrop
import com.velvetaudio.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.velvetaudio.player.ui.components.formatDurationMs
import com.velvetaudio.player.ui.theme.LocalArtworkPalette
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import java.util.Locale
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun NowPlayingScreen(
    playerState: PlayerUiState,
    positionMsFlow: StateFlow<Long>,
    durationMsFlow: StateFlow<Long>,
    lowPowerBackdrop: Boolean,
    isMeteredCellular: Boolean = false,
    settings: UserSettings = UserSettings(),
    activePlayer: Player,
    lyricsDocument: LyricsDocument?,
    isLyricsLoading: Boolean,
    isRomanizeEnabled: Boolean,
    isRomanizingLyrics: Boolean,
    isTranslationEnabled: Boolean = false,
    isTranslatingLyrics: Boolean = false,
    audioPipelineSnapshot: AudioPipelineSnapshot,
    ambientMixState: AmbientMixState,
    downloadState: DownloadTaskState?,
    sleepTimerState: SleepTimerState,
    canMixNow: Boolean,
    motionCoverMedia: MotionCoverMedia? = null,
    bestPartTarget: BestPartResolution? = null,
    lyricOffsetMs: Long = 0L,
    motionHttpClientProvider: () -> OkHttpClient = { OkHttpClient() },
    onCollapse: () -> Unit,
    onOpenArtist: (Track) -> Unit = {},
    onOpenArtistName: (Track, String) -> Unit = { t, _ -> onOpenArtist(t) },
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onMixNow: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetViewMode: (PlayerViewMode) -> Unit,
    onToggleLike: (Track) -> Unit,
    onToggleDownload: (Track) -> Unit,
    onToggleRomanizeLyrics: () -> Unit,
    onToggleRomanizedOnlyLyrics: () -> Unit = {},
    onToggleTranslateLyrics: () -> Unit = {},
    onAdjustLyricOffset: (Long) -> Unit = {},
    onResetLyricOffset: () -> Unit = {},
    onToggleAbLoopQuick: () -> Unit = {},
    onToggleVocalCutQuick: () -> Unit = {},
    onOpenAudioPipelineSheet: () -> Unit,
    onOpenListenTogether: () -> Unit = {},
    onOpenQueueSheet: () -> Unit,
    onOpenEqualizerSheet: () -> Unit,
    onOpenSoundStudioSheet: () -> Unit,
    onOpenAmbientMixerSheet: () -> Unit,
    onOpenLyricCardSheet: (Int) -> Unit,
    onOpenMoreSheet: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    val palette = LocalArtworkPalette.current
    val effectiveAccent = if (settings.disableBlendEffects) Color.White else palette.primaryAccent
    val effectiveSecondary = if (settings.disableBlendEffects) Color.White.copy(alpha = 0.72f) else palette.secondaryGlow

    // Real system status bar hiding while main player is open when enabled
    val view = LocalView.current
    DisposableEffect(settings.hideStatusBarInPlayer) {
        val window = (view.context as? Activity)?.window
        val controller = runCatching { window?.let { WindowCompat.getInsetsController(it, view) } }.getOrNull()
        if (controller != null && settings.hideStatusBarInPlayer) {
            runCatching {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.statusBars())
            }
        }
        onDispose {
            if (controller != null && settings.hideStatusBarInPlayer) {
                runCatching {
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
            }
        }
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubProgress by remember { mutableFloatStateOf(0f) }
    var isDriveMode by remember { mutableStateOf(false) }

    val collectedPos by positionMsFlow.collectAsState()
    val collectedDur by durationMsFlow.collectAsState()
    val durationMs = collectedDur.coerceAtLeast(1L)
    val displayPositionMs = if (isScrubbing) {
        (scrubProgress * durationMs).toLong()
    } else {
        collectedPos.coerceIn(0L, durationMs)
    }

    val lyricPositionMs = (displayPositionMs + lyricOffsetMs).coerceAtLeast(0L)
    val activeLyricIndex = remember(lyricPositionMs, lyricsDocument) {
        lyricsDocument?.syncedLines?.indexOfLast { it.timeMs <= lyricPositionMs }?.coerceAtLeast(0) ?: 0
    }
    val romanOnlyActive = isRomanizeEnabled && settings.romanizedOnlyLyrics
    val activeLyricSnippet = remember(activeLyricIndex, lyricsDocument, romanOnlyActive) {
        val line = lyricsDocument?.syncedLines?.getOrNull(activeLyricIndex)
        when {
            line == null -> null
            romanOnlyActive && !line.romanizedText.isNullOrBlank() -> line.romanizedText
            else -> line.text
        }?.takeIf { it.isNotBlank() }
    }

    if (isDriveMode) {
        DriveModeOverlay(
            track = track,
            isPlaying = playerState.isPlaying,
            positionMs = displayPositionMs,
            durationMs = durationMs,
            accent = effectiveAccent,
            onExit = { isDriveMode = false },
            onTogglePlayPause = onTogglePlayPause,
            onSkipNext = onSkipNext,
            onSkipPrevious = onSkipPrevious
        )
        return
    }

    val playerBackdrop = rememberLayerBackdrop {
        drawRect(Color(0xFF040407))
        drawContent()
    }
    val allowAnimatedCover = settings.animatedCoverArt &&
        !settings.reduceAnimation &&
        (!isMeteredCellular || settings.canvasOverCellular)
    val isFullScreenCoverActive = settings.fullScreenCoverArt && playerState.viewMode == PlayerViewMode.ARTWORK
    val isLandscape = isLandscapeScreen()
    val compactLandscape = isCompactLandscapeScreen()
    val playerContext = LocalContext.current
    val resolvedBestPartMs = bestPartTarget?.positionMs
        ?: (durationMs * 0.36f).toLong().coerceIn(0L, durationMs)
    val bestPartLabel = bestPartTarget?.source?.shortLabel.orEmpty()
    val jumpBestPartAction: () -> Unit = {
        onSeekTo(resolvedBestPartMs)
        val prefix = bestPartTarget?.source?.displayName ?: BestPartSource.HEURISTIC.displayName
        Toast.makeText(
            playerContext,
            "$prefix · ${formatDurationMs(resolvedBestPartMs)}",
            Toast.LENGTH_SHORT
        ).show()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040407))
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount > 38f) onCollapse()
                }
            }
    ) {
        // Recorded backdrop layer: pure Compose artwork hero / color mesh + vignette (never TextureView/AndroidView!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(playerBackdrop)
        ) {
            if (settings.playerThemeStyle != PlayerThemeStyle.SIMPLE) {
                AnimatedArtworkBackdrop(
                    palette = palette,
                    intensity = if (settings.playerThemeStyle == PlayerThemeStyle.LEGACY) 1.15f else 1.48f,
                    animateMotion = !lowPowerBackdrop && !settings.reduceAnimation && !isFullScreenCoverActive
                )
            }
            if (isFullScreenCoverActive) {
                val breathTransition = rememberInfiniteTransition(label = "fullCoverBreath")
                val breathScale by breathTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.032f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 7_500, easing = LinearEasing),
                        repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                    ),
                    label = "fullCoverBreathScale"
                )
                val coverScale = if (playerState.isPlaying && allowAnimatedCover && motionCoverMedia == null) breathScale else 1.0f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(coverScale)
                ) {
                    Crossfade(
                        targetState = track.artworkUrl,
                        animationSpec = tween(durationMillis = if (settings.artTransitionEnabled && !settings.reduceAnimation) 420 else 0),
                        label = "fullCoverArtBackdropCrossfade"
                    ) { url ->
                        ArtworkThumbnail(
                            artworkUrl = url,
                            contentDescription = track.title,
                            cornerRadius = 0.dp,
                            decodeSizePx = 1080,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (isFullScreenCoverActive) {
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.34f),
                                0.16f to Color.Transparent,
                                0.44f to Color.Black.copy(alpha = 0.12f),
                                0.60f to Color(0xFF06070C).copy(alpha = 0.44f),
                                0.78f to Color(0xFF05060B).copy(alpha = 0.62f),
                                1.0f to Color(0xFF040407).copy(alpha = 0.76f)
                            )
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.22f),
                                    Color.Transparent,
                                    Color(0xFF030306).copy(alpha = 0.78f)
                                )
                            )
                        }
                    )
            )
            if (isLandscape && isFullScreenCoverActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.42f to Color(0xFF040407).copy(alpha = 0.42f),
                                1.0f to Color(0xFF040407).copy(alpha = 0.66f)
                            )
                        )
                )
            }
        }

        // Direct TextureView video / Spotify Canvas overlay edge-to-edge below controls
        // (rendered outside .layerBackdrop so GraphicsLayer recording never blanks TextureView/Artwork)
        if (isFullScreenCoverActive && allowAnimatedCover && motionCoverMedia != null) {
            MotionCoverVideoLayer(
                isPlaying = playerState.isPlaying,
                motionCoverMedia = motionCoverMedia,
                motionHttpClientProvider = motionHttpClientProvider,
                preferPortrait = !isLandscape,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.34f),
                            0.16f to Color.Transparent,
                            0.44f to Color.Black.copy(alpha = 0.14f),
                            0.60f to Color(0xFF06070C).copy(alpha = 0.46f),
                            0.78f to Color(0xFF05060B).copy(alpha = 0.64f),
                            1.0f to Color(0xFF040407).copy(alpha = 0.78f)
                        )
                    )
            )
            if (isLandscape) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.42f to Color(0xFF040407).copy(alpha = 0.42f),
                                1.0f to Color(0xFF040407).copy(alpha = 0.66f)
                            )
                        )
                )
            }
        }

        CompositionLocalProvider(LocalAppBackdrop provides playerBackdrop) {

            val stageContent: @Composable () -> Unit = {
                AnimatedContent(
                    targetState = playerState.viewMode,
                    transitionSpec = {
                        if (settings.reduceAnimation) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240))) togetherWith
                                fadeOut(tween(180))
                        }
                    },
                    label = "velvetStage"
                ) { mode ->
                    when (mode) {
                        PlayerViewMode.ARTWORK -> {
                            if (settings.fullScreenCoverArt) {
                                FullScreenCoverOverlayStage(
                                    track = track,
                                    isPlaying = playerState.isPlaying,
                                    reduceAnimation = settings.reduceAnimation,
                                    automixLabel = playerState.automixActiveLabel,
                                    showBestPart = settings.bestPartButton && durationMs > 30_000L,
                                    bestPartSourceLabel = bestPartLabel,
                                    showStatsForNerds = settings.showStatsForNerds,
                                    activeLyricSnippet = if (!settings.hideLyricsPreview) activeLyricSnippet else null,
                                    audioPipelineSnapshot = audioPipelineSnapshot,
                                    abLoopState = playerState.abLoopState,
                                    vocalCutEnabled = playerState.vocalCutEnabled,
                                    accent = effectiveAccent,
                                    onSwipeNext = onSkipNext,
                                    onSwipePrev = onSkipPrevious,
                                    onSeekRelative = { delta ->
                                        onSeekTo((displayPositionMs + delta).coerceIn(0L, durationMs))
                                    },
                                    onJumpBestPart = jumpBestPartAction,
                                    onToggleAbLoop = onToggleAbLoopQuick,
                                    onToggleVocalCut = onToggleVocalCutQuick,
                                    onOpenLyrics = { onSetViewMode(PlayerViewMode.LYRICS) },
                                    onOpenAudioPipeline = onOpenAudioPipelineSheet
                                )
                            } else {
                                CleanArtworkStage(
                                    track = track,
                                    isPlaying = playerState.isPlaying,
                                    reduceAnimation = settings.reduceAnimation,
                                    automixLabel = playerState.automixActiveLabel,
                                    animatedCover = allowAnimatedCover,
                                    motionCoverMedia = motionCoverMedia,
                                    motionHttpClientProvider = motionHttpClientProvider,
                                    artTransition = settings.artTransitionEnabled && !settings.reduceAnimation,
                                    showBestPart = settings.bestPartButton && durationMs > 30_000L,
                                    bestPartSourceLabel = bestPartLabel,
                                    showStatsForNerds = settings.showStatsForNerds,
                                    activeLyricSnippet = if (!settings.hideLyricsPreview) activeLyricSnippet else null,
                                    audioPipelineSnapshot = audioPipelineSnapshot,
                                    abLoopState = playerState.abLoopState,
                                    vocalCutEnabled = playerState.vocalCutEnabled,
                                    accent = effectiveAccent,
                                    onSwipeNext = onSkipNext,
                                    onSwipePrev = onSkipPrevious,
                                    onSeekRelative = { delta ->
                                        onSeekTo((displayPositionMs + delta).coerceIn(0L, durationMs))
                                    },
                                    onJumpBestPart = jumpBestPartAction,
                                    onToggleAbLoop = onToggleAbLoopQuick,
                                    onToggleVocalCut = onToggleVocalCutQuick,
                                    onOpenLyrics = { onSetViewMode(PlayerViewMode.LYRICS) },
                                    onOpenAudioPipeline = onOpenAudioPipelineSheet
                                )
                            }
                        }

                        PlayerViewMode.VINYL -> {
                            BoxWithConstraints(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                val turntableSize = minOf(maxWidth, maxHeight) * 0.88f
                                SpinningVinylTurntable(
                                    artworkUrl = track.artworkUrl,
                                    isPlaying = playerState.isPlaying,
                                    accent = effectiveAccent,
                                    modifier = Modifier.size(turntableSize)
                                )
                            }
                        }

                        PlayerViewMode.VIDEO -> {
                            BoxWithConstraints(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                val aspect = 16f / 9f
                                val targetWidth = minOf(maxWidth, maxHeight * aspect)
                                val targetHeight = targetWidth / aspect
                                Box(
                                    modifier = Modifier
                                        .width(targetWidth)
                                        .height(targetHeight)
                                        .clip(RoundedCornerShape(22.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.runtime.key(activePlayer) {
                                        ContentFrame(
                                            player = activePlayer,
                                            surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    if (playerState.isBuffering) {
                                        GhostShimmerBlock(
                                            brush = rememberGhostShimmerBrush(settings.reduceAnimation),
                                            cornerRadius = 22.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }

                        PlayerViewMode.LYRICS -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                LyricsStage(
                                    lyricsDocument = lyricsDocument,
                                    isLoading = isLyricsLoading,
                                    isRomanizeEnabled = isRomanizeEnabled,
                                    isRomanizingLyrics = isRomanizingLyrics && !settings.hideLyricsPreview,
                                    romanizedOnlyLyrics = settings.romanizedOnlyLyrics,
                                    isTranslationEnabled = isTranslationEnabled,
                                    isTranslatingLyrics = isTranslatingLyrics,
                                    blurUnfocused = settings.blurUnfocusedLyrics,
                                    compactPadding = compactLandscape,
                                    positionMs = lyricPositionMs,
                                    lyricOffsetMs = lyricOffsetMs,
                                    accent = effectiveAccent,
                                    onSeekTo = { targetLineMs ->
                                        onSeekTo((targetLineMs - lyricOffsetMs).coerceAtLeast(0L))
                                    }
                                )

                                val supportsRomanization = remember(lyricsDocument) {
                                    LyricsRomanizer.documentNeedsRomanization(lyricsDocument)
                                }

                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (lyricsDocument != null && !lyricsDocument.isInstrumental) {
                                        LiquidGlassSurface(
                                            shape = CircleShape,
                                            clearGlass = true,
                                            tintAlpha = if (isTranslationEnabled) 0.44f else 0.30f,
                                            modifier = Modifier
                                                .border(
                                                    1.dp,
                                                    if (isTranslationEnabled) effectiveAccent.copy(alpha = 0.72f)
                                                    else Color.White.copy(alpha = 0.14f),
                                                    CircleShape
                                                )
                                                .clip(CircleShape)
                                                .clickable(onClick = onToggleTranslateLyrics)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (isTranslatingLyrics) {
                                                    CircularProgressIndicator(
                                                        color = effectiveAccent,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Translate,
                                                        contentDescription = "Translate Lyrics",
                                                        tint = if (isTranslationEnabled) effectiveAccent else Color.White,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = if (isTranslationEnabled) "Translated" else "Translate",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isTranslationEnabled) effectiveAccent else Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    if (supportsRomanization) {
                                        LiquidGlassSurface(
                                            shape = CircleShape,
                                            clearGlass = true,
                                            tintAlpha = if (isRomanizeEnabled) 0.44f else 0.30f,
                                            modifier = Modifier
                                                .border(
                                                    1.dp,
                                                    if (isRomanizeEnabled) effectiveAccent.copy(alpha = 0.72f)
                                                    else Color.White.copy(alpha = 0.14f),
                                                    CircleShape
                                                )
                                                .clip(CircleShape)
                                                .clickable(onClick = onToggleRomanizeLyrics)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (isRomanizingLyrics) {
                                                    CircularProgressIndicator(
                                                        color = effectiveAccent,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Translate,
                                                        contentDescription = "Romanize Lyrics",
                                                        tint = if (isRomanizeEnabled) effectiveAccent else Color.White,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = if (isRomanizeEnabled) "Aa · On" else if (isLandscape) "Aa · Rom" else "Aa · Romanize",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isRomanizeEnabled) effectiveAccent else Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        LiquidGlassSurface(
                                            shape = CircleShape,
                                            clearGlass = true,
                                            tintAlpha = if (romanOnlyActive) 0.46f else 0.30f,
                                            modifier = Modifier
                                                .border(
                                                    1.dp,
                                                    if (romanOnlyActive) effectiveAccent.copy(alpha = 0.78f)
                                                    else Color.White.copy(alpha = 0.14f),
                                                    CircleShape
                                                )
                                                .clip(CircleShape)
                                                .clickable(onClick = onToggleRomanizedOnlyLyrics)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = when {
                                                        romanOnlyActive && isLandscape -> "Only · On"
                                                        romanOnlyActive -> "Roman Only · On"
                                                        isLandscape -> "Rom Only"
                                                        else -> "Roman Only"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (romanOnlyActive) effectiveAccent else Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    if (lyricsDocument?.hasSyncedLyrics == true) {
                                        LiquidGlassSurface(
                                            shape = CircleShape,
                                            clearGlass = true,
                                            tintAlpha = if (lyricOffsetMs != 0L) 0.42f else 0.28f,
                                            modifier = Modifier.border(
                                                1.dp,
                                                if (lyricOffsetMs != 0L) effectiveAccent.copy(alpha = 0.72f)
                                                else Color.White.copy(alpha = 0.14f),
                                                CircleShape
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = "-0.5s",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable { onAdjustLyricOffset(-500L) }
                                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                                val offsetText = if (lyricOffsetMs == 0L) {
                                                    "Sync"
                                                } else {
                                                    String.format(Locale.US, "%+.1fs", lyricOffsetMs / 1000f)
                                                }
                                                Text(
                                                    text = offsetText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (lyricOffsetMs != 0L) effectiveAccent else Color.White.copy(alpha = 0.85f),
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable(onClick = onResetLyricOffset)
                                                        .padding(horizontal = 4.dp, vertical = 3.dp)
                                                )
                                                Text(
                                                    text = "+0.5s",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable { onAdjustLyricOffset(500L) }
                                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        Surface(
                                            onClick = { onOpenLyricCardSheet(activeLyricIndex) },
                                            shape = CircleShape,
                                            color = effectiveAccent
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Share,
                                                    contentDescription = "Share Quote Card",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = if (isLandscape) "Card" else "Lyric Card",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color.Black,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (!settings.hideStatusBarInPlayer) Modifier.statusBarsPadding()
                        else Modifier.padding(top = if (compactLandscape) 6.dp else 12.dp)
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = if (isLandscape) 16.dp else 20.dp, vertical = if (compactLandscape) 4.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top swipe indicator handle + compact Apple-style header
                Box(
                    modifier = Modifier
                        .padding(bottom = if (compactLandscape) 4.dp else 10.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.26f))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        clearGlass = true,
                        tintAlpha = 0.26f,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onCollapse)
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Collapse Player",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    DockSlidingModeBar(
                        viewMode = playerState.viewMode,
                        accent = effectiveAccent,
                        reduceAnimation = settings.reduceAnimation,
                        onSelectMode = onSetViewMode
                    )

                    LiquidGlassSurface(
                        shape = CircleShape,
                        clearGlass = true,
                        tintAlpha = 0.26f,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable { onOpenMoreSheet(track) }
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "More Options",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (compactLandscape) 6.dp else 8.dp))

                val controlsContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Clean Metadata Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (track.isExplicit) {
                                Spacer(modifier = Modifier.width(8.dp))
                                ExplicitBadge()
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        val artistCredits = remember(track.artist, track.title) {
                            splitArtistCredits(track.artist, track.title)
                        }
                        var showArtistPickerDialog by remember(track.id) { mutableStateOf(false) }

                        if (artistCredits.size > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    artistCredits.forEachIndexed { idx, artistName ->
                                        Text(
                                            text = artistName,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = Color.White.copy(alpha = 0.84f),
                                            maxLines = 1,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { onOpenArtistName(track, artistName) }
                                                .padding(vertical = 2.dp, horizontal = 2.dp)
                                        )
                                        if (idx < artistCredits.lastIndex) {
                                            Text(
                                                text = if (idx == artistCredits.lastIndex - 1) " & " else ", ",
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                color = Color.White.copy(alpha = 0.56f),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { showArtistPickerDialog = true },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Choose Artist",
                                        tint = Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            if (showArtistPickerDialog) {
                                AlertDialog(
                                    onDismissRequest = { showArtistPickerDialog = false },
                                    containerColor = Color(0xFF161620),
                                    title = { Text("Artists", color = Color.White) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            artistCredits.forEach { artistName ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable {
                                                            showArtistPickerDialog = false
                                                            onOpenArtistName(track, artistName)
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Person,
                                                        contentDescription = null,
                                                        tint = effectiveAccent,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Text(
                                                        text = artistName,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        color = Color.White,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        tint = Color.White.copy(alpha = 0.5f)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { showArtistPickerDialog = false }) {
                                            Text("Close", color = effectiveAccent)
                                        }
                                    }
                                )
                            }
                        } else {
                            val singleArtist = artistCredits.firstOrNull() ?: track.artist
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenArtistName(track, singleArtist) }
                                    .padding(top = 2.dp, bottom = 2.dp, end = 4.dp)
                            ) {
                                Text(
                                    text = singleArtist,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "View Artist",
                                    tint = Color.White.copy(alpha = 0.54f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    if (track.source == TrackSource.YOUTUBE) {
                        val isDownloading = downloadState?.status == DownloadStatus.DOWNLOADING ||
                            downloadState?.status == DownloadStatus.QUEUED
                        val isDownloaded = !track.downloadedPath.isNullOrBlank() ||
                            downloadState?.status == DownloadStatus.COMPLETED

                        IconButton(onClick = { onToggleDownload(track) }, modifier = Modifier.size(38.dp)) {
                            if (isDownloading) {
                                CircularProgressIndicator(
                                    progress = { downloadState.progress },
                                    modifier = Modifier.size(20.dp),
                                    color = effectiveAccent,
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Icon(
                                    imageVector = if (isDownloaded) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                                    contentDescription = "Download",
                                    tint = if (isDownloaded) effectiveAccent else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    IconButton(onClick = { onToggleLike(track) }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Like",
                            tint = if (track.isLiked) effectiveAccent else Color.White.copy(alpha = 0.84f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                if (playerState.errorMessage != null) {
                    Surface(
                        color = Color(0xFFFF5A5A).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Text(
                            text = playerState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFF8F8F),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Scrubber + Route/Format status + Timestamps
                val progress = if (isScrubbing) {
                    scrubProgress
                } else {
                    (displayPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                }

                ModernProgressScrubber(
                    progress = progress,
                    isScrubbing = isScrubbing,
                    accent = effectiveAccent,
                    secondary = effectiveSecondary,
                    onScrubStart = { frac ->
                        isScrubbing = true
                        scrubProgress = frac
                    },
                    onScrubChange = { frac ->
                        scrubProgress = frac
                    },
                    onScrubEnd = { frac ->
                        isScrubbing = false
                        onSeekTo((frac * durationMs).toLong())
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(displayPositionMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    if (!settings.hideSongStatus && audioPipelineSnapshot.sourceFormatLabel != "Standby") {
                        Text(
                            text = "${audioPipelineSnapshot.routeCategory.label} · ${audioPipelineSnapshot.sourceFormatLabel}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = Color.White.copy(alpha = 0.50f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenAudioPipelineSheet)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    val remaining = (durationMs - displayPositionMs).coerceAtLeast(0L)
                    Text(
                        text = if (settings.showTotalDuration) formatDurationMs(durationMs) else "-${formatDurationMs(remaining)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Main Transport Row (Shuffle · Prev · Play/Pause · Next · Repeat)
                val prevInteraction = remember { MutableInteractionSource() }
                val playInteraction = remember { MutableInteractionSource() }
                val nextInteraction = remember { MutableInteractionSource() }
                val prevPressScale = rememberPressBounceScale(prevInteraction, 0.84f, settings.reduceAnimation)
                val nextPressScale = rememberPressBounceScale(nextInteraction, 0.84f, settings.reduceAnimation)
                val playPressScale = rememberPressBounceScale(playInteraction, 0.90f, settings.reduceAnimation)
                val playStateScale by animateFloatAsState(
                    targetValue = if (playerState.isPlaying || settings.reduceAnimation) 1.0f else 0.94f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f),
                    label = "playHeroScale"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playerState.shuffleEnabled) effectiveAccent else Color.White.copy(alpha = 0.62f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onSkipPrevious,
                        interactionSource = prevInteraction,
                        modifier = Modifier
                            .size(52.dp)
                            .scale(prevPressScale)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(35.dp)
                        )
                    }

                    Surface(
                        onClick = onTogglePlayPause,
                        interactionSource = playInteraction,
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier
                            .size(if (compactLandscape) 58.dp else 68.dp)
                            .scale(playStateScale * playPressScale)
                            .shadow(
                                elevation = if (playerState.isPlaying) 22.dp else 12.dp,
                                shape = CircleShape,
                                ambientColor = effectiveAccent.copy(alpha = 0.55f),
                                spotColor = effectiveAccent.copy(alpha = 0.70f)
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (playerState.isBuffering) {
                                CircularPillGhostDot(
                                    reduceAnimation = settings.reduceAnimation,
                                    modifier = Modifier.size(26.dp),
                                    tint = Color(0xFF14141C)
                                )
                            } else {
                                AnimatedContent(
                                    targetState = playerState.isPlaying,
                                    transitionSpec = {
                                        if (settings.reduceAnimation) {
                                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                        } else {
                                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.78f, animationSpec = tween(160))) togetherWith
                                                fadeOut(tween(110))
                                        }
                                    },
                                    label = "playIconSwitch"
                                ) { playing ->
                                    Icon(
                                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playing) "Pause" else "Play",
                                        tint = Color.Black,
                                        modifier = Modifier.size(35.dp)
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onSkipNext,
                        interactionSource = nextInteraction,
                        modifier = Modifier
                            .size(52.dp)
                            .scale(nextPressScale)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(35.dp)
                        )
                    }

                    IconButton(onClick = onCycleRepeat) {
                        val repeatIcon = if (playerState.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        }
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = "Repeat Mode",
                            tint = if (playerState.repeatMode != RepeatMode.OFF) {
                                effectiveAccent
                            } else {
                                Color.White.copy(alpha = 0.62f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Hardware Media Volume Bar (hidden when Hide volume bar is enabled)
                if (!settings.hideVolumeBar) {
                    Spacer(modifier = Modifier.height(4.dp))
                    SystemVolumeControlBar(accent = Color.White)
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Clean Player Bottom Action Bar (Lyrics · Mix / Studio / Ambient / DAC · Party · Queue)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BottomPlayerActionIcon(
                        icon = Icons.Rounded.Lyrics,
                        contentDescription = "Lyrics",
                        active = playerState.viewMode == PlayerViewMode.LYRICS,
                        accent = effectiveAccent,
                        onClick = {
                            val next = if (playerState.viewMode == PlayerViewMode.LYRICS) PlayerViewMode.ARTWORK else PlayerViewMode.LYRICS
                            onSetViewMode(next)
                        }
                    )

                    if (canMixNow) {
                        BottomPlayerActionIcon(
                            icon = Icons.Rounded.AutoAwesome,
                            contentDescription = "Mix Now",
                            active = playerState.isCrossfading,
                            accent = effectiveAccent,
                            onClick = onMixNow
                        )
                    }

                    BottomPlayerActionIcon(
                        icon = Icons.Rounded.Tune,
                        contentDescription = "EQ & Studio",
                        active = sleepTimerState.active || playerState.playbackSpeed != 1.0f || ambientMixState.enabled,
                        accent = effectiveAccent,
                        onClick = onOpenEqualizerSheet
                    )

                    val routeIcon = when (audioPipelineSnapshot.routeCategory) {
                        AudioRouteCategory.USB_DAC -> Icons.Rounded.Usb
                        AudioRouteCategory.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                        AudioRouteCategory.WIRED -> Icons.Rounded.Headphones
                        AudioRouteCategory.HDMI -> Icons.Rounded.Speaker
                        AudioRouteCategory.SPEAKER -> Icons.Rounded.Memory
                    }
                    BottomPlayerActionIcon(
                        icon = routeIcon,
                        contentDescription = "Audio Output & DAC",
                        active = audioPipelineSnapshot.routeCategory == AudioRouteCategory.USB_DAC,
                        accent = effectiveAccent,
                        onClick = onOpenAudioPipelineSheet
                    )

                    if (settings.showListenTogetherButton) {
                        BottomPlayerActionIcon(
                            icon = Icons.Rounded.Group,
                            contentDescription = "Listen Together",
                            active = false,
                            accent = effectiveAccent,
                            onClick = onOpenListenTogether
                        )
                    }

                    BottomPlayerActionIcon(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Queue",
                        active = false,
                        accent = effectiveAccent,
                        onClick = onOpenQueueSheet
                    )
                }

                // Compact secondary studio chips if needed (Drive / Sound Studio / Ambient)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactTextUtilityChip(
                        icon = if (sleepTimerState.active) Icons.Rounded.Bedtime else Icons.Rounded.Speed,
                        label = if (sleepTimerState.active) "Timer" else "Studio",
                        active = sleepTimerState.active || playerState.playbackSpeed != 1.0f,
                        accent = effectiveAccent,
                        onClick = onOpenSoundStudioSheet
                    )
                    CompactTextUtilityChip(
                        icon = Icons.Rounded.Waves,
                        label = "Ambient",
                        active = ambientMixState.enabled,
                        accent = effectiveAccent,
                        onClick = onOpenAmbientMixerSheet
                    )
                    CompactTextUtilityChip(
                        icon = Icons.Rounded.DirectionsCar,
                        label = "Drive",
                        active = false,
                        accent = effectiveAccent,
                        onClick = { isDriveMode = true }
                    )
                }
                    }
                }

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.47f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            stageContent()
                        }
                        Column(
                            modifier = Modifier
                                .weight(0.53f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center
                        ) {
                            controlsContent()
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        stageContent()
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    controlsContent()
                }
            }
        }
    }
}

@Composable
private fun SystemVolumeControlBar(accent: Color) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val maxVol = remember { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15 }
    var currentVol by remember {
        mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2))
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val streamType = intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (streamType == -1 || streamType == AudioManager.STREAM_MUSIC) {
                    currentVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: currentVol
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.VolumeMute,
            contentDescription = "Mute",
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier
                .size(18.dp)
                .clickable {
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                    currentVol = 0
                }
        )
        Slider(
            value = (currentVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f),
            onValueChange = { frac ->
                val target = (frac * maxVol).roundToInt().coerceIn(0, maxVol)
                if (target != currentVol) {
                    currentVol = target
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = Color.White.copy(alpha = 0.84f),
                inactiveTrackColor = Color.White.copy(alpha = 0.20f)
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
        )
        Icon(
            imageVector = if (currentVol > maxVol / 2) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeDown,
            contentDescription = "Volume Up",
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier
                .size(18.dp)
                .clickable {
                    val up = (currentVol + 1).coerceAtMost(maxVol)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, up, 0)
                    currentVol = up
                }
        )
    }
}

@Composable
private fun BottomPlayerActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) accent else Color.White.copy(alpha = 0.78f),
            modifier = Modifier.size(23.dp)
        )
    }
}

@Composable
private fun CompactTextUtilityChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else Color.White.copy(alpha = 0.52f),
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else Color.White.copy(alpha = 0.52f)
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MotionCoverVideoLayer(
    isPlaying: Boolean,
    motionCoverMedia: MotionCoverMedia,
    motionHttpClientProvider: () -> OkHttpClient,
    preferPortrait: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primaryUrl = if (preferPortrait) {
        motionCoverMedia.portraitUrl ?: motionCoverMedia.url
    } else {
        motionCoverMedia.url
    }
    var activeUrl by remember(motionCoverMedia, preferPortrait) { mutableStateOf(primaryUrl) }
    var motionFrameReady by remember(motionCoverMedia, activeUrl) { mutableStateOf(false) }
    var motionFailed by remember(motionCoverMedia, preferPortrait) { mutableStateOf(false) }
    var isForeground by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isForeground = true
                Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val motionPlayer = remember(motionCoverMedia, activeUrl) {
        runCatching {
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(1_500, 12_000, 500, 1_000)
                .build()
            val mediaSourceFactory = MotionCoverCache.buildMediaSourceFactory(
                context = context,
                clientProvider = motionHttpClientProvider,
                userAgent = motionCoverMedia.userAgent,
                headers = motionCoverMedia.headers
            )
            val itemBuilder = MediaItem.Builder().setUri(activeUrl)
            val cleanPath = activeUrl.substringBefore('?').lowercase()
            when {
                cleanPath.endsWith(".m3u8") -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                cleanPath.endsWith(".mp4") -> itemBuilder.setMimeType(MimeTypes.VIDEO_MP4)
            }
            if (motionCoverMedia.isVideoClipLoop && motionCoverMedia.clipEndMs > motionCoverMedia.clipStartMs) {
                itemBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(motionCoverMedia.clipStartMs)
                        .setEndPositionMs(motionCoverMedia.clipEndMs)
                        .build()
                )
            }
            if (!motionCoverMedia.cacheKey.isNullOrBlank() && motionCoverMedia.isVideoClipLoop) {
                itemBuilder.setCustomCacheKey(motionCoverMedia.cacheKey)
            }
            ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    volume = 0f
                    repeatMode = Player.REPEAT_MODE_ONE
                    videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .build()
                    setMediaItem(itemBuilder.build())
                    playWhenReady = isPlaying && isForeground
                    prepare()
                }
        }.onFailure { err ->
            AppLogger.w("VelvetMotionCover", "Failed building motion cover player", err)
            motionFailed = true
        }.getOrNull()
    }

    DisposableEffect(motionPlayer) {
        if (motionPlayer == null) {
            motionFrameReady = false
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    if (!motionFrameReady) {
                        AppLogger.d("VelvetMotionCover", "Cover video rendered first frame [${motionCoverMedia.source.name}]")
                        motionFrameReady = true
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    AppLogger.w("VelvetMotionCover", "Cover video playback error: ${error.errorCodeName}", error)
                    motionFrameReady = false
                    val alternate = motionCoverMedia.fallbackUrl
                    if (!alternate.isNullOrBlank() && alternate != activeUrl) {
                        activeUrl = alternate
                    } else {
                        motionFailed = true
                    }
                }
            }
            motionPlayer.addListener(listener)
            onDispose {
                runCatching { motionPlayer.removeListener(listener) }
                runCatching { motionPlayer.release() }
            }
        }
    }

    LaunchedEffect(motionPlayer, isPlaying, isForeground) {
        val player = motionPlayer ?: return@LaunchedEffect
        if (isPlaying && isForeground) {
            if (!player.isPlaying) player.play()
        } else {
            if (player.isPlaying) player.pause()
        }
    }

    if (motionPlayer != null && !motionFailed) {
        val motionAlpha by animateFloatAsState(
            targetValue = if (motionFrameReady) 1f else 0f,
            animationSpec = tween(durationMillis = 360),
            label = "motionCoverAlpha"
        )
        key(motionPlayer) {
            ContentFrame(
                player = motionPlayer,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                contentScale = ContentScale.Crop,
                modifier = modifier.alpha(motionAlpha)
            )
        }
    }
}

@Composable
private fun CoverArtworkAndVideoSurface(
    track: Track,
    isPlaying: Boolean,
    artTransition: Boolean,
    animatedCover: Boolean,
    motionCoverMedia: MotionCoverMedia?,
    motionHttpClientProvider: () -> OkHttpClient,
    cornerRadius: androidx.compose.ui.unit.Dp,
    decodeSizePx: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .then(
                if (cornerRadius > 0.dp) Modifier.clip(RoundedCornerShape(cornerRadius))
                else Modifier
            )
    ) {
        Crossfade(
            targetState = track.artworkUrl,
            animationSpec = tween(durationMillis = if (artTransition) 420 else 0),
            label = "artworkCrossfade"
        ) { url ->
            ArtworkThumbnail(
                artworkUrl = url,
                contentDescription = track.title,
                cornerRadius = cornerRadius,
                decodeSizePx = decodeSizePx,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (animatedCover && motionCoverMedia != null) {
            MotionCoverVideoLayer(
                isPlaying = isPlaying,
                motionCoverMedia = motionCoverMedia,
                motionHttpClientProvider = motionHttpClientProvider,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FullScreenCoverOverlayStage(
    track: Track,
    isPlaying: Boolean,
    reduceAnimation: Boolean,
    automixLabel: String?,
    showBestPart: Boolean,
    bestPartSourceLabel: String = "",
    showStatsForNerds: Boolean,
    activeLyricSnippet: String?,
    audioPipelineSnapshot: AudioPipelineSnapshot,
    abLoopState: AbLoopState = AbLoopState(),
    vocalCutEnabled: Boolean = false,
    accent: Color,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onJumpBestPart: () -> Unit,
    onToggleAbLoop: () -> Unit = {},
    onToggleVocalCut: () -> Unit = {},
    onOpenLyrics: () -> Unit,
    onOpenAudioPipeline: () -> Unit
) {
    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumulator = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                    onDragEnd = {
                        if (dragAccumulator < -90f) onSwipeNext()
                        else if (dragAccumulator > 90f) onSwipePrev()
                    }
                )
            }
            .pointerInput(track.id) {
                detectTapGestures(
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2f) onSeekRelative(-10_000L)
                        else onSeekRelative(10_000L)
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showStatsForNerds || showBestPart || !automixLabel.isNullOrBlank() || abLoopState.pointAMs != null || vocalCutEnabled) {
                CoverTelemetryRow(
                    track = track,
                    isPlaying = isPlaying,
                    reduceAnimation = reduceAnimation,
                    audioPipelineSnapshot = audioPipelineSnapshot,
                    automixLabel = automixLabel,
                    abLoopState = abLoopState,
                    vocalCutEnabled = vocalCutEnabled,
                    showStatsForNerds = showStatsForNerds,
                    showBestPart = showBestPart,
                    bestPartSourceLabel = bestPartSourceLabel,
                    accent = accent,
                    onJumpBestPart = onJumpBestPart,
                    onToggleAbLoop = onToggleAbLoop,
                    onToggleVocalCut = onToggleVocalCut,
                    onOpenAudioPipeline = onOpenAudioPipeline
                )
            }

            if (!activeLyricSnippet.isNullOrBlank()) {
                Text(
                    text = "“$activeLyricSnippet”",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenLyrics)
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun CleanArtworkStage(
    track: Track,
    isPlaying: Boolean,
    reduceAnimation: Boolean,
    automixLabel: String?,
    animatedCover: Boolean,
    motionCoverMedia: MotionCoverMedia? = null,
    motionHttpClientProvider: () -> OkHttpClient = { OkHttpClient() },
    artTransition: Boolean,
    showBestPart: Boolean,
    bestPartSourceLabel: String = "",
    showStatsForNerds: Boolean,
    activeLyricSnippet: String?,
    audioPipelineSnapshot: AudioPipelineSnapshot,
    abLoopState: AbLoopState = AbLoopState(),
    vocalCutEnabled: Boolean = false,
    accent: Color,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onJumpBestPart: () -> Unit,
    onToggleAbLoop: () -> Unit = {},
    onToggleVocalCut: () -> Unit = {},
    onOpenLyrics: () -> Unit,
    onOpenAudioPipeline: () -> Unit
) {
    val artScale by animateFloatAsState(
        targetValue = if (!animatedCover || isPlaying) 1.0f else 0.88f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "artworkScale"
    )
    val artShape = RoundedCornerShape(26.dp)
    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val hasTelemetry = showStatsForNerds || showBestPart || !automixLabel.isNullOrBlank()
        val hasSnippet = !activeLyricSnippet.isNullOrBlank()
        val reservedBottom = (if (hasTelemetry) 44.dp else 0.dp) + (if (hasSnippet) 30.dp else 0.dp) + 12.dp
        val artSize = minOf(maxWidth * 0.86f, (maxHeight - reservedBottom).coerceAtLeast(112.dp))

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(artSize)
                    .scale(artScale)
                .shadow(
                    elevation = if (isPlaying) 30.dp else 10.dp,
                    shape = artShape,
                    ambientColor = accent,
                    spotColor = accent
                )
                .clip(artShape)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = artShape
                )
                .pointerInput(track.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumulator = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                        onDragEnd = {
                            if (dragAccumulator < -90f) onSwipeNext()
                            else if (dragAccumulator > 90f) onSwipePrev()
                        }
                    )
                }
                .pointerInput(track.id) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2f) onSeekRelative(-10_000L)
                            else onSeekRelative(10_000L)
                        }
                    )
                }
        ) {
            CoverArtworkAndVideoSurface(
                track = track,
                isPlaying = isPlaying,
                artTransition = artTransition,
                animatedCover = animatedCover,
                motionCoverMedia = motionCoverMedia,
                motionHttpClientProvider = motionHttpClientProvider,
                cornerRadius = 26.dp,
                decodeSizePx = 720,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (showStatsForNerds || showBestPart || !automixLabel.isNullOrBlank() || abLoopState.pointAMs != null || vocalCutEnabled) {
            CoverTelemetryRow(
                track = track,
                isPlaying = isPlaying,
                reduceAnimation = reduceAnimation,
                audioPipelineSnapshot = audioPipelineSnapshot,
                automixLabel = automixLabel,
                abLoopState = abLoopState,
                vocalCutEnabled = vocalCutEnabled,
                showStatsForNerds = showStatsForNerds,
                showBestPart = showBestPart,
                bestPartSourceLabel = bestPartSourceLabel,
                accent = accent,
                onJumpBestPart = onJumpBestPart,
                onToggleAbLoop = onToggleAbLoop,
                onToggleVocalCut = onToggleVocalCut,
                onOpenAudioPipeline = onOpenAudioPipeline
            )
        }

        if (!activeLyricSnippet.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "“$activeLyricSnippet”",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenLyrics)
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            )
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverTelemetryRow(
    track: Track,
    isPlaying: Boolean,
    reduceAnimation: Boolean,
    audioPipelineSnapshot: AudioPipelineSnapshot,
    automixLabel: String?,
    abLoopState: AbLoopState = AbLoopState(),
    vocalCutEnabled: Boolean = false,
    showStatsForNerds: Boolean,
    showBestPart: Boolean,
    bestPartSourceLabel: String = "",
    accent: Color,
    onJumpBestPart: () -> Unit,
    onToggleAbLoop: () -> Unit = {},
    onToggleVocalCut: () -> Unit = {},
    onOpenAudioPipeline: () -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showStatsForNerds) {
            QualityBadgePill(
                badge = track.qualityBadge,
                bitrateKbps = track.bitrateKbps
            )

            val dacBadgeText = buildString {
                append(audioPipelineSnapshot.routeCategory.label)
                if (audioPipelineSnapshot.activeSourceLabel != "YouTube Music") {
                    append(" · ${audioPipelineSnapshot.activeSourceLabel}")
                } else if (audioPipelineSnapshot.directPlaybackSupported) {
                    append(" · Direct")
                } else {
                    append(" · ${audioPipelineSnapshot.bitDepthLabel}")
                }
                audioPipelineSnapshot.smartAlignmentNote?.let { note ->
                    append(" · $note")
                }
            }
            val signalInteraction = remember { MutableInteractionSource() }
            val signalScale = rememberPressBounceScale(signalInteraction, 0.94f, reduceAnimation)
            LiquidGlassSurface(
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = 0.24f,
                modifier = Modifier
                    .scale(signalScale)
                    .border(
                        width = 0.65.dp,
                        color = accent.copy(alpha = 0.36f),
                        shape = CircleShape
                    )
                    .clickable(
                        interactionSource = signalInteraction,
                        indication = null,
                        onClick = onOpenAudioPipeline
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedPlayingBars(
                        isPlaying = isPlaying,
                        color = accent,
                        reduceAnimation = reduceAnimation
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = dacBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.94f)
                    )
                }
            }
        }

        if (showBestPart) {
            val bestInteraction = remember { MutableInteractionSource() }
            val bestScale = rememberPressBounceScale(bestInteraction, 0.92f, reduceAnimation)
            LiquidGlassSurface(
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = 0.24f,
                modifier = Modifier
                    .scale(bestScale)
                    .border(
                        width = 0.65.dp,
                        color = accent.copy(alpha = 0.42f),
                        shape = CircleShape
                    )
                    .clickable(
                        interactionSource = bestInteraction,
                        indication = null,
                        onClick = onJumpBestPart
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = "Best Part",
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (bestPartSourceLabel.isNotBlank()) "Best Part · $bestPartSourceLabel" else "Best Part",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.94f),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (abLoopState.pointAMs != null) {
            val loopText = if (abLoopState.isRangeComplete) {
                "Loop ${formatDurationMs(abLoopState.pointAMs)}–${formatDurationMs(abLoopState.pointBMs ?: 0L)}"
            } else {
                "Loop A · ${formatDurationMs(abLoopState.pointAMs)}"
            }
            LiquidGlassSurface(
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = 0.34f,
                modifier = Modifier
                    .border(0.75.dp, accent.copy(alpha = 0.65f), CircleShape)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleAbLoop)
            ) {
                Text(
                    text = loopText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (vocalCutEnabled) {
            LiquidGlassSurface(
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = 0.34f,
                modifier = Modifier
                    .border(0.75.dp, accent.copy(alpha = 0.65f), CircleShape)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleVocalCut)
            ) {
                Text(
                    text = "Karaoke Cut",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (!automixLabel.isNullOrBlank()) {
            LiquidGlassSurface(
                shape = CircleShape,
                clearGlass = true,
                tintAlpha = 0.28f,
                modifier = Modifier.border(
                    width = 0.65.dp,
                    color = accent.copy(alpha = 0.46f),
                    shape = CircleShape
                )
            ) {
                Text(
                    text = automixLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun ModernProgressScrubber(
    progress: Float,
    isScrubbing: Boolean,
    accent: Color,
    secondary: Color,
    onScrubStart: (Float) -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    val clamped = progress.coerceIn(0f, 1f)
    val trackHeightDp by animateDpAsState(
        targetValue = if (isScrubbing) 6.5.dp else 4.dp,
        label = "scrubberHeight"
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isScrubbing) 8.dp else 5.dp,
        label = "thumbRadius"
    )
    val density = LocalDensity.current

    val trackHeightPx = with(density) { trackHeightDp.toPx() }
    val thumbRadiusPx = with(density) { thumbRadiusDp.toPx() }
    val currentOnStart by rememberUpdatedState(onScrubStart)
    val currentOnChange by rememberUpdatedState(onScrubChange)
    val currentOnEnd by rememberUpdatedState(onScrubEnd)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    currentOnStart(frac)
                    currentOnEnd(frac)
                }
            }
            .pointerInput(Unit) {
                var currentFrac = clamped
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        currentFrac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        currentOnStart(currentFrac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        currentFrac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        currentOnChange(currentFrac)
                    },
                    onDragEnd = { currentOnEnd(currentFrac) },
                    onDragCancel = { currentOnEnd(currentFrac) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val boxWidthPx = with(density) { maxWidth.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val corner = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, centerY - trackHeightPx / 2f),
                size = Size(boxWidthPx, trackHeightPx),
                cornerRadius = corner
            )

            val fillWidth = (boxWidthPx * clamped).coerceIn(0f, boxWidthPx)
            if (fillWidth > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(colors = listOf(accent, secondary)),
                    topLeft = Offset(0f, centerY - trackHeightPx / 2f),
                    size = Size(fillWidth, trackHeightPx),
                    cornerRadius = corner
                )
            }

            val thumbX = fillWidth.coerceIn(thumbRadiusPx, (boxWidthPx - thumbRadiusPx).coerceAtLeast(thumbRadiusPx))
            drawCircle(
                color = Color.White,
                radius = thumbRadiusPx,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
private fun DriveModeOverlay(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    onExit: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit
) {
    val isLandscape = isLandscapeScreen()
    var dragAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040406))
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, delta -> dragAccum += delta },
                    onDragEnd = {
                        if (dragAccum < -95f) onSkipNext()
                        else if (dragAccum > 95f) onSkipPrevious()
                    }
                )
            }
            .padding(if (isLandscape) 18.dp else 24.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = accent)
                Spacer(modifier = Modifier.width(8.dp))
                Text("DRIVE MODE", style = MaterialTheme.typography.labelMedium, color = accent)
            }
            IconButton(onClick = onExit) {
                Icon(Icons.Rounded.Close, contentDescription = "Exit Drive Mode", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 44.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ArtworkThumbnail(
                        artworkUrl = track.artworkUrl,
                        contentDescription = track.title,
                        cornerRadius = 22.dp,
                        modifier = Modifier.size(132.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = track.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = track.artist,
                        fontSize = 16.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = accent
                    )
                }

                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onSkipPrevious,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                    }
                    Surface(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        color = accent,
                        modifier = Modifier.size(92.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play Pause",
                                tint = Color.Black,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onSkipNext,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ArtworkThumbnail(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    cornerRadius = 28.dp,
                    modifier = Modifier.size(180.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = track.title,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = track.artist,
                    fontSize = 20.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = accent
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onSkipPrevious,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.size(82.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(44.dp))
                    }
                }
                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = accent,
                    modifier = Modifier.size(104.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }
                Surface(
                    onClick = onSkipNext,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.size(82.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(44.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DockSlidingModeBar(
    viewMode: PlayerViewMode,
    accent: Color,
    reduceAnimation: Boolean,
    onSelectMode: (PlayerViewMode) -> Unit
) {
    val dockTabs = remember {
        listOf(
            PlayerViewMode.ARTWORK to "Artwork",
            PlayerViewMode.VINYL to "Vinyl",
            PlayerViewMode.LYRICS to "Lyrics"
        )
    }
    val activeIdx = dockTabs.indexOfFirst { it.first == viewMode }
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    LiquidGlassSurface(
        shape = CircleShape,
        clearGlass = true,
        tintAlpha = 0.24f,
        modifier = Modifier
            .widthIn(min = 210.dp, max = 256.dp)
            .height(38.dp)
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
                .pointerInput(viewMode, activeIdx) {
                    var startFrac = (activeIdx.coerceAtLeast(0)).toFloat()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            startFrac = (activeIdx.coerceAtLeast(0)).toFloat()
                            dragFraction = startFrac
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val stepPx = (size.width / dockTabs.size.toFloat()).coerceAtLeast(1f)
                            val cur = (dragFraction ?: startFrac) + (dragAmount / stepPx)
                            dragFraction = cur.coerceIn(0f, dockTabs.lastIndex.toFloat())
                        },
                        onDragEnd = {
                            val targetIdx = (dragFraction ?: activeIdx.toFloat())
                                .roundToInt()
                                .coerceIn(0, dockTabs.lastIndex)
                            dragFraction = null
                            onSelectMode(dockTabs[targetIdx].first)
                        },
                        onDragCancel = { dragFraction = null }
                    )
                }
        ) {
            val slotWidth = maxWidth / dockTabs.size
            val targetIdx = dragFraction ?: activeIdx.toFloat()
            val animatedOffset by animateDpAsState(
                targetValue = if (activeIdx >= 0 || dragFraction != null) {
                    slotWidth * targetIdx.coerceIn(0f, dockTabs.lastIndex.toFloat())
                } else {
                    0.dp
                },
                animationSpec = if (reduceAnimation || dragFraction != null) {
                    tween(durationMillis = 0)
                } else {
                    spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                },
                label = "dockModeSliderX"
            )

            if (activeIdx >= 0 || dragFraction != null) {
                Box(
                    modifier = Modifier
                        .offset(x = animatedOffset)
                        .width(slotWidth)
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.24f),
                                    Color.White.copy(alpha = 0.13f)
                                )
                            )
                        )
                        .border(0.75.dp, Color.White.copy(alpha = 0.34f), CircleShape)
                )
            }

            Row(modifier = Modifier.fillMaxSize()) {
                dockTabs.forEachIndexed { idx, (mode, label) ->
                    val isSelected = if (dragFraction != null) {
                        dragFraction?.roundToInt() == idx
                    } else {
                        viewMode == mode
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectMode(mode) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsStage(
    lyricsDocument: LyricsDocument?,
    isLoading: Boolean,
    isRomanizeEnabled: Boolean,
    isRomanizingLyrics: Boolean,
    romanizedOnlyLyrics: Boolean = false,
    isTranslationEnabled: Boolean = false,
    isTranslatingLyrics: Boolean = false,
    blurUnfocused: Boolean,
    compactPadding: Boolean = false,
    positionMs: Long,
    lyricOffsetMs: Long = 0L,
    accent: Color,
    onSeekTo: (Long) -> Unit
) {
    val romanOnlyActive = isRomanizeEnabled && romanizedOnlyLyrics

    if (isLoading) {
        LyricsGhostSkeleton(compactPadding = compactPadding)
        return
    }

    if (lyricsDocument == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Lyrics unavailable for this track",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.6f),
                textAlign = TextAlign.Center
            )
        }
        return
    }

    if (lyricsDocument.isInstrumental) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "♪ Instrumental Track ♪",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
            )
        }
        return
    }

    if (lyricsDocument.hasSyncedLyrics) {
        val lines = lyricsDocument.syncedLines
        val activeIndex = remember(positionMs, lines) {
            lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
        }
        val listState = rememberLazyListState()

        LaunchedEffect(activeIndex) {
            val target = (activeIndex - 2).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (compactPadding) 16.dp else 36.dp,
                bottom = if (compactPadding) 58.dp else 72.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compactPadding) 14.dp else 18.dp)
        ) {
            itemsIndexed(lines) { index, line ->
                val isActive = index == activeIndex
                val lineScale by animateFloatAsState(
                    targetValue = if (isActive) 1.0f else 0.94f,
                    animationSpec = tweenOrSpring(),
                    label = "lyricScale"
                )
                val lineAlpha by animateFloatAsState(
                    targetValue = if (isActive) 1.0f else if (blurUnfocused) 0.30f else 0.58f,
                    label = "lyricAlpha"
                )
                val blurMod = if (!isActive && blurUnfocused && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(2.dp)
                } else {
                    Modifier
                }

                val hasRomanizedLine = !line.romanizedText.isNullOrBlank()
                val showOnlyRomanLine = romanOnlyActive && hasRomanizedLine

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSeekTo(line.timeMs) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .scale(lineScale)
                        .then(blurMod)
                        .alpha(lineAlpha)
                ) {
                    if (showOnlyRomanLine) {
                        Text(
                            text = line.romanizedText.orEmpty(),
                            fontSize = if (isActive) 24.sp else 23.sp,
                            lineHeight = if (isActive) 31.sp else 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    } else {
                        if (isActive && line.words.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                line.words.forEach { word ->
                                    val wordPassed = positionMs >= word.startTimeMs
                                    val wordAlpha by animateFloatAsState(
                                        targetValue = if (wordPassed) 1.0f else 0.45f,
                                        label = "wordAlpha"
                                    )
                                    Text(
                                        text = word.text,
                                        fontSize = 24.sp,
                                        lineHeight = 31.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White.copy(alpha = wordAlpha)
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = line.text,
                                fontSize = 23.sp,
                                lineHeight = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        if (isRomanizeEnabled && hasRomanizedLine) {
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = line.romanizedText.orEmpty(),
                                fontSize = 17.sp,
                                lineHeight = 23.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isActive) accent else Color.White.copy(alpha = 0.84f)
                            )
                        }
                    }

                    if (isRomanizeEnabled && !hasRomanizedLine && isRomanizingLyrics && isActive && LyricsRomanizer.containsNonLatinScript(line.text)) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Romanizing...",
                            fontSize = 14.sp,
                            color = accent.copy(alpha = 0.78f)
                        )
                    }

                    if (isTranslationEnabled && !line.translatedText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = line.translatedText,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = if (isActive) 0.92f else 0.72f)
                        )
                    } else if (isTranslationEnabled && isTranslatingLyrics && isActive) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Translating...",
                            fontSize = 12.sp,
                            color = accent.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    } else {
        val rawLines = remember(lyricsDocument.plainLyrics) {
            lyricsDocument.plainLyrics.orEmpty().lines()
        }
        val romanizedPlain = lyricsDocument.romanizedPlainLines
        val translatedPlain = lyricsDocument.translatedPlainLines

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = if (compactPadding) 14.dp else 24.dp,
                    bottom = if (compactPadding) 58.dp else 72.dp
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            rawLines.forEachIndexed { idx, rawLine ->
                if (rawLine.isBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                } else {
                    val rom = romanizedPlain?.getOrNull(idx)
                    val showOnlyRomanPlain = romanOnlyActive && !rom.isNullOrBlank()
                    Column {
                        if (showOnlyRomanPlain) {
                            Text(
                                text = rom.orEmpty(),
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.90f)
                            )
                        } else {
                            Text(
                                text = rawLine,
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.90f)
                            )
                            if (isRomanizeEnabled && !rom.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = rom,
                                    fontSize = 16.5.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent.copy(alpha = 0.90f)
                                )
                            }
                        }
                        val tr = translatedPlain?.getOrNull(idx)
                        if (isTranslationEnabled && !tr.isNullOrBlank()) {
                            Text(
                                text = tr,
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tweenOrSpring() = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow
)
