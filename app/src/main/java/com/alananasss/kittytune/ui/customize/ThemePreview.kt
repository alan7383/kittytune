package com.alananasss.kittytune.ui.customize

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import com.alananasss.kittytune.ui.theme.drawWallpaper
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.alananasss.kittytune.data.local.AppThemeMode
import com.alananasss.kittytune.data.theme.KittyTheme
import com.alananasss.kittytune.data.theme.Wallpaper
import com.alananasss.kittytune.data.theme.Wallpapers
import com.alananasss.kittytune.ui.theme.legiblePanelAlpha
import com.alananasss.kittytune.ui.theme.previewScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything a preview is drawn from. */
class ThemeLook(
    val scheme: ColorScheme,
    val wallpaper: Wallpaper?,
    val dim: Float,
    val panels: Float,
)

private const val WIDTH = 360
private const val HEIGHT = 480
internal const val PREVIEW_RATIO = WIDTH.toFloat() / HEIGHT

/** A preview is a few hundred pixels wide; so is the wallpaper behind it. */
private const val PREVIEW_WALLPAPER = 480

/** [live] replaces the one worked out from the theme, for the look in use: what is on screen is what it gives. */
internal fun themeLook(theme: KittyTheme, isSystemDark: Boolean, wallpaper: Wallpaper?, live: ColorScheme? = null): ThemeLook {
    val isDark = when (theme.mode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemDark
    }
    val scheme = live ?: previewScheme(isDark, theme.pureBlack, theme.seed, theme.style, theme.palette, theme.slots(isDark), theme.spec)
    val dim = (theme.wallpaper?.dim ?: 0) / 100f
    return ThemeLook(
        scheme = scheme,
        wallpaper = wallpaper,
        dim = dim,
        panels = wallpaper?.let { legiblePanelAlpha(scheme, it, dim, (theme.wallpaper?.panels ?: 100) / 100f) } ?: 1f,
    )
}

/** The look of [theme], with its wallpaper read by [bytes] off the UI thread; [imageKey] says when to read it again. */
@Composable
fun rememberThemeLook(theme: KittyTheme, imageKey: Any?, live: ColorScheme? = null, bytes: () -> ByteArray?): ThemeLook {
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current.applicationContext
    val blur = theme.wallpaper?.blur
    val wallpaper by produceState<Wallpaper?>(null, imageKey, blur) {
        value = if (blur == null) null else withContext(Dispatchers.IO) {
            bytes()?.let { Wallpapers.load(context, it, blur, PREVIEW_WALLPAPER) }
        }
    }
    return remember(theme, systemDark, wallpaper, live) { themeLook(theme, systemDark, wallpaper, live) }
}

/** The app wearing [look], drawn as plain blocks: it shows colours and wallpaper, and pretends nothing else. */
@Composable
fun ThemePreview(look: ThemeLook, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(PREVIEW_RATIO).clipToBounds().clearAndSetSemantics {}) {
        scale(size.width / WIDTH, pivot = Offset.Zero) { drawApp(look) }
    }
}

/** On a [WIDTH] x [HEIGHT] sheet, one unit being one dp of a phone. */
private fun DrawScope.drawApp(look: ThemeLook) {
    val s = look.scheme
    val sheet = Size(WIDTH.toFloat(), HEIGHT.toFloat())
    val image = look.wallpaper?.image
    if (image != null) {
        drawWallpaper(image, Offset.Zero, sheet)
        drawRect(s.surfaceContainerLowest, size = sheet, alpha = look.dim)
    }
    drawRect(s.background, size = sheet, alpha = look.panels)

    fun block(x: Float, y: Float, w: Float, h: Float, color: Color, round: Float) =
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(minOf(round, w / 2, h / 2)))
    fun line(x: Float, y: Float, w: Float, color: Color, h: Float = 12f) = block(x, y, w, h, color, h)

    line(24f, 34f, 150f, s.onSurface, 22f)
    drawCircle(s.primaryContainer, 20f, Offset(sheet.width - 44f, 45f))
    val card = (sheet.width - 48f - 28f) / 3
    listOf(s.primary, s.tertiaryContainer, s.secondary).forEachIndexed { i, color ->
        val x = 24f + i * (card + 14f)
        block(x, 84f, card, card, color, 18f)
        line(x, 96f + card, card * 0.8f, s.onSurface, 10f)
        line(x, 114f + card, card * 0.5f, s.onSurfaceVariant, 8f)
    }
    for (i in 0..1) {
        val y = 236f + i * 74f
        block(24f, y, sheet.width - 48f, 64f, s.surfaceContainerHigh, 18f)
        block(34f, y + 10f, 44f, 44f, if (i == 0) s.tertiary else s.secondaryContainer, 12f)
        line(92f, y + 18f, 150f, if (i == 0) s.primary else s.onSurface, 10f)
        line(92f, y + 38f, 96f, s.onSurfaceVariant, 8f)
    }
    block(16f, sheet.height - 86f, sheet.width - 32f, 68f, s.surfaceContainer, 34f)
    block(28f, sheet.height - 74f, 44f, 44f, s.primaryContainer, 14f)
    line(86f, sheet.height - 64f, 110f, s.onSurface, 10f)
    line(86f, sheet.height - 46f, 70f, s.onSurfaceVariant, 8f)
    drawCircle(s.primary, 22f, Offset(sheet.width - 52f, sheet.height - 52f))
}
