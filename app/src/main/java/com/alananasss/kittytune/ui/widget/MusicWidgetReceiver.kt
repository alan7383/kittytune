    package com.alananasss.kittytune.ui.widget

    import androidx.glance.appwidget.GlanceAppWidget
    import androidx.glance.appwidget.GlanceAppWidgetReceiver

    class MusicWidgetReceiver : GlanceAppWidgetReceiver() {
        override val glanceAppWidget: GlanceAppWidget = MusicWidget()

        override fun onUpdate(
            context: android.content.Context,
            appWidgetManager: android.appwidget.AppWidgetManager,
            appWidgetIds: IntArray,
        ) {
            super.onUpdate(context, appWidgetManager, appWidgetIds)
            MusicWidget.onWidgetAdded(context)
        }
    }

