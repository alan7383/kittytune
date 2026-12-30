package com.alananasss.kittytune.audio.automix

import com.alananasss.kittytune.data.local.GridTrust
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class TransitionClass(val rank: Int) {
    NORMAL_BOUNDARY(0),

    SILENCE_TRIM(1),

    SIMPLE_XFADE(2),

    CONSERVATIVE_BEATMATCH(3),

    FULL_BEATMATCH(4);

    fun lowerCeiling(next: TransitionClass): TransitionClass =
        if (next.rank < rank) next else this
}

enum class GateSeverity { VETO, DEMOTION }

enum class RefusalCategory { TEMPO, TIMING, VOCALS, HARMONY, STYLE, ROOM, CONFIDENCE }

enum class GateCode(val category: RefusalCategory) {
    TEMPO_DISTANCE(RefusalCategory.TEMPO),
    BEAT_CONFIDENCE(RefusalCategory.TIMING),
    PHASE_ERROR(RefusalCategory.TIMING),
    STRUCTURE_CONFIDENCE(RefusalCategory.TIMING),
    EVIDENCE_COVERAGE(RefusalCategory.TIMING),
    VOCAL_COLLISION(RefusalCategory.VOCALS),
    VOICE_OVER_VOICE(RefusalCategory.VOCALS),
    VOICE_CUT(RefusalCategory.VOCALS),
    NEEDS_FILTER(RefusalCategory.VOCALS),
    HARMONIC_CLASH(RefusalCategory.HARMONY),
}

data class VocalEvidence(
    val outgoing: Float? = null,
    val incoming: Float? = null,
    val simultaneousMean: Float? = null,
    val longestRunBeats: Int? = null,
    val activeFraction: Float? = null,
    val coverage: Float? = null,
    val outgoingSingsOut: Boolean = false,
)

internal data class PairGateInput(
    val outBpm: Float,
    val inBpm: Float,
    val outConfidence: Float,
    val inConfidence: Float,
    val beatmatchAttempted: Boolean,
    val beatmatchViable: Boolean,
    val keyFit: KeyHarmony.Fit,
    val keysTrusted: Boolean,
    val pitchCorrected: Boolean,
    val outGridTrust: GridTrust,
    val inGridTrust: GridTrust,
    val outDownbeatConfidence: Float,
    val inDownbeatConfidence: Float,
    val outEnergy: Float?,
    val inEnergy: Float?,
    val beatIntervalSec: Double,
    val phaseErrorSec: Double? = null,
    val vocal: VocalEvidence? = null,
    val localHarmony: BassSwapAnalyzer.LocalHarmony? = null,
    val vocalGuardLevel: Int = AutomixEngineConfig.getVocalGuardLevel(),
)

data class GateDecision(
    val code: GateCode,
    val severity: GateSeverity,
    val maximumClass: TransitionClass,
    val detail: String,
)

data class GateVerdict(
    val gates: List<GateDecision>,
    val maximumClass: TransitionClass,
    val confidence: Float,
    val transitionClass: TransitionClass,
    val phaseErrorSec: Double?,
)

object TransitionGates {

    const val MIN_BEATMATCH_CONFIDENCE = 0.55f
    const val MIN_DJ_CROSSFADE_CONFIDENCE = 0.20f
    const val MIN_STRUCTURE_CONFIDENCE = 0.55f
    const val MAX_PHASE_ERROR_SEC = 0.2
    const val PHASE_TOLERANCE_BEATS = 0.45

    const val VOCAL_MIN_COVERAGE = 0.5f
    const val VOCAL_ACTIVE_FRACTION = 0.35f
    const val VOCAL_SUSTAINED_BEATS = 6
    const val VOCAL_CUT_DEMOTE_AT = 0.5f
    const val VOICE_OVER_VOICE_VETO_MIN = 0.72f
    const val SIMULTANEOUS_MEAN_FILTER_LIMIT = 0.35f

    const val FULL_CONFIDENCE = 0.75f
    const val CONSERVATIVE_CONFIDENCE = 0.58f
    const val SIMPLE_CONFIDENCE = 0.22f
    const val TRIM_CONFIDENCE = 0.12f

    internal fun evaluate(input: PairGateInput): GateVerdict {
        val gates = ArrayList<GateDecision>()
        var maximumClass = TransitionClass.FULL_BEATMATCH
        fun lower(code: GateCode, next: TransitionClass, severity: GateSeverity, detail: String) {
            gates.add(GateDecision(code, severity, next, detail))
            maximumClass = maximumClass.lowerCeiling(next)
        }

        if (input.beatmatchAttempted && !input.beatmatchViable) {
            lower(
                GateCode.TEMPO_DISTANCE, TransitionClass.SIMPLE_XFADE, GateSeverity.VETO,
                tempoDistanceDetail(input),
            )
        }
        val beatConfidence = min(input.outConfidence, input.inConfidence)
        if (beatConfidence < MIN_BEATMATCH_CONFIDENCE) {
            lower(
                GateCode.BEAT_CONFIDENCE, TransitionClass.SIMPLE_XFADE, GateSeverity.VETO,
                "a beat grid is not trustworthy enough to beatmatch (%.2f)".format(beatConfidence),
            )
        }
        if (input.keyFit == KeyHarmony.Fit.CLASH && input.keysTrusted && !input.pitchCorrected) {
            val tightClubPair = input.beatmatchViable &&
                beatConfidence >= 0.60f &&
                input.localHarmony?.severeClash != true
            val clashCeiling = if (tightClubPair) {
                TransitionClass.CONSERVATIVE_BEATMATCH
            } else {
                TransitionClass.SIMPLE_XFADE
            }
            val clashSeverity = if (tightClubPair) GateSeverity.DEMOTION else GateSeverity.VETO
            lower(
                GateCode.HARMONIC_CLASH, clashCeiling, clashSeverity,
                "the keys clash where the songs meet",
            )
        }
        input.localHarmony?.let { harmony ->
            if (harmony.severeClash) {
                lower(
                    GateCode.HARMONIC_CLASH, TransitionClass.SIMPLE_XFADE, GateSeverity.VETO,
                    "local chroma clash at seam (corr %.2f)".format(harmony.correlation),
                )
            } else if (input.keysTrusted && harmony.score < 0.42f) {
                lower(
                    GateCode.NEEDS_FILTER, TransitionClass.CONSERVATIVE_BEATMATCH, GateSeverity.DEMOTION,
                    "blend works best behind a filter (local harmony %.2f)".format(harmony.score),
                )
            }
        }

        val vocal = input.vocal
        if (vocal != null) {
            val vocalGuard = input.vocalGuardLevel
            val sustained = sustainedCollision(vocal, strict = vocalGuard == AutomixEngineConfig.VOCAL_GUARD_STRICT)
            if (sustained) {
                lower(
                    GateCode.VOCAL_COLLISION, TransitionClass.CONSERVATIVE_BEATMATCH, GateSeverity.DEMOTION,
                    "both voices active through overlap (${vocal.longestRunBeats ?: 0} beats)",
                )
            }
            val measured = vocal.outgoing != null && vocal.incoming != null
            val outV = vocal.outgoing ?: 0f
            val inV = vocal.incoming ?: 0f
            val vovThreshold = when (vocalGuard) {
                AutomixEngineConfig.VOCAL_GUARD_STRICT -> 0.55f
                AutomixEngineConfig.VOCAL_GUARD_RELAXED -> 0.99f
                else -> VOICE_OVER_VOICE_VETO_MIN
            }
            if (measured && sustained && min(outV, inV) >= vovThreshold) {
                val vovCeiling = if (vocalGuard == AutomixEngineConfig.VOCAL_GUARD_STRICT) {
                    TransitionClass.NORMAL_BOUNDARY
                } else {
                    TransitionClass.SIMPLE_XFADE
                }
                lower(
                    GateCode.VOICE_OVER_VOICE, vovCeiling, GateSeverity.VETO,
                    "strong dual vocals through overlap (in ${fixed(vocal.incoming)}, out ${fixed(vocal.outgoing)})",
                )
                if (vovCeiling == TransitionClass.SIMPLE_XFADE) {
                    lower(
                        GateCode.NEEDS_FILTER, TransitionClass.SIMPLE_XFADE, GateSeverity.DEMOTION,
                        "dual vocal handover behind filter/dissolve",
                    )
                }
            } else if (measured && outV >= VOCAL_CUT_DEMOTE_AT && !vocal.outgoingSingsOut) {
                lower(
                    GateCode.VOICE_CUT, TransitionClass.CONSERVATIVE_BEATMATCH, GateSeverity.DEMOTION,
                    "outgoing vocal/lead dense at exit (${fixed(vocal.outgoing)})",
                )
            }
            if ((vocal.simultaneousMean ?: 0f) > SIMULTANEOUS_MEAN_FILTER_LIMIT) {
                lower(
                    GateCode.NEEDS_FILTER, TransitionClass.CONSERVATIVE_BEATMATCH, GateSeverity.DEMOTION,
                    "blend benefits from muffle/filter (mid density ${fixed(vocal.simultaneousMean)})",
                )
            }
        }

        val structureConfidence = min(input.outDownbeatConfidence, input.inDownbeatConfidence)
        if (input.outGridTrust == GridTrust.BEAT || input.inGridTrust == GridTrust.BEAT ||
            structureConfidence < MIN_STRUCTURE_CONFIDENCE
        ) {
            lower(
                GateCode.STRUCTURE_CONFIDENCE, TransitionClass.CONSERVATIVE_BEATMATCH, GateSeverity.DEMOTION,
                "no confident phrase boundary on either side",
            )
        }
        if (input.keyFit == KeyHarmony.Fit.UNKNOWN && !input.keysTrusted &&
            input.outEnergy == null && input.inEnergy == null
        ) {
            lower(
                GateCode.EVIDENCE_COVERAGE, TransitionClass.CONSERVATIVE_BEATMATCH, GateSeverity.DEMOTION,
                "too little analysis evidence to trust a full blend",
            )
        }

        input.phaseErrorSec?.let { errorSec ->
            val limit = max(MAX_PHASE_ERROR_SEC, input.beatIntervalSec * PHASE_TOLERANCE_BEATS)
            if (errorSec > limit) {
                lower(
                    GateCode.PHASE_ERROR, TransitionClass.SIMPLE_XFADE, GateSeverity.VETO,
                    "bar lines miss by %.3f s".format(errorSec),
                )
            }
        }

        val quality = weightedQuality(input)
        val coverage = evidenceCoverage(input)
        val confidence = confidenceFor(quality, coverage, gates)
        val earned = classFor(confidence)
        val transitionClass = earned.lowerCeiling(maximumClass)
        return GateVerdict(gates, maximumClass, confidence, transitionClass, input.phaseErrorSec)
    }

    fun phaseEvidence(
        outAnchorMs: Long,
        outBarMs: Double,
        outTrust: GridTrust,
        pointOutMs: Long,
        inAnchorMs: Long,
        inBarMs: Double,
        inTrust: GridTrust,
        pointInMs: Long,
    ): Double? {
        if (outTrust == GridTrust.BEAT || inTrust == GridTrust.BEAT) return null
        val outErr = distanceToBarGrid(outAnchorMs, outBarMs, pointOutMs) ?: return null
        val inErr = distanceToBarGrid(inAnchorMs, inBarMs, pointInMs) ?: return null
        return max(outErr, inErr)
    }

    private fun distanceToBarGrid(anchorMs: Long, barMs: Double, pointMs: Long): Double? {
        if (barMs <= 0.0) return null
        val rel = (pointMs - anchorMs).toDouble()
        val k = floor(rel / barMs)
        val prev = anchorMs + k * barMs
        val next = prev + barMs
        return min(abs(pointMs - prev), abs(next - pointMs)) / 1000.0
    }

    private fun sustainedCollision(vocal: VocalEvidence, strict: Boolean = false): Boolean {
        val minFrac = if (strict) 0.25f else VOCAL_ACTIVE_FRACTION
        val minBeats = if (strict) 3 else VOCAL_SUSTAINED_BEATS
        return (vocal.coverage ?: 0f) >= VOCAL_MIN_COVERAGE &&
            (vocal.activeFraction ?: 0f) >= minFrac &&
            (vocal.longestRunBeats ?: 0) >= minBeats
    }

    private fun weightedQuality(input: PairGateInput): Float {
        val beatScore = min(input.outConfidence, input.inConfidence).coerceIn(0f, 1f)
        val structureScore = min(input.outDownbeatConfidence, input.inDownbeatConfidence).coerceIn(0f, 1f)
        val tempoScore = if (input.outBpm > 0f && input.inBpm > 0f) {
            val foldedIn = listOf(input.inBpm, input.inBpm * 2f, input.inBpm * 0.5f)
                .minByOrNull { abs(input.outBpm - it) } ?: input.inBpm
            (1f - abs(input.outBpm - foldedIn) / max(input.outBpm, foldedIn).coerceAtLeast(1f)).coerceIn(0f, 1f)
        } else 0.5f
        val harmonicScore = input.localHarmony?.score ?: when (input.keyFit) {
            KeyHarmony.Fit.SAME -> 1f
            KeyHarmony.Fit.NEIGHBOUR -> 0.85f
            KeyHarmony.Fit.DIAGONAL -> 0.75f
            KeyHarmony.Fit.LIFT -> 0.7f
            KeyHarmony.Fit.UNKNOWN -> 0.5f
            KeyHarmony.Fit.CLASH -> 0.2f
        }
        val vocalScore = input.vocal?.let { v ->
            (1f - max(v.outgoing ?: 0f, v.simultaneousMean ?: 0f)).coerceIn(0f, 1f)
        } ?: 0.5f
        val energyScore = if (input.outEnergy != null && input.inEnergy != null) {
            (1f - abs(input.outEnergy - input.inEnergy)).coerceIn(0f, 1f)
        } else 0.5f
        val components = listOf(
            0.14f to beatScore,
            0.14f to structureScore,
            0.10f to tempoScore,
            0.13f to harmonicScore,
            0.15f to vocalScore,
            0.12f to energyScore,
        )
        val weightSum = components.sumOf { it.first.toDouble() }
        return (components.sumOf { (it.first * it.second).toDouble() } / weightSum).toFloat()
    }

    private fun evidenceCoverage(input: PairGateInput): Float {
        var coverage = 0f
        if (input.keysTrusted) coverage += 0.25f
        if (input.vocal != null) coverage += 0.25f
        if (input.outGridTrust != GridTrust.BEAT && input.inGridTrust != GridTrust.BEAT) coverage += 0.25f
        if (input.outEnergy != null && input.inEnergy != null) coverage += 0.25f
        return coverage
    }

    fun confidenceFor(quality: Float, coverage: Float, gates: List<GateDecision>): Float {
        val vetoes = gates.count { it.severity == GateSeverity.VETO }
        val demotions = gates.size - vetoes
        val penalty = (vetoes * 0.05f + demotions * 0.015f).coerceAtMost(0.22f)
        return (quality * 0.82f + coverage * 0.18f - penalty)
            .coerceIn(0f, 1f)
    }

    fun classFor(confidence: Float): TransitionClass = when {
        confidence >= FULL_CONFIDENCE -> TransitionClass.FULL_BEATMATCH
        confidence >= CONSERVATIVE_CONFIDENCE -> TransitionClass.CONSERVATIVE_BEATMATCH
        confidence >= SIMPLE_CONFIDENCE -> TransitionClass.SIMPLE_XFADE
        confidence >= TRIM_CONFIDENCE -> TransitionClass.SILENCE_TRIM
        else -> TransitionClass.NORMAL_BOUNDARY
    }

    private fun tempoDistanceDetail(input: PairGateInput): String {
        val deviation = abs(input.outBpm - input.inBpm) / min(input.outBpm, input.inBpm).coerceAtLeast(1f)
        return "%.1f vs %.1f BPM, %.1f%% apart".format(input.outBpm, input.inBpm, deviation * 100f)
    }

    private fun fixed(value: Float?): String = value?.let { "%.2f".format(it) } ?: "?"
}
