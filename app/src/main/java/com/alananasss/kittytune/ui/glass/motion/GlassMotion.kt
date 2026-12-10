/*
 * Liquid Glass motion primitives.
 *
 * Adapted from the Backdrop catalog (https://github.com/Kyant0/AndroidLiquidGlass, Apache-2.0):
 * InteractiveHighlight, DampedDragAnimation and inspectDragGestures. The press itself is KittyTune's
 * own (see GlassPress.kt): the reference one has no limit and distorts small buttons.
 */
package com.alananasss.kittytune.ui.glass.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.backdrop.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Like a drag detector, but it never consumes the events: the press is observed on the Initial
 * pass so a parent `clickable`, a scroll container or a pager keeps working underneath.
 */
suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)

        onDragStart(down)
        onDrag(initialDown, Offset.Zero)
        val upEvent = drag(
            pointerId = initialDown.id,
            onDrag = { onDrag(it, it.positionChange()) }
        )
        if (upEvent == null) onDragCancel() else onDragEnd(upEvent)
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) return dragEvent else pointer = otherDown.id
        } else if (dragEvent.previousPosition != dragEvent.position) {
            return dragEvent
        }
    }
}

/**
 * The press feedback of a piece of glass: how pressed it is, how far the finger moved from where it
 * landed, and a soft light that follows it.
 *
 * A control with a click of its own drives this from its interaction source (see
 * `rememberGlassHighlight`), which already knows about scrolling containers and about presses taken
 * by a child. A container that groups several controls watches the pointer with [gestureModifier].
 */
class InteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
) {
    private val pressIn = spring(0.8f, 600f, 0.001f)
    private val pressOut = spring(0.65f, 320f, 0.001f)
    private val dragBack = spring(0.75f, 320f, Offset.VisibilityThreshold)

    private val pressAnimation = Animatable(0f, 0.001f)
    private val dragAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var origin by mutableStateOf(Offset.Zero)
    private var held = false

    val pressProgress: Float get() = pressAnimation.value

    /** Finger movement since the press, springing back to zero on release. */
    val offset: Offset get() = dragAnimation.value

    private val shader = if (isRuntimeShaderSupported()) {
        RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}"""
        )
    } else {
        null
    }

    /** Draws the moving light over the glass. Place it inside the glass, before the content. */
    val modifier: Modifier = Modifier.drawWithContent {
        val progress = pressAnimation.value.fastCoerceIn(0f, 1f)
        if (progress > 0f) {
            if (shader != null) {
                drawRect(Color.White.copy(0.06f * progress), blendMode = BlendMode.Plus)
                shader.apply {
                    val light = position(size, origin + dragAnimation.value)
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("color", Color.White.copy(0.12f * progress))
                    setFloatUniform("radius", size.minDimension * 1.5f)
                    setFloatUniform("position", light.x.fastCoerceIn(0f, size.width), light.y.fastCoerceIn(0f, size.height))
                }
                drawRect(ShaderBrush(shader.asComposeShader()), blendMode = BlendMode.Plus)
            } else {
                drawRect(Color.White.copy(0.18f * progress), blendMode = BlendMode.Plus)
            }
        }
        drawContent()
    }

    fun press(at: Offset) {
        held = true
        // Undispatched: the first pressed frame must not mix the new origin with the previous drag.
        animationScope.launch(start = CoroutineStart.UNDISPATCHED) { dragAnimation.snapTo(Offset.Zero) }
        origin = at
        animationScope.launch { pressAnimation.animateTo(1f, pressIn) }
    }

    fun release() {
        if (!held) return
        held = false
        animationScope.launch { dragAnimation.animateTo(Offset.Zero, dragBack) }
        animationScope.launch {
            // A quick tap still shows its press before letting go.
            if (pressAnimation.value < 0.5f) pressAnimation.animateTo(0.7f, pressIn)
            if (!held) pressAnimation.animateTo(0f, pressOut)
        }
    }

    private fun dragTo(position: Offset) {
        if (held) animationScope.launch(start = CoroutineStart.UNDISPATCHED) { dragAnimation.snapTo(position - origin) }
    }

    /** Follows the finger while something else decides when the glass is pressed. */
    val dragModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures { change, _ -> dragTo(change.position) }
    }

    /** Presses and follows the finger on its own, without consuming anything. */
    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures(
            onDragStart = { down -> press(down.position) },
            onDragEnd = { release() },
            onDragCancel = { release() },
        ) { change, _ -> dragTo(change.position) }
    }
}

/**
 * The elastic press of a glass control, as the `layerBlock` of `drawBackdrop`: the backdrop stays
 * put while the glass moves over it. See [glassPressTransform] for its limits.
 */
fun GraphicsLayerScope.applyGlassPress(highlight: InteractiveHighlight, expansion: Dp = 4.dp) {
    val press = glassPressTransform(
        width = size.width,
        height = size.height,
        progress = highlight.pressProgress,
        drag = highlight.offset,
        swellPx = expansion.toPx(),
        maxLeanPx = 4.dp.toPx(),
    )
    scaleX = press.scaleX
    scaleY = press.scaleY
    translationX = press.translationX
    translationY = press.translationY
}

/**
 * A value that follows a drag with a critically damped spring, plus the press, squash and velocity
 * signals that make a glass thumb feel liquid. Drives the toggle, the slider and the tab indicator.
 */
class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val progress: Float
        get() = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).let {
            if (it.isNaN()) 0f else it
        }
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            }
        ) { _, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitFrame()
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        animationScope.launch {
            valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() }
        }
    }

    fun snapToValue(value: Float) {
        animationScope.launch { valueAnimation.snapTo(value.coerceIn(valueRange)) }
    }

    fun animateToValue(value: Float, withPress: Boolean = true) {
        animationScope.launch {
            mutatorMutex.mutate {
                if (withPress) press()
                val targetValue = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                if (withPress) release()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(System.currentTimeMillis(), Offset(value, 0f))
        val range = valueRange.endInclusive - valueRange.start
        val targetVelocity = if (range == 0f) 0f else velocityTracker.calculateVelocity().x / range
        animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
    }
}
