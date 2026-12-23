package com.velvetaudio.player.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import com.velvetaudio.player.VelvetApplication

class VelvetExpandedWidgetProvider : VelvetAppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as? VelvetApplication ?: return
        VelvetWidgetUpdater.updateAllWidgets(context, app.container.playbackEngine.uiState.value)
    }
}
