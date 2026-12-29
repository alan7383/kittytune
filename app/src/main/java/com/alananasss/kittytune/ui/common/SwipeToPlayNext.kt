@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.haptics.performAppHaptic
import com.alananasss.kittytune.data.local.TrackSwipeAction
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Provides the user's configured swipe gesture action across all track lists.
 * Defaults to [TrackSwipeAction.REMOVE] to preserve KittyTune's existing behavior.
 */
val LocalTrackSwipeAction = compositionLocalOf { TrackSwipeAction.REMOVE }

/**
 * Dispatches "Play next" (`playerViewModel.insertNext(listOf(track))`) from any track row.
 */
val LocalPlayNextHandler = compositionLocalOf<(Track) -> Unit> { {} }

/**
 * Pure geometry helpers for SoundCloud-style Swipe-to-Play-Next (20% width threshold + rubber-band).
 */
object SwipeToPlayNextMath {
    const val DEFAULT_THRESHOLD_FRACTION = 0.20f

    fun thresholdPx(containerWidthPx: Float, minPx: Float, maxPx: Float): Float {
        if (containerWidthPx <= 0f) return minPx
        return (containerWidthPx * DEFAULT_THRESHOLD_FRACTION).coerceIn(minPx, maxPx)
    }

    fun applyResistance(rawOffsetPx: Float, thresholdPx: Float, maxOffsetPx: Float): Float {
        if (rawOffsetPx <= 0f) return 0f
        if (rawOffsetPx <= thresholdPx) return rawOffsetPx
        val excess = rawOffsetPx - thresholdPx
        return (thresholdPx + excess * 0.40f).coerceAtMost(maxOffsetPx)
    }
}

/**
 * SoundCloud-style rightward swipe gesture ("SwipeToPlayNext") with Material 3 Expressive visuals.
 * Dragging rightward reveals a morphing pill badge and triggers [onPlayNext] on release past threshold
 * without removing the track from the list.
 */
@Composable
fun SwipeToPlayNextItem(
    key: Any,
    enabled: Boolean = true,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    horizontalPadding: Dp = 8.dp,
    startEdgeIgnoreWidth: Dp = 20.dp,
    endEdgeIgnoreWidth: Dp = 56.dp,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier = modifier) {
            content()
        }
        return
    }

    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentOnPlayNext by rememberUpdatedState(onPlayNext)

    val minThresholdPx = with(density) { 64.dp.toPx() }
    val maxThresholdPx = with(density) { 96.dp.toPx() }
    val maxRevealPx = with(density) { 148.dp.toPx() }
    val startEdgeIgnorePx = with(density) { startEdgeIgnoreWidth.toPx() }
    val endEdgeIgnorePx = with(density) { endEdgeIgnoreWidth.toPx() }
    val flingVelocityThresholdPx = with(density) { 650.dp.toPx() }

    var containerWidthPx by remember(key) { mutableIntStateOf(0) }
    val offsetX = remember(key) { Animatable(0f) }

    val thresholdPx = remember(containerWidthPx, minThresholdPx, maxThresholdPx) {
        SwipeToPlayNextMath.thresholdPx(containerWidthPx.toFloat(), minThresholdPx, maxThresholdPx)
    }

    val isArmed = offsetX.value >= thresholdPx
    val revealFraction = (offsetX.value / thresholdPx.coerceAtLeast(1f)).coerceIn(0f, 1.3f)

    val containerColor by animateColorAsState(
        targetValue = if (isArmed) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "swipePlayNextBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isArmed) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "swipePlayNextFg",
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (isArmed) 1.12f else 0.92f + (revealFraction.coerceAtMost(1f) * 0.08f),
        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
        label = "swipePlayNextBadgeScale",
    )

    val foregroundColor by animateColorAsState(
        targetValue = if (offsetX.value > 0.5f) MaterialTheme.colorScheme.background else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "swipePlayNextForegroundBg",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .clip(shape)
            .clipToBounds()
            .height(IntrinsicSize.Min)
            .onSizeChanged { size -> containerWidthPx = size.width }
            .pointerInput(key, thresholdPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    if (startX < startEdgeIgnorePx || (size.width > 0 && startX > size.width - endEdgeIgnorePx)) {
                        return@awaitEachGesture
                    }

                    val velocityTracker = VelocityTracker()
                    var rawCumulativeX = offsetX.value
                    var crossedThreshold = rawCumulativeX >= thresholdPx

                    val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overX ->
                        if (overX > 0f || offsetX.value > 0f) {
                            rawCumulativeX = (offsetX.value + overX).coerceAtLeast(0f)
                            val damped = SwipeToPlayNextMath.applyResistance(rawCumulativeX, thresholdPx, maxRevealPx)
                            scope.launch { offsetX.snapTo(damped) }
                            change.consume()
                        }
                    } ?: return@awaitEachGesture

                    velocityTracker.addPosition(dragStart.uptimeMillis, dragStart.position)

                    val dragSuccess = horizontalDrag(dragStart.id) { change ->
                        val deltaX = change.positionChange().x
                        rawCumulativeX = (rawCumulativeX + deltaX).coerceAtLeast(0f)
                        val damped = SwipeToPlayNextMath.applyResistance(rawCumulativeX, thresholdPx, maxRevealPx)
                        val nowCrossed = damped >= thresholdPx
                        if (nowCrossed != crossedThreshold) {
                            crossedThreshold = nowCrossed
                            view.performAppHaptic(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        scope.launch { offsetX.snapTo(damped) }
                        if (damped > 0f || deltaX != 0f) {
                            change.consume()
                        }
                    }

                    val velocityX = velocityTracker.calculateVelocity().x
                    val currentOffset = offsetX.value
                    val shouldTrigger = dragSuccess && (
                        currentOffset >= thresholdPx ||
                            (velocityX >= flingVelocityThresholdPx && currentOffset >= thresholdPx * 0.45f)
                        )

                    if (shouldTrigger) {
                        val confirmHaptic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            HapticFeedbackConstants.CONFIRM
                        } else {
                            HapticFeedbackConstants.LONG_PRESS
                        }
                        view.performAppHaptic(confirmHaptic)
                        currentOnPlayNext()
                    }

                    scope.launch {
                        offsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.72f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                }
            },
    ) {
        if (offsetX.value > 0.5f) {
            val backgroundAlpha = (revealFraction * 1.15f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(backgroundAlpha)
                    .background(containerColor)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val badgeShape = if (isArmed) MaterialShapes.Cookie9Sided.toShape() else CircleShape
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = badgeScale
                            scaleY = badgeScale
                        }
                        .clip(badgeShape)
                        .background(
                            if (isArmed) MaterialTheme.colorScheme.primary
                            else contentColor.copy(alpha = 0.16f)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(
                        targetState = isArmed,
                        label = "swipePlayNextIcon",
                    ) { armed ->
                        Icon(
                            imageVector = if (armed) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = stringResource(R.string.menu_play_next),
                            tint = if (armed) MaterialTheme.colorScheme.onPrimary else contentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .clip(shape)
                .background(foregroundColor),
        ) {
            content()
        }
    }
}

/**
 * Material 3 Expressive chooser dialog allowing users to switch between KittyTune's default
 * swipe-to-remove behavior and SoundCloud's swipe-to-play-next gesture.
 */
@Composable
fun TrackSwipeActionDialog(
    currentAction: TrackSwipeAction,
    onActionSelected: (TrackSwipeAction) -> Unit,
    onDismissRequest: () -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwipeRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pref_track_swipe_action_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.pref_track_swipe_action_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(18.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TrackSwipeAction.entries.forEach { option ->
                        val selected = option == currentAction
                        val icon = when (option) {
                            TrackSwipeAction.REMOVE -> Icons.Rounded.DeleteSweep
                            TrackSwipeAction.PLAY_NEXT -> Icons.AutoMirrored.Rounded.PlaylistPlay
                        }
                        val bgColor = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                        val contentColor = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = bgColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            width = 1.5.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(20.dp),
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(
                                    onClick = hapticAction(HapticKind.UI) {
                                        onActionSelected(option)
                                        onDismissRequest()
                                    }
                                ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            else MaterialTheme.colorScheme.surfaceContainerHighest
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                Spacer(Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(option.titleRes),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = contentColor,
                                        )
                                        if (option == TrackSwipeAction.REMOVE) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                } else {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                },
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.track_swipe_default_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSecondaryContainer
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = stringResource(option.descRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }

                                Spacer(Modifier.width(10.dp))

                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else Color.Transparent
                                        )
                                        .then(
                                            if (!selected) {
                                                Modifier.border(
                                                    width = 2.dp,
                                                    color = MaterialTheme.colorScheme.outline,
                                                    shape = CircleShape,
                                                )
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = hapticAction(HapticKind.LIGHT, onDismissRequest),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.btn_close))
                    }
                }
            }
        }
    }
}
