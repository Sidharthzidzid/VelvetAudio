package com.velvetaudio.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.velvetaudio.player.MainActivity
import com.velvetaudio.player.R
import com.velvetaudio.player.domain.model.PlayerUiState
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object VelvetWidgetUpdater {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedArt: Pair<String, Bitmap>? = null

    @Volatile
    private var inFlightArtUrl: String? = null

    @Volatile
    var lastLyricSnippet: String? = null
        private set

    @Volatile
    var lastAccentColorArgb: Int? = null
        private set

    @Volatile
    var dynamicTintEnabled: Boolean = true

    fun updateWidgetMetadataContext(
        lyricSnippet: String?,
        accentColorArgb: Int?,
        useDynamicTint: Boolean
    ) {
        lastLyricSnippet = lyricSnippet
        lastAccentColorArgb = accentColorArgb
        dynamicTintEnabled = useDynamicTint
    }

    fun updateAllWidgets(
        context: Context,
        playerState: PlayerUiState,
        lyricSnippet: String? = lastLyricSnippet,
        accentColorArgb: Int? = lastAccentColorArgb
    ) {
        lastLyricSnippet = lyricSnippet
        lastAccentColorArgb = accentColorArgb

        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val compactIds = manager.getAppWidgetIds(
            ComponentName(appContext, VelvetAppWidgetProvider::class.java)
        )
        val expandedIds = manager.getAppWidgetIds(
            ComponentName(appContext, VelvetExpandedWidgetProvider::class.java)
        )
        if (compactIds.isEmpty() && expandedIds.isEmpty()) return

        val track = playerState.currentTrack
        AppLogger.d("VelvetWidgetUpdater", "updateAllWidgets compact=${compactIds.size} expanded=${expandedIds.size} track=${track?.id} playing=${playerState.isPlaying}")
        val artworkUrl = track?.artworkUrl
        val cachedBitmap = artworkUrl?.let { url ->
            cachedArt?.takeIf { it.first == url }?.second
        }

        if (compactIds.isNotEmpty()) {
            manager.updateAppWidget(
                compactIds,
                buildRemoteViews(appContext, R.layout.widget_velvet_player, playerState, cachedBitmap, lyricSnippet, accentColorArgb, isExpanded = false)
            )
        }
        if (expandedIds.isNotEmpty()) {
            manager.updateAppWidget(
                expandedIds,
                buildRemoteViews(appContext, R.layout.widget_velvet_expanded, playerState, cachedBitmap, lyricSnippet, accentColorArgb, isExpanded = true)
            )
        }

        if (!artworkUrl.isNullOrBlank() && cachedBitmap == null && inFlightArtUrl != artworkUrl) {
            inFlightArtUrl = artworkUrl
            scope.launch {
                val decoded = runCatching { loadRoundedArtworkBitmap(appContext, artworkUrl) }
                    .onFailure { AppLogger.w("VelvetWidgetUpdater", "Widget artwork load failed url=$artworkUrl: ${it.message}") }
                    .getOrNull()
                if (inFlightArtUrl == artworkUrl) inFlightArtUrl = null
                if (decoded != null) {
                    cachedArt = artworkUrl to decoded
                    val freshCompact = manager.getAppWidgetIds(
                        ComponentName(appContext, VelvetAppWidgetProvider::class.java)
                    )
                    val freshExpanded = manager.getAppWidgetIds(
                        ComponentName(appContext, VelvetExpandedWidgetProvider::class.java)
                    )
                    if (freshCompact.isNotEmpty()) {
                        manager.updateAppWidget(
                            freshCompact,
                            buildRemoteViews(appContext, R.layout.widget_velvet_player, playerState, decoded, lastLyricSnippet, lastAccentColorArgb, isExpanded = false)
                        )
                    }
                    if (freshExpanded.isNotEmpty()) {
                        manager.updateAppWidget(
                            freshExpanded,
                            buildRemoteViews(appContext, R.layout.widget_velvet_expanded, playerState, decoded, lastLyricSnippet, lastAccentColorArgb, isExpanded = true)
                        )
                    }
                }
            }
        }
    }

    private fun buildRemoteViews(
        context: Context,
        layoutResId: Int,
        playerState: PlayerUiState,
        artworkBitmap: Bitmap?,
        lyricSnippet: String?,
        accentColorArgb: Int?,
        isExpanded: Boolean
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutResId)
        val track = playerState.currentTrack

        views.setTextViewText(R.id.widget_title, track?.title ?: "VelvetAudio")
        views.setTextViewText(R.id.widget_artist, track?.artist ?: "Tap to start listening")

        val statusLabel = when {
            track == null -> "VELVET STUDIO"
            playerState.isBuffering -> "BUFFERING · ${track.qualityBadge.label.uppercase()}"
            playerState.isPlaying -> "PLAYING · ${track.qualityBadge.label.uppercase()}"
            else -> "PAUSED · ${track.qualityBadge.label.uppercase()}"
        }
        views.setTextViewText(R.id.widget_status, statusLabel)

        if (isExpanded) {
            val lyricText = if (!lyricSnippet.isNullOrBlank()) "“$lyricSnippet”" else ""
            views.setTextViewText(R.id.widget_lyric_line, lyricText)
            if (dynamicTintEnabled && accentColorArgb != null && track != null) {
                val r = Color.red(accentColorArgb)
                val g = Color.green(accentColorArgb)
                val b = Color.blue(accentColorArgb)
                views.setInt(R.id.widget_tint_scrim, "setColorFilter", Color.argb(90, r, g, b))
            } else {
                views.setInt(R.id.widget_tint_scrim, "setColorFilter", Color.TRANSPARENT)
            }
        }

        if (artworkBitmap != null) {
            views.setImageViewBitmap(R.id.widget_artwork, artworkBitmap)
        } else {
            views.setImageViewResource(R.id.widget_artwork, R.drawable.ic_launcher_foreground)
        }

        views.setImageViewResource(
            R.id.widget_play_pause,
            if (playerState.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )
        views.setImageViewResource(
            R.id.widget_like,
            if (track?.isLiked == true) R.drawable.ic_widget_heart_filled else R.drawable.ic_widget_heart_outline
        )

        val openAppIntent = openAppPendingIntent(context, openNowPlaying = track != null)
        views.setOnClickPendingIntent(R.id.widget_open_area, openAppIntent)
        views.setOnClickPendingIntent(
            R.id.widget_play_pause,
            actionPendingIntent(context, VelvetAppWidgetProvider.ACTION_PLAY_PAUSE, 201)
        )
        views.setOnClickPendingIntent(
            R.id.widget_next,
            actionPendingIntent(context, VelvetAppWidgetProvider.ACTION_NEXT, 202)
        )
        views.setOnClickPendingIntent(
            R.id.widget_prev,
            actionPendingIntent(context, VelvetAppWidgetProvider.ACTION_PREV, 203)
        )
        views.setOnClickPendingIntent(
            R.id.widget_like,
            actionPendingIntent(context, VelvetAppWidgetProvider.ACTION_TOGGLE_LIKE, 204)
        )
        return views
    }

    private fun openAppPendingIntent(context: Context, openNowPlaying: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, openNowPlaying)
        }
        return PendingIntent.getActivity(
            context,
            if (openNowPlaying) 101 else 100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, VelvetAppWidgetProvider::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private suspend fun loadRoundedArtworkBitmap(context: Context, url: String): Bitmap? {
        val loader = SingletonImageLoader.get(context)
        val req = ImageRequest.Builder(context)
            .data(url)
            .size(192)
            .allowHardware(false)
            .build()
        val raw = loader.execute(req).image?.toBitmap() ?: return null
        return cropRoundedBitmap(raw, targetPx = 192, cornerRadiusPx = 30f)
    }

    private fun cropRoundedBitmap(source: Bitmap, targetPx: Int, cornerRadiusPx: Float): Bitmap {
        val output = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val matrix = Matrix()
        val scale = maxOf(
            targetPx.toFloat() / source.width.coerceAtLeast(1),
            targetPx.toFloat() / source.height.coerceAtLeast(1)
        )
        val dx = (targetPx - source.width * scale) / 2f
        val dy = (targetPx - source.height * scale) / 2f
        matrix.setScale(scale, scale)
        matrix.postTranslate(dx, dy)
        shader.setLocalMatrix(matrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
        }
        val rect = RectF(0f, 0f, targetPx.toFloat(), targetPx.toFloat())
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
        return output
    }
}
