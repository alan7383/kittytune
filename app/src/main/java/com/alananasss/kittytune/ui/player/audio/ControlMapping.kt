package com.alananasss.kittytune.ui.player.audio

import kotlin.math.abs
import kotlin.math.round

internal fun bandTouchGain(y: Float, height: Float, thumb: Float): Float {
    val position = ((y - thumb / 2f) / (height - thumb).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val db = round((12f - position * 24f) * 10f) / 10f
    return if (abs(db) < 0.5f) 0f else db
}

// Keep stored values and preset recall independent of the slider's response.
internal fun driveValue(position: Float, exponent: Int): Float {
    val x = position.coerceIn(0f, 1f)
    return 5f * x * x * (if (exponent == 3) x else 1f)
}

internal fun drivePosition(value: Float, exponent: Int): Float =
    Math.pow((value / 5f).coerceIn(0f, 1f).toDouble(), 1.0 / exponent).toFloat()

// Show the actual discrete DSP setting even when a preset predates the stepped sliders.
internal fun chipBitsPosition(bits: Float) = (10 - (10f - bits * 7f + 0.00001f).toInt()).coerceIn(0, 7) / 7f
internal fun chipRatePosition(rate: Float) = (rate * 13f + 0.00001f).toInt().coerceIn(0, 13) / 13f
