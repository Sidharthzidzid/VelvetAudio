package com.velvetaudio.player.player

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.Spatializer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.velvetaudio.player.data.local.db.ListeningSessionEntity
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.local.db.VelvetDao
import com.velvetaudio.player.data.local.prefs.AutomixPerformanceMode
import com.velvetaudio.player.data.local.prefs.BitPerfectMode
import com.velvetaudio.player.data.local.prefs.SettingsRepository
import com.velvetaudio.player.data.local.prefs.SourceOrderMode
import com.velvetaudio.player.data.local.prefs.UserSettings
import com.velvetaudio.player.data.remote.sources.SmbSessionPool
import com.velvetaudio.player.data.remote.sources.SourceResolverCoordinator
import com.velvetaudio.player.data.remote.youtube.InnertubeClient
import com.velvetaudio.player.data.remote.youtube.ResolvedStreamResult
import com.velvetaudio.player.data.remote.youtube.YouTubeStreamResolver
import com.velvetaudio.player.domain.model.AbLoopState
import com.velvetaudio.player.domain.model.AudioMoodPreset
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.AudioQualityPreference
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.domain.model.PlayerViewMode
import com.velvetaudio.player.domain.model.RepeatMode
import com.velvetaudio.player.domain.model.ReverbPreset
import com.velvetaudio.player.domain.model.SleepTimerState
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import com.velvetaudio.player.domain.model.isPlaceholderArtistName
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

@OptIn(UnstableApi::class)
class PlaybackEngine(
    private val context: Context,
    private val dao: VelvetDao,
    private val settingsRepository: SettingsRepository,
    private val streamResolver: YouTubeStreamResolver,
    private val innertubeClient: InnertubeClient,
    private val sourceCoordinator: SourceResolverCoordinator,
    val equalizerManager: EqualizerManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Must be initialized BEFORE deckA/deckB because ExoPlayer.Builder.build() invokes
    // createFloatRenderersFactory().buildAudioSink() synchronously during construction.
    private var currentSettings = UserSettings()

    private val musicAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private val mediaSourceFactory = DefaultMediaSourceFactory(context)

    val audioPipelineManager = AudioPipelineManager(context)

    private fun createFloatRenderersFactory(processor: VelvetDspAudioProcessor): DefaultRenderersFactory {
        return object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(currentSettings.outputPrecision32Bit)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(processor))
                    .build()
            }
        }
    }

    private fun buildFastLoadControl(): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                45_000,
                650,
                1_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

    private val deckA: ExoPlayer = ExoPlayer.Builder(context, createFloatRenderersFactory(equalizerManager.dspProcessor))
        .setLoadControl(buildFastLoadControl())
        .setAudioAttributes(musicAttributes, false)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private val deckB: ExoPlayer = ExoPlayer.Builder(context, createFloatRenderersFactory(equalizerManager.standbyDspProcessor))
        .setLoadControl(buildFastLoadControl())
        .setAudioAttributes(musicAttributes, false)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private var activeDeck: ExoPlayer = deckA
    private var standbyDeck: ExoPlayer = deckB

    private val _activePlayerFlow = MutableStateFlow(deckA)
    val activePlayerFlow: StateFlow<ExoPlayer> = _activePlayerFlow.asStateFlow()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    // Decoupled high-frequency clock flows so progress ticks NEVER trigger full-app recompositions
    private val _positionMsFlow = MutableStateFlow(0L)
    val positionMsFlow: StateFlow<Long> = _positionMsFlow.asStateFlow()

    private val _durationMsFlow = MutableStateFlow(0L)
    val durationMsFlow: StateFlow<Long> = _durationMsFlow.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val _isMobileNetworkActive = MutableStateFlow(computeIsOnMobileNetwork())
    val isMobileNetworkActive: StateFlow<Boolean> = _isMobileNetworkActive.asStateFlow()

    private val _isMeteredNetwork = MutableStateFlow(computeIsMetered())
    val isMeteredNetwork: StateFlow<Boolean> = _isMeteredNetwork.asStateFlow()

    private var currentSourceLabel: String = "YouTube Music"

    val isSpatialAudioSupported: Boolean by lazy { computeSpatialSupport() }

    private var originalQueue: List<Track> = emptyList()
    private val recentRadioHistory = ArrayDeque<String>(60)
    private var resolvedCurrentStream: ResolvedStreamResult? = null
    private var prefetchedTrackId: String? = null
    private var crossfadeJob: Job? = null
    private var pauseFadeJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var trackLoadJob: Job? = null
    private var gaplessPrepJob: Job? = null
    private var radioFetchJob: Job? = null
    private var radioSeedVersion: Long = 0L
    @Volatile
    private var gaplessPreparedTrackId: String? = null
    @Volatile
    private var gaplessPreparedIndex: Int = -1
    @Volatile
    private var gaplessPreparedStream: ResolvedStreamResult? = null
    @Volatile
    private var crossfadeSwapped: Boolean = false
    @Volatile
    private var outgoingEndedDuringCrossfade: Boolean = false
    @Volatile
    private var pendingCrossfadeTrackId: String? = null
    private val retriedTrackIds = HashSet<String>()
    private val watchdogRecoveryCounts = HashMap<String, Int>()
    private var consecutiveErrorCount: Int = 0
    private var serviceBound = false
    private var mediaController: MediaController? = null
    private var accumulatedSessionPlayMs = 0L
    private var sessionTrackedTrack: Track? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var transitionWakeLock: PowerManager.WakeLock? = null
    private var hasAudioFocus = false
    private var pausedByTransientFocusLoss = false

    private val platformAudioAttributes = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        AppLogger.d("PlaybackEngine", "AudioFocus change=$focusChange currentTrack=${_uiState.value.currentTrack?.id}")
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                applyNormalizedAudioGain(resolvedCurrentStream?.loudnessDb)
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    play()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (activeDeck.isPlaying) {
                    pausedByTransientFocusLoss = true
                    pauseInternal(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (activeDeck.isPlaying && currentSettings.bitPerfectMode == BitPerfectMode.OFF) {
                    activeDeck.volume = 0.30f
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByTransientFocusLoss = false
                pauseInternal(abandonFocus = true)
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(platformAudioAttributes)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(focusChangeListener)
        .build()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    val stopOnRecentsClose: Boolean
        get() = currentSettings.stopMusicOnCloseFromRecents
    private val dayFormatter: ThreadLocal<SimpleDateFormat> =
        ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.US) }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            _isMobileNetworkActive.value =
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            _isMeteredNetwork.value = computeIsMetered()
        }

        override fun onLost(network: Network) {
            _isMobileNetworkActive.value = computeIsOnMobileNetwork()
            _isMeteredNetwork.value = computeIsMetered()
        }
    }

    init {
        attachDeckListener(deckA)
        attachDeckListener(deckB)
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        // Pre-bind MediaSessionService shortly after startup so first song tap has zero bind IPC stall
        scope.launch {
            delay(350L)
            ensureServiceBound()
        }

        // Auto-apply saved EQ / Bit-Perfect profiles when a headphone or USB DAC connects
        scope.launch {
            var lastDeviceKey: String? = audioPipelineManager.snapshot.value.deviceKey
            audioPipelineManager.snapshot.collectLatest { snap ->
                val newKey = snap.deviceKey
                if (newKey != lastDeviceKey) {
                    lastDeviceKey = newKey
                    if (currentSettings.autoDeviceProfilesEnabled) {
                        val savedProfile = currentSettings.savedDeviceProfiles.firstOrNull { it.deviceKey == newKey }
                        if (savedProfile != null) {
                            equalizerManager.applyDeviceProfile(savedProfile, activeDeck)
                        }
                    }
                }
            }
        }

        scope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                val wasAutoRadio = currentSettings.autoRadioQueue
                currentSettings = settings
                AppLogger.setEnabled(settings.appLoggingEnabled)
                SmbSessionPool.updateCredentials(
                    host = settings.smbHost,
                    share = settings.smbShare,
                    basePath = settings.smbBasePath,
                    username = settings.smbUsername,
                    password = settings.smbPassword
                )
                innertubeClient.setLocale(
                    language = settings.contentLanguageCode,
                    region = settings.contentRegionCode
                )
                audioPipelineManager.updateUserAudioConfig(
                    precision32Bit = settings.outputPrecision32Bit,
                    bitPerfectMode = settings.bitPerfectMode
                )
                applyPreferredOutputRouting()

                val isBitPerfect = settings.bitPerfectMode != BitPerfectMode.OFF
                val matchedMood = detectMatchingMood(
                    settings.playbackSpeed,
                    settings.playbackPitch,
                    settings.reverbPreset
                )
                _uiState.update {
                    var nextQueue = it.queue
                    var nextAutoIdx = it.autoplayStartIndex
                    if (wasAutoRadio && !settings.autoRadioQueue && nextAutoIdx in 1..nextQueue.size) {
                        nextQueue = nextQueue.take(nextAutoIdx.coerceAtLeast(it.currentIndex + 1))
                        originalQueue = originalQueue.take(nextQueue.size)
                        nextAutoIdx = -1
                    }
                    it.copy(
                        queue = nextQueue,
                        autoplayStartIndex = nextAutoIdx,
                        playbackSpeed = if (isBitPerfect) 1.0f else settings.playbackSpeed,
                        playbackPitch = if (isBitPerfect) 1.0f else settings.playbackPitch,
                        reverbPreset = if (isBitPerfect) ReverbPreset.NONE else settings.reverbPreset,
                        activeMoodPreset = if (isBitPerfect) AudioMoodPreset.ORIGINAL else matchedMood,
                        skipSilence = if (isBitPerfect) false else settings.skipSilence,
                        vocalCutEnabled = if (isBitPerfect) false else settings.vocalCutEnabled,
                        channelBalance = if (isBitPerfect) 0f else settings.channelBalance
                    )
                }
                if (isBitPerfect) {
                    equalizerManager.setEnabled(false)
                    equalizerManager.updateDspParameters(
                        preampGainDb = 0f,
                        autoLoudnessBoostDb = 0f,
                        channelBalance = 0f,
                        vocalCutEnabled = false
                    )
                    activeDeck.volume = 1.0f
                    activeDeck.playbackParameters = PlaybackParameters(1.0f, 1.0f)
                    activeDeck.skipSilenceEnabled = false
                    standbyDeck.skipSilenceEnabled = false
                } else {
                    equalizerManager.updateDspParameters(
                        preampGainDb = settings.preampGainDb,
                        channelBalance = settings.channelBalance,
                        vocalCutEnabled = settings.vocalCutEnabled
                    )
                    if (crossfadeJob?.isActive != true) {
                        activeDeck.playbackParameters = PlaybackParameters(
                            settings.playbackSpeed,
                            settings.playbackPitch
                        )
                        applyNormalizedAudioGain(resolvedCurrentStream?.loudnessDb)
                    }
                    activeDeck.skipSilenceEnabled = settings.skipSilence
                    standbyDeck.skipSilenceEnabled = settings.skipSilence
                }
                if (settings.autoRadioQueue) {
                    _uiState.value.currentTrack?.let { current ->
                        maybeFetchAutoRadio(current)
                    }
                }
            }
        }

        scope.launch {
            var watchdogTrackId: String? = null
            var watchdogLastPosMs = -1L
            var watchdogLastBufMs = -1L
            var watchdogStallTicks = 0
            while (true) {
                delay(250L)
                val player = activeDeck
                val isLoadingTrack = trackLoadJob?.isActive == true
                val playing = player.isPlaying && !isLoadingTrack
                val buffering = isLoadingTrack ||
                    (player.playbackState == Player.STATE_BUFFERING && player.playWhenReady)
                val pos = player.currentPosition.coerceAtLeast(0L)
                val bufferedPos = player.bufferedPosition.coerceAtLeast(0L)
                val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?: _uiState.value.currentTrack?.durationMs
                    ?: 0L

                _positionMsFlow.value = pos
                _durationMsFlow.value = dur

                if (playing) {
                    accumulatedSessionPlayMs += 250L
                    val ab = _uiState.value.abLoopState
                    val pointA = ab.pointAMs
                    val pointB = ab.pointBMs
                    if (ab.enabled && pointA != null && pointB != null && pointB > pointA + 250L && pos >= pointB) {
                        player.seekTo(pointA)
                        _positionMsFlow.value = pointA
                    }
                }

                // Only touch _uiState when transport states change (zero tick churn on MiniPlayer!)
                _uiState.update { state ->
                    if (state.isPlaying == playing && state.isBuffering == buffering) {
                        state
                    } else {
                        state.copy(
                            isPlaying = playing,
                            isBuffering = buffering
                        )
                    }
                }

                // Active stall watchdog: recovers automatically if IPv6/pooled socket hangs at 0:00 with 0 KB/s
                val currentTrack = _uiState.value.currentTrack
                if (currentTrack?.id != watchdogTrackId) {
                    watchdogTrackId = currentTrack?.id
                    watchdogLastPosMs = pos
                    watchdogLastBufMs = bufferedPos
                    watchdogStallTicks = 0
                } else if (!isLoadingTrack &&
                    player.playWhenReady &&
                    !player.isPlaying &&
                    player.playbackState == Player.STATE_BUFFERING &&
                    currentTrack != null &&
                    currentTrack.source != TrackSource.LOCAL
                ) {
                    val noProgress = pos == watchdogLastPosMs && bufferedPos <= pos + 512L && bufferedPos == watchdogLastBufMs
                    if (noProgress) {
                        watchdogStallTicks += 1
                    } else {
                        watchdogStallTicks = 0
                        watchdogLastPosMs = pos
                        watchdogLastBufMs = bufferedPos
                    }
                    val stallLimitTicks = if (pos <= 1_500L) 28 else 44 // 7s at start (0:00), 11s mid-track
                    if (watchdogStallTicks >= stallLimitTicks) {
                        watchdogStallTicks = 0
                        val count = watchdogRecoveryCounts[currentTrack.id] ?: 0
                        if (count < 2) {
                            watchdogRecoveryCounts[currentTrack.id] = count + 1
                            streamResolver.forceIpv4AndInvalidate(currentTrack.id)
                            AppLogger.w(
                                "PlaybackEngine",
                                "Stall watchdog #${count + 1} triggered for ${currentTrack.id} at pos=${pos}ms buf=${bufferedPos}ms; forcing IPv4 & reloading"
                            )
                            loadAndPlayIndex(
                                index = _uiState.value.currentIndex,
                                initialPositionMs = pos,
                                autoPlay = true,
                                preserveWatchdogCount = true
                            )
                        }
                    }
                } else {
                    watchdogLastPosMs = pos
                    watchdogLastBufMs = bufferedPos
                    watchdogStallTicks = 0
                }

                if (playing && dur > 0L) {
                    val remaining = dur - pos
                    if (currentSettings.prefetchNextTrack && remaining in 1L..25_000L) {
                        prefetchNextTrack()
                    }
                    val crossfadeMs = currentSettings.crossfadeSeconds * 1000L
                    val isBitPerfect = currentSettings.bitPerfectMode != BitPerfectMode.OFF
                    val shouldCrossfade = crossfadeMs > 0L &&
                        !isBitPerfect &&
                        _uiState.value.viewMode != PlayerViewMode.VIDEO &&
                        _uiState.value.repeatMode != RepeatMode.ONE &&
                        hasNext() &&
                        crossfadeJob?.isActive != true &&
                        dur > crossfadeMs + 4000L &&
                        remaining in 400L..crossfadeMs

                    if (shouldCrossfade) {
                        startCrossfadeToNext(crossfadeMs)
                    } else if (crossfadeMs == 0L &&
                        currentSettings.gaplessEnabled &&
                        _uiState.value.viewMode != PlayerViewMode.VIDEO &&
                        _uiState.value.repeatMode != RepeatMode.ONE &&
                        hasNext() &&
                        crossfadeJob?.isActive != true &&
                        remaining in 600L..12_000L
                    ) {
                        maybePrepareGaplessNext()
                    }
                }
            }
        }
    }

    private fun computeIsOnMobileNetwork(): Boolean {
        val cm = connectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    private fun computeIsMetered(): Boolean =
        runCatching { connectivityManager?.isActiveNetworkMetered == true }.getOrDefault(false)

    private fun computeSpatialSupport(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val spatializer = audioManager?.spatializer
            if (spatializer != null) {
                return spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE &&
                    spatializer.isAvailable
            }
        }
        return false
    }

    private fun activeAudioQuality(): AudioQualityPreference {
        val networkQuality = if (_isMobileNetworkActive.value) {
            currentSettings.mobileAudioQuality
        } else {
            currentSettings.wifiAudioQuality
        }
        return when {
            networkQuality == AudioQualityPreference.LOSSLESS -> AudioQualityPreference.LOSSLESS
            currentSettings.directSourceStream -> AudioQualityPreference.HIGH
            currentSettings.sourceOrderMode == SourceOrderMode.LOSSLESS_PRIORITY -> AudioQualityPreference.LOSSLESS
            else -> networkQuality
        }
    }

    private fun applyPreferredOutputRouting() {
        val wantsUsb = currentSettings.preferUsbDac ||
            currentSettings.bitPerfectMode == BitPerfectMode.USB_DAC_DIRECT ||
            currentSettings.bitPerfectMode == BitPerfectMode.USB_DAC_ANDROID14
        val usbTarget = if (wantsUsb) audioPipelineManager.preferredUsbDevice else null
        runCatching {
            activeDeck.setPreferredAudioDevice(usbTarget)
            standbyDeck.setPreferredAudioDevice(usbTarget)
        }
        val mgr = audioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && mgr != null) {
            val targetDevice = usbTarget
            if (targetDevice != null) {
                runCatching {
                    if (currentSettings.bitPerfectMode != BitPerfectMode.OFF) {
                        val supported = mgr.getSupportedMixerAttributes(targetDevice)
                        val bitPerfectAttr = supported.firstOrNull {
                            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
                        }
                        if (bitPerfectAttr != null) {
                            mgr.setPreferredMixerAttributes(platformAudioAttributes, targetDevice, bitPerfectAttr)
                        }
                    } else {
                        mgr.clearPreferredMixerAttributes(platformAudioAttributes, targetDevice)
                    }
                }
            }
        }
    }

    private fun acquireTransitionWakeLock() {
        runCatching {
            val wl = transitionWakeLock ?: powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "VelvetAudio:TrackTransition"
            )?.apply {
                setReferenceCounted(false)
                transitionWakeLock = this
            }
            wl?.acquire(15_000L)
        }
    }

    private fun releaseTransitionWakeLock() {
        runCatching {
            if (transitionWakeLock?.isHeld == true) {
                transitionWakeLock?.release()
            }
        }
    }

    private fun ensureAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val res = audioManager?.requestAudioFocus(audioFocusRequest) ?: AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (hasAudioFocus) {
            runCatching { audioManager?.abandonAudioFocusRequest(audioFocusRequest) }
            hasAudioFocus = false
        }
    }

    fun clearStreamCache() {
        streamResolver.clearCache()
    }

    private fun ensureServiceBound() {
        if (serviceBound) return
        serviceBound = true
        val token = SessionToken(context, ComponentName(context, VelvetMediaService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching {
                mediaController = future.get()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun attachDeckListener(deck: ExoPlayer) {
        deck.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (deck === activeDeck) {
                    equalizerManager.attachToPlayer(deck, audioSessionId)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (deck !== activeDeck) return
                if (playbackState == Player.STATE_READY) {
                    consecutiveErrorCount = 0
                    releaseTransitionWakeLock()
                    if (_uiState.value.errorMessage != null) {
                        _uiState.update { it.copy(errorMessage = null) }
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    if (crossfadeJob?.isActive == true && !crossfadeSwapped) {
                        outgoingEndedDuringCrossfade = true
                    } else {
                        onCurrentTrackEnded()
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (deck === activeDeck && isPlaying) {
                    consecutiveErrorCount = 0
                    if (_uiState.value.errorMessage != null) {
                        _uiState.update { it.copy(errorMessage = null) }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val deckLabel = if (deck === standbyDeck) "standby" else "active"
                AppLogger.e(
                    "PlaybackEngine",
                    "Player error ($deckLabel, code=${error.errorCodeName}) track=${_uiState.value.currentTrack?.id}",
                    error
                )
                if (deck === standbyDeck) {
                    pendingCrossfadeTrackId?.let { streamResolver.invalidateCache(it) }
                    gaplessPreparedTrackId?.let { if (pendingCrossfadeTrackId == null) streamResolver.invalidateCache(it) }
                    val endedWhileWaiting = outgoingEndedDuringCrossfade ||
                        activeDeck.playbackState == Player.STATE_ENDED ||
                        activeDeck.playbackState == Player.STATE_IDLE
                    clearGaplessPrepared()
                    cancelCrossfade()
                    if (endedWhileWaiting) {
                        onCurrentTrackEnded()
                    }
                    return
                }
                if (deck !== activeDeck) return
                handleActivePlayerError(error)
            }
        })
    }

    fun playQueue(
        tracks: List<Track>,
        startIndex: Int = 0,
        startInVideoMode: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        AppLogger.i("PlaybackEngine", "playQueue count=${tracks.size} startIndex=$startIndex startInVideoMode=$startInVideoMode first='${tracks.getOrNull(startIndex.coerceIn(0, tracks.lastIndex))?.title}'")
        ensureServiceBound()
        cancelCrossfade()
        pauseFadeJob?.cancel()
        retriedTrackIds.clear()
        consecutiveErrorCount = 0
        radioSeedVersion += 1L
        radioFetchJob?.cancel()
        flushListeningSession()

        val clampedIndex = startIndex.coerceIn(0, tracks.lastIndex)
        originalQueue = tracks
        val queue = if (_uiState.value.shuffleEnabled && tracks.size > 1) {
            val picked = tracks[clampedIndex]
            listOf(picked) + tracks.filterIndexed { i, _ -> i != clampedIndex }.shuffled()
        } else {
            tracks
        }
        val activeIdx = if (_uiState.value.shuffleEnabled && tracks.size > 1) 0 else clampedIndex
        val shouldStartVideo = (startInVideoMode ||
            (currentSettings.preferMusicVideoMode && !currentSettings.preferMusicOnlyVersion)) &&
            queue[activeIdx].hasVideo

        _uiState.update {
            it.copy(
                queue = queue,
                currentIndex = activeIdx,
                autoplayStartIndex = if (tracks.size == 1 && currentSettings.autoRadioQueue) 1 else -1,
                viewMode = if (shouldStartVideo) PlayerViewMode.VIDEO else PlayerViewMode.ARTWORK,
                errorMessage = null
            )
        }
        loadAndPlayIndex(activeIdx, initialPositionMs = 0L)
    }

    fun playSingleTrackSeeded(track: Track, startInVideoMode: Boolean = false) {
        playQueue(listOf(track), startIndex = 0, startInVideoMode = startInVideoMode)
    }

    fun playTrack(track: Track, startInVideoMode: Boolean = false) {
        playSingleTrackSeeded(track, startInVideoMode = startInVideoMode)
    }

    fun addToQueue(track: Track) {
        if (_uiState.value.queue.isEmpty()) {
            playTrack(track)
            return
        }
        _uiState.update { state ->
            originalQueue = originalQueue + track
            state.copy(queue = state.queue + track)
        }
    }

    fun playNext(track: Track) {
        val state = _uiState.value
        if (state.queue.isEmpty()) {
            playTrack(track)
            return
        }
        val insertPos = (state.currentIndex + 1).coerceIn(0, state.queue.size)
        val mutable = state.queue.toMutableList()
        mutable.add(insertPos, track)
        originalQueue = originalQueue + track
        clearGaplessPrepared()
        _uiState.update { it.copy(queue = mutable) }
    }

    fun removeFromQueue(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices || index == state.currentIndex) return
        val mutable = state.queue.toMutableList()
        mutable.removeAt(index)
        val adjustedCurrent = if (index < state.currentIndex) state.currentIndex - 1 else state.currentIndex
        clearGaplessPrepared()
        _uiState.update { it.copy(queue = mutable, currentIndex = adjustedCurrent) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        if (fromIndex !in state.queue.indices || toIndex !in state.queue.indices || fromIndex == toIndex) return
        val mutable = state.queue.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        val newCurrent = when (state.currentIndex) {
            fromIndex -> toIndex
            in (fromIndex + 1)..toIndex -> state.currentIndex - 1
            in toIndex until fromIndex -> state.currentIndex + 1
            else -> state.currentIndex
        }
        clearGaplessPrepared()
        _uiState.update { it.copy(queue = mutable, currentIndex = newCurrent) }
    }

    fun jumpToQueueIndex(index: Int) {
        if (index !in _uiState.value.queue.indices) return
        cancelCrossfade()
        retriedTrackIds.clear()
        consecutiveErrorCount = 0
        flushListeningSession()
        _uiState.update { it.copy(currentIndex = index) }
        loadAndPlayIndex(index, initialPositionMs = 0L)
    }

    fun togglePlayPause() {
        if (activeDeck.isPlaying) pause() else play()
    }

    fun play() {
        ensureServiceBound()
        ensureAudioFocus()
        pausedByTransientFocusLoss = false
        pauseFadeJob?.cancel()
        applyNormalizedAudioGain(resolvedCurrentStream?.loudnessDb)
        activeDeck.play()
        AppLogger.d("PlaybackEngine", "play() track=${_uiState.value.currentTrack?.id} vol=${activeDeck.volume}")
        _uiState.update { it.copy(isPlaying = true, errorMessage = null) }
    }

    fun pause() {
        pausedByTransientFocusLoss = false
        pauseInternal(abandonFocus = true)
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        AppLogger.d("PlaybackEngine", "pause() track=${_uiState.value.currentTrack?.id} abandonFocus=$abandonFocus")
        cancelCrossfade()
        pauseFadeJob?.cancel()
        flushListeningSession()
        standbyDeck.pause()
        _uiState.update { it.copy(isPlaying = false) }
        val isBitPerfect = currentSettings.bitPerfectMode != BitPerfectMode.OFF
        if (currentSettings.fadeOutBeforePausing && !isBitPerfect && activeDeck.isPlaying && abandonFocus) {
            val startVol = activeDeck.volume.coerceIn(0.1f, 1.0f)
            pauseFadeJob = scope.launch {
                for (step in 7 downTo 1) {
                    activeDeck.volume = startVol * (step / 8f)
                    delay(45L)
                }
                activeDeck.pause()
                activeDeck.volume = startVol
                abandonAudioFocus()
            }
        } else {
            activeDeck.pause()
            if (abandonFocus) abandonAudioFocus()
        }
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        AppLogger.d("PlaybackEngine", "seekTo target=${target}ms track=${_uiState.value.currentTrack?.id}")
        activeDeck.seekTo(target)
        _positionMsFlow.value = target
        if (_uiState.value.errorMessage != null) {
            _uiState.update { it.copy(errorMessage = null) }
        }
    }

    fun hasNext(): Boolean {
        val state = _uiState.value
        if (state.queue.isEmpty()) return false
        return state.repeatMode == RepeatMode.ALL || state.currentIndex < state.queue.lastIndex
    }

    fun hasPrevious(): Boolean {
        val state = _uiState.value
        return state.queue.isNotEmpty() && (state.currentIndex > 0 || activeDeck.currentPosition > 3000L || state.repeatMode == RepeatMode.ALL)
    }

    private fun handleActivePlayerError(error: PlaybackException) {
        val state = _uiState.value
        val track = state.currentTrack
        val index = state.currentIndex
        track?.id?.let { id ->
            streamResolver.markUrlClientForbidden(id, resolvedCurrentStream?.audioUrl)
            streamResolver.forceIpv4AndInvalidate(id)
        }
        AppLogger.w(
            "PlaybackEngine",
            "handleActivePlayerError code=${error.errorCodeName} track=${track?.id} msg=${error.message}"
        )

        if (track != null && track.source != TrackSource.LOCAL && retriedTrackIds.add(track.id)) {
            val resumePos = activeDeck.currentPosition.coerceAtLeast(0L).let { if (it < 2500L) 0L else it }
            loadAndPlayIndex(
                index = index,
                initialPositionMs = resumePos,
                autoPlay = activeDeck.playWhenReady || state.isPlaying
            )
            return
        }

        if (hasNext() && consecutiveErrorCount < 3) {
            consecutiveErrorCount += 1
            skipToNextInternal(resetErrorCounters = false)
            return
        }

        releaseTransitionWakeLock()
        _uiState.update {
            it.copy(
                isBuffering = false,
                isPlaying = false,
                errorMessage = error.localizedMessage ?: "Playback error"
            )
        }
    }

    fun skipToNext() {
        skipToNextInternal(resetErrorCounters = true)
    }

    private fun skipToNextInternal(resetErrorCounters: Boolean) {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        if (resetErrorCounters) {
            retriedTrackIds.clear()
            consecutiveErrorCount = 0
        }
        cancelCrossfade()
        flushListeningSession()
        val nextIndex = when {
            state.currentIndex < state.queue.lastIndex -> state.currentIndex + 1
            state.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
        AppLogger.i("PlaybackEngine", "skipToNext idx=$nextIndex/${state.queue.size} track=${state.queue.getOrNull(nextIndex)?.id}")
        _uiState.update { it.copy(currentIndex = nextIndex) }
        loadAndPlayIndex(nextIndex, initialPositionMs = 0L)
    }

    fun skipToPrevious() {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        if (activeDeck.currentPosition > 3500L) {
            AppLogger.d("PlaybackEngine", "skipToPrevious restarting track pos=${activeDeck.currentPosition}ms")
            seekTo(0L)
            return
        }
        cancelCrossfade()
        flushListeningSession()
        val prevIndex = when {
            state.currentIndex > 0 -> state.currentIndex - 1
            state.repeatMode == RepeatMode.ALL -> state.queue.lastIndex
            else -> 0
        }
        AppLogger.i("PlaybackEngine", "skipToPrevious idx=$prevIndex track=${state.queue.getOrNull(prevIndex)?.id}")
        _uiState.update { it.copy(currentIndex = prevIndex) }
        loadAndPlayIndex(prevIndex, initialPositionMs = 0L)
    }

    fun mixNow() {
        if (!hasNext() || crossfadeJob?.isActive == true) return
        if (_uiState.value.viewMode == PlayerViewMode.VIDEO) {
            _uiState.update { it.copy(viewMode = PlayerViewMode.VINYL) }
        }
        val duration = (currentSettings.crossfadeSeconds.coerceAtLeast(4)) * 1000L
        startCrossfadeToNext(duration)
    }

    fun toggleShuffle() {
        val state = _uiState.value
        val newShuffle = !state.shuffleEnabled
        val current = state.currentTrack
        if (state.queue.isEmpty() || current == null) {
            _uiState.update { it.copy(shuffleEnabled = newShuffle) }
            return
        }

        val updatedQueue = if (newShuffle) {
            listOf(current) + state.queue.filterNot { it.id == current.id }.shuffled()
        } else {
            originalQueue.ifEmpty { state.queue }
        }
        val newIdx = updatedQueue.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        _uiState.update {
            it.copy(
                shuffleEnabled = newShuffle,
                queue = updatedQueue,
                currentIndex = newIdx
            )
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun setViewMode(mode: PlayerViewMode) {
        val current = _uiState.value.currentTrack ?: return
        val previousMode = _uiState.value.viewMode
        if (mode == previousMode) return
        if (mode == PlayerViewMode.VIDEO && !current.hasVideo) return

        val needsStreamSwitch = (previousMode == PlayerViewMode.VIDEO) != (mode == PlayerViewMode.VIDEO)
        _uiState.update { it.copy(viewMode = mode) }

        if (needsStreamSwitch && current.source == TrackSource.YOUTUBE) {
            val resumePosition = activeDeck.currentPosition.coerceAtLeast(0L)
            val wasPlaying = activeDeck.isPlaying
            val prevStream = resolvedCurrentStream
            val prevUri = if (previousMode == PlayerViewMode.VIDEO) {
                prevStream?.muxedVideoUrl ?: prevStream?.adaptiveVideoOnlyUrl ?: prevStream?.audioUrl
            } else {
                prevStream?.audioUrl
            }
            val prevKey = "${current.id}:${previousMode.name}"
            val nextKey = "${current.id}:${mode.name}"
            audioPipelineManager.updateAlignmentNote(
                if (currentSettings.smartAudioAlignment && !prevUri.isNullOrBlank()) "Aligning cut..." else null
            )
            loadAndPlayIndex(
                index = _uiState.value.currentIndex,
                initialPositionMs = resumePosition,
                autoPlay = wasPlaying,
                alignFromKey = prevKey,
                alignFromUri = prevUri,
                alignToKey = nextKey
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        val pitch = _uiState.value.playbackPitch
        activeDeck.playbackParameters = PlaybackParameters(clamped, pitch)
        _uiState.update {
            it.copy(
                playbackSpeed = clamped,
                activeMoodPreset = detectMatchingMood(clamped, pitch, it.reverbPreset)
            )
        }
        scope.launch { settingsRepository.setPlaybackSpeed(clamped) }
    }

    fun setPlaybackPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 1.6f)
        val speed = _uiState.value.playbackSpeed
        activeDeck.playbackParameters = PlaybackParameters(speed, clamped)
        _uiState.update {
            it.copy(
                playbackPitch = clamped,
                activeMoodPreset = detectMatchingMood(speed, clamped, it.reverbPreset)
            )
        }
        scope.launch { settingsRepository.setPlaybackPitch(clamped) }
    }

    fun setReverbPreset(preset: ReverbPreset) {
        equalizerManager.setReverbPreset(preset, activeDeck)
        _uiState.update {
            it.copy(
                reverbPreset = preset,
                activeMoodPreset = detectMatchingMood(it.playbackSpeed, it.playbackPitch, preset)
            )
        }
    }

    fun applyAudioMoodPreset(preset: AudioMoodPreset) {
        activeDeck.playbackParameters = PlaybackParameters(preset.speed, preset.pitch)
        equalizerManager.setReverbPreset(preset.reverb, activeDeck)
        _uiState.update {
            it.copy(
                playbackSpeed = preset.speed,
                playbackPitch = preset.pitch,
                reverbPreset = preset.reverb,
                activeMoodPreset = preset
            )
        }
        scope.launch {
            settingsRepository.setPlaybackSpeed(preset.speed)
            settingsRepository.setPlaybackPitch(preset.pitch)
        }
    }

    fun setSkipSilence(enabled: Boolean) {
        activeDeck.skipSilenceEnabled = enabled
        standbyDeck.skipSilenceEnabled = enabled
        _uiState.update { it.copy(skipSilence = enabled) }
        scope.launch { settingsRepository.setSkipSilence(enabled) }
    }

    fun setSleepTimer(minutes: Int?, stopAtEndOfTrack: Boolean = false) {
        sleepTimerJob?.cancel()
        if (minutes == null && !stopAtEndOfTrack) {
            _sleepTimerState.value = SleepTimerState()
            return
        }

        if (stopAtEndOfTrack) {
            _sleepTimerState.value = SleepTimerState(active = true, stopAtEndOfTrack = true)
            return
        }

        val totalMs = (minutes ?: 15) * 60_000L
        _sleepTimerState.value = SleepTimerState(active = true, remainingMs = totalMs)
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                delay(1000L)
                remaining = (remaining - 1000L).coerceAtLeast(0L)
                _sleepTimerState.value = SleepTimerState(active = true, remainingMs = remaining)
            }
            for (step in 10 downTo 0) {
                activeDeck.volume = step / 10f
                delay(150L)
            }
            pause()
            activeDeck.volume = 1f
            _sleepTimerState.value = SleepTimerState()
        }
    }

    private fun onCurrentTrackEnded() {
        flushListeningSession()
        if (_sleepTimerState.value.stopAtEndOfTrack) {
            _sleepTimerState.value = SleepTimerState()
            pause()
            return
        }
        val state = _uiState.value
        if (state.repeatMode == RepeatMode.ONE) {
            activeDeck.seekTo(0L)
            activeDeck.play()
            return
        }
        if (hasNext()) {
            if (tryCommitGaplessTransition()) {
                return
            }
            skipToNext()
        } else {
            abandonAudioFocus()
            _positionMsFlow.value = 0L
            _uiState.update { it.copy(isPlaying = false) }
        }
    }

    private fun clearGaplessPrepared() {
        gaplessPrepJob?.cancel()
        gaplessPrepJob = null
        gaplessPreparedTrackId = null
        gaplessPreparedIndex = -1
        gaplessPreparedStream = null
    }

    private fun maybePrepareGaplessNext() {
        val state = _uiState.value
        val nextIndex = when {
            state.currentIndex < state.queue.lastIndex -> state.currentIndex + 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> 0
            else -> return
        }
        val nextTrack = state.queue.getOrNull(nextIndex) ?: return
        if (gaplessPreparedTrackId == nextTrack.id && gaplessPreparedIndex == nextIndex) return

        gaplessPrepJob?.cancel()
        gaplessPrepJob = scope.launch {
            val prep = prepareDeckForTrack(
                deck = standbyDeck,
                track = nextTrack,
                videoMode = false,
                startPositionMs = 0L
            )
            if (prep.isSuccess) {
                val streamInfo = prep.getOrNull()
                val isBitPerfect = currentSettings.bitPerfectMode != BitPerfectMode.OFF
                standbyDeck.volume = if (isBitPerfect) 1.0f else computeNormalizedGain(streamInfo?.loudnessDb)
                standbyDeck.playbackParameters = if (isBitPerfect) {
                    PlaybackParameters(1.0f, 1.0f)
                } else {
                    PlaybackParameters(currentSettings.playbackSpeed, currentSettings.playbackPitch)
                }
                standbyDeck.skipSilenceEnabled = if (isBitPerfect) false else currentSettings.skipSilence
                standbyDeck.playWhenReady = false
                standbyDeck.prepare()
                gaplessPreparedTrackId = nextTrack.id
                gaplessPreparedIndex = nextIndex
                gaplessPreparedStream = streamInfo
                AppLogger.d("PlaybackEngine", "Gapless standby prepared '${nextTrack.title}' (${nextTrack.id})")
            } else {
                gaplessPreparedTrackId = null
                gaplessPreparedIndex = -1
                gaplessPreparedStream = null
            }
        }
    }

    private fun tryCommitGaplessTransition(): Boolean {
        if (!currentSettings.gaplessEnabled || currentSettings.crossfadeSeconds > 0) return false
        val state = _uiState.value
        val nextIndex = when {
            state.currentIndex < state.queue.lastIndex -> state.currentIndex + 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> 0
            else -> return false
        }
        val nextTrack = state.queue.getOrNull(nextIndex) ?: return false
        if (gaplessPreparedTrackId != nextTrack.id ||
            gaplessPreparedIndex != nextIndex ||
            standbyDeck.playbackState == Player.STATE_IDLE
        ) {
            return false
        }

        val outgoing = activeDeck
        val incoming = standbyDeck
        val nextStreamInfo = gaplessPreparedStream
        gaplessPreparedTrackId = null
        gaplessPreparedIndex = -1
        gaplessPreparedStream = null

        outgoing.pause()
        outgoing.stop()
        outgoing.clearMediaItems()
        outgoing.volume = 1f
        outgoing.clearAuxEffectInfo()

        activeDeck = incoming
        standbyDeck = outgoing
        resolvedCurrentStream = nextStreamInfo
        consecutiveErrorCount = 0
        recordRecentRadioHistory(nextTrack.id)
        sessionTrackedTrack = nextTrack
        accumulatedSessionPlayMs = 0L

        applyNormalizedAudioGain(nextStreamInfo?.loudnessDb)
        incoming.play()

        val updatedBadge = when {
            nextTrack.source == TrackSource.LOCAL -> nextTrack.qualityBadge
            nextStreamInfo?.audioMimeType?.contains("mp4", true) == true -> AudioQualityBadge.AAC
            nextStreamInfo != null -> AudioQualityBadge.HIGH_OPUS
            else -> nextTrack.qualityBadge
        }
        val finalTrack = nextTrack.copy(
            qualityBadge = updatedBadge,
            bitrateKbps = nextStreamInfo?.audioBitrateKbps ?: nextTrack.bitrateKbps,
            durationMs = nextStreamInfo?.durationMs?.takeIf { it > 0L } ?: nextTrack.durationMs
        )
        _durationMsFlow.value = finalTrack.durationMs
        _positionMsFlow.value = 0L
        _activePlayerFlow.value = incoming
        equalizerManager.attachToPlayer(incoming, incoming.audioSessionId)
        applyPreferredOutputRouting()

        _uiState.update {
            it.copy(
                currentTrack = finalTrack,
                currentIndex = nextIndex,
                isBuffering = incoming.playbackState == Player.STATE_BUFFERING,
                isPlaying = true,
                errorMessage = null,
                isVideoAvailable = finalTrack.hasVideo && finalTrack.source == TrackSource.YOUTUBE
            )
        }

        audioPipelineManager.updateActiveStreamTelemetry(
            codecMime = nextStreamInfo?.audioMimeType ?: finalTrack.qualityBadge.label,
            bitrateKbps = finalTrack.bitrateKbps,
            sampleRateHz = nextStreamInfo?.audioSampleRateHz ?: finalTrack.sampleRateHz,
            loudnessDb = nextStreamInfo?.loudnessDb,
            isLocalHiRes = finalTrack.source == TrackSource.LOCAL,
            sourceLabel = currentSourceLabel,
            smartAlignmentNote = null
        )

        val streamVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        val streamMaxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: -1
        val snap = audioPipelineManager.snapshot.value
        AppLogger.i(
            "PlaybackEngine",
            "AudioOut(${finalTrack.id}) vol=${incoming.volume} streamVol=$streamVol/$streamMaxVol route=${snap.routeCategory} device='${snap.deviceName}' eqEnabled=${equalizerManager.state.value.enabled} preamp=${equalizerManager.dspProcessor.preampGainDb}dB autoBoost=${equalizerManager.dspProcessor.autoLoudnessBoostDb}dB srcLoudness=${nextStreamInfo?.loudnessDb} gapless=true"
        )

        scope.launch(Dispatchers.IO) {
            val saved = dao.getSongById(finalTrack.id)
            if (saved == null) {
                dao.upsertSong(SongEntity.fromDomain(finalTrack, playCount = 1, lastPlayedAt = System.currentTimeMillis()))
            } else {
                dao.recordPlay(finalTrack.id, System.currentTimeMillis())
            }
        }
        maybeFetchAutoRadio(finalTrack)
        AppLogger.i("PlaybackEngine", "Gapless 0ms swap committed -> '${finalTrack.title}'")
        return true
    }

    private fun loadAndPlayIndex(
        index: Int,
        initialPositionMs: Long,
        autoPlay: Boolean = true,
        alignFromKey: String? = null,
        alignFromUri: String? = null,
        alignToKey: String? = null,
        preserveWatchdogCount: Boolean = false
    ) {
        val queue = _uiState.value.queue
        val track = queue.getOrNull(index) ?: return

        acquireTransitionWakeLock()
        if (autoPlay) ensureAudioFocus()

        trackLoadJob?.cancel()
        cancelCrossfade()
        pauseFadeJob?.cancel()
        if (!preserveWatchdogCount) {
            watchdogRecoveryCounts.remove(track.id)
        }
        // Halt outgoing playback immediately so previous stream sockets close cleanly and old READY state doesn't hide new buffering.
        activeDeck.playWhenReady = false
        activeDeck.stop()
        activeDeck.clearMediaItems()

        sessionTrackedTrack = track
        accumulatedSessionPlayMs = 0L
        _positionMsFlow.value = initialPositionMs
        _durationMsFlow.value = track.durationMs
        AppLogger.i(
            "PlaybackEngine",
            "loadAndPlayIndex idx=$index track=${track.id} title='${track.title}' source=${track.source} pos=$initialPositionMs autoPlay=$autoPlay"
        )

        recordRecentRadioHistory(track.id)

        _uiState.update {
            it.copy(
                currentTrack = track,
                currentIndex = index,
                isBuffering = true,
                abLoopState = AbLoopState(),
                isVideoAvailable = track.hasVideo && track.source == TrackSource.YOUTUBE,
                errorMessage = null
            )
        }

        trackLoadJob = scope.launch {
            // Execute Room queries off Main thread & self-heal placeholder ("Song"/"Video") artists
            val effectiveTrack = withContext(Dispatchers.IO) {
                val savedSong = dao.getSongById(track.id)
                var merged = if (savedSong != null) {
                    val cleanArtist = when {
                        !isPlaceholderArtistName(track.artist) -> track.artist
                        !isPlaceholderArtistName(savedSong.artist) -> savedSong.artist
                        else -> track.artist
                    }
                    track.copy(
                        artist = cleanArtist,
                        downloadedPath = savedSong.downloadedPath ?: track.downloadedPath,
                        isLiked = savedSong.isLiked
                    )
                } else {
                    track
                }
                if (isPlaceholderArtistName(merged.artist) && merged.source == TrackSource.YOUTUBE) {
                    val fetchedMeta = innertubeClient.fetchTrackMetadata(merged.id)
                    if (fetchedMeta != null) {
                        merged = merged.copy(
                            artist = fetchedMeta.first,
                            artistId = merged.artistId ?: fetchedMeta.second
                        )
                    }
                }
                val now = System.currentTimeMillis()
                if (savedSong == null) {
                    dao.upsertSong(
                        SongEntity.fromDomain(
                            merged,
                            playCount = 1,
                            lastPlayedAt = now
                        )
                    )
                } else if (isPlaceholderArtistName(savedSong.artist) && !isPlaceholderArtistName(merged.artist)) {
                    dao.upsertSong(
                        SongEntity.fromDomain(
                            merged.copy(downloadedPath = savedSong.downloadedPath, isLiked = savedSong.isLiked),
                            playCount = savedSong.playCount + 1,
                            lastPlayedAt = now,
                            likedAt = savedSong.likedAt
                        )
                    )
                } else {
                    dao.recordPlay(merged.id, now)
                }
                merged
            }

            if (effectiveTrack != _uiState.value.currentTrack) {
                _uiState.update { state ->
                    if (state.currentTrack?.id != effectiveTrack.id) state
                    else state.copy(
                        currentTrack = effectiveTrack,
                        queue = state.queue.map { q -> if (q.id == effectiveTrack.id) effectiveTrack else q }
                    )
                }
            }

            val videoMode = _uiState.value.viewMode == PlayerViewMode.VIDEO && effectiveTrack.hasVideo
            // Kick off smart Up Next radio concurrently while stream resolves
            maybeFetchAutoRadio(effectiveTrack)

            val resolved = prepareDeckForTrack(
                deck = activeDeck,
                track = effectiveTrack,
                videoMode = videoMode,
                startPositionMs = initialPositionMs
            )

            if (resolved.isSuccess) {
                val streamInfo = resolved.getOrNull()
                resolvedCurrentStream = streamInfo
                val updatedBadge = when {
                    videoMode -> AudioQualityBadge.VIDEO
                    effectiveTrack.source == TrackSource.LOCAL -> effectiveTrack.qualityBadge
                    streamInfo?.audioMimeType?.contains("mp4", true) == true -> AudioQualityBadge.AAC
                    streamInfo != null -> AudioQualityBadge.HIGH_OPUS
                    else -> effectiveTrack.qualityBadge
                }
                val finalTrack = effectiveTrack.copy(
                    qualityBadge = updatedBadge,
                    bitrateKbps = streamInfo?.audioBitrateKbps ?: effectiveTrack.bitrateKbps,
                    durationMs = streamInfo?.durationMs?.takeIf { it > 0L } ?: effectiveTrack.durationMs
                )
                sessionTrackedTrack = finalTrack
                _durationMsFlow.value = finalTrack.durationMs

                val isBitPerfect = currentSettings.bitPerfectMode != BitPerfectMode.OFF
                applyPreferredOutputRouting()
                applyNormalizedAudioGain(streamInfo?.loudnessDb)
                activeDeck.playbackParameters = if (isBitPerfect) {
                    PlaybackParameters(1.0f, 1.0f)
                } else {
                    PlaybackParameters(currentSettings.playbackSpeed, currentSettings.playbackPitch)
                }
                activeDeck.skipSilenceEnabled = if (isBitPerfect) false else currentSettings.skipSilence
                activeDeck.playWhenReady = autoPlay
                activeDeck.prepare()

                val streamVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
                val streamMaxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: -1
                val snap = audioPipelineManager.snapshot.value
                AppLogger.i(
                    "PlaybackEngine",
                    "AudioOut(${finalTrack.id}) vol=${activeDeck.volume} streamVol=$streamVol/$streamMaxVol route=${snap.routeCategory} device='${snap.deviceName}' eqEnabled=${equalizerManager.state.value.enabled} preamp=${equalizerManager.dspProcessor.preampGainDb}dB autoBoost=${equalizerManager.dspProcessor.autoLoudnessBoostDb}dB srcLoudness=${streamInfo?.loudnessDb} bitPerfect=${currentSettings.bitPerfectMode}"
                )

                audioPipelineManager.updateActiveStreamTelemetry(
                    codecMime = streamInfo?.audioMimeType ?: effectiveTrack.qualityBadge.label,
                    bitrateKbps = finalTrack.bitrateKbps,
                    sampleRateHz = streamInfo?.audioSampleRateHz ?: effectiveTrack.sampleRateHz,
                    loudnessDb = streamInfo?.loudnessDb,
                    isLocalHiRes = effectiveTrack.source == TrackSource.LOCAL,
                    sourceLabel = currentSourceLabel,
                    smartAlignmentNote = if (alignFromKey != null && currentSettings.smartAudioAlignment) {
                        audioPipelineManager.snapshot.value.smartAlignmentNote
                    } else null
                )

                equalizerManager.attachToPlayer(activeDeck, activeDeck.audioSessionId)

                // Asynchronous Smart Audio Alignment when switching cut/source versions
                val targetAudioUri = streamInfo?.audioUrl
                if (currentSettings.smartAudioAlignment &&
                    !alignFromKey.isNullOrBlank() &&
                    !alignFromUri.isNullOrBlank() &&
                    !alignToKey.isNullOrBlank() &&
                    !targetAudioUri.isNullOrBlank() &&
                    alignFromUri != targetAudioUri
                ) {
                    scope.launch {
                        val cached = VersionAudioAligner.getCachedOffsetMs(alignFromKey, alignToKey)
                        val offsetMs = cached ?: withTimeoutOrNull(4_500L) {
                            VersionAudioAligner.findOffsetMs(
                                context = context,
                                sourceKey = alignFromKey,
                                sourceUri = alignFromUri,
                                targetKey = alignToKey,
                                targetUri = targetAudioUri,
                                hopMs = currentSettings.automixPerformanceMode.hopMs
                            )
                        }
                        if (offsetMs != null && offsetMs != 0L && _uiState.value.currentTrack?.id == finalTrack.id) {
                            val adjusted = (activeDeck.currentPosition + offsetMs).coerceAtLeast(0L)
                            activeDeck.seekTo(adjusted)
                            _positionMsFlow.value = adjusted
                            val sign = if (offsetMs > 0L) "+" else ""
                            audioPipelineManager.updateAlignmentNote(
                                "Aligned ${sign}${String.format(Locale.US, "%.1fs", offsetMs / 1000f)}"
                            )
                        } else {
                            audioPipelineManager.updateAlignmentNote(null)
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        currentTrack = finalTrack,
                        isBuffering = activeDeck.playbackState == Player.STATE_BUFFERING || activeDeck.playbackState == Player.STATE_IDLE,
                        isPlaying = activeDeck.isPlaying,
                        errorMessage = null,
                        isVideoAvailable = finalTrack.source == TrackSource.YOUTUBE &&
                            (streamInfo?.muxedVideoUrl != null || streamInfo?.adaptiveVideoOnlyUrl != null)
                    )
                }
            } else {
                streamResolver.invalidateCache(effectiveTrack.id)
                if (effectiveTrack.source != TrackSource.LOCAL && retriedTrackIds.add(effectiveTrack.id)) {
                    loadAndPlayIndex(
                        index = index,
                        initialPositionMs = initialPositionMs,
                        autoPlay = autoPlay
                    )
                    return@launch
                }
                if (autoPlay && hasNext() && consecutiveErrorCount < 3) {
                    consecutiveErrorCount += 1
                    skipToNextInternal(resetErrorCounters = false)
                    return@launch
                }
                releaseTransitionWakeLock()
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = resolved.exceptionOrNull()?.localizedMessage ?: "Unable to load track"
                    )
                }
            }
        }
    }

    private suspend fun prepareDeckForTrack(
        deck: ExoPlayer,
        track: Track,
        videoMode: Boolean,
        startPositionMs: Long
    ): Result<ResolvedStreamResult?> {
        val offlineFile = track.downloadedPath?.let { File(it) }?.takeIf { it.exists() }
        val preferLocal = currentSettings.sourceOrderMode != SourceOrderMode.STREAM_FIRST

        if (!videoMode && preferLocal && offlineFile != null) {
            currentSourceLabel = "Offline Storage"
            val item = buildMediaItem(Uri.fromFile(offlineFile), track)
            deck.setMediaItem(item, startPositionMs)
            return Result.success(null)
        }
        if (track.source == TrackSource.LOCAL && !track.localUri.isNullOrBlank()) {
            currentSourceLabel = "Local Storage"
            val item = buildMediaItem(Uri.parse(track.localUri), track)
            deck.setMediaItem(item, startPositionMs)
            return Result.success(null)
        }

        val resolved = sourceCoordinator.resolveForTrack(
            track = track,
            quality = activeAudioQuality(),
            settings = currentSettings,
            videoMode = videoMode
        )
        val target = resolved.getOrElse { err ->
            AppLogger.w("PlaybackEngine", "Stream resolution failed for '${track.title}' (${track.id}): ${err.message}")
            if (!videoMode && offlineFile != null) {
                currentSourceLabel = "Offline Storage"
                deck.setMediaItem(buildMediaItem(Uri.fromFile(offlineFile), track), startPositionMs)
                return Result.success(null)
            }
            return Result.failure(err)
        }
        val stream = target.stream
        currentSourceLabel = target.sourceLabel
        AppLogger.i(
            "PlaybackEngine",
            "Prepared '${track.title}' (${track.id}) via ${target.sourceLabel} mime=${stream.audioMimeType} bitrate=${stream.audioBitrateKbps}kbps video=$videoMode"
        )

        val okHttpFactory = OkHttpStreamDataSource.Factory(
            clientProvider = { streamResolver.activeOkHttpClient() },
            userAgent = stream.userAgent,
            defaultRequestProperties = target.requestHeaders,
            onTransientFailure = { streamResolver.forceIpv4AndInvalidate(track.id) },
            onForbiddenStatus = { failedUrl -> streamResolver.markUrlClientForbidden(track.id, failedUrl) }
        )
        val routingFactory = SmbDataSource.RoutingFactory(
            downstream = DefaultDataSource.Factory(context, okHttpFactory),
            smbClient = sourceCoordinator.smbClient
        )
        val resolvedFactory = DefaultMediaSourceFactory(routingFactory)

        if (videoMode) {
            val adaptiveVideo = stream.adaptiveVideoOnlyUrl
            if (!adaptiveVideo.isNullOrBlank()) {
                val videoItem = buildMediaItem(Uri.parse(adaptiveVideo), track)
                val audioItem = MediaItem.fromUri(Uri.parse(stream.audioUrl))
                val merged = MergingMediaSource(
                    resolvedFactory.createMediaSource(videoItem),
                    resolvedFactory.createMediaSource(audioItem)
                )
                deck.setMediaSource(merged, startPositionMs)
            } else {
                val muxed = stream.muxedVideoUrl ?: stream.audioUrl
                deck.setMediaSource(resolvedFactory.createMediaSource(buildMediaItem(Uri.parse(muxed), track)), startPositionMs)
            }
        } else {
            deck.setMediaSource(resolvedFactory.createMediaSource(buildMediaItem(Uri.parse(stream.audioUrl), track)), startPositionMs)
        }
        return Result.success(stream)
    }

    private fun applyNormalizedAudioGain(loudnessDb: Double?) {
        val isBitPerfect = currentSettings.bitPerfectMode != BitPerfectMode.OFF
        if (isBitPerfect) {
            equalizerManager.updateDspParameters(autoLoudnessBoostDb = 0f)
            activeDeck.volume = 1.0f
            return
        }
        val normEnabled = currentSettings.loudnessNormalization &&
            !(currentSettings.disableNormalizationOnSpeaker &&
                audioPipelineManager.snapshot.value.routeCategory == AudioRouteCategory.SPEAKER)
        // YouTube loudnessDb: negative = track mastered hotter than -14 LUFS, positive = quiet track needing boost.
        val boostDb = if (normEnabled && loudnessDb != null && loudnessDb.isFinite() && loudnessDb > 0.0) {
            loudnessDb.toFloat().coerceIn(0f, 3.5f)
        } else {
            0f
        }
        equalizerManager.updateDspParameters(autoLoudnessBoostDb = boostDb)
        activeDeck.volume = computeNormalizedGain(loudnessDb)
    }

    private fun computeNormalizedGain(loudnessDb: Double?): Float {
        if (currentSettings.bitPerfectMode != BitPerfectMode.OFF || !currentSettings.loudnessNormalization) {
            return 1f
        }
        if (currentSettings.disableNormalizationOnSpeaker &&
            audioPipelineManager.snapshot.value.routeCategory == AudioRouteCategory.SPEAKER
        ) {
            return 1f
        }
        if (loudnessDb == null || !loudnessDb.isFinite()) return 1f
        // Only apply subtle downward leveling on hot masters; quiet tracks (loudnessDb > 0) stay at 1.0f + DSP boost.
        val deltaDb = loudnessDb.coerceIn(-2.5, 0.0)
        return 10.0.pow(deltaDb / 20.0).toFloat().coerceIn(0.75f, 1f)
    }

    private fun buildMediaItem(uri: Uri, track: Track): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUrl?.let { Uri.parse(it) })
            .build()
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(track.id)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun prefetchNextTrack() {
        val state = _uiState.value
        val nextIndex = if (state.currentIndex < state.queue.lastIndex) {
            state.currentIndex + 1
        } else if (state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty()) {
            0
        } else {
            return
        }
        val nextTrack = state.queue.getOrNull(nextIndex) ?: return
        if (nextTrack.source != TrackSource.YOUTUBE || prefetchedTrackId == nextTrack.id) return
        prefetchedTrackId = nextTrack.id
        scope.launch {
            streamResolver.resolve(nextTrack.id, activeAudioQuality())
        }
    }

    private fun startCrossfadeToNext(crossfadeMs: Long) {
        val state = _uiState.value
        val nextIndex = when {
            state.currentIndex < state.queue.lastIndex -> state.currentIndex + 1
            state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty() -> 0
            else -> return
        }
        val nextTrack = state.queue.getOrNull(nextIndex) ?: return
        val outgoing = activeDeck
        val incoming = standbyDeck

        crossfadeSwapped = false
        outgoingEndedDuringCrossfade = false
        pendingCrossfadeTrackId = nextTrack.id

        crossfadeJob = scope.launch {
            try {
                acquireTransitionWakeLock()
                val prep = prepareDeckForTrack(
                    deck = incoming,
                    track = nextTrack,
                    videoMode = false,
                    startPositionMs = 0L
                )
                if (prep.isFailure) {
                    streamResolver.invalidateCache(nextTrack.id)
                    if (outgoingEndedDuringCrossfade ||
                        outgoing.playbackState == Player.STATE_ENDED ||
                        outgoing.playbackState == Player.STATE_IDLE
                    ) {
                        outgoingEndedDuringCrossfade = false
                        onCurrentTrackEnded()
                    }
                    return@launch
                }
                val nextStreamInfo = prep.getOrNull()

                flushListeningSession()
                sessionTrackedTrack = nextTrack
                accumulatedSessionPlayMs = 0L
                recordRecentRadioHistory(nextTrack.id)

                val perfMode = currentSettings.automixPerformanceMode
                val batterySaverActive = powerManager?.isPowerSaveMode == true
                val automix = currentSettings.automixEnabled &&
                    !(perfMode == AutomixPerformanceMode.BATTERY && batterySaverActive)
                val outgoingBpm = (state.currentTrack?.bpmEstimate ?: 118).toFloat()
                val incomingBpm = nextTrack.bpmEstimate.toFloat().coerceAtLeast(60f)
                val tempoMatchSpeed = if (automix) {
                    (outgoingBpm / incomingBpm).coerceIn(0.94f, 1.06f) * currentSettings.playbackSpeed
                } else {
                    currentSettings.playbackSpeed
                }

                // Only decode entry cue locally/offline during crossfade; never stall a remote stream transition over unauthenticated HTTP
                val localUri = nextTrack.downloadedPath?.let { File(it) }?.takeIf { it.exists() }?.toURI()?.toString()
                    ?: nextTrack.localUri?.takeIf { nextTrack.source == TrackSource.LOCAL }
                val automixStartDelayMs = if (automix && perfMode != AutomixPerformanceMode.BATTERY && localUri != null) {
                    val scanSec = perfMode.scanWindowSec.coerceAtMost(6.0)
                    runCatching {
                        withTimeoutOrNull(1_200L) {
                            val decoded = withContext(Dispatchers.IO) {
                                AudioDecoder.decodeUriRegion(context, localUri, emptyMap(), 0.0, scanSec)
                            }
                            if (decoded != null) {
                                val env = VersionAudioAligner.computeEnergyEnvelope(
                                    decoded.first.samples,
                                    decoded.first.sampleRate,
                                    hopMs = perfMode.hopMs
                                )
                                val threshold = env.maxOrNull()?.times(0.18f) ?: 0f
                                val firstHitIdx = env.indexOfFirst { it >= threshold }.coerceAtLeast(0)
                                (firstHitIdx * perfMode.hopMs).toLong().coerceIn(0L, 4_500L)
                            } else 0L
                        }
                    }.getOrNull() ?: 0L
                } else 0L
                if (automixStartDelayMs > 200L) {
                    incoming.seekTo(automixStartDelayMs)
                }

                incoming.setAudioAttributes(musicAttributes, false)
                incoming.volume = 0f
                incoming.playbackParameters = PlaybackParameters(tempoMatchSpeed, currentSettings.playbackPitch)
                incoming.skipSilenceEnabled = currentSettings.skipSilence
                incoming.playWhenReady = true
                incoming.prepare()

                // Wait for incoming deck readiness (up to 6s) before fading or releasing outgoing so we never swap into an unbuffered/errored player
                var waitElapsed = 0L
                while (waitElapsed < 6_000L &&
                    incoming.playbackState == Player.STATE_BUFFERING &&
                    incoming.playerError == null
                ) {
                    delay(50L)
                    waitElapsed += 50L
                }

                if (incoming.playerError != null || incoming.playbackState == Player.STATE_IDLE) {
                    incoming.stop()
                    incoming.clearMediaItems()
                    streamResolver.invalidateCache(nextTrack.id)
                    if (outgoingEndedDuringCrossfade ||
                        outgoing.playbackState == Player.STATE_ENDED ||
                        outgoing.playbackState == Player.STATE_IDLE
                    ) {
                        outgoingEndedDuringCrossfade = false
                        onCurrentTrackEnded()
                    }
                    return@launch
                }

                val targetNormalizedGain = computeNormalizedGain(nextStreamInfo?.loudnessDb)
                val outgoingRemaining = if (outgoingEndedDuringCrossfade ||
                    outgoing.playbackState == Player.STATE_ENDED ||
                    outgoing.playbackState == Player.STATE_IDLE
                ) {
                    0L
                } else {
                    val outDur = outgoing.duration.takeIf { it > 0L } ?: 0L
                    if (outDur > 0L) (outDur - outgoing.currentPosition).coerceAtLeast(0L) else crossfadeMs
                }
                val effectiveFadeMs = minOf(crossfadeMs, outgoingRemaining)

                if (effectiveFadeMs >= 350L) {
                    _uiState.update {
                        it.copy(
                            isCrossfading = true,
                            automixActiveLabel = if (automix) "Automix · ${perfMode.label}" else "Smooth Crossfade"
                        )
                    }
                    val stepIntervalMs = when (perfMode) {
                        AutomixPerformanceMode.BATTERY -> 90L
                        AutomixPerformanceMode.BALANCED -> 50L
                        AutomixPerformanceMode.PERFORMANCE -> 30L
                    }
                    val steps = (effectiveFadeMs / stepIntervalMs).toInt().coerceAtLeast(8)
                    for (i in 1..steps) {
                        if (outgoingEndedDuringCrossfade || outgoing.playbackState == Player.STATE_ENDED) {
                            break
                        }
                        val progress = i.toFloat() / steps.toFloat()
                        val incomingGain = sin(progress * (PI / 2.0)).toFloat() * targetNormalizedGain
                        val outgoingGain = cos(progress * (PI / 2.0)).toFloat()
                        incoming.volume = incomingGain
                        outgoing.volume = outgoingGain

                        if (automix) {
                            val easedSpeed = tempoMatchSpeed + (currentSettings.playbackSpeed - tempoMatchSpeed) * progress
                            incoming.playbackParameters = PlaybackParameters(easedSpeed, currentSettings.playbackPitch)
                        }
                        delay(stepIntervalMs)
                    }
                }

                // Atomically swap active deck, MediaSession player, and UI state before tearing down outgoing
                crossfadeSwapped = true
                outgoingEndedDuringCrossfade = false
                resolvedCurrentStream = nextStreamInfo
                consecutiveErrorCount = 0
                incoming.volume = targetNormalizedGain
                incoming.playbackParameters = PlaybackParameters(
                    currentSettings.playbackSpeed,
                    currentSettings.playbackPitch
                )
                activeDeck = incoming
                standbyDeck = outgoing
                applyNormalizedAudioGain(nextStreamInfo?.loudnessDb)
                _uiState.update {
                    it.copy(
                        currentTrack = nextTrack,
                        currentIndex = nextIndex,
                        isCrossfading = false,
                        automixActiveLabel = null,
                        isBuffering = incoming.playbackState == Player.STATE_BUFFERING,
                        isPlaying = true,
                        errorMessage = null,
                        isVideoAvailable = nextTrack.hasVideo && nextTrack.source == TrackSource.YOUTUBE
                    )
                }
                _activePlayerFlow.value = incoming
                equalizerManager.attachToPlayer(incoming, incoming.audioSessionId)
                applyPreferredOutputRouting()

                outgoing.pause()
                outgoing.stop()
                outgoing.clearMediaItems()
                outgoing.volume = 1f
                outgoing.clearAuxEffectInfo()

                audioPipelineManager.updateActiveStreamTelemetry(
                    codecMime = nextStreamInfo?.audioMimeType ?: nextTrack.qualityBadge.label,
                    bitrateKbps = nextStreamInfo?.audioBitrateKbps ?: nextTrack.bitrateKbps,
                    sampleRateHz = nextStreamInfo?.audioSampleRateHz ?: nextTrack.sampleRateHz,
                    loudnessDb = nextStreamInfo?.loudnessDb,
                    isLocalHiRes = nextTrack.source == TrackSource.LOCAL,
                    sourceLabel = currentSourceLabel,
                    smartAlignmentNote = null
                )

                withContext(Dispatchers.IO) {
                    val saved = dao.getSongById(nextTrack.id)
                    if (saved == null) {
                        dao.upsertSong(SongEntity.fromDomain(nextTrack, playCount = 1, lastPlayedAt = System.currentTimeMillis()))
                    } else {
                        dao.recordPlay(nextTrack.id, System.currentTimeMillis())
                    }
                }
                maybeFetchAutoRadio(nextTrack)
            } finally {
                pendingCrossfadeTrackId = null
                releaseTransitionWakeLock()
            }
        }
    }

    private fun cancelCrossfade() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        clearGaplessPrepared()
        crossfadeSwapped = false
        outgoingEndedDuringCrossfade = false
        pendingCrossfadeTrackId = null
        standbyDeck.pause()
        standbyDeck.stop()
        standbyDeck.clearMediaItems()
        activeDeck.volume = 1f
        _uiState.update { it.copy(isCrossfading = false, automixActiveLabel = null) }
    }

    private fun flushListeningSession() {
        val tracked = sessionTrackedTrack ?: return
        val listened = accumulatedSessionPlayMs
        accumulatedSessionPlayMs = 0L
        if (listened < 8_000L) return

        val dayKey = dayFormatter.get()?.format(Date()).orEmpty()
        scope.launch(Dispatchers.IO) {
            dao.insertListeningSession(
                ListeningSessionEntity(
                    songId = tracked.id,
                    title = tracked.title,
                    artist = tracked.artist,
                    listenedMs = listened,
                    dayKey = dayKey
                )
            )
        }
    }

    private fun detectMatchingMood(
        speed: Float,
        pitch: Float,
        reverb: ReverbPreset
    ): AudioMoodPreset {
        return AudioMoodPreset.entries.firstOrNull { preset ->
            abs(preset.speed - speed) < 0.02f &&
                abs(preset.pitch - pitch) < 0.02f &&
                preset.reverb == reverb
        } ?: AudioMoodPreset.ORIGINAL
    }

    private fun recordRecentRadioHistory(trackId: String) {
        if (!recentRadioHistory.contains(trackId)) {
            if (recentRadioHistory.size >= 50) recentRadioHistory.removeFirst()
            recentRadioHistory.addLast(trackId)
        }
    }

    private fun maybeFetchAutoRadio(currentTrack: Track) {
        if (!currentSettings.autoRadioQueue || currentTrack.source != TrackSource.YOUTUBE) return
        val state = _uiState.value
        val remainingCount = (state.queue.lastIndex - state.currentIndex).coerceAtLeast(0)
        if (remainingCount > 3 || radioFetchJob?.isActive == true) return

        val captureSeedVersion = radioSeedVersion
        val historySnapshot = if (currentSettings.dontRepeatInSession) recentRadioHistory.toSet() else emptySet()
        radioFetchJob = scope.launch {
            val related = innertubeClient.getUpNextRadio(
                videoId = currentTrack.id,
                seedTitle = currentTrack.title,
                seedArtist = currentTrack.artist,
                recentlyPlayedIds = historySnapshot,
                hideExplicit = currentSettings.hideExplicitContent,
                preferVideos = _uiState.value.viewMode == PlayerViewMode.VIDEO && currentTrack.hasVideo,
                preferMusicOnly = currentSettings.preferMusicOnlyVersion
            )
            if (captureSeedVersion != radioSeedVersion || related.isEmpty()) return@launch
            val currentQueue = _uiState.value.queue
            val existingIds = currentQueue.map { it.id }.toSet()
            val fresh = related.filterNot { it.id in existingIds }.take(18)
            if (fresh.isNotEmpty()) {
                originalQueue = originalQueue + fresh
                _uiState.update { cur ->
                    val autoStart = if (cur.autoplayStartIndex >= 0) cur.autoplayStartIndex else cur.queue.size
                    cur.copy(
                        queue = cur.queue + fresh,
                        autoplayStartIndex = autoStart
                    )
                }
            }
        }
    }

    fun setAbLoopPointA(positionMs: Long = activeDeck.currentPosition.coerceAtLeast(0L)) {
        _uiState.update { state ->
            state.copy(
                abLoopState = AbLoopState(
                    pointAMs = positionMs,
                    pointBMs = null,
                    enabled = false
                )
            )
        }
    }

    fun setAbLoopPointB(positionMs: Long = activeDeck.currentPosition.coerceAtLeast(0L)) {
        _uiState.update { state ->
            val pointA = state.abLoopState.pointAMs ?: 0L
            if (positionMs <= pointA + 300L) {
                state.copy(abLoopState = AbLoopState())
            } else {
                state.copy(
                    abLoopState = AbLoopState(
                        pointAMs = pointA,
                        pointBMs = positionMs,
                        enabled = true
                    )
                )
            }
        }
    }

    fun clearAbLoop() {
        _uiState.update { it.copy(abLoopState = AbLoopState()) }
    }

    fun toggleAbLoopQuick(): AbLoopState {
        val pos = activeDeck.currentPosition.coerceAtLeast(0L)
        val cur = _uiState.value.abLoopState
        when {
            cur.pointAMs == null -> setAbLoopPointA(pos)
            cur.pointBMs == null -> setAbLoopPointB(pos)
            else -> clearAbLoop()
        }
        return _uiState.value.abLoopState
    }

    fun setVocalCutEnabled(enabled: Boolean) {
        equalizerManager.setVocalCutEnabled(enabled)
        _uiState.update { it.copy(vocalCutEnabled = enabled) }
    }

    fun setChannelBalance(balance: Float) {
        equalizerManager.setChannelBalance(balance)
        _uiState.update { it.copy(channelBalance = balance.coerceIn(-1f, 1f)) }
    }

    fun updateTrackMetadataInQueue(trackId: String, title: String, artist: String, album: String?) {
        originalQueue = originalQueue.map { t ->
            if (t.id == trackId) t.copy(title = title, artist = artist, album = album) else t
        }
        _uiState.update { state ->
            val updatedCurrent = state.currentTrack?.let { cur ->
                if (cur.id == trackId) cur.copy(title = title, artist = artist, album = album) else cur
            }
            val updatedQueue = state.queue.map { t ->
                if (t.id == trackId) t.copy(title = title, artist = artist, album = album) else t
            }
            state.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    fun refreshCurrentTrackLikeState(liked: Boolean) {
        _uiState.update { state ->
            val current = state.currentTrack ?: return@update state
            val updatedCurrent = current.copy(isLiked = liked)
            val updatedQueue = state.queue.map { if (it.id == current.id) it.copy(isLiked = liked) else it }
            state.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    fun release() {
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        runCatching { context.unregisterReceiver(becomingNoisyReceiver) }
        abandonAudioFocus()
        releaseTransitionWakeLock()
        flushListeningSession()
        cancelCrossfade()
        clearGaplessPrepared()
        sleepTimerJob?.cancel()
        trackLoadJob?.cancel()
        mediaController?.release()
        audioPipelineManager.release()
        equalizerManager.release()
        deckA.release()
        deckB.release()
    }
}
