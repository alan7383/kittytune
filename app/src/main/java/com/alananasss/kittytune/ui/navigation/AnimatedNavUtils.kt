package com.alananasss.kittytune.ui.navigation

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.alananasss.kittytune.ui.theme.rememberPageBackdrop

/**
 * The device's rounded corners in pixels, clockwise from the top left, `0f` where there is none.
 *
 * `ActionBarLayout.onApplyWindowInsets` caches the four window radii exactly this way (`0f` when
 * `getRoundedCorner()` returns null, and untouched below API 31).
 */
@Composable
private fun rememberScreenCornerRadiiPx(): FloatArray {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    return remember(context, configuration) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val windowManager = context.getSystemService(android.content.Context.WINDOW_SERVICE)
                    as android.view.WindowManager
            val insets = windowManager.currentWindowMetrics.windowInsets
            floatArrayOf(
                (insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0).toFloat(),
                (insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0).toFloat(),
                (insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0).toFloat(),
                (insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0).toFloat()
            )
        } else {
            FloatArray(4)
        }
    }
}

/**
 * How long a screen that leaves stays composed. Longer than every AyuGram animation (the slowest,
 * the gesture commit, takes 375ms), so that nothing is disposed in the middle of one.
 */
internal const val AYU_BACK_KEEP_ALIVE_MS = 450

/**
 * The same for a screen dismissed by a gesture. Navigation has already played this transition up to
 * the gesture's progress when the finger lifts, so only the rest of it is left for the commit.
 */
private const val AYU_GESTURE_KEEP_ALIVE_MS = 900

/**
 * Keeps a leaving destination composed until its animation is over.
 *
 * `AnimatedContent` disposes a destination as soon as nothing in its transition is running, and the
 * `fadeOut(targetAlpha = 1f)` of the `NavHost` does not count: it has nothing to animate. Without
 * this the closing screen vanishes on the first frame instead of sliding away.
 */
@Composable
private fun AnimatedVisibilityScope.KeepAliveWhileLeaving(backState: AyuBackState) {
    transition.animateFloat(
        transitionSpec = {
            val gesture = backState.phase == AyuBackPhase.Gesture
            tween(if (gesture) AYU_GESTURE_KEEP_ALIVE_MS else AYU_BACK_KEEP_ALIVE_MS, easing = LinearEasing)
        },
        label = "ayuKeepAlive"
    ) { state -> if (state == EnterExitState.PostExit) 1f else 0f }
}

/**
 * Wraps a destination with the AyuGram open, close and predictive-back animations.
 *
 * This is the Compose counterpart of `ActionBarLayout.dispatchDraw()` + `drawChild()`, which paint,
 * from back to front: the page colour over the whole layout, the screen underneath, the scrim over
 * the whole layout, then the screen on top. Each screen is translated, scaled and clipped on its
 * own; the page colour and the scrim never move. Here the screen that stays in the back stack brings
 * both the page colour and the scrim on a close, outside the layer that moves the screen, so they
 * do not depend on how long the dismissed one remains composed.
 *
 * The animation is only read while drawing. A frame therefore never recomposes the destination, and
 * a screen that was just added is already at its starting position the first time it is drawn: the
 * navigation is absorbed by a `SideEffect`, too late for anything read during that composition.
 *
 * The composable structure never changes either, so `content` keeps its state through a gesture.
 */
@Composable
fun AnimatedVisibilityScope.ClippedScreen(
    entryId: String,
    content: @Composable () -> Unit
) {
    val cornerRadii = rememberScreenCornerRadiiPx()
    // `getPredictiveBackStartCornerRadius()`
    val maxCornerRadius = cornerRadii.max()
    // `Theme.isCurrentThemeDark()`: the *effective* theme, not the system one — KittyTune can force
    // light/dark through `AppThemeMode`, and `isSystemInDarkTheme()` would then pick the wrong
    // scrim strength (0.2 instead of 0.8).
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val backState = LocalAyuBackState.current
    val drawBackdrop = rememberPageBackdrop()

    KeepAliveWhileLeaving(backState)

    DisposableEffect(backState, entryId) {
        onDispose {
            backState.onEntryDisposed(entryId)
        }
    }

    fun currentFrame(): AyuScreenFrame =
        backState.frame(backState.roleFor(entryId), isDark, entryId, backState.isOnStack(entryId))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { backState.updateSize(it.width, it.height, maxCornerRadius) }
            .drawWithContent {
                if (backState.drawsBackdrop(entryId)) drawBackdrop()
                // Either way this lands between the two screens.
                val below = backState.scrimBelow(entryId, isDark)
                if (below > 0f) drawRect(Color.Black, alpha = below)
                drawContent()
                val above = backState.scrimAbove(entryId, isDark)
                if (above > 0f) drawRect(Color.Black, alpha = above)
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val frame = currentFrame()
                    // An invisible screen still sits on top: out of the way, it lets touches through.
                    translationX = if (frame.alpha > 0f) frame.translationX else size.width * 2f
                    translationY = frame.translationY
                    scaleX = frame.scale
                    scaleY = frame.scale
                    transformOrigin = if (frame.centerPivot) {
                        TransformOrigin.Center
                    } else {
                        TransformOrigin(0f, 0f)
                    }
                    alpha = frame.alpha
                    clip = frame.cornerRadius > 0f
                    shape = when {
                        frame.cornerRadius <= 0f -> RectangleShape
                        // The springs keep each corner of the device; a gesture rounds all four alike.
                        frame.centerPivot -> ScreenShape(
                            FloatArray(4) { frame.cornerRadius * cornerRadii[it] / maxCornerRadius }
                        )
                        else -> ScreenShape(FloatArray(4) { frame.cornerRadius })
                    }
                }
        ) {
            com.alananasss.kittytune.ui.theme.WallpaperPage(content)
        }
    }
}

/**
 * Pixel-exact rounded clip, radii clockwise from the top left. Going through `Dp` would quantise
 * them, and AyuGram divides the radius by the scale for a reason.
 */
private class ScreenShape(private val radii: FloatArray) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(
            RoundRect(
                Rect(0f, 0f, size.width, size.height),
                topLeft = CornerRadius(radii[0]),
                topRight = CornerRadius(radii[1]),
                bottomRight = CornerRadius(radii[2]),
                bottomLeft = CornerRadius(radii[3])
            )
        )
}

fun NavGraphBuilder.clippedComposable(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedVisibilityScope.(NavBackStackEntry) -> Unit
) {
    composable(route, arguments) { entry ->
        ClippedScreen(entry.id) {
            content(entry)
        }
    }
}
