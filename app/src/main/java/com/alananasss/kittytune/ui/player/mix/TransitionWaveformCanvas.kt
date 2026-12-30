package com.alananasss.kittytune.ui.player.mix

import androidx.compose.ui.graphics.Color
import com.alananasss.kittytune.audio.automix.CamelotKey
import kotlin.math.floor

val TransitionVolumeColor = Color(0xFF4EA8DE)
val TransitionEqColor = Color(0xFFF5A623)
val TransitionFilterColor = Color(0xFFD946EF)
val TransitionPlayheadColor = Color(0xFF1DB954)
val TransitionEditorBackground = Color(0xFF121212)
val TransitionEffectsColor = Color(0xFFF2F2F2)
val TransitionLoopColor = Color(0xFFF2994A)

fun camelotWheelColor(code: String?): Color? {
    val key = CamelotKey.parse(code) ?: return null
    return Color(key.badgeColor.toInt())
}

fun Color.needsLightContent(): Boolean =
    (0.299f * red + 0.587f * green + 0.114f * blue) < 0.6f

fun resampleWave(samples: FloatArray, buckets: Int): FloatArray {
    if (buckets <= 0) return FloatArray(0)
    if (samples.isEmpty()) return FloatArray(buckets) { 0f }
    val out = FloatArray(buckets)
    val perBucket = samples.size.toFloat() / buckets
    for (b in 0 until buckets) {
        val from = floor(b * perBucket).toInt()
        val to = floor((b + 1) * perBucket).toInt().coerceAtLeast(from + 1)
        var peak = 0f
        for (i in from until minOf(to, samples.size)) {
            val v = samples[i]
            if (v > peak) peak = v
        }
        out[b] = peak.coerceIn(0f, 1f)
    }
    return out
}
