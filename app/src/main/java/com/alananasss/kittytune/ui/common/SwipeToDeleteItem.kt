package com.alananasss.kittytune.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import com.alananasss.kittytune.ui.design.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SwipeToDeleteItem(
    key: Any? = Unit,
    enabled: Boolean = true,
    onDelete: () -> Unit,
    shape: Shape = RoundedCornerShape(12.dp),
    horizontalPadding: Dp = 0.dp,
    cardColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    clipContent: Boolean = true,
    endZoneIgnoreWidth: Dp = 0.dp,
    showDeleteIcon: Boolean = true,
    content: @Composable () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = rememberAppHaptics()

    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val flingVelocityPx = with(density) { 650.dp.toPx() }
    val minFlingDistancePx = dismissThresholdPx * 0.45f

    val offsetX = remember(key) { Animatable(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) offsetX.snapTo(0f)
    }
    val visibleOffsetX = if (enabled) offsetX.value else 0f
    val progress = (abs(visibleOffsetX) / dismissThresholdPx).coerceIn(0f, 1f)

    val bgColor = com.alananasss.kittytune.ui.theme.animatePaletteColor(
        selected = showDeleteIcon && progress > 0f,
        selectedColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = progress.coerceIn(0.1f, 1f)),
        unselectedColor = Color.Transparent,
        label = "swipe_bg"
    )
    val iconAlpha by animateFloatAsState(
        targetValue = if (showDeleteIcon) progress.coerceIn(0f, 1f) else 0f,
        label = "icon_alpha"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (progress > 0f) (0.75f + 0.35f * progress).coerceIn(0.75f, 1.15f) else 0.75f,
        label = "icon_scale"
    )
    val cardBgColor = com.alananasss.kittytune.ui.theme.animatePaletteColor(
        selected = progress > 0f,
        selectedColor = cardColor,
        unselectedColor = Color.Transparent,
        animationSpec = tween(120),
        label = "swipe_card_bg"
    )

    // Keep the content at the same composition location when a nested reorder handle
    // disables swiping. Replacing the container would dispose the handle mid-drag.
    val pointerModifier = Modifier.pointerInput(key, endZoneIgnoreWidth, enabled) {
        if (!enabled) return@pointerInput
        val touchSlop = viewConfiguration.touchSlop
        val endZoneThresholdPx = if (endZoneIgnoreWidth > 0.dp) endZoneIgnoreWidth.toPx() else 0f

        awaitEachGesture {
            val velocityTracker = VelocityTracker()
            val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)

            if (endZoneThresholdPx > 0f && down.position.x > size.width - endZoneThresholdPx) {
                waitForUpOrCancellation()
                return@awaitEachGesture
            }

            velocityTracker.addPosition(down.uptimeMillis, down.position)

            var isHorizontal: Boolean? = null
            var dragStarted = false
            var thresholdAnnounced = false
            val maxSwipe = size.width.toFloat()

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break

                val totalDeltaX = change.position.x - down.position.x
                val totalDeltaY = change.position.y - down.position.y

                if (isHorizontal == null) {
                    val absTotalX = abs(totalDeltaX)
                    val absTotalY = abs(totalDeltaY)
                    if (absTotalX > touchSlop || absTotalY > touchSlop) {
                        if (absTotalX > absTotalY * 1.5f) {
                            isHorizontal = true
                            dragStarted = true
                            change.consume()
                        } else {
                            isHorizontal = false
                            break
                        }
                    }
                }

                if (isHorizontal == true) {
                    change.consume()
                    dragStarted = true
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val deltaX = change.position.x - change.previousPosition.x
                    val newOffset = (offsetX.value + deltaX).coerceIn(-maxSwipe, maxSwipe)
                    coroutineScope.launch { offsetX.snapTo(newOffset) }

                    val absOffset = abs(newOffset)
                    if (!thresholdAnnounced && absOffset >= dismissThresholdPx) {
                        thresholdAnnounced = true
                        haptics.perform(HapticKind.THRESHOLD)
                    } else if (thresholdAnnounced && absOffset < dismissThresholdPx) {
                        thresholdAnnounced = false
                    }
                }
            }

            if (dragStarted) {
                val velocity = velocityTracker.calculateVelocity().x
                val currentOffset = offsetX.value
                val dismissRight = currentOffset >= dismissThresholdPx || (velocity > flingVelocityPx && currentOffset >= minFlingDistancePx)
                val dismissLeft = currentOffset <= -dismissThresholdPx || (velocity < -flingVelocityPx && currentOffset <= -minFlingDistancePx)

                coroutineScope.launch {
                    if (dismissRight) {
                        haptics.perform(HapticKind.CONFIRM)
                        offsetX.animateTo(size.width.toFloat(), animationSpec = tween(180))
                        onDelete()
                    } else if (dismissLeft) {
                        haptics.perform(HapticKind.CONFIRM)
                        offsetX.animateTo(-size.width.toFloat(), animationSpec = tween(180))
                        onDelete()
                    } else {
                        offsetX.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    }
                }
            } else if (offsetX.value != 0f) {
                coroutineScope.launch { offsetX.animateTo(0f) }
            }
        }
    }

    val isSwipingLeft = visibleOffsetX < 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(pointerModifier)
            .padding(horizontal = horizontalPadding)
            .then(if (clipContent) Modifier.clip(shape) else Modifier)
    ) {
        if (showDeleteIcon && progress > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(bgColor)
                    .padding(
                        start = if (!isSwipingLeft) 20.dp else 0.dp,
                        end = if (isSwipingLeft) 20.dp else 0.dp
                    ),
                contentAlignment = if (isSwipingLeft) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error.copy(alpha = iconAlpha),
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }
        }

        val itemAlpha = if (!showDeleteIcon && progress > 0f) {
            (1f - (abs(visibleOffsetX) / (dismissThresholdPx * 1.8f))).coerceIn(0f, 1f)
        } else {
            1f
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(visibleOffsetX.roundToInt(), 0) }
                .graphicsLayer { alpha = itemAlpha }
                .then(if (clipContent) Modifier.clip(shape) else Modifier)
                .background(cardBgColor)
        ) {
            content()
        }
    }
}
