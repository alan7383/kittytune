package com.alananasss.kittytune.wear.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import com.alananasss.kittytune.wear.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Sizes as shares of the screen width, so that a 41 mm and a 47 mm watch get the same picture. */
object PlaybackControlsDefaults {
    const val SIDE_WIDTH = 0.255f
    const val SIDE_HEIGHT = 0.28f
    const val PLAY_SIZE = 0.345f
    val Spacing: Dp = 3.dp

    /** A pressed button takes this much more room, and its neighbours give it up. */
    const val PRESSED_GROWTH = 1.22f
}

/** The nine-lobed cookie of the phone's play button; no [indent] makes it a circle. */
internal data class CookieShape(val indent: Float, val lobes: Int = 9) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val steps = 120
        for (step in 0..steps) {
            val angle = step * PI * 2 / steps
            val r = 1f - indent + indent * cos(lobes * angle)
            val x = (size.width / 2 * (1 + r * cos(angle))).toFloat()
            val y = (size.height / 2 * (1 + r * sin(angle))).toFloat()
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/** Previous and next as tall pills around the cookie. The three share one width, which moves to the pressed one. */
@Composable
fun PlaybackControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    canSkip: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    screen: Dp,
    modifier: Modifier = Modifier,
) {
    val previous = remember { MutableInteractionSource() }
    val play = remember { MutableInteractionSource() }
    val next = remember { MutableInteractionSource() }
    val sideWidth = screen * PlaybackControlsDefaults.SIDE_WIDTH
    val playSize = screen * PlaybackControlsDefaults.PLAY_SIZE

    Row(
        modifier = modifier
            .width(sideWidth * 2 + playSize + PlaybackControlsDefaults.Spacing * 2)
            .height(playSize),
        horizontalArrangement = Arrangement.spacedBy(PlaybackControlsDefaults.Spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkipButton(
            Icons.Rounded.SkipPrevious, stringResource(R.string.action_previous), canSkip, onPrevious, previous,
            Modifier.weight(sideWidth.value * growth(previous)).height(screen * PlaybackControlsDefaults.SIDE_HEIGHT),
        )
        PlayCookie(
            isPlaying, isLoading, onPlayPause, play,
            Modifier.weight(playSize.value * growth(play)).fillMaxHeight(),
        )
        SkipButton(
            Icons.Rounded.SkipNext, stringResource(R.string.action_next), canSkip, onNext, next,
            Modifier.weight(sideWidth.value * growth(next)).height(screen * PlaybackControlsDefaults.SIDE_HEIGHT),
        )
    }
}

@Composable
private fun growth(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val growth by animateFloatAsState(
        if (pressed) PlaybackControlsDefaults.PRESSED_GROWTH else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "growth"
    )
    return growth
}

@Composable
private fun SkipButton(
    icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit,
    source: MutableInteractionSource, modifier: Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(colors.secondaryContainer.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(source, indication = null, enabled = enabled, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, label, Modifier.fillMaxSize(0.56f),
            tint = colors.onSecondaryContainer.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

@Composable
private fun PlayCookie(
    isPlaying: Boolean, isLoading: Boolean, onClick: () -> Unit,
    source: MutableInteractionSource, modifier: Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val indent by animateFloatAsState(
        if (isPlaying) 0.08f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "cookie"
    )
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(source, indication = null, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        // Only the coloured layer turns; the icon stays upright.
        val turn = if (isPlaying && !LocalReduceMotion.current) cookieTurn() else null
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = turn?.invoke() ?: 0f
                    clip = true
                    shape = CookieShape(indent.coerceAtLeast(0f))
                }
                .background(colors.primary)
        )
        AnimatedContent(
            targetState = if (isLoading) null else isPlaying,
            transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
            contentAlignment = Alignment.Center,
            label = "playPause",
        ) { playing ->
            if (playing == null) {
                CircularProgressIndicator(
                    Modifier.fillMaxSize(0.46f),
                    colors = ProgressIndicatorDefaults.colors(
                        indicatorColor = colors.onPrimary, trackColor = colors.onPrimary.copy(alpha = 0.25f)
                    ),
                )
            } else {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (playing) R.string.action_pause else R.string.action_play),
                    Modifier.fillMaxSize(0.56f),
                    tint = colors.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun cookieTurn(): () -> Float {
    val turn = rememberInfiniteTransition(label = "cookieTurn").animateFloat(
        0f, 360f, infiniteRepeatable(tween(8_000, easing = LinearEasing), RepeatMode.Restart), label = "cookieTurn"
    )
    return { turn.value }
}
