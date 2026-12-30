package com.alananasss.kittytune.audio.automix

import kotlin.math.abs
import kotlin.math.min

object HarmonicSetOptimizer {

    data class TrackMeta(
        val id: String,
        val bpm: Float?,
        val keyPitchClass: Int?,
        val keyIsMinor: Boolean?,
        val energy: Float?,
        val styleEmbedding: FloatArray? = null,
    )

    data class SetResult<T>(
        val tracks: List<T>,
        val analyzedCount: Int,
        val beatmatchedPairs: Int,
        val harmonicPairs: Int,
        val totalPairs: Int,
    )

    fun <T> optimize(
        tracks: List<T>,
        meta: List<TrackMeta>,
        lockFirst: Boolean = true,
        allowHarmonicPitchShift: Boolean = true,
        allowTempoRamp: Boolean = true,
    ): SetResult<T> {
        if (tracks.size <= 2 || tracks.size != meta.size) {
            return SetResult(tracks, meta.count { (it.bpm ?: 0f) > 1f }, 0, 0, (tracks.size - 1).coerceAtLeast(0))
        }

        val startIdx = if (lockFirst) 1 else 0
        val analyzedIndices = ArrayList<Int>(tracks.size)
        val unanalyzedIndices = ArrayList<Int>()
        if (lockFirst) analyzedIndices.add(0)
        for (i in startIdx until tracks.size) {
            if ((meta[i].bpm ?: 0f) > 1f) {
                analyzedIndices.add(i)
            } else {
                unanalyzedIndices.add(i)
            }
        }

        val m = analyzedIndices.size
        if (m <= 2) {
            val out = (analyzedIndices + unanalyzedIndices).map { tracks[it] }
            val stats = evaluateChain(analyzedIndices, meta, allowHarmonicPitchShift, allowTempoRamp)
            return SetResult(out, meta.count { (it.bpm ?: 0f) > 1f }, stats.first, stats.second, (tracks.size - 1).coerceAtLeast(0))
        }

        val optCount = min(m, 160)
        val optPool = analyzedIndices.subList(0, optCount)
        val overflow = if (m > optCount) analyzedIndices.subList(optCount, m) else emptyList()

        val scoreMatrix = Array(optCount) { a ->
            FloatArray(optCount) { b ->
                if (a == b) -1e6f
                else pairScore(
                    meta[optPool[a]],
                    meta[optPool[b]],
                    allowHarmonicPitchShift = allowHarmonicPitchShift,
                    allowTempoRamp = allowTempoRamp,
                )
            }
        }

        val route = IntArray(optCount)
        val used = BooleanArray(optCount)
        route[0] = 0
        used[0] = true
        for (step in 1 until optCount) {
            val prev = route[step - 1]
            var bestNext = -1
            var bestVal = Float.NEGATIVE_INFINITY
            for (cand in 1 until optCount) {
                if (used[cand]) continue
                val s = scoreMatrix[prev][cand]
                if (s > bestVal) {
                    bestVal = s
                    bestNext = cand
                }
            }
            if (bestNext < 0) break
            route[step] = bestNext
            used[bestNext] = true
        }

        var improved = true
        var passes = 0
        val minI = if (lockFirst) 1 else 0
        while (improved && passes < 24) {
            improved = false
            passes++
            for (i in minI until optCount - 1) {
                for (k in i + 1 until optCount) {
                    val gain = twoOptGain(route, scoreMatrix, i, k)
                    if (gain > 1e-3f) {
                        reverseRange(route, i, k)
                        improved = true
                    }
                }
            }
        }

        val finalIndices = ArrayList<Int>(tracks.size)
        for (pos in 0 until optCount) finalIndices.add(optPool[route[pos]])
        finalIndices.addAll(overflow)
        finalIndices.addAll(unanalyzedIndices)

        val stats = evaluateChain(finalIndices, meta, allowHarmonicPitchShift, allowTempoRamp)
        return SetResult(
            tracks = finalIndices.map { tracks[it] },
            analyzedCount = meta.count { (it.bpm ?: 0f) > 1f },
            beatmatchedPairs = stats.first,
            harmonicPairs = stats.second,
            totalPairs = (tracks.size - 1).coerceAtLeast(0),
        )
    }

    private fun twoOptGain(route: IntArray, mat: Array<FloatArray>, i: Int, k: Int): Float {
        var oldSum = 0f
        var newSum = 0f
        if (i > 0) {
            oldSum += mat[route[i - 1]][route[i]]
            newSum += mat[route[i - 1]][route[k]]
        }
        if (k + 1 < route.size) {
            oldSum += mat[route[k]][route[k + 1]]
            newSum += mat[route[i]][route[k + 1]]
        }
        for (p in i until k) {
            oldSum += mat[route[p]][route[p + 1]]
            newSum += mat[route[p + 1]][route[p]]
        }
        return newSum - oldSum
    }

    private fun reverseRange(arr: IntArray, from: Int, to: Int) {
        var l = from
        var r = to
        while (l < r) {
            val tmp = arr[l]
            arr[l] = arr[r]
            arr[r] = tmp
            l++
            r--
        }
    }

    internal fun bestTempoDelta(outBpm: Float, inBpm: Float): Float {
        val raw = abs(inBpm - outBpm) / outBpm.coerceAtLeast(1f)
        val half = abs(inBpm * 0.5f - outBpm) / outBpm.coerceAtLeast(1f)
        val dbl = abs(inBpm * 2.0f - outBpm) / outBpm.coerceAtLeast(1f)
        return minOf(raw, half, dbl)
    }

    internal fun isHarmonicOrPitchFixable(
        a: TrackMeta,
        b: TrackMeta,
        allowPitchShift: Boolean,
    ): KeyHarmony.Fit {
        val codeA = AutomixManager.camelotCode(a.keyPitchClass, a.keyIsMinor) ?: return KeyHarmony.Fit.UNKNOWN
        val codeB = AutomixManager.camelotCode(b.keyPitchClass, b.keyIsMinor) ?: return KeyHarmony.Fit.UNKNOWN
        val direct = KeyHarmony.between(codeA, codeB)
        if (direct != KeyHarmony.Fit.CLASH || !allowPitchShift) return direct
        val inPc = b.keyPitchClass ?: return direct
        val inMinor = b.keyIsMinor ?: return direct
        for (shift in intArrayOf(1, -1)) {
            val shiftedPc = ((inPc + shift) % 12 + 12) % 12
            val shiftedCode = AutomixManager.camelotCode(shiftedPc, inMinor) ?: continue
            val fit = KeyHarmony.between(codeA, shiftedCode)
            if (fit == KeyHarmony.Fit.SAME || fit == KeyHarmony.Fit.NEIGHBOUR) {
                return KeyHarmony.Fit.DIAGONAL
            }
        }
        return KeyHarmony.Fit.CLASH
    }

    internal fun pairScore(
        a: TrackMeta,
        b: TrackMeta,
        allowHarmonicPitchShift: Boolean,
        allowTempoRamp: Boolean,
    ): Float {
        var score = 0f

        val bpmA = a.bpm?.takeIf { it > 1f }
        val bpmB = b.bpm?.takeIf { it > 1f }
        if (bpmA != null && bpmB != null) {
            val maxStretch = AutomixEngineConfig.effectiveMaxTempoStretch()
            val allowOctave = AutomixEngineConfig.isOctaveBpmMatchAllowed()
            val directDelta = abs(bpmB - bpmA) / bpmA
            val octDelta = if (allowOctave) bestTempoDelta(bpmA, bpmB) else directDelta
            val isOctave = allowOctave && octDelta < directDelta - 0.03f
            val delta = if (isOctave) octDelta else directDelta
            val tightCap = minOf(0.06f, maxStretch)
            val mediumCap = minOf(0.10f, maxStretch)
            val rampCap = if (allowTempoRamp) maxStretch else mediumCap
            score += when {
                !isOctave && delta <= tightCap -> 1.25f - delta * 3.0f
                !isOctave && delta <= mediumCap -> 0.92f - (delta - tightCap) * 4.5f
                isOctave && delta <= minOf(0.08f, maxStretch) -> 0.72f - delta * 2.5f
                allowTempoRamp && !isOctave && delta <= rampCap -> 0.52f - (delta - mediumCap) * 3.5f
                else -> -0.95f - (delta - rampCap).coerceIn(0f, 0.5f) * 1.6f
            }
        }

        val codeA = AutomixManager.camelotCode(a.keyPitchClass, a.keyIsMinor)
        val codeB = AutomixManager.camelotCode(b.keyPitchClass, b.keyIsMinor)
        if (codeA != null && codeB != null) {
            val directFit = KeyHarmony.between(codeA, codeB)
            score += when (directFit) {
                KeyHarmony.Fit.SAME -> 1.00f
                KeyHarmony.Fit.NEIGHBOUR -> 0.92f
                KeyHarmony.Fit.DIAGONAL -> 0.64f
                KeyHarmony.Fit.LIFT -> 0.58f
                KeyHarmony.Fit.CLASH -> {
                    val fixed = isHarmonicOrPitchFixable(a, b, allowHarmonicPitchShift)
                    if (fixed != KeyHarmony.Fit.CLASH) 0.52f else -0.52f
                }
                KeyHarmony.Fit.UNKNOWN -> 0f
            }
        }

        val eA = a.energy
        val eB = b.energy
        if (eA != null && eB != null) {
            val diff = eB - eA
            val absDiff = abs(diff)
            score += when {
                diff in 0f..0.15f -> 0.40f
                absDiff <= 0.16f -> 0.30f
                absDiff <= 0.28f -> 0.08f
                else -> -0.45f * ((absDiff - 0.28f) / 0.30f).coerceIn(0f, 1.5f)
            }
        }

        val embA = a.styleEmbedding
        val embB = b.styleEmbedding
        if (embA != null && embB != null) {
            val sim = OnnxStyleTracker.cosineSimilarity(embA, embB)
            if (sim != null) {
                score += (sim.coerceIn(0f, 1f) - 0.50f) * 0.65f
            }
        }

        return score
    }

    private fun evaluateChain(
        indices: List<Int>,
        meta: List<TrackMeta>,
        allowPitchShift: Boolean,
        allowTempoRamp: Boolean,
    ): Pair<Int, Int> {
        var bm = 0
        var harm = 0
        val maxStretch = AutomixEngineConfig.effectiveMaxTempoStretch()
        val allowOctave = AutomixEngineConfig.isOctaveBpmMatchAllowed()
        val bpmCap = if (allowTempoRamp) maxStretch else minOf(0.10f, maxStretch)
        for (i in 0 until indices.size - 1) {
            val a = meta[indices[i]]
            val b = meta[indices[i + 1]]
            val bpmA = a.bpm?.takeIf { it > 1f }
            val bpmB = b.bpm?.takeIf { it > 1f }
            val delta = if (bpmA != null && bpmB != null) {
                if (allowOctave) bestTempoDelta(bpmA, bpmB) else abs(bpmB - bpmA) / bpmA
            } else Float.MAX_VALUE
            if (delta <= bpmCap) {
                bm++
            }
            val fit = isHarmonicOrPitchFixable(a, b, allowPitchShift)
            if (fit != KeyHarmony.Fit.CLASH && fit != KeyHarmony.Fit.UNKNOWN) {
                harm++
            }
        }
        return bm to harm
    }
}
