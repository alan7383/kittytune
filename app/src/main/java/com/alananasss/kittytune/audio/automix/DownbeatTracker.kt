package com.alananasss.kittytune.audio.automix

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object DownbeatTracker {

    class BandOnsets(
        val low: FloatArray,
        val mid: FloatArray,
        val high: FloatArray,
        val full: FloatArray,
        val frameRate: Float,
    ) {
        val size: Int get() = full.size
    }

    data class Downbeat(
        val barPhaseBeats: Int,
        val phrasePhaseBars: Int,
        val confidence: Float,
        val phraseConfidence: Float = 0f,
    )

    private const val BEAT_TOLERANCE = 0.12f

    private const val W_KICK = 1.0f
    private const val W_BACKBEAT = 1.3f
    private const val W_SNARE_ON_ONE = 0.8f
    private const val W_NOVELTY = 0.6f

    fun estimate(
        onsets: BandOnsets,
        periodFrames: Float,
        beatPhaseFrames: Float,
        beatsPerBar: Int = 4,
        barsPerPhrase: Int = 4,
    ): Downbeat {
        if (periodFrames <= 0f || onsets.size <= 0 || beatsPerBar <= 0) {
            return Downbeat(0, 0, 0f)
        }

        val beatFrames = beatGrid(onsets.size, periodFrames, beatPhaseFrames)
        if (beatFrames.size < beatsPerBar * 2) return Downbeat(0, 0, 0f)

        val tolerance = max(1, (periodFrames * BEAT_TOLERANCE).roundToInt())
        val kick = sampleOnsets(onsets.low, beatFrames, tolerance)
        val snare = sampleSnare(onsets.mid, onsets.high, beatFrames, tolerance)
        val novelty = beatNovelty(onsets, beatFrames, periodFrames)

        val barPhase = pickBarPhase(kick, snare, novelty, beatsPerBar)
        val phrasePhase = pickPhrasePhase(
            novelty = novelty,
            kick = kick,
            barPhaseBeats = barPhase.first,
            beatsPerBar = beatsPerBar,
            barsPerPhrase = barsPerPhrase,
        )
        return Downbeat(
            barPhaseBeats = barPhase.first,
            phrasePhaseBars = phrasePhase.first,
            confidence = barPhase.second,
            phraseConfidence = phrasePhase.second,
        )
    }

    private fun beatGrid(frameCount: Int, periodFrames: Float, beatPhaseFrames: Float): IntArray {
        if (frameCount <= 0 || periodFrames <= 0f) return IntArray(0)
        val phase = ((beatPhaseFrames % periodFrames) + periodFrames) % periodFrames
        if (phase > frameCount - 1) return IntArray(0)
        val count = kotlin.math.floor((frameCount - 1 - phase) / periodFrames).toInt() + 1
        if (count <= 0) return IntArray(0)
        return IntArray(count) { (phase + it * periodFrames).roundToInt().coerceIn(0, frameCount - 1) }
    }

    private fun sampleOnsets(band: FloatArray, beatFrames: IntArray, tolerance: Int): FloatArray {
        val out = FloatArray(beatFrames.size)
        for (i in beatFrames.indices) {
            val center = beatFrames[i]
            val lo = max(0, center - tolerance)
            val hi = min(band.size - 1, center + tolerance)
            var peak = 0f
            for (f in lo..hi) if (band[f] > peak) peak = band[f]
            out[i] = peak
        }
        return out
    }

    private fun sampleSnare(
        mid: FloatArray,
        high: FloatArray,
        beatFrames: IntArray,
        tolerance: Int,
    ): FloatArray {
        val midPeaks = sampleOnsets(mid, beatFrames, tolerance)
        val highPeaks = sampleOnsets(high, beatFrames, tolerance)
        return FloatArray(beatFrames.size) { sqrt(midPeaks[it] * highPeaks[it]) }
    }

    private fun beatNovelty(
        onsets: BandOnsets,
        beatFrames: IntArray,
        periodFrames: Float,
    ): FloatArray {
        val span = max(1, periodFrames.roundToInt())
        val out = FloatArray(beatFrames.size)
        for (i in beatFrames.indices) {
            val center = beatFrames[i]
            val beforeLo = max(0, center - span)
            val afterHi = min(onsets.size - 1, center + span)
            if (center - beforeLo < span / 2 || afterHi - center < span / 2) continue

            var diff = 0f
            for (band in arrayOf(onsets.low, onsets.mid, onsets.high)) {
                var before = 0f
                for (f in beforeLo until center) before += band[f]
                before /= max(1, center - beforeLo)
                var after = 0f
                for (f in center..afterHi) after += band[f]
                after /= max(1, afterHi - center + 1)
                diff += abs(after - before)
            }
            out[i] = diff
        }
        return out
    }

    private fun pickBarPhase(
        kick: FloatArray,
        snare: FloatArray,
        novelty: FloatArray,
        beatsPerBar: Int,
    ): Pair<Int, Float> {
        val kickAt = FloatArray(beatsPerBar)
        val snareAt = FloatArray(beatsPerBar)
        val noveltyAt = FloatArray(beatsPerBar)

        for (c in 0 until beatsPerBar) {
            kickAt[c] = meanAtPhase(kick, c, beatsPerBar)
            snareAt[c] = meanAtPhase(snare, c, beatsPerBar)
            noveltyAt[c] = meanAtPhase(novelty, c, beatsPerBar)
        }

        val zKick = standardize(kickAt)
        val zSnare = standardize(snareAt)
        val zNovelty = standardize(noveltyAt)

        val scores = FloatArray(beatsPerBar)
        for (c in 0 until beatsPerBar) {
            val backbeat = if (beatsPerBar >= 4) {
                0.5f * (zSnare[(c + 1) % beatsPerBar] + zSnare[(c + beatsPerBar - 1) % beatsPerBar])
            } else {
                zSnare[(c + beatsPerBar - 1) % beatsPerBar]
            }
            scores[c] = W_KICK * zKick[c] +
                W_BACKBEAT * backbeat -
                W_SNARE_ON_ONE * zSnare[c] +
                W_NOVELTY * zNovelty[c]
        }

        var best = 0
        for (c in 1 until beatsPerBar) if (scores[c] > scores[best]) best = c
        var runnerUp = Float.NEGATIVE_INFINITY
        for (c in 0 until beatsPerBar) if (c != best && scores[c] > runnerUp) runnerUp = scores[c]

        val margin = if (runnerUp.isFinite()) ((scores[best] - runnerUp) / 2f).coerceIn(0f, 1f) else 0f
        return best to margin
    }

    private fun pickPhrasePhase(
        novelty: FloatArray,
        kick: FloatArray,
        barPhaseBeats: Int,
        beatsPerBar: Int,
        barsPerPhrase: Int,
    ): Pair<Int, Float> {
        if (barsPerPhrase <= 1) return 0 to 0f

        val downbeatNovelty = ArrayList<Float>()
        val downbeatKick = ArrayList<Float>()
        var beat = barPhaseBeats
        while (beat < novelty.size) {
            downbeatNovelty.add(novelty[beat])
            downbeatKick.add(kick[beat])
            beat += beatsPerBar
        }
        if (downbeatNovelty.size < barsPerPhrase * 2) return 0 to 0f

        val noveltyAt = FloatArray(barsPerPhrase)
        val kickAt = FloatArray(barsPerPhrase)
        for (p in 0 until barsPerPhrase) {
            noveltyAt[p] = meanAtPhase(downbeatNovelty.toFloatArray(), p, barsPerPhrase)
            kickAt[p] = meanAtPhase(downbeatKick.toFloatArray(), p, barsPerPhrase)
        }

        val zNovelty = standardize(noveltyAt)
        val zKick = standardize(kickAt)

        val scores = FloatArray(barsPerPhrase) { zNovelty[it] + 0.4f * zKick[it] }
        var best = 0
        for (p in 1 until barsPerPhrase) if (scores[p] > scores[best]) best = p
        var runnerUp = Float.NEGATIVE_INFINITY
        for (p in 0 until barsPerPhrase) if (p != best && scores[p] > runnerUp) runnerUp = scores[p]

        val margin = if (runnerUp.isFinite()) ((scores[best] - runnerUp) / 2f).coerceIn(0f, 1f) else 0f
        return best to margin
    }

    private fun meanAtPhase(values: FloatArray, phase: Int, modulus: Int): Float {
        var sum = 0f
        var count = 0
        var i = phase
        while (i < values.size) {
            sum += values[i]
            count++
            i += modulus
        }
        return if (count == 0) 0f else sum / count
    }

    private fun standardize(values: FloatArray): FloatArray {
        if (values.isEmpty()) return values
        var mean = 0f
        for (v in values) mean += v
        mean /= values.size
        var variance = 0f
        for (v in values) variance += (v - mean) * (v - mean)
        variance /= values.size
        val sd = sqrt(variance)
        if (sd <= 1e-9f) return FloatArray(values.size)
        return FloatArray(values.size) { (values[it] - mean) / sd }
    }
}
