    package com.alananasss.kittytune.ui.widget

    import androidx.glance.appwidget.GlanceAppWidget
    import androidx.glance.appwidget.GlanceAppWidgetReceiver

    class MiniMusicWidgetReceiver : GlanceAppWidgetReceiver() {
        override val glanceAppWidget: GlanceAppWidget = MiniMusicWidget()

        override fun onUpdate(
            context: android.content.Context,
            appWidgetManager: android.appwidget.AppWidgetManager,
            appWidgetIds: IntArray,
        ) {
            super.onUpdate(context, appWidgetManager, appWidgetIds)
            MusicWidget.onWidgetAdded(context)
        }
    }

