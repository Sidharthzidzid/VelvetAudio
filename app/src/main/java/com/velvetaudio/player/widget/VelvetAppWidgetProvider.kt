package com.velvetaudio.player.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.velvetaudio.player.MainActivity
import com.velvetaudio.player.VelvetApplication
import com.velvetaudio.player.data.local.db.SongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

open class VelvetAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as? VelvetApplication ?: return
        VelvetWidgetUpdater.updateAllWidgets(context, app.container.playbackEngine.uiState.value)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in CONTROL_ACTIONS) return

        val app = context.applicationContext as? VelvetApplication ?: return
        val container = app.container
        val engine = container.playbackEngine
        val pendingResult = goAsync()

        widgetScope.launch {
            try {
                when (action) {
                    ACTION_PLAY_PAUSE -> {
                        if (engine.uiState.value.currentTrack != null) {
                            engine.togglePlayPause()
                        } else {
                            startColdPlaybackOrOpenApp(context, container)
                        }
                    }

                    ACTION_NEXT -> {
                        if (engine.uiState.value.currentTrack != null) {
                            engine.skipToNext()
                        } else {
                            startColdPlaybackOrOpenApp(context, container)
                        }
                    }

                    ACTION_PREV -> {
                        if (engine.uiState.value.currentTrack != null) {
                            engine.skipToPrevious()
                        }
                    }

                    ACTION_TOGGLE_LIKE -> {
                        val track = engine.uiState.value.currentTrack
                        if (track != null) {
                            val newLiked = withContext(Dispatchers.IO) {
                                val existing = container.dao.getSongById(track.id)
                                val nextState = !(existing?.isLiked ?: track.isLiked)
                                if (existing == null) {
                                    container.dao.upsertSong(
                                        SongEntity.fromDomain(
                                            track.copy(isLiked = nextState),
                                            likedAt = if (nextState) System.currentTimeMillis() else null
                                        )
                                    )
                                } else {
                                    container.dao.updateLiked(
                                        songId = track.id,
                                        liked = nextState,
                                        likedAt = if (nextState) System.currentTimeMillis() else null
                                    )
                                }
                                nextState
                            }
                            engine.refreshCurrentTrackLikeState(newLiked)
                        } else {
                            openMainActivity(context)
                        }
                    }
                }
            } finally {
                VelvetWidgetUpdater.updateAllWidgets(context, engine.uiState.value)
                pendingResult.finish()
            }
        }
    }

    private suspend fun startColdPlaybackOrOpenApp(
        context: Context,
        container: com.velvetaudio.player.AppContainer
    ) {
        val tracks = withContext(Dispatchers.IO) {
            val recents = container.dao.observeRecentlyPlayed(20).first()
            if (recents.isNotEmpty()) {
                recents.map { it.toDomain() }
            } else {
                val liked = container.dao.observeLikedSongs().first()
                if (liked.isNotEmpty()) {
                    liked.map { it.toDomain() }
                } else {
                    container.dao.observeLocalSongs().first().map { it.toDomain() }
                }
            }
        }
        if (tracks.isNotEmpty()) {
            container.playbackEngine.playQueue(tracks, 0)
        } else {
            openMainActivity(context)
        }
    }

    private fun openMainActivity(context: Context) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(launchIntent)
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.velvetaudio.player.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.velvetaudio.player.widget.ACTION_NEXT"
        const val ACTION_PREV = "com.velvetaudio.player.widget.ACTION_PREV"
        const val ACTION_TOGGLE_LIKE = "com.velvetaudio.player.widget.ACTION_TOGGLE_LIKE"

        private val CONTROL_ACTIONS = setOf(
            ACTION_PLAY_PAUSE,
            ACTION_NEXT,
            ACTION_PREV,
            ACTION_TOGGLE_LIKE
        )

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
