package com.alananasss.kittytune.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Slider as Material3Slider

/**
 * A [androidx.compose.material3.Slider] that behaves at its extremities the way
 * [androidx.compose.material3.VerticalSlider] already does.
 *
 * Material 3 ships two track treatments. The one `Slider` picks by default drops the leftover
 * track stub the moment it gets shorter than its own corner radius, so the last few pixels of
 * travel make the pill pop out of existence instead of closing. The expressive overload —
 * the one `VerticalSlider` defaults to — keeps drawing it and lets the corner radius shrink with
 * it, so the stub squeezes shut and reopens smoothly. Only the second one reads as motion.
 *
 * The difference is a single flag inside the library (`enableCornerShrinking`), reachable only by
 * naming the track explicitly, which is all this wrapper does. Everything else — colours, thumb,
 * sizing, the `Dp.Unspecified` corner size that still means "half the track height" — matches the
 * default so this stays a drop-in replacement: call sites keep their signature and only their
 * import changes.
 *
 * Note that a stepped slider (`steps > 0`) opts itself back out inside the library, since ticks
 * need the track to end on a full corner. That is upstream behaviour, not a limitation here.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    if (com.alananasss.kittytune.ui.glass.glassEnabled(com.alananasss.kittytune.ui.glass.GlassComponent.SLIDERS)) {
        val glassHaptics = rememberAppHaptics()
        val glassBuckets = if (steps > 0) steps + 1 else 20
        var glassLastBucket by remember(steps, valueRange) { mutableIntStateOf(Int.MIN_VALUE) }
        com.alananasss.kittytune.ui.glass.components.GlassSlider(
            value = value,
            onValueChange = { newValue ->
                onValueChange(newValue)
                val span = valueRange.endInclusive - valueRange.start
                val fraction = if (span > 0f) ((newValue - valueRange.start) / span).coerceIn(0f, 1f) else 0f
                val bucket = (fraction * glassBuckets).toInt()
                if (bucket != glassLastBucket) {
                    glassLastBucket = bucket
                    glassHaptics.perform(HapticKind.SLIDER)
                }
            },
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            accentColor = colors.activeTrackColor,
        )
        return
    }
    if (com.alananasss.kittytune.ui.design.miuixEnabled(com.alananasss.kittytune.ui.design.MiuixComponent.SLIDERS)) {
        com.alananasss.kittytune.ui.design.MiuixMaterialSlider(
            value, onValueChange, modifier, enabled, valueRange, steps, onValueChangeFinished, colors.activeTrackColor, colors.inactiveTrackColor
        )
        return
    }
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    state.value = value

    val haptics = rememberAppHaptics()
    // One tick per bucket, never per frame: a drag from 0 to 1 should feel like a detent,
    // not like a motor being hammered. Stepped sliders tick once per step; continuous ones
    // tick at roughly every 5% of travel.
    val bucketCount = if (steps > 0) steps + 1 else 20
    var lastBucket by remember(steps, valueRange) { mutableIntStateOf(Int.MIN_VALUE) }

    Material3Slider(
        state = state,
        modifier = modifier,
        enabled = enabled,
        onValueChange = { newValue ->
            onValueChange(newValue)
            if (enabled) {
                val span = valueRange.endInclusive - valueRange.start
                val fraction = if (span > 0f) {
                    ((newValue - valueRange.start) / span).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val bucket = (fraction * bucketCount).toInt()
                if (bucket != lastBucket) {
                    lastBucket = bucket
                    haptics.perform(HapticKind.SLIDER)
                }
            }
        },
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        interactionSource = interactionSource,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                colors = colors,
                enabled = enabled,
            )
        },
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                trackCornerSize = Dp.Unspecified,
                enabled = enabled,
                colors = colors,
            )
        },
    )
}
