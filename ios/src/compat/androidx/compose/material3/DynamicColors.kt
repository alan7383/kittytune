package androidx.compose.material3

import android.content.Context
import androidx.compose.ui.graphics.Color

/** iOS has no colours of its own to follow, so "the system's" are those of the app. */
private fun scheme(dark: Boolean) = com.materialkolor.dynamicColorScheme(seedColor = Color(0xFF1565C0), isDark = dark, isAmoled = false)
private val dark by lazy { scheme(true) }
private val light by lazy { scheme(false) }
fun dynamicDarkColorScheme(context: Context): ColorScheme = dark
fun dynamicLightColorScheme(context: Context): ColorScheme = light
