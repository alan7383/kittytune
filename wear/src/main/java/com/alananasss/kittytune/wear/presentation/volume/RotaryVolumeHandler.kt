package com.alananasss.kittytune.wear.presentation.volume

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** Turns the volume with the crown, from one multiple of [VolumeSanitizer.DEFAULT_STEP] to the next, a tick each. */
fun Modifier.rotaryVolumeControl(currentVolume: Float, onVolumeChange: (Float) -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val currentOnVolumeChange by rememberUpdatedState(onVolumeChange)
    // Turns come faster than the screen redraws: each one starts from where the last one left the volume.
    val latest = remember(currentVolume) { floatArrayOf(currentVolume) }
    rotaryDetents { steps ->
        val before = VolumeSanitizer.sanitize(latest[0])
        val after = VolumeSanitizer.turn(before, steps)
        if (after != before) {
            latest[0] = after
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            currentOnVolumeChange(after)
        }
    }
}
