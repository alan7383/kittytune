package com.alananasss.kittytune.audio.automix

import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object BassSwapAnalyzer {

    const val CROSSOVER_HZ = 180f
    const val CURVE_STEP_MS = 100.0
    private const val FFT_SIZE = 1024
    private const val HOP_SIZE = 512

    private const val KEY_MIN_HZ = 60f
    private const val KEY_MAX_HZ = 2000f

    private const val TONAL_FLOOR = 1.3f
    private const val TONAL_SPAN = 0.4f
    const val CLASH_CORRELATION = -0.3f
    const val CLASH_CONFIDENCE = 0.5f
    const val KEY_CONTEXT_SECONDS = 24L

    class BassSegment(val startMs: Long, val values: FloatArray, val stepMs: Double = CURVE_STEP_MS)

    class ChromaSegment(
        val startMs: Long,
        val endMs: Long,
        val profile: FloatArray,
        val weight: Float,
    )

    data class LocalHarmony(
        val score: Float,
        val confidence: Float,
        val correlation: Float,
        val severeClash: Boolean,
    )

    fun analyze(samples: FloatArray, sampleRate: Int, startMs: Long): BassSegment? {
        if (samples.size < FFT_SIZE * 4) return null
        val rate = if (sampleRate > 0) sampleRate else 44100
        val bins = FFT_SIZE / 2
        val binHz = rate.toFloat() / FFT_SIZE
        val crossoverBin = max(1, (CROSSOVER_HZ / binHz).toInt())
        val window = FloatArray(FFT_SIZE) { 0.5f - 0.5f * cos(2.0 * Math.PI * it / FFT_SIZE).toFloat() }
        val numFrames = max(0, (samples.size - FFT_SIZE) / HOP_SIZE)
        if (numFrames < 8) return null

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
            var low = 1e-9f
            var total = 1e-9f
            for (b in 0 until bins) {
                val mag = sqrt(re[b] * re[b] + im[b] * im[b])
                if (b < crossoverBin) low += mag
                total += mag
            }
            ratio[frame] = low / total
        }

        val frameRate = rate.toDouble() / HOP_SIZE
        val smoothFrames = max(1, (0.3 * frameRate).toInt())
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
            curve[c] = sum / (hi - lo + 1)
        }
        return BassSegment(startMs = startMs, values = curve, stepMs = CURVE_STEP_MS)
    }

    fun chromaOf(samples: FloatArray, sampleRate: Int, startMs: Long): ChromaSegment? {
        if (samples.size < FFT_SIZE * 4) return null
        val rate = if (sampleRate > 0) sampleRate else 44100
        val bins = FFT_SIZE / 2
        val binHz = rate.toFloat() / FFT_SIZE
        val minBin = (KEY_MIN_HZ / binHz).toInt().coerceAtLeast(1)
        val maxBin = (KEY_MAX_HZ / binHz).toInt().coerceAtMost(bins - 1)
        if (maxBin <= minBin) return null
        val window = FloatArray(FFT_SIZE) { 0.5f - 0.5f * cos(2.0 * Math.PI * it / FFT_SIZE).toFloat() }
        val numFrames = max(0, (samples.size - FFT_SIZE) / HOP_SIZE)
        if (numFrames < 4) return null

        val pitchClassOfBin = IntArray(maxBin + 1)
        for (b in minBin..maxBin) {
            val midi = 69.0 + 12.0 * (ln(b * binHz / 440.0) / ln(2.0))
            pitchClassOfBin[b] = ((midi.roundToInt() % 12) + 12) % 12
        }

        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        val chroma = FloatArray(12)
        var tonalEnergy = 1e-9f
        var totalEnergy = 1e-9f
        for (frame in 0 until numFrames) {
            val offset = frame * HOP_SIZE
            for (i in 0 until FFT_SIZE) {
                re[i] = samples[offset + i] * window[i]
                im[i] = 0f
            }
            BeatAnalyzer.fft(re, im)
            for (b in minBin..maxBin) {
                val energy = re[b] * re[b] + im[b] * im[b]
                chroma[pitchClassOfBin[b]] += energy
                tonalEnergy += energy
            }
            for (b in 0 until bins) {
                totalEnergy += re[b] * re[b] + im[b] * im[b]
            }
        }
        val profile = FloatArray(12) { chroma[it] / numFrames }
        val weight = (tonalEnergy / totalEnergy).coerceIn(0f, 1f)
        val durationMs = samples.size * 1000L / rate
        return ChromaSegment(startMs, startMs + durationMs, profile, weight)
    }

    fun overlapHarmony(
        outChroma: List<ChromaSegment>,
        inChroma: List<ChromaSegment>,
        outContext: LongRange,
        inContext: LongRange,
        inPitchShiftSemitones: Int = 0,
    ): LocalHarmony? {
        val out = outChroma.filter { it.endMs > outContext.first && it.startMs < outContext.last }
            .minByOrNull { kotlin.math.abs(it.endMs - outContext.last) } ?: return null
        val into = inChroma.filter { it.endMs > inContext.first && it.startMs < inContext.last }
            .minByOrNull { kotlin.math.abs(it.startMs - inContext.first) } ?: return null
        val confidence = min(tonality(out), tonality(into))
        val inProfile = if (inPitchShiftSemitones % 12 == 0) {
            into.profile
        } else {
            val shift = ((inPitchShiftSemitones % 12) + 12) % 12
            FloatArray(12) { i -> into.profile[(i - shift + 12) % 12] }
        }
        val correlation = pearson(out.profile, inProfile)
        return LocalHarmony(
            score = (0.5f + 0.5f * correlation * confidence).coerceIn(0f, 1f),
            confidence = confidence,
            correlation = correlation,
            severeClash = correlation <= CLASH_CORRELATION && confidence >= CLASH_CONFIDENCE,
        )
    }

    private fun tonality(side: ChromaSegment): Float {
        val total = side.profile.sum()
        if (total <= 0f) return 0f
        val contrast = side.profile.max() / (total / 12f)
        return ((contrast - TONAL_FLOOR) / TONAL_SPAN).coerceIn(0f, 1f) * side.weight.coerceIn(0f, 1f)
    }

    private fun pearson(left: FloatArray, right: FloatArray): Float {
        val meanLeft = left.average().toFloat()
        val meanRight = right.average().toFloat()
        var covariance = 0f
        var leftPower = 0f
        var rightPower = 0f
        for (i in left.indices) {
            val a = left[i] - meanLeft
            val b = right[i] - meanRight
            covariance += a * b
            leftPower += a * a
            rightPower += b * b
        }
        return if (leftPower > 0f && rightPower > 0f) {
            covariance / sqrt(leftPower * rightPower)
        } else 0f
    }

    fun chooseSwapAtMs(
        fadeStartMs: Long,
        fadeMs: Long,
        outGrid: BeatPhaseLock.Grid?,
        outBass: List<BassSegment>,
        inBass: List<BassSegment>,
        inStartMs: Long,
        inRatio: Float,
    ): Long? {
        if (outGrid == null || !outGrid.isUsable || inBass.isEmpty() || fadeMs <= 0L) return null
        val fadeBeats = (fadeMs / outGrid.periodMs)
        val bars = Math.round(fadeBeats / 4.0).toInt()
        if (bars < 2) return null
        val inTypical = typicalLevel(inBass)
        if (inTypical <= 0f) return null
        val windowStart = fadeStartMs + (fadeMs * 15) / 100
        val windowEnd = fadeStartMs + (fadeMs * 85) / 100
        for (bar in 1 until bars) {
            val fraction = bar.toFloat() / bars
            if (fraction < 0.375f || fraction > 0.75f) continue
            val targetMs = fadeStartMs + (fraction * fadeMs).toLong()
            val lineMs = outGrid.nearestLineWithin(targetMs, BeatAnalyzer.BEATS_PER_BAR, windowStart, windowEnd)
                ?: continue
            val inAtMs = inStartMs + ((lineMs - fadeStartMs) * inRatio).toLong()
            val level = levelAt(inBass, inAtMs + 500L)
            if (level != null && level >= 0.5f * inTypical) return lineMs
        }
        return null
    }

    fun chooseSwapFraction(
        fadeStartMs: Long,
        fadeMs: Long,
        outGrid: BeatPhaseLock.Grid?,
        outBass: List<BassSegment>,
        inBass: List<BassSegment>,
        inStartMs: Long,
        inRatio: Float,
    ): Float? {
        if (fadeMs <= 0L) return null
        val swapMs = chooseSwapAtMs(fadeStartMs, fadeMs, outGrid, outBass, inBass, inStartMs, inRatio)
            ?: return null
        return ((swapMs - fadeStartMs).toFloat() / fadeMs.toFloat()).coerceIn(0.25f, 0.85f)
    }

    fun levelAt(segments: List<BassSegment>, ms: Long): Float? {
        var sum = 0f
        var count = 0
        for (segment in segments) {
            val rel = (ms - segment.startMs).toDouble()
            val stepMs = segment.stepMs
            if (rel < 0.0 || rel >= segment.values.size * stepMs) continue
            sum += segment.values[(rel / stepMs).toInt()]
            count++
        }
        return if (count == 0) null else sum / count
    }

    fun typicalLevel(segments: List<BassSegment>): Float {
        var total = 0f
        var count = 0
        for (segment in segments) for (value in segment.values) {
            total += value
            count++
        }
        return if (count == 0) 0f else total / count
    }
}
