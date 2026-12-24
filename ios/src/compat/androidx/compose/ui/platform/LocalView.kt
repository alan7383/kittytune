package androidx.compose.ui.platform

import android.content.res.Configuration
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

/** Its context is the activity, as on Android: the screens reach the window through it. */
private val view by lazy { View(activity) }
val LocalView = staticCompositionLocalOf { view }

/** Provided by the root view, which knows the window's size. */
val LocalConfiguration = compositionLocalOf { Configuration() }
