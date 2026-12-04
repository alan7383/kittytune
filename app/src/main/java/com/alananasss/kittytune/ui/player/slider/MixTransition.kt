package com.alananasss.kittytune.ui.player.slider

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.alananasss.kittytune.audio.automix.AutomixManager
import com.alananasss.kittytune.data.CrossfadePlayback
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.PlaybackTrackKey
import kotlinx.coroutines.isActive
import kotlin.math.exp
import kotlin.math.pow

private const val COUNTDOWN_BEATS = 16
private const val PROGRESS_FOLLOW_SECONDS = 0.07f

@Stable
class MixTransition internal constructor(
    private val trackKey: PlaybackTrackKey?,
    private val playback: State<CrossfadePlayback?>,
    private val beatsLeft: State<Int?>,
    private val countdown: State<Float>,
    private val beatPulse: State<Float>,
) {
    private var smoothed by mutableStateOf<CrossfadePlayback?>(null)

    internal fun follow(fade: CrossfadePlayback, seconds: Float) {
        val previous = smoothed?.takeIf { it.id == fade.id }?.progress ?: fade.progress
        smoothed = fade.copy(progress = lerp(previous, fade.progress, 1f - exp(-seconds / PROGRESS_FOLLOW_SECONDS)))
    }

    internal fun glowIntensity(): Float {
        if (trackKey == null) return 0f
        val fade = playback.value
        if (fade != null) {
            if (fade.incomingTrack != trackKey) return 0f
            val progress = smoothed?.takeIf { it.id == fade.id }?.progress ?: fade.progress
            val rise = (progress / 0.1f).coerceAtMost(1f)
            return rise * (1f - progress).pow(0.6f)
        }
        if (beatsLeft.value == null) return 0f
        val swell = 0.5f + 0.5f * kotlin.math.cos((1f - beatPulse.value) * 2f * Math.PI.toFloat())
        return FastOutSlowInEasing.transform(countdown.value) * (0.88f + 0.12f * swell)
    }
}

@Composable
internal fun rememberMixTransition(trackKey: PlaybackTrackKey?): MixTransition {
    val playback = MusicManager.crossfadePlayback.collectAsState()
    val mixId by remember(trackKey) {
        derivedStateOf { playback.value?.takeIf { trackKey != null && it.incomingTrack == trackKey }?.id }
    }
    val beatsLeft = AutomixManager.mixBeatsLeft.collectAsState()
    val debug by AutomixManager.automixDebugInfo.collectAsState()
    val beats = beatsLeft.value.takeIf { trackKey != null }
    val countdown = animateFloatAsState(
        targetValue = beats?.let { 1f - (it - 1).toFloat() / COUNTDOWN_BEATS }?.coerceIn(0f, 1f) ?: 0f,
        animationSpec = if (beats == null) snap() else tween(400, easing = FastOutSlowInEasing),
        label = "mixCountdown",
    )
    val beatMs = debug?.outBpm?.takeIf { it > 0f }?.let { 60_000f / it }?.toInt()?.coerceIn(250, 1000) ?: 500
    val beatPulse = remember { mutableFloatStateOf(1f) }
    val counting = beats != null
    LaunchedEffect(counting, beatMs) {
        if (!counting) {
            beatPulse.floatValue = 1f
            return@LaunchedEffect
        }
        val startedAt = System.nanoTime()
        while (isActive) {
            withFrameNanos { now ->
                val phase = ((now - startedAt) / 1_000_000L % beatMs).toFloat() / beatMs
                beatPulse.floatValue = 1f - phase
            }
        }
    }
    val mix = remember(trackKey) { MixTransition(trackKey, playback, beatsLeft, countdown, beatPulse) }
    LaunchedEffect(mix, mixId) {
        val id = mixId ?: return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                val fade = playback.value?.takeIf { it.id == id } ?: return@withFrameNanos
                val dt = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = now
                mix.follow(fade, dt)
            }
        }
    }
    return mix
}

/** Lights the part of the seek bar after the playhead during an active countdown or fade. */
fun Modifier.mixGlow(mix: MixTransition, color: Color, shownFraction: () -> Float): Modifier = drawBehind {
    val intensity = mix.glowIntensity()
    if (intensity <= 0.01f) return@drawBehind
    drawMixGlowBand(
        startX = shownFraction().coerceIn(0f, 1f) * size.width,
        endX = size.width,
        centerY = size.height / 2f,
        color = color,
        intensity = intensity
    )
}

fun DrawScope.drawMixGlowBand(startX: Float, endX: Float, centerY: Float, color: Color, intensity: Float) {
    if (endX - startX < 1f) return
    for ((width, alpha) in GLOW_LAYERS) {
        drawLine(
            brush = Brush.horizontalGradient(
                0f to color.copy(alpha = alpha * intensity),
                0.6f to color.copy(alpha = alpha * intensity * 0.45f),
                1f to Color.Transparent,
                startX = startX,
                endX = endX,
            ),
            start = Offset(startX, centerY),
            end = Offset(endX, centerY),
            strokeWidth = width.dp.toPx(),
            cap = StrokeCap.Butt,
        )
    }
}

private val GLOW_LAYERS = listOf(18f to 0.10f, 10f to 0.18f, 4f to 0.42f)
