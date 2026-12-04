package com.alananasss.kittytune.ui.game

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The seven piece colours shared by the arcade's board games. They come from the theme, like the 2048 tiles:
 * the primary colour, then six more hues spread evenly around the colour wheel at the primary's own tone and
 * a tamed chroma, the way Material harmonises extra colours. So every game follows the dynamic colours and sits
 * in the app, yet the pieces stay easy to tell apart (a theme's tertiary and error are often the same pink).
 */
@Composable
internal fun arcadePalette(): List<Color> {
    val primary = MaterialTheme.colorScheme.primary
    return remember(primary) { harmonizedPalette(primary) }
}

internal fun harmonizedPalette(primary: Color, count: Int = 7): List<Color> {
    val (h, s, l) = primary.toHsl()
    val sat = s.coerceIn(0.42f, 0.7f)
    // Keep the tone of the theme, but never so dark or so pale that the pieces vanish into the board.
    val light = l.coerceIn(0.42f, 0.8f)
    return List(count) { k -> if (k == 0) primary else Color.hsl((h + k * 360f / count) % 360f, sat, light) }
}

internal fun Color.toHsl(): Triple<Float, Float, Float> {
    val mx = max(red, max(green, blue))
    val mn = min(red, min(green, blue))
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d < 1e-5f) return Triple(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (mx) {
        red -> 60f * (((green - blue) / d) % 6f)
        green -> 60f * ((blue - red) / d + 2f)
        else -> 60f * ((red - green) / d + 4f)
    }
    return Triple((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
}

/** The 2048 board's gold: the big stars of Lyric Run. */
internal val ARCADE_GOLD = Color(0xFFE6A700)
