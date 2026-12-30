package com.alananasss.kittytune.audio.automix

import kotlin.math.max

object AdaptiveAutopilotPolicy {

    data class PairProfile(
        val mixCharacter: Int,
        val allowCreativeFx: Boolean,
        val vocalGuardLevel: Int,
        val overlapBias: Int,
        val allowDropEntry: Boolean,
        val maxTempoStretch: Float,
        val maxBpmDiff: Float,
        val tag: String,
    )

    fun selectPairProfile(
        outBpm: Float,
        inBpm: Float,
        outEnergy: Float?,
        inEnergy: Float?,
        outVocalMean: Float?,
        inVocalMean: Float?,
        styleSimilarity: Float?,
        useSignalsmith: Boolean = false,
    ): PairProfile {
        val avgBpm = when {
            outBpm > 1f && inBpm > 1f -> 0.5f * (outBpm + inBpm)
            outBpm > 1f -> outBpm
            inBpm > 1f -> inBpm
            else -> 120f
        }
        val avgEnergy = when {
            outEnergy != null && inEnergy != null -> 0.5f * (outEnergy + inEnergy)
            outEnergy != null -> outEnergy
            inEnergy != null -> inEnergy
            else -> 0.55f
        }
        val outV = outVocalMean ?: 0.30f
        val inV = inVocalMean ?: 0.30f
        val peakV = max(outV, inV)

        val mixCharacter = when {
            avgBpm < 106f || avgEnergy < 0.42f -> AutomixEngineConfig.CHARACTER_SMOOTH
            avgBpm >= 120f && avgEnergy >= 0.65f -> AutomixEngineConfig.CHARACTER_CLUB_DJ
            else -> AutomixEngineConfig.CHARACTER_BALANCED
        }

        val allowCreativeFx = !(avgEnergy < 0.35f && avgBpm < 100f)

        val vocalGuardLevel = when {
            (outV >= 0.48f && inV >= 0.42f) || peakV >= 0.65f -> AutomixEngineConfig.VOCAL_GUARD_STRICT
            outV <= 0.18f && inV <= 0.18f -> AutomixEngineConfig.VOCAL_GUARD_RELAXED
            else -> AutomixEngineConfig.VOCAL_GUARD_STANDARD
        }

        val overlapBias = when {
            (styleSimilarity ?: 0.55f) >= 0.72f && peakV <= 0.25f && avgBpm >= 115f ->
                AutomixEngineConfig.OVERLAP_BIAS_LONGER
            (styleSimilarity != null && styleSimilarity <= 0.42f) || (outV >= 0.45f && inV >= 0.40f) || outV >= 0.60f ->
                AutomixEngineConfig.OVERLAP_BIAS_SHORTER
            else -> AutomixEngineConfig.OVERLAP_BIAS_AUTO
        }

        val allowDropEntry = !(avgEnergy < 0.40f && avgBpm < 105f)

        val baseStretch = if (useSignalsmith) 0.11f else 0.08f
        val distantVibe = styleSimilarity != null && styleSimilarity < 0.30f
        val maxTempoStretch = when {
            distantVibe -> minOf(baseStretch, if (useSignalsmith) 0.07f else 0.05f)
            avgBpm < 105f -> minOf(baseStretch, if (useSignalsmith) 0.075f else 0.06f)
            peakV >= 0.55f -> minOf(baseStretch, if (useSignalsmith) 0.09f else 0.06f)
            else -> baseStretch
        }
        val maxBpmDiff = (avgBpm * maxTempoStretch * 1.05f).coerceAtLeast(6f)

        val charLabel = when (mixCharacter) {
            AutomixEngineConfig.CHARACTER_SMOOTH -> "smooth"
            AutomixEngineConfig.CHARACTER_CLUB_DJ -> "club"
            else -> "bal"
        }
        val vgLabel = when (vocalGuardLevel) {
            AutomixEngineConfig.VOCAL_GUARD_STRICT -> "strict"
            AutomixEngineConfig.VOCAL_GUARD_RELAXED -> "relax"
            else -> "std"
        }
        return PairProfile(
            mixCharacter = mixCharacter,
            allowCreativeFx = allowCreativeFx,
            vocalGuardLevel = vocalGuardLevel,
            overlapBias = overlapBias,
            allowDropEntry = allowDropEntry,
            maxTempoStretch = maxTempoStretch,
            maxBpmDiff = maxBpmDiff,
            tag = "auto:$charLabel/$vgLabel/${(maxTempoStretch * 100f).toInt()}%",
        )
    }

    fun shouldEscalateBeatModel(niroviGrid: BeatAnalyzer.Grid?): Boolean {
        if (niroviGrid == null) return true
        return niroviGrid.confidence < 0.68f || niroviGrid.downbeatConfidence < 0.52f
    }

    fun shouldRefineWithScnetOnDemand(vocal: VocalActivityAnalyzer.VocalSegment?): Boolean {
        val values = vocal?.values ?: return false
        if (values.size < 10) return false
        var grayCount = 0
        for (v in values) {
            if (v in 0.28f..0.66f) grayCount++
        }
        return grayCount.toFloat() / values.size.toFloat() >= 0.35f
    }

    fun meanVocalActivity(segments: List<VocalActivityAnalyzer.VocalSegment>): Float? {
        var sum = 0.0
        var count = 0
        for (seg in segments) {
            for (v in seg.values) {
                sum += v.coerceIn(0f, 1f)
                count++
            }
        }
        return if (count > 0) (sum / count).toFloat() else null
    }
}
