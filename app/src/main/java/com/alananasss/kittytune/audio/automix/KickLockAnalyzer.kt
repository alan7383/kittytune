package com.alananasss.kittytune.audio.automix

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object KickLockAnalyzer {

    const val BINS = 256
    const val LIMIT_BINS = BINS / 8
    const val MIN_MATCH = 0.5
    const val MIN_GAIN = 0.2

    private const val HOP_MS = 2.5
    private const val BAND_LO_HZ = 35.0
    private const val BAND_HI_HZ = 140.0
    private const val ENV_TC_SEC = 0.010
    private const val RISE_HOPS = 4
    private const val MIN_POPULATED_BINS = 32

    class KickProfile internal constructor(
        val centred: DoubleArray,
    ) {
        val energy: Double get() = centred.sumOf { it * it }
    }

    class Accumulator {
        private val sums = DoubleArray(BINS)
        private val counts = IntArray(BINS)

        fun add(samples: FloatArray, sampleRate: Int, windowStartMs: Long, beatAnchorMs: Long, periodMs: Double) {
            if (periodMs <= 0.0 || samples.size < 1024) return
            val rate = if (sampleRate > 0) sampleRate else 44100
            val step = max(1, Math.round(HOP_MS / 1000.0 * rate).toInt())

            val alphaHi = 1.0 - exp(-2.0 * Math.PI * BAND_HI_HZ / rate)
            val alphaLo = 1.0 - exp(-2.0 * Math.PI * BAND_LO_HZ / rate)
            val alphaEnv = 1.0 - exp(-1.0 / (ENV_TC_SEC * rate))

            var hiA = 0.0; var hiB = 0.0
            var loA = 0.0; var loB = 0.0
            var level = 0.0
            val levels = ArrayList<Double>(samples.size / step + 2)
            var sinceLastSample = 0
            for (sample in samples) {
                hiA += alphaHi * (sample - hiA)
                hiB += alphaHi * (hiA - hiB)
                loA += alphaLo * (sample - loA)
                loB += alphaLo * (loA - loB)
                val band = hiB - loB
                level += alphaEnv * (band * band - level)
                if (++sinceLastSample >= step) {
                    sinceLastSample = 0
                    levels.add(ln(1.0 + level * 1e4))
                }
            }

            val actualHopMs = step * 1000.0 / rate
            for (i in RISE_HOPS until levels.size) {
                val onset = max(0.0, levels[i] - levels[i - RISE_HOPS])
                val timeMs = windowStartMs + i * actualHopMs
                val phase = (timeMs - beatAnchorMs) / periodMs
                if (phase < 0.0) continue
                val frac = phase - floor(phase)
                val bin = min(BINS - 1, (frac * BINS).toInt())
                sums[bin] += onset
                counts[bin]++
            }
        }

        fun build(): KickProfile? {
            val populated = ArrayList<Int>(BINS)
            for (b in 0 until BINS) {
                if (counts[b] > 0) populated.add(b)
            }
            if (populated.size < MIN_POPULATED_BINS) return null
            val means = DoubleArray(BINS)
            for (b in populated) {
                means[b] = sums[b] / counts[b]
            }
            if (populated.size < BINS) {
                for (i in populated.indices) {
                    val b0 = populated[i]
                    val b1 = populated[(i + 1) % populated.size]
                    val span = (b1 - b0 + BINS) % BINS
                    if (span > 1) {
                        val v0 = means[b0]
                        val v1 = means[b1]
                        for (d in 1 until span) {
                            means[(b0 + d) % BINS] = v0 + (v1 - v0) * (d.toDouble() / span)
                        }
                    }
                }
            }
            val mean = means.average()
            val peak = means.max()
            if (mean <= 0.0 || peak <= 2.0 * mean) return null
            return KickProfile(DoubleArray(BINS) { means[it] - mean })
        }
    }

    fun lockShiftSourceMs(outgoing: KickProfile, incoming: KickProfile, beatWallMs: Double, inRatio: Double): Double? {
        if (beatWallMs <= 0.0 || inRatio <= 0.0) return null
        val norm = sqrt(outgoing.energy * incoming.energy)
        if (norm <= 0.0) return null

        fun score(shift: Int): Double {
            var sum = 0.0
            for (bin in 0 until BINS) {
                val other = ((bin + shift) % BINS + BINS) % BINS
                sum += outgoing.centred[bin] * incoming.centred[other]
            }
            return sum / norm
        }

        var best = 0
        var bestScore = score(0)
        for (shift in -LIMIT_BINS..LIMIT_BINS) {
            val s = score(shift)
            if (s > bestScore) {
                bestScore = s
                best = shift
            }
        }
        val okay = kotlin.math.abs(best) <= LIMIT_BINS &&
            bestScore >= MIN_MATCH &&
            bestScore - score(0) >= MIN_GAIN
        if (!okay) return null
        return best.toDouble() / BINS * beatWallMs * inRatio
    }
}
