package com.alananasss.kittytune.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.decodeToImageVector

/** A vector that names colours of the theme, which are filled in before it is read. */
@Composable
fun MaterialYouVectorDrawable(modifier: Modifier = Modifier, drawableResId: Int, isDarkTheme: Boolean = isSystemInDarkTheme()) {
    val scheme = MaterialTheme.colorScheme; val density = LocalDensity.current
    val vector = remember(drawableResId, scheme) {
        androidx.compose.ui.res.drawableFile(drawableResId).readText()
            .replace(Regex("""\?(?:android:)?attr/(\w+)""")) { "#" + scheme.named(it.groupValues[1]).toArgb().toHexString() }
            .encodeToByteArray().decodeToImageVector(density)
    }
    Image(rememberVectorPainter(vector), null, modifier, contentScale = ContentScale.FillBounds)
}
private fun ColorScheme.named(name: String): Color = when (name) {
    "colorPrimary" -> primary; "colorPrimaryContainer" -> primaryContainer; "colorSecondary" -> secondary; "colorSecondaryContainer" -> secondaryContainer
    "colorTertiary" -> tertiary; "colorTertiaryContainer" -> tertiaryContainer; "colorSurfaceContainer" -> surfaceContainer; "colorOnSurface" -> onSurface
    else -> surface
}
