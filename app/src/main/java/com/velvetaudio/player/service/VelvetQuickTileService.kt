package com.velvetaudio.player.service

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.velvetaudio.player.R
import com.velvetaudio.player.VelvetApplication
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VelvetQuickTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileUi()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? VelvetApplication ?: return
        val engine = app.container.playbackEngine
        val state = engine.uiState.value

        AppLogger.d("VelvetQuickTile", "onClick track=${state.currentTrack?.id} isPlaying=${state.isPlaying}")
        if (state.currentTrack != null) {
            if (state.isPlaying) {
                engine.pause()
            } else {
                engine.play()
            }
            refreshTileUi()
            return
        }

        // Cold-start playback directly from Quick Settings when no queue is active
        tileScope.launch(Dispatchers.IO) {
            val dao = app.container.dao
            val fallback = dao.observeRecentlyPlayed(15).first()
                .ifEmpty { dao.observeLikedSongs().first() }
                .ifEmpty { dao.observeLocalSongs().first() }
                .map { it.toDomain() }
            if (fallback.isNotEmpty()) {
                AppLogger.i("VelvetQuickTile", "Cold-starting fallback queue count=${fallback.size}")
                launch(Dispatchers.Main.immediate) {
                    engine.playQueue(fallback, 0)
                    refreshTileUi()
                }
            }
        }
    }

    private fun refreshTileUi() {
        val tile = qsTile ?: return
        val app = application as? VelvetApplication
        val state = app?.container?.playbackEngine?.uiState?.value
        val track = state?.currentTrack

        tile.state = if (state?.isPlaying == true) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = track?.title?.take(24) ?: getString(R.string.qs_tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                track == null -> getString(R.string.qs_tile_idle_subtitle)
                state.isPlaying -> "Playing · ${track.artist}"
                else -> "Paused · ${track.artist}"
            }
        }
        tile.icon = Icon.createWithResource(
            this,
            if (state?.isPlaying == true) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )
        runCatching { tile.updateTile() }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}
