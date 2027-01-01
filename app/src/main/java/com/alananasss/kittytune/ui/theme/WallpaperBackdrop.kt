package com.alananasss.kittytune.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.theme.ThemeColors
import com.alananasss.kittytune.data.theme.ThemeStore
import com.alananasss.kittytune.data.theme.Wallpaper
import com.alananasss.kittytune.data.theme.Wallpapers
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The wallpaper behind the app and how strongly it is covered, from 0 to 1. */
class WallpaperState(val wallpaper: Wallpaper, val dim: Float, val panels: Float)

/** Null when there is no wallpaper. */
val LocalWallpaper = staticCompositionLocalOf<WallpaperState?> { null }

private data class WallpaperPrefs(val file: String?, val blur: Int, val dim: Int, val panels: Int)

private fun PlayerPreferences.readWallpaper() =
    WallpaperPrefs(getWallpaperFile(), getWallpaperBlur(), getWallpaperDim(), getWallpaperPanels())

@Composable
fun ProvideWallpaper(content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { PlayerPreferences(context) }
    val settings by remember { ThemeStore.changes(context).map { prefs.readWallpaper() }.distinctUntilChanged() }
        .collectAsState(initial = remember { prefs.readWallpaper() })
    var loaded by remember { mutableStateOf<Wallpaper?>(null) }
    LaunchedEffect(settings.file, settings.blur) {
        val file = Wallpapers.file(context, settings.file)
        // The previous image stays up while the next one is prepared, so moving the blur does not flash.
        loaded = if (file == null) null else withContext(Dispatchers.Default) { Wallpapers.load(context, file, settings.blur) }
    }
    val state = remember(loaded, settings.dim, settings.panels) {
        loaded?.let { WallpaperState(it, settings.dim / 100f, settings.panels / 100f) }
    }
    CompositionLocalProvider(LocalWallpaper provides state, content = content)
}

/** What a page is painted on: the wallpaper under its veil, or the plain page colour. */
@Composable
internal fun rememberPageBackdrop(): DrawScope.() -> Unit {
    val state = LocalWallpaper.current
    val scheme = MaterialTheme.colorScheme
    val window = LocalWindowInfo.current.containerSize
    return remember(scheme, state, window) {
        if (state == null) {
            { drawRect(scheme.background) }
        } else {
            // The dimming and the page in one colour, so that the picture is painted in a single pass.
            val page = scheme.background.copy(alpha = legiblePanelAlpha(scheme, state.wallpaper, state.dim, state.panels))
            val veil = ColorFilter.tint(page.compositeOver(scheme.surfaceContainerLowest.copy(alpha = state.dim)), BlendMode.SrcAtop)
            val draw: DrawScope.() -> Unit = {
                // As tall as the window even when the keyboard shortens the page: the picture must not jump.
                drawWallpaper(state.wallpaper.image, Offset.Zero, Size(size.width, maxOf(size.height, window.height.toFloat())), veil, FilterQuality.Low)
            }
            draw
        }
    }
}

/**
 * One page of the app, wearing the wallpaper.
 *
 * Each page carries its own copy of the picture instead of being see-through: two of them overlap while one slides
 * over the other, and the one behind must not show. It is the same bitmap drawn twice, only during that slide.
 *
 * The page colour then lets it through, which is all the screens need: they already paint `background`. What floats
 * above a page (sheets, menus, cards) uses the other surfaces and stays solid.
 *
 * The structure is the same with and without a wallpaper, so turning it on does not recreate the page.
 */
@Composable
fun WallpaperPage(content: @Composable () -> Unit) {
    val state = LocalWallpaper.current
    val scheme = MaterialTheme.colorScheme
    val drawBackdrop = rememberPageBackdrop()
    val backdrop = if (state == null) Modifier else Modifier.clipToBounds().drawBehind(drawBackdrop)
    Box(Modifier.fillMaxSize().then(backdrop), propagateMinConstraints = true) {
        MaterialTheme(
            colorScheme = remember(scheme, state != null) {
                if (state != null) scheme.copy(background = scheme.background.copy(alpha = 0f)) else scheme
            },
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (state != null) scheme.onSurface else LocalContentColor.current,
                content = content,
            )
        }
    }
}

/** The page's colour where it has to hide something, such as the end of a gradient over a cover. */
val ColorScheme.solidBackground: Color get() = background.copy(alpha = 1f)

/** Lets this header melt into the page. Only needed over a wallpaper: a plain page is matched by its colour. */
@Composable
fun Modifier.meltsIntoPage(): Modifier = if (LocalWallpaper.current == null) this else
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0.45f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/**
 * [wanted], raised as far as the text needs to stay readable over the brightest and the darkest parts of the image.
 * A white photo behind a dark theme would otherwise swallow the titles at the low end of the slider.
 */
internal fun legiblePanelAlpha(scheme: ColorScheme, wallpaper: Wallpaper, dim: Float, wanted: Float): Float =
    legiblePanelAlpha(scheme, listOf(wallpaper.darkest, wallpaper.brightest), dim, wanted)

internal fun legiblePanelAlpha(scheme: ColorScheme, extremes: List<Color>, dim: Float, wanted: Float): Float {
    val grounds = extremes.map { scheme.surfaceContainerLowest.copy(alpha = dim).compositeOver(it) }
    var alpha = wanted
    while (alpha < 1f) {
        val page = scheme.background.copy(alpha = alpha)
        val readable = grounds.all {
            val seen = page.compositeOver(it)
            ThemeColors.contrast(scheme.onSurface, seen) >= 4.5f && ThemeColors.contrast(scheme.onSurfaceVariant, seen) >= 3f
        }
        if (readable) return alpha
        alpha += 0.02f
    }
    return 1f
}

/** [image] filling [size] at [topLeft], cropped at the centre. */
internal fun DrawScope.drawWallpaper(
    image: ImageBitmap,
    topLeft: Offset,
    size: Size,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = FilterQuality.Medium,
) {
    if (size.width < 1f || size.height < 1f) return
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val shown = IntSize(
        (size.width / scale).roundToInt().coerceIn(1, image.width),
        (size.height / scale).roundToInt().coerceIn(1, image.height),
    )
    drawImage(
        image,
        srcOffset = IntOffset((image.width - shown.width) / 2, (image.height - shown.height) / 2),
        srcSize = shown,
        dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        colorFilter = colorFilter,
        filterQuality = filterQuality,
    )
}
