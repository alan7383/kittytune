package com.alananasss.kittytune.ui.modifiers

import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.VectorConverter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay

/*
 * What moves all the time while a song plays. Waiting for the display's next frame asks for one, and here each frame
 * paints the whole screen again: sixty or a hundred and twenty times a second, for as long as the song lasts.
 * adapt() has the shared sources use these, which move thirty times a second at most.
 */
private const val CALM_MS = 33L

/** In place of withFrameNanos, for what follows the song. [everyMs] may be longer for what hardly moves. */
internal suspend fun <R> calmFrame(everyMs: Long = CALM_MS, onFrame: (Long) -> R): R { delay(everyMs); return onFrame(System.nanoTime()) }

@Composable
fun rememberInfiniteTransition(label: String = ""): CalmTransition {
    val transition = remember { CalmTransition() }
    LaunchedEffect(transition) { val start = System.nanoTime(); while (true) { delay(CALM_MS); transition.at.longValue = System.nanoTime() - start } }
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
