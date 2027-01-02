package com.alananasss.kittytune.ui.modifiers

import android.app.ActivityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.VectorConverter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * What moves all the time while a song plays. Waiting for the display's next frame asks for one, and here each frame
 * paints the whole screen again: sixty or a hundred and twenty times a second, for as long as the song lasts.
 * adapt() has the shared sources use these, which move thirty times a second at most.
 */
internal const val CALM_MS = 33L

/** In place of withFrameNanos, for what follows the song. [everyMs] may be longer for what hardly moves. */
internal suspend fun <R> calmFrame(everyMs: Long = CALM_MS, onFrame: (Long) -> R): R { delay(everyMs); onScreen(); return onFrame(System.nanoTime()) }

/** Waits for the app to be on screen: a frame never comes while it is not, and neither may what stands in for one. */
internal suspend fun onScreen() { if (!ActivityManager.foreground) ActivityManager.onScreen.first { it } }

/** The same in milliseconds, in place of withFrameMillis. */
internal suspend fun <R> calmMillis(onFrame: (Long) -> R): R = calmFrame { onFrame(it / 1_000_000) }

/** The line under the small player grows by a few dots a second: it takes four steps for them. A jump still glides. */
internal suspend fun followSong(progress: Animatable<Float, AnimationVector1D>, target: Float, jump: AnimationSpec<Float>) {
    onScreen()
    val from = progress.value
    if (abs(target - from) > 0.05f) { progress.animateTo(target, jump); return }
    for (step in 1..2) { progress.snapTo(from + (target - from) * step / 2); delay(240) }
}

/** An even slide over [durationMs]. */
internal suspend fun glide(value: Animatable<Float, AnimationVector1D>, target: Float, durationMs: Int) {
    val from = value.value; val start = System.nanoTime()
    do { val done = calmFrame { ((it - start) / 1e6f / durationMs.coerceAtLeast(1)).coerceAtMost(1f) }; value.snapTo(from + (target - from) * done) } while (done < 1f)
}

/** What moves across the cover along with the song. */
@Composable
internal fun followingSong(target: Float, now: Boolean): State<Float> {
    val shown = remember { Animatable(target) }
    LaunchedEffect(target, now) { if (now) shown.snapTo(target) else followSong(shown, target, tween(1000)) }
    return shown.asState()
}

/** [everyMs]: longer for what is small, as the whole screen is painted for it all the same. */
@Composable
fun rememberInfiniteTransition(label: String = "", everyMs: Long = CALM_MS): CalmTransition {
    val transition = remember { CalmTransition() }
    LaunchedEffect(transition, everyMs) { val start = System.nanoTime() - transition.at.longValue; while (true) { delay(everyMs); onScreen(); transition.at.longValue = System.nanoTime() - start } }
    return transition
}

/** Compose's InfiniteTransition at a calmer pace. */
class CalmTransition internal constructor() {
    internal val at = mutableLongStateOf(0L)

    @Composable
    fun animateFloat(initialValue: Float, targetValue: Float, animationSpec: InfiniteRepeatableSpec<Float>, label: String = ""): State<Float> = animate(initialValue, targetValue, animationSpec, Float.VectorConverter)
    @Composable
    fun animateDp(initialValue: Dp, targetValue: Dp, animationSpec: InfiniteRepeatableSpec<Dp>, label: String = ""): State<Dp> = animate(initialValue, targetValue, animationSpec, Dp.VectorConverter)
    @Composable
    fun animateColor(initialValue: Color, targetValue: Color, animationSpec: InfiniteRepeatableSpec<Color>, label: String = ""): State<Color> = animate(initialValue, targetValue, animationSpec, remember(targetValue.colorSpace) { Color.VectorConverter(targetValue.colorSpace) })

    @Composable
    private fun <T> animate(from: T, to: T, spec: InfiniteRepeatableSpec<T>, converter: TwoWayConverter<T, *>): State<T> = remember(from, to) {
        @Suppress("UNCHECKED_CAST")
        val animation = TargetBasedAnimation(spec, converter as TwoWayConverter<T, androidx.compose.animation.core.AnimationVector>, from, to)
        derivedStateOf { animation.getValueFromNanos(at.longValue) }
    }
}
