package android.appwidget

import android.content.ComponentName
import android.content.Context

class AppWidgetManager private constructor() {
    val isRequestPinAppWidgetSupported get() = false
    fun requestPinAppWidget(provider: ComponentName, extras: Any?, done: Any?) = false
    fun getAppWidgetIds(provider: ComponentName) = IntArray(0)
    companion object { private val one = AppWidgetManager(); fun getInstance(context: Context) = one }
}
