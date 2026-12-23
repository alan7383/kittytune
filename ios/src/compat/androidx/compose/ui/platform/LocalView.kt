package androidx.compose.ui.platform

import android.content.res.Configuration
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

private val view = View()
val LocalView = staticCompositionLocalOf { view }

/** Provided by the root view, which knows the window's size. */
val LocalConfiguration = compositionLocalOf { Configuration() }
