package com.alananasss.kittytune.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import com.alananasss.kittytune.utils.PhoneHeat
import kotlin.math.abs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

/*
 * What lasts as long as a song. An animation that never ends asks for every frame the display can show, up to 120 a
 * second, and a blurred background is blurred again for each of them. What takes half a minute to turn looks the same
 * with thirty. The next frame is still waited for after each rest: none comes while the app is off screen.
 */
internal const val SLOW_FRAME_MS = 30L
internal const val PAUSED_FRAME_MS = 150L
private const val HEAT_CHECK_MS = 5_000L

/** Goes evenly from 0 to 1 in [durationMs], over and over. For turns and drifts of many seconds. */
@Composable
internal fun rememberSlowCycle(durationMs: Int): State<Float> {
    val cycle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(durationMs) {
        // Animations switched off in the system's settings stay off.
        if ((currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f) == 0f) return@LaunchedEffect
        var start = withFrameNanos { it } - (cycle.floatValue * durationMs * 1_000_000f).toLong()
        while (true) {
            delay(SLOW_FRAME_MS)
            if (PhoneHeat.shouldRest) {
                val stoppedAt = System.nanoTime()
                while (PhoneHeat.shouldRest) delay(HEAT_CHECK_MS)
                start += System.nanoTime() - stoppedAt
            }
            withFrameNanos { cycle.floatValue = slowCycleAt(it - start, durationMs) }
        }
    }
    return cycle
}

internal fun slowCycleAt(elapsedNanos: Long, durationMs: Int): Float {
    val length = durationMs.coerceAtLeast(1) * 1_000_000L
    return (elapsedNanos.mod(length).toDouble() / length).toFloat().coerceIn(0f, 1f)
}

/**
 * How long a progress bar may rest before its next frame. Across a whole song it advances by a fraction of a pixel in
 * that time; in a short clip it runs, and under a finger it follows, so neither rests.
 */
internal fun progressRestMs(playing: Boolean, dragging: Boolean, durationMs: Float): Long = when {
    dragging -> 0L
    !playing -> PAUSED_FRAME_MS
    durationMs < 60_000f -> 0L
    else -> SLOW_FRAME_MS
}

/** The frame after that rest. */
internal suspend fun <R> progressFrame(playing: Boolean, dragging: Boolean, durationMs: Float, onFrame: (Long) -> R): R {
    val rest = progressRestMs(playing, dragging, durationMs)
    if (rest > 0) delay(rest)
    return withFrameMillis(onFrame)
}

/**
 * Brings a line to where the song is. It grows by a pixel or two between two looks at the song, in two steps: gliding
 * there kept the whole screen at the display's full rate on every page, for as long as music played. A jump glides.
 */
internal suspend fun followSong(progress: Animatable<Float, AnimationVector1D>, target: Float) {
    val from = progress.value
    if (abs(target - from) > SONG_JUMP) {
        progress.animateTo(target, tween(150))
        return
    }
    for (step in 1..SONG_STEPS) {
        withFrameNanos { }
        progress.snapTo(songStep(from, target, step))
        if (step < SONG_STEPS) delay(SONG_STEP_MS)
    }
}

internal fun songStep(from: Float, target: Float, step: Int): Float = from + (target - from) * step / SONG_STEPS

/** The same for what is read as a state. */
@Composable
internal fun followingSong(target: Float, now: Boolean): State<Float> {
    val shown = remember { Animatable(target) }
    LaunchedEffect(target, now) { if (now) shown.snapTo(target) else followSong(shown, target) }
    return shown.asState()
}

private const val SONG_JUMP = 0.05f
private const val SONG_STEPS = 2
private const val SONG_STEP_MS = 230L
