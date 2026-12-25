package com.velvetaudio.player.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.lyrics.LrclibClient
import com.velvetaudio.player.data.remote.sources.SourceResolverCoordinator
import com.velvetaudio.player.data.remote.youtube.BestPartAnalyzer
import com.velvetaudio.player.data.remote.youtube.BestPartSource
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class RewindStoryAudioState(
    val track: Track? = null,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val isHoldPaused: Boolean = false,
    val isBestPartHighlight: Boolean = false,
    val highlightLabel: String? = null,
    val startPositionMs: Long = 0L
)

/**
 * Isolated background ExoPlayer controller for Velvet Rewind Instagram-style story slides.
 * Plays matching tracks and jumps to the analyzed Best Part (Most Replayed peak / Chorus Hook)
 * without touching the main playback queue, play counts, or listening session stats.
 */
@OptIn(UnstableApi::class)
class RewindStoryAudioController(
    private val context: Context,
    private val innertubeClient: InnertubeClient,
    private val lrclibClient: LrclibClient,
    private val streamResolver: YouTubeStreamResolver,
    private val sourceCoordinator: SourceResolverCoordinator
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(RewindStoryAudioState())
    val state: StateFlow<RewindStoryAudioState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var preparedTrackId: String? = null
    private var loadJob: Job? = null
    private var fadeJob: Job? = null
    private val bestPartCache = HashMap<String, Pair<Long, BestPartSource>>()

    private val storyAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        return ExoPlayer.Builder(context)
            .build()
            .apply {
                setAudioAttributes(storyAudioAttributes, true)
                repeatMode = Player.REPEAT_MODE_ONE
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _state.update { it.copy(isPlaying = isPlaying) }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        _state.update {
                            it.copy(isLoading = playbackState == Player.STATE_BUFFERING)
                        }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        AppLogger.w("RewindStoryAudio", "Preview playback error: ${error.message}")
                        _state.update { it.copy(isLoading = false, isPlaying = false) }
                    }
                })
                player = this
            }
    }

    fun playTrackForSlide(
        track: Track?,
        preferBestPart: Boolean,
        settings: UserSettings
    ) {
        loadJob?.cancel()
        if (track == null) {
            preparedTrackId = null
            scope.launch {
                player?.pause()
                _state.update {
                    it.copy(
                        track = null,
                        isLoading = false,
                        isPlaying = false,
                        isBestPartHighlight = false,
                        highlightLabel = null,
                        startPositionMs = 0L
                    )
                }
            }
            return
        }

        // Reuse prepared player if staying on the same song across adjacent slides (e.g. Slide 0 -> Slide 1 Best Part)
        if (preparedTrackId == track.id && player != null) {
            loadJob = scope.launch {
                val (targetPosMs, label) = if (preferBestPart) {
                    val (bestPos, source) = resolveBestPartPosition(track)
                    bestPos to formatBestPartLabel(bestPos, source)
                } else {
                    0L to null
                }
                val activePlayer = player ?: return@launch
                if (preferBestPart && !_state.value.isBestPartHighlight) {
                    activePlayer.seekTo(targetPosMs)
                }
                activePlayer.volume = if (_state.value.isMuted) 0f else MAX_PREVIEW_VOLUME
                activePlayer.playWhenReady = !_state.value.isHoldPaused
                _state.update {
                    it.copy(
                        track = track,
                        isBestPartHighlight = preferBestPart,
                        highlightLabel = label,
                        startPositionMs = targetPosMs
                    )
                }
            }
            return
        }

        preparedTrackId = track.id
        loadJob = scope.launch {
            _state.update {
                it.copy(
                    track = track,
                    isLoading = true,
                    isBestPartHighlight = preferBestPart,
                    highlightLabel = if (preferBestPart) "Finding Best Part..." else null,
                    startPositionMs = 0L
                )
            }

            try {
                val (bestPartResult, resolvedTarget) = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val bestDeferred = async {
                            if (preferBestPart) resolveBestPartPosition(track) else (0L to BestPartSource.HEURISTIC)
                        }
                        val offlineFile = track.downloadedPath?.let(::File)?.takeIf { it.exists() }
                        val targetDeferred = async {
                            when {
                                offlineFile != null -> Result.success(Uri.fromFile(offlineFile) to emptyMap<String, String>())
                                track.source == TrackSource.LOCAL && !track.localUri.isNullOrBlank() ->
                                    Result.success(Uri.parse(track.localUri) to emptyMap<String, String>())
                                else -> {
                                    sourceCoordinator.resolveForTrack(
                                        track = track,
                                        quality = AudioQualityPreference.MEDIUM,
                                        settings = settings,
                                        videoMode = false
                                    ).map { Uri.parse(it.stream.audioUrl) to it.requestHeaders }
                                }
                            }
                        }
                        bestDeferred.await() to targetDeferred.await()
                    }
                }

                if (preparedTrackId != track.id) return@launch
                val (uri, headers) = resolvedTarget.getOrElse { err ->
                    AppLogger.w("RewindStoryAudio", "Could not resolve story preview '${track.title}': ${err.message}")
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isPlaying = false,
                            highlightLabel = if (preferBestPart) "Preview unavailable" else null
                        )
                    }
                    return@launch
                }

                val (bestPosMs, bestSource) = bestPartResult
                val label = if (preferBestPart) formatBestPartLabel(bestPosMs, bestSource) else null
                val startPos = if (preferBestPart) bestPosMs else 0L

                val exo = ensurePlayer()
                val mediaItem = MediaItem.Builder()
                    .setUri(uri)
                    .setMediaId("rewind_${track.id}")
                    .build()

                val isLocal = uri.scheme == "file" || uri.scheme == "content"
                if (isLocal) {
                    exo.setMediaItem(mediaItem, startPos)
                } else {
                    val okHttpFactory = OkHttpStreamDataSource.Factory(
                        clientProvider = { streamResolver.activeOkHttpClient() },
                        userAgent = settingsUserAgentFallback(),
                        defaultRequestProperties = headers,
                        onTransientFailure = { streamResolver.forceIpv4AndInvalidate(track.id) },
                        onForbiddenStatus = { failedUrl -> streamResolver.markUrlClientForbidden(track.id, failedUrl) }
                    )
                    val routingFactory = SmbDataSource.RoutingFactory(
                        downstream = DefaultDataSource.Factory(context, okHttpFactory),
                        smbClient = sourceCoordinator.smbClient
                    )
                    val mediaSource = DefaultMediaSourceFactory(routingFactory).createMediaSource(mediaItem)
                    exo.setMediaSource(mediaSource, startPos)
                }

                exo.volume = 0f
                exo.playWhenReady = !_state.value.isHoldPaused
                exo.prepare()
                _state.update {
                    it.copy(
                        track = track,
                        isLoading = true,
                        isBestPartHighlight = preferBestPart,
                        highlightLabel = label,
                        startPositionMs = startPos
                    )
                }
                fadeVolumeIn()
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                AppLogger.w("RewindStoryAudio", "Story audio setup error for '${track.title}': ${t.message}")
                _state.update { it.copy(isLoading = false, isPlaying = false) }
            }
        }
    }

    private suspend fun resolveBestPartPosition(track: Track): Pair<Long, BestPartSource> {
        bestPartCache[track.id]?.let { return it }

        val durationMs = track.durationMs
        if (track.source == TrackSource.YOUTUBE && track.id.isNotBlank()) {
            val peak = runCatching {
                innertubeClient.getMostReplayedPeakMs(track.id, durationMs)
            }.getOrNull()
            if (peak != null) {
                val bounded = clampPreviewStart(peak, durationMs)
                return (bounded to BestPartSource.MOST_REPLAYED).also { bestPartCache[track.id] = it }
            }
        }

        val lyrics = runCatching { lrclibClient.getLyrics(track) }.getOrNull()
        val chorus = if (lyrics != null && lyrics.hasSyncedLyrics) {
            BestPartAnalyzer.findChorusHookMs(lyrics.syncedLines, durationMs)
        } else {
            null
        }
        val resolved = if (chorus != null) {
            clampPreviewStart(chorus, durationMs) to BestPartSource.CHORUS_HOOK
        } else {
            val fallback = if (durationMs > 40_000L) (durationMs * 0.36).toLong() else 20_000L
            clampPreviewStart(fallback, durationMs) to BestPartSource.HEURISTIC
        }
        bestPartCache[track.id] = resolved
        return resolved
    }

    private fun clampPreviewStart(posMs: Long, durationMs: Long): Long {
        if (durationMs <= 20_000L) return posMs.coerceAtLeast(0L)
        return posMs.coerceIn(0L, (durationMs - 15_000L).coerceAtLeast(0L))
    }

    private fun formatBestPartLabel(posMs: Long, source: BestPartSource): String {
        val totalSec = (posMs / 1000L).toInt().coerceAtLeast(0)
        val ts = String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
        return when (source) {
            BestPartSource.MOST_REPLAYED -> "Best Part · $ts Most Replayed"
            BestPartSource.CHORUS_HOOK -> "Best Part · $ts Chorus"
            BestPartSource.HEURISTIC -> "Best Part · $ts Peak"
        }
    }

    private fun fadeVolumeIn() {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val exo = player ?: return@launch
            if (_state.value.isMuted) {
                exo.volume = 0f
                return@launch
            }
            val steps = 8
            for (i in 1..steps) {
                delay(45L)
                if (_state.value.isMuted) {
                    exo.volume = 0f
                    return@launch
                }
                exo.volume = MAX_PREVIEW_VOLUME * (i.toFloat() / steps)
            }
        }
    }

    fun setHoldPaused(paused: Boolean) {
        _state.update { it.copy(isHoldPaused = paused) }
        scope.launch {
            player?.playWhenReady = !paused
            if (paused) player?.pause() else player?.play()
        }
    }

    fun toggleMute() {
        val nextMuted = !_state.value.isMuted
        _state.update { it.copy(isMuted = nextMuted) }
        scope.launch {
            player?.volume = if (nextMuted) 0f else MAX_PREVIEW_VOLUME
        }
    }

    fun stopAndRelease() {
        loadJob?.cancel()
        fadeJob?.cancel()
        preparedTrackId = null
        scope.launch {
            runCatching {
                player?.stop()
                player?.clearMediaItems()
                player?.release()
            }
            player = null
            _state.value = RewindStoryAudioState()
        }
    }

    private fun settingsUserAgentFallback(): String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"

    companion object {
        private const val MAX_PREVIEW_VOLUME = 0.90f
    }
}
