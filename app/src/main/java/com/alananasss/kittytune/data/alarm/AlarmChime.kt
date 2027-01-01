package com.alananasss.kittytune.data.alarm

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * The built-in alarm sound, computed rather than shipped: it is what rings when the music cannot (no network,
 * a song that was taken down), so it depends on nothing. Same on Android and on the desktop.
 */
object AlarmChime {
    const val SAMPLE_RATE = 44_100
    const val LOOP_MS = 4_800

    // A rising major ninth arpeggio, then its answer an octave of rest later.
    private val notes = listOf(
        0 to 523.25, 220 to 659.26, 440 to 783.99, 660 to 987.77, 880 to 1174.66,
        2_000 to 783.99, 2_220 to 987.77, 2_440 to 1174.66, 2_660 to 1318.51,
    )

    /** One loop, 16-bit mono. The end is silent, so it repeats without a click. */
    val pcm: ShortArray by lazy {
        val out = FloatArray(SAMPLE_RATE * LOOP_MS / 1000)
        for ((startMs, frequency) in notes) {
            val start = SAMPLE_RATE * startMs / 1000
            for (i in start until out.size) {
                val t = (i - start) / SAMPLE_RATE.toDouble()
                val attack = min(1.0, t / 0.006)
                val phase = 2 * PI * frequency * t
                // A struck bar: the overtones die first.
                val tone = sin(phase) * exp(-2.6 * t) + 0.35 * sin(2 * phase) * exp(-4.5 * t) + 0.18 * sin(3.98 * phase) * exp(-9 * t)
                out[i] += (attack * tone).toFloat()
            }
        }
        val fade = SAMPLE_RATE / 5
        for (i in 0 until fade) out[out.size - 1 - i] *= i / fade.toFloat()
        val peak = out.maxOf { kotlin.math.abs(it) }
        ShortArray(out.size) { (out[it] / peak * 0.85f * Short.MAX_VALUE).toInt().toShort() }
    }
}
