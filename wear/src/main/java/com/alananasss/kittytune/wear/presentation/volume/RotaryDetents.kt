package com.alananasss.kittytune.wear.presentation.volume

import androidx.compose.foundation.focusable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import kotlin.math.abs
import kotlin.math.sign

/** Watches whose bezel clicks from notch to notch, instead of a crown that turns smoothly. */
private const val FEATURE_NOTCHED = "android.hardware.rotaryencoder.lowres"

/** How far a smooth crown turns, in scrolled pixels, for one step. */
private const val STEP_PX = 48f

/**
 * Gives the crown to this screen while it is the one in front. [onSteps] gets whole steps, positive when the crown
 * turns the way that scrolls down.
 *
 * The crown's events go to the focused node and then up through what wraps it, never down: the listener has to come
 * before the focus target, or it hears nothing.
 */
fun Modifier.rotaryDetents(onSteps: (Int) -> Unit): Modifier = composed {
    val notched = LocalContext.current.let { context -> remember(context) { context.packageManager.hasSystemFeature(FEATURE_NOTCHED) } }
    val currentOnSteps by rememberUpdatedState(onSteps)
    var turned by remember { mutableFloatStateOf(0f) }
    this
        .onRotaryScrollEvent { event ->
            val (steps, rest) = detents(turned, event.verticalScrollPixels, notched)
            turned = rest
            if (steps != 0) currentOnSteps(steps)
            true
        }
        .requestFocusOnHierarchyActive()
        .focusable()
}

/** The whole steps in [turned] plus [delta], and what is left towards the next one. */
internal fun detents(turned: Float, delta: Float, notched: Boolean): Pair<Int, Float> {
    // Some drivers send a broken value now and then: it must not stay in the sum.
    if (!delta.isFinite() || delta == 0f) return 0 to turned
    if (notched) return sign(delta).toInt() to 0f
    // Turning back answers at once rather than undoing the way travelled first.
    val sum = if (turned != 0f && sign(turned) != sign(delta)) delta else turned + delta
    val steps = (sum / STEP_PX).toInt()
    return steps to if (abs(sum) < STEP_PX) sum else sum - steps * STEP_PX
}
