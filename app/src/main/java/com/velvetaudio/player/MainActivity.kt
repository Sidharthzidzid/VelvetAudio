package com.velvetaudio.player

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import com.velvetaudio.player.ui.MainViewModel
import com.velvetaudio.player.ui.VelvetApp
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var incomingSpotifyUrl by mutableStateOf<String?>(null)
    private var openNowPlayingNonce by mutableIntStateOf(0)
    private var shortcutActionRequest by mutableStateOf<Pair<Int, String>?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        com.velvetaudio.player.util.AppLogger.i(
            "MainActivity",
            "onCreate action=${intent?.action} hasData=${intent?.data != null}"
        )
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsState()
            LaunchedEffect(settings.highPerformanceMode, settings.refreshRateHz) {
                applyPreferredRefreshRate(
                    if (settings.highPerformanceMode) settings.refreshRateHz.toFloat() else 60f
                )
            }
            VelvetApp(
                viewModel = viewModel,
                incomingSpotifyUrl = incomingSpotifyUrl,
                openNowPlayingNonce = openNowPlayingNonce,
                shortcutActionRequest = shortcutActionRequest,
                onConsumedIncomingSpotifyUrl = { incomingSpotifyUrl = null },
                onConsumedShortcutAction = { shortcutActionRequest = null }
            )
        }
    }

    private fun applyPreferredRefreshRate(targetHz: Float) {
        val attrs = window.attributes
        val displayObj = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null
        val modes = displayObj?.supportedModes
        if (modes != null && modes.isNotEmpty()) {
            val best = modes.minByOrNull { abs(it.refreshRate - targetHz) }
            if (best != null) {
                attrs.preferredDisplayModeId = best.modeId
            }
        }
        attrs.preferredRefreshRate = targetHz
        window.attributes = attrs
    }

    override fun onStart() {
        super.onStart()
        com.velvetaudio.player.util.AppLogger.d("MainActivity", "onStart")
    }

    override fun onStop() {
        super.onStop()
        com.velvetaudio.player.util.AppLogger.d("MainActivity", "onStop isFinishing=$isFinishing")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        com.velvetaudio.player.util.AppLogger.i("MainActivity", "onNewIntent action=${intent.action}")
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_NOW_PLAYING, false)) {
            com.velvetaudio.player.util.AppLogger.d("MainActivity", "handleIntent -> openNowPlaying")
            openNowPlayingNonce += 1
        }
        val shortcutAction = intent.getStringExtra(EXTRA_SHORTCUT_ACTION)
        if (!shortcutAction.isNullOrBlank()) {
            com.velvetaudio.player.util.AppLogger.i("MainActivity", "handleIntent -> shortcut=$shortcutAction")
            val nextId = (shortcutActionRequest?.first ?: 0) + 1
            shortcutActionRequest = nextId to shortcutAction
        }
        val data = intent.data
        if (intent.action == Intent.ACTION_VIEW && data != null) {
            com.velvetaudio.player.util.AppLogger.i("MainActivity", "handleIntent -> importLocalAudio uri=$data")
            viewModel.importLocalAudioUri(data)
        } else if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank() && sharedText.contains("spotify", ignoreCase = true)) {
                com.velvetaudio.player.util.AppLogger.i("MainActivity", "handleIntent -> incomingSpotifyUrl")
                incomingSpotifyUrl = sharedText
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "com.velvetaudio.player.EXTRA_OPEN_NOW_PLAYING"
        const val EXTRA_SHORTCUT_ACTION = "com.velvetaudio.player.EXTRA_SHORTCUT_ACTION"
        const val SHORTCUT_SEARCH = "search"
        const val SHORTCUT_SHUFFLE_LIKED = "shuffle_liked"
        const val SHORTCUT_RESUME = "resume"
        const val SHORTCUT_AMBIENT = "ambient"
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PermissionChecker.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
