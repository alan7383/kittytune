package com.alananasss.kittytune.audio.automix

import kotlin.math.abs
import kotlin.math.tanh

private const val KNEE = 30_000f
private const val ROOM = 32_767f - KNEE

internal fun softClipPcm16(x: Float): Short {
    if (!x.isFinite()) return 0
    val a = abs(x)
    if (a <= KNEE) return x.toInt().toShort()
    val shaped = KNEE + ROOM * tanh((a - KNEE) / ROOM)
    return (if (x >= 0f) shaped else -shaped).toInt().coerceIn(-32768, 32767).toShort()
}
