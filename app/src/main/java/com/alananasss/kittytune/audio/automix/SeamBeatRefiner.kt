package com.alananasss.kittytune.audio.automix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object SeamBeatRefiner {

    data class Result(
        val deltaInMs: Double,
        val correlation: Float,
        val sharpness: Float,
    )

    private const val HOP_MS = 5.0
    private const val MIN_WINDOW_MS = 1_600.0
    private const val MIN_CORRELATION = 0.22f
    private const val MIN_SHARPNESS = 1.22f
    private const val PRIOR_SIGMA_MS = 85.0

    fun refine(
        outSamples: FloatArray,
        outSampleRate: Int,
        outChannels: Int,
        outActualStartMs: Double,
        outWindowStartMs: Double,
        inSamples: FloatArray,
        inSampleRate: Int,
        inChannels: Int,
        inActualStartMs: Double,
        inWindowStartMs: Double,
        overlapMs: Double,
        tempoRatio: Double,
        beatPeriodMs: Double,
    ): Result? {
        if (outSampleRate < 8000 || inSampleRate < 8000) return null
        if (outChannels !in 1..2 || inChannels !in 1..2) return null
        if (tempoRatio !in 0.5..2.0 || overlapMs < MIN_WINDOW_MS) return null

        val maxShiftWallMs = min(
            180.0,
            if (beatPeriodMs in 200.0..1500.0) beatPeriodMs * 0.42 else 160.0,
        )
        if (maxShiftWallMs < 15.0) return null

        val outBuilt = buildOnsetEnvelope(outSamples, outSampleRate, outChannels)
        val inBuilt = buildOnsetEnvelope(inSamples, inSampleRate, inChannels)
        val outEnv = outBuilt.values
        val inEnvRaw = inBuilt.values
        if (outEnv.size < 80 || inEnvRaw.size < 80) return null

        val outHopMs = outBuilt.hopMs
        val inHopMs = inBuilt.hopMs
        val binStepIn = (outHopMs * tempoRatio) / inHopMs

        val outStartBin = ((outWindowStartMs - outActualStartMs) / outHopMs).roundToInt()
        val windowBins = min(
            (overlapMs / outHopMs).roundToInt(),
            outEnv.size - outStartBin,
        ).coerceAtMost(1_400)
        if (outStartBin < 0 || windowBins < (MIN_WINDOW_MS / outHopMs).toInt()) return null

        val outSlice = FloatArray(windowBins) { i -> outEnv[outStartBin + i] }
        if (!normalizeInPlace(outSlice)) return null

        val maxLagBins = (maxShiftWallMs / outHopMs).roundToInt().coerceAtLeast(3)
        val rawScores = FloatArray(maxLagBins * 2 + 1)
        val priorScores = FloatArray(maxLagBins * 2 + 1)

        val inBaseBinF = (inWindowStartMs - inActualStartMs) / inHopMs
        val inSlice = FloatArray(windowBins)

        var validCount = 0
        for (lag in -maxLagBins..maxLagBins) {
            val idx = lag + maxLagBins
            val firstInBin = inBaseBinF + lag * binStepIn
            val lastInBin = inBaseBinF + (lag + windowBins - 1) * binStepIn
            if (firstInBin < 0.0 || lastInBin >= inEnvRaw.size - 1.001) {
                rawScores[idx] = -1f
                priorScores[idx] = -1f
                continue
            }
            for (t in 0 until windowBins) {
                val pos = inBaseBinF + (lag + t) * binStepIn
                val i0 = pos.toInt()
                val frac = (pos - i0).toFloat()
                inSlice[t] = inEnvRaw[i0] * (1f - frac) + inEnvRaw[i0 + 1] * frac
            }
            val corr = normalizedDot(outSlice, inSlice)
            rawScores[idx] = corr
            val shiftMs = lag * outHopMs
            val prior = exp(-0.5 * (shiftMs / PRIOR_SIGMA_MS) * (shiftMs / PRIOR_SIGMA_MS)).toFloat()
            priorScores[idx] = corr * (0.82f + 0.18f * prior)
            validCount++
        }

        if (validCount < 5) return null

        var bestIdx = -1
        var bestPrior = -2f
        val positiveVals = ArrayList<Float>(validCount)
        for (i in priorScores.indices) {
            if (rawScores[i] > -0.99f) {
                positiveVals.add(max(0.001f, rawScores[i]))
                if (priorScores[i] > bestPrior) {
                    bestPrior = priorScores[i]
                    bestIdx = i
                }
            }
        }
        if (bestIdx < 0) return null

        val bestCorr = rawScores[bestIdx]
        if (bestCorr < MIN_CORRELATION) return null

        positiveVals.sort()
        val medianVal = positiveVals[positiveVals.size / 2].coerceAtLeast(0.01f)
        val sharpness = bestCorr / medianVal
        if (sharpness < MIN_SHARPNESS) return null

        var refinedLagBins = (bestIdx - maxLagBins).toDouble()
        if (bestIdx > 0 && bestIdx < rawScores.size - 1 &&
            rawScores[bestIdx - 1] > -0.99f && rawScores[bestIdx + 1] > -0.99f
        ) {
            val y0 = rawScores[bestIdx - 1].toDouble()
            val y1 = rawScores[bestIdx].toDouble()
            val y2 = rawScores[bestIdx + 1].toDouble()
            val denom = (y0 - 2.0 * y1 + y2)
            if (abs(denom) > 1e-6) {
                val delta = (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5)
                refinedLagBins += delta
            }
        }

        val deltaWallMs = refinedLagBins * outHopMs
        val deltaInMs = (deltaWallMs * tempoRatio).coerceIn(-maxShiftWallMs * tempoRatio, maxShiftWallMs * tempoRatio)
        return Result(
            deltaInMs = deltaInMs,
            correlation = bestCorr,
            sharpness = sharpness,
        )
    }

    private class OnsetEnv(val values: FloatArray, val hopMs: Double)

    private fun buildOnsetEnvelope(samples: FloatArray, sampleRate: Int, channels: Int): OnsetEnv {
        val totalFrames = samples.size / channels
        val hopFrames = max(1, (sampleRate * HOP_MS / 1000.0).roundToInt())
        val actualHopMs = hopFrames * 1000.0 / sampleRate.toDouble()
        val numBins = totalFrames / hopFrames
        if (numBins < 4) return OnsetEnv(FloatArray(0), actualHopMs)

        val alpha = (1.0 - exp(-2.0 * PI * 160.0 / sampleRate)).toFloat()
        var lp1 = 0f
        var lp2 = 0f
        var prevMono = 0f

        val lowEnergy = FloatArray(numBins)
        val transEnergy = FloatArray(numBins)

        for (b in 0 until numBins) {
            val start = b * hopFrames
            var lowSum = 0f
            var trSum = 0f
            for (i in 0 until hopFrames) {
                val f = start + i
                val mono = if (channels == 2) {
                    0.5f * (samples[f * 2] + samples[f * 2 + 1])
                } else {
                    samples[f]
                }
                lp1 += alpha * (mono - lp1)
                lp2 += alpha * (lp1 - lp2)
                lowSum += lp2 * lp2
                val diff = mono - prevMono
                prevMono = mono
                trSum += diff * diff
            }
            lowEnergy[b] = ln(1f + 40f * sqrt(lowSum / hopFrames))
            transEnergy[b] = ln(1f + 40f * sqrt(trSum / hopFrames))
        }

        val env = FloatArray(numBins)
        for (b in 1 until numBins) {
            val dLow = max(0f, lowEnergy[b] - lowEnergy[b - 1])
            val dTr = max(0f, transEnergy[b] - transEnergy[b - 1])
            env[b] = 0.70f * dLow + 0.30f * dTr
        }
        return OnsetEnv(env, actualHopMs)
    }

    private fun normalizeInPlace(arr: FloatArray): Boolean {
        var mean = 0.0
        for (v in arr) mean += v
        mean /= arr.size
        var varSum = 0.0
        for (i in arr.indices) {
            val d = arr[i] - mean
            arr[i] = d.toFloat()
            varSum += d * d
        }
        val std = sqrt(varSum / arr.size)
        if (std < 1e-6) return false
        val inv = (1.0 / std).toFloat()
        for (i in arr.indices) arr[i] *= inv
        return true
    }

    private fun normalizedDot(aNorm: FloatArray, b: FloatArray): Float {
        var mean = 0.0
        for (v in b) mean += v
        mean /= b.size
        var varSum = 0.0
        var dot = 0.0
        for (i in b.indices) {
            val d = b[i] - mean
            varSum += d * d
            dot += aNorm[i] * d
        }
        val std = sqrt(varSum / b.size)
        if (std < 1e-6) return 0f
        return (dot / (b.size * std)).toFloat().coerceIn(-1f, 1f)
    }
}
