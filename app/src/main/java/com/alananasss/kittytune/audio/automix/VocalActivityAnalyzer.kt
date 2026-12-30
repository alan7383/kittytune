package com.alananasss.kittytune.audio.automix

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object VocalActivityAnalyzer {

    const val CURVE_HZ = 10f
    const val CURVE_STEP_MS = 100.0
    private const val FFT_SIZE = 1024
    private const val HOP_SIZE = 512

    private const val VOCAL_LO_HZ = 220f
    private const val VOCAL_HI_HZ = 2000f
    private const val VOCAL_TAIL_HI_HZ = 4000f
    private const val TOTAL_LO_HZ = 20f
    private const val TOTAL_HI_HZ = 8000f

    private const val RATIO_FLOOR = 0.14f
    private const val RATIO_CEIL = 0.42f
    const val ACTIVE_THRESHOLD = 0.62f

    class VocalSegment(val startMs: Long, val values: FloatArray, val stepMs: Double = CURVE_STEP_MS)

    fun analyze(samples: FloatArray, sampleRate: Int, startMs: Long): VocalSegment? {
        if (samples.size < FFT_SIZE * 4) return null
        val rate = if (sampleRate > 0) sampleRate else 44100
        val binHz = rate.toFloat() / FFT_SIZE
        val bins = FFT_SIZE / 2

        fun binOf(hz: Float) = (hz / binHz).toInt().coerceIn(0, bins - 1)
        val vocalLo = binOf(VOCAL_LO_HZ)
        val vocalHi = binOf(VOCAL_HI_HZ)
        val tailLo = vocalHi + 1
        val tailHi = binOf(VOCAL_TAIL_HI_HZ)
        val totalLo = binOf(TOTAL_LO_HZ)
        val totalHi = binOf(TOTAL_HI_HZ)

        val window = FloatArray(FFT_SIZE) { 0.5f - 0.5f * cos(2.0 * Math.PI * it / FFT_SIZE).toFloat() }
        val numFrames = max(0, (samples.size - FFT_SIZE) / HOP_SIZE)
        if (numFrames < 8) return null
        val frameRate = rate.toFloat() / HOP_SIZE

        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        val ratio = FloatArray(numFrames)
        for (frame in 0 until numFrames) {
            val offset = frame * HOP_SIZE
            for (i in 0 until FFT_SIZE) {
                re[i] = samples[offset + i] * window[i]
                im[i] = 0f
            }
            BeatAnalyzer.fft(re, im)
            var vocal = 1e-9f
            var tail = 0f
            var total = 1e-9f
            for (b in 0 until bins) {
                val mag = sqrt(re[b] * re[b] + im[b] * im[b])
                if (b in vocalLo..vocalHi) vocal += mag
                if (b in tailLo..tailHi) tail += mag
                if (b in totalLo..totalHi) total += mag
            }
            ratio[frame] = (vocal + 0.5f * tail) / total
        }

        val smoothFrames = max(1, (0.4f * frameRate).toInt())
        val totalDurationMs = numFrames.toDouble() * HOP_SIZE * 1000.0 / rate
        val curveLen = (totalDurationMs / CURVE_STEP_MS).toInt()
        if (curveLen < 2) return null
        val curve = FloatArray(curveLen)
        for (c in 0 until curveLen) {
            val centre = ((c * CURVE_STEP_MS / 1000.0) * frameRate).toInt().coerceIn(0, numFrames - 1)
            val lo = max(0, centre - smoothFrames / 2)
            val hi = min(numFrames - 1, centre + smoothFrames / 2)
            var sum = 0f
            for (f in lo..hi) sum += ratio[f]
            curve[c] = smoothstep(sum / (hi - lo + 1))
        }
        return VocalSegment(startMs = startMs, values = curve, stepMs = CURVE_STEP_MS)
    }

    fun evidenceFor(
        outSegments: List<VocalSegment>,
        inSegments: List<VocalSegment>,
        outStartMs: Long,
        inStartMs: Long,
        overlapMs: Long,
        inTempoRatio: Float,
        targetBpm: Float,
        outTrackEndMs: Long,
    ): VocalEvidence? {
        if (overlapMs <= 0L) return null
        val stepMs = CURVE_STEP_MS
        val samples = (overlapMs / stepMs).toInt() + 1
        var known = 0
        var outMeasured = 0
        var inMeasured = 0
        var outTotal = 0f
        var inTotal = 0f
        var simultaneousTotal = 0f
        var active = 0
        var currentRun = 0
        var longestRunSteps = 0
        for (i in 0 until samples) {
            val t = min(overlapMs.toDouble(), i * stepMs.toDouble())
            val outVal = valueAt(outSegments, outStartMs + t)
            val inVal = valueAt(inSegments, inStartMs + t * inTempoRatio)
            if (outVal != null) {
                outMeasured++
                outTotal += outVal
            }
            if (inVal != null) {
                inMeasured++
                inTotal += inVal
            }
            if (outVal == null || inVal == null) {
                currentRun = 0
                continue
            }
            known++
            simultaneousTotal += min(outVal, inVal)
            if (outVal >= ACTIVE_THRESHOLD && inVal >= ACTIVE_THRESHOLD) {
                active++
                currentRun++
                longestRunSteps = max(longestRunSteps, currentRun)
            } else {
                currentRun = 0
            }
        }
        if (known == 0 && outMeasured == 0 && inMeasured == 0) return null
        val longestRunSeconds = min(overlapMs / 1000.0, longestRunSteps * stepMs / 1000.0)
        val beatsPerSecond = targetBpm / 60f
        val singsOut = singsOut(outSegments, targetBpm, outTrackEndMs)
        return VocalEvidence(
            outgoing = if (outMeasured > 0) outTotal / outMeasured else null,
            incoming = if (inMeasured > 0) inTotal / inMeasured else null,
            simultaneousMean = if (known > 0) simultaneousTotal / known else null,
            longestRunBeats = (longestRunSeconds * beatsPerSecond).toInt(),
            activeFraction = if (known > 0) active.toFloat() / known else null,
            coverage = known.toFloat() / samples,
            outgoingSingsOut = singsOut,
        )
    }

    private fun singsOut(outSegments: List<VocalSegment>, targetBpm: Float, outTrackEndMs: Long): Boolean {
        if (outSegments.isEmpty() || targetBpm <= 0f) return false
        val windowMs = 8f * 60_000f / targetBpm
        var measured = 0
        var total = 0f
        var t = outTrackEndMs - windowMs.toLong()
        while (t < outTrackEndMs) {
            valueAt(outSegments, t.toDouble())?.let { value ->
                measured++
                total += value
            }
            t += CURVE_STEP_MS.toLong()
        }
        if (measured < 4) return false
        return total / measured >= 0.3f
    }

    fun valueAt(segments: List<VocalSegment>, ms: Double): Float? {
        var sum = 0f
        var count = 0
        for (segment in segments) {
            val stepMs = segment.stepMs
            val rel = ms - segment.startMs
            if (rel < 0.0 || rel >= segment.values.size * stepMs) continue
            val index = (rel / stepMs).toInt()
            if (index < 0 || index >= segment.values.size) continue
            val next = segment.values.getOrNull(index + 1) ?: segment.values[index]
            val frac = ((rel - index * stepMs) / stepMs).toFloat()
            sum += segment.values[index] * (1f - frac) + next * frac
            count++
        }
        if (count == 0) return null
        return sum / count
    }

    private fun smoothstep(value: Float): Float {
        if (value <= RATIO_FLOOR) return 0f
        if (value >= RATIO_CEIL) return 1f
        val t = (value - RATIO_FLOOR) / (RATIO_CEIL - RATIO_FLOOR)
        return t * t * (3f - 2f * t)
    }
}
