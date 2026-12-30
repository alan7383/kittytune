package com.alananasss.kittytune.audio.automix

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal object AiCurveSynthesizer {

    private const val SAMPLES = 12

    data class Input(
        val basePlan: TransitionPlan,
        val style: MixTransitionPresets.MixTransitionStyle,
        val triggerTimeMs: Long,
        val incomingStartMs: Long,
        val overlapMs: Long,
        val tempoRatio: Float,
        val beatsTotal: Int,
        val outBpm: Float,
        val outVocalSegments: List<VocalActivityAnalyzer.VocalSegment>,
        val inVocalSegments: List<VocalActivityAnalyzer.VocalSegment>,
        val outLyricsSpans: List<LongRange>,
        val inLyricsSpans: List<LongRange>,
        val outBassSegments: List<BassSwapAnalyzer.BassSegment>,
        val inBassSegments: List<BassSwapAnalyzer.BassSegment>,
        val outEnergySegments: List<BeatAnalyzer.EnergySegment>,
        val inEnergySegments: List<BeatAnalyzer.EnergySegment>,
        val measuredBassSwapFraction: Float?,
        val keyFit: KeyHarmony.Fit?,
        val styleSimilarity: Float?,
        val vocalThreshold: Float,
    )

    data class Result(
        val plan: TransitionPlan,
        val summary: String,
    )

    private val SYNTHESIZABLE_STYLES = setOf(
        MixTransitionPresets.MixTransitionStyle.BLEND,
        MixTransitionPresets.MixTransitionStyle.FADE,
        MixTransitionPresets.MixTransitionStyle.LOOP,
        MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
        MixTransitionPresets.MixTransitionStyle.MUFFLE,
        MixTransitionPresets.MixTransitionStyle.DISSOLVE,
        MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
        MixTransitionPresets.MixTransitionStyle.REVERB_WASH,
        MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF,
        MixTransitionPresets.MixTransitionStyle.DUB_THROW,
    )

    fun supports(style: MixTransitionPresets.MixTransitionStyle): Boolean =
        style in SYNTHESIZABLE_STYLES

    fun synthesize(input: Input): Result? {
        if (!supports(input.style) || input.overlapMs < 1_500L) return null

        val hasAnyEvidence = input.outEnergySegments.isNotEmpty() ||
            input.inEnergySegments.isNotEmpty() ||
            input.outVocalSegments.isNotEmpty() ||
            input.inVocalSegments.isNotEmpty() ||
            input.outLyricsSpans.isNotEmpty() ||
            input.inLyricsSpans.isNotEmpty() ||
            input.outBassSegments.isNotEmpty() ||
            input.inBassSegments.isNotEmpty() ||
            input.measuredBassSwapFraction != null ||
            input.keyFit != null ||
            input.styleSimilarity != null
        if (!hasAnyEvidence) return null

        val n = SAMPLES
        val xs = FloatArray(n + 1) { it.toFloat() / n }
        val speed = input.tempoRatio.coerceIn(0.5f, 2.0f)
        val beats = input.beatsTotal.coerceAtLeast(4)
        val bpm = input.outBpm.takeIf { it in 40f..240f } ?: 120f

        val eOut = FloatArray(n + 1) { 1f }
        val eIn = FloatArray(n + 1) { 1f }
        val vOut = FloatArray(n + 1)
        val vIn = FloatArray(n + 1)
        val bOut = FloatArray(n + 1) { 0.5f }
        val bIn = FloatArray(n + 1) { 0.5f }

        val typBassOut = BassSwapAnalyzer.typicalLevel(input.outBassSegments).coerceAtLeast(0.08f)
        val typBassIn = BassSwapAnalyzer.typicalLevel(input.inBassSegments).coerceAtLeast(0.08f)
        val hasBass = input.outBassSegments.isNotEmpty() && input.inBassSegments.isNotEmpty()

        for (i in 0..n) {
            val x = xs[i]
            val outMs = input.triggerTimeMs + (x * input.overlapMs).toLong()
            val inMs = input.incomingStartMs + (x * input.overlapMs * speed).toLong()

            eOut[i] = (BeatAnalyzer.energyLevelAt(input.outEnergySegments, outMs) ?: 1f).coerceIn(0.05f, 1.5f)
            eIn[i] = (BeatAnalyzer.energyLevelAt(input.inEnergySegments, inMs) ?: 1f).coerceIn(0.05f, 1.5f)

            vOut[i] = sampleVocal(input.outVocalSegments, input.outLyricsSpans, outMs, input.vocalThreshold)
            vIn[i] = sampleVocal(input.inVocalSegments, input.inLyricsSpans, inMs, input.vocalThreshold)

            if (hasBass) {
                val rawBo = BassSwapAnalyzer.levelAt(input.outBassSegments, outMs) ?: (typBassOut * 0.5f)
                val rawBi = BassSwapAnalyzer.levelAt(input.inBassSegments, inMs) ?: (typBassIn * 0.5f)
                bOut[i] = (rawBo / typBassOut).coerceIn(0f, 1.5f)
                bIn[i] = (rawBi / typBassIn).coerceIn(0f, 1.5f)
            }
        }

        val volOut = FloatArray(n + 1)
        val volIn = FloatArray(n + 1)
        var vocalPocketUsed = false
        var energyCompUsed = false

        for (i in 0..n) {
            val f = MixTransitionPresets.frame(input.style, xs[i], beats, bpm)
            var gOut = f.fadeOut
            var gIn = f.fadeIn

            if (i in 1 until n) {
                if (eOut[i] < 0.65f && gIn in 0.08f..0.92f) {
                    val lift = ((0.65f - eOut[i]) * 0.36f).coerceIn(0f, 0.20f)
                    gIn = (gIn + lift).coerceAtMost(0.98f)
                    energyCompUsed = true
                }
                if (eIn[i] < 0.58f && gOut in 0.12f..0.94f) {
                    val hold = ((0.58f - eIn[i]) * 0.30f).coerceIn(0f, 0.16f)
                    gOut = (gOut + hold).coerceAtMost(0.98f)
                    energyCompUsed = true
                }

                if (vOut[i] >= 0.55f && vIn[i] >= 0.55f) {
                    val overlapStrength = min(vOut[i], vIn[i])
                    if (xs[i] >= 0.42f && gOut > 0.02f) {
                        val duck = (0.28f * overlapStrength).coerceIn(0.08f, 0.26f)
                        gOut = (gOut * (1f - duck)).coerceAtLeast(min(gOut, 0.06f))
                        vocalPocketUsed = true
                    } else if (xs[i] < 0.42f && gIn > 0.02f) {
                        val duck = (0.22f * overlapStrength).coerceIn(0.06f, 0.20f)
                        gIn = (gIn * (1f - duck)).coerceAtLeast(min(gIn, 0.06f))
                        vocalPocketUsed = true
                    }
                }
            }

            volOut[i] = gOut.coerceIn(0f, 1f)
            volIn[i] = gIn.coerceIn(0f, 1f)
        }

        volOut[0] = 1f
        volOut[n] = volOut[n].coerceAtMost(0.04f)
        volIn[0] = 0f
        volIn[n] = 1f
        if (input.style != MixTransitionPresets.MixTransitionStyle.ECHO_OUT) {
            smoothInterior(volOut)
            smoothInterior(volIn)
        }

        for (i in 1 until n) {
            val pwr = volOut[i] * volOut[i] + volIn[i] * volIn[i]
            if (pwr in 0.05f..0.86f) {
                val boost = sqrt(0.88f / pwr).coerceAtMost(1.22f)
                volOut[i] = (volOut[i] * boost).coerceIn(0f, 1f)
                volIn[i] = (volIn[i] * boost).coerceIn(0f, 1f)
            } else if (pwr > 1.14f) {
                val trim = sqrt(1.12f / pwr).coerceAtLeast(0.80f)
                volOut[i] = (volOut[i] * trim).coerceIn(0f, 1f)
                volIn[i] = (volIn[i] * trim).coerceIn(0f, 1f)
            }
        }

        val wantsBassSwap = input.style in setOf(
            MixTransitionPresets.MixTransitionStyle.BLEND,
            MixTransitionPresets.MixTransitionStyle.LOOP,
            MixTransitionPresets.MixTransitionStyle.MUFFLE,
            MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
            MixTransitionPresets.MixTransitionStyle.FADE,
        )
        var eqOutPts: List<CurvePoint> = emptyList()
        var eqInPts: List<CurvePoint> = emptyList()
        var bassSwapPct: Int? = null

        if (wantsBassSwap) {
            val defaultSwap = when (input.style) {
                MixTransitionPresets.MixTransitionStyle.MUFFLE -> 0.72f
                MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP -> 0.52f
                else -> 0.50f
            }
            val detectedWake = if (hasBass) {
                val firstHeavyIdx = (3..9).firstOrNull { bIn[it] >= 0.58f }
                firstHeavyIdx?.let { xs[it] }
            } else null

            val sw = (input.measuredBassSwapFraction ?: detectedWake ?: defaultSwap)
                .coerceIn(0.25f, 0.80f)
            bassSwapPct = (sw * 100f).roundToInt()

            val maxBo = bOut.maxOrNull() ?: 0f
            val maxBi = bIn.maxOrNull() ?: 0f
            val dualHeavyBass = hasBass && maxBo >= 0.60f && maxBi >= 0.60f
            val halfWidth = when {
                input.style == MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP -> 0.08f
                dualHeavyBass -> 0.032f
                else -> 0.048f
            }

            val eqOut = FloatArray(n + 1)
            val eqIn = FloatArray(n + 1)
            for (i in 0..n) {
                val bt = MixTransitionPresets.smoothstep(
                    (sw - halfWidth).coerceAtLeast(0f),
                    (sw + halfWidth).coerceAtMost(1f),
                    xs[i],
                )
                var bo = MixTransitionPresets.equalPowerOut(bt)
                val bi = MixTransitionPresets.equalPowerIn(bt)
                if (hasBass && xs[i] < sw && bIn[i] < 0.22f && bOut[i] >= 0.40f) {
                    bo = max(bo, 0.96f)
                }
                eqOut[i] = bo.coerceIn(0f, 1f)
                eqIn[i] = bi.coerceIn(0f, 1f)
            }
            eqOutPts = decimateCurve(xs, eqOut)
            eqInPts = decimateCurve(xs, eqIn)
        }

        val clashOrDistantVibe = input.keyFit == KeyHarmony.Fit.CLASH ||
            (input.styleSimilarity != null && input.styleSimilarity < 0.52f)
        val filterMode = when (input.style) {
            MixTransitionPresets.MixTransitionStyle.MUFFLE,
            MixTransitionPresets.MixTransitionStyle.REVERB_WASH,
            MixTransitionPresets.MixTransitionStyle.DUB_THROW -> FilterMode.LOW_PASS_OUT
            MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP -> FilterMode.LOW_PASS_OUT_HIGH_PASS_IN
            MixTransitionPresets.MixTransitionStyle.DISSOLVE,
            MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF -> FilterMode.HIGH_PASS_OUT
            else -> if (clashOrDistantVibe || vocalPocketUsed) FilterMode.LOW_PASS_OUT else FilterMode.NONE
        }

        var filterOutPts: List<CurvePoint> = emptyList()
        var filterInPts: List<CurvePoint> = emptyList()
        var filterPocketUsed = false

        if (filterMode != FilterMode.NONE) {
            val probeConfig = input.basePlan.copy(filter = filterMode).toConfig()
            val outIsHpf = filterLegIsHighPass(probeConfig.filterMode, isOutgoingDeck = true)
            val inIsHpf = filterLegIsHighPass(probeConfig.filterMode, isOutgoingDeck = false)

            val fOut = FloatArray(n + 1)
            for (i in 0..n) {
                val x = xs[i]
                var intensity = when (input.style) {
                    MixTransitionPresets.MixTransitionStyle.MUFFLE ->
                        MixTransitionPresets.smoothstep(0.15f, 0.78f, x) * 0.85f
                    MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP ->
                        MixTransitionPresets.smoothstep(0.05f, 0.95f, x) * 0.82f
                    MixTransitionPresets.MixTransitionStyle.REVERB_WASH ->
                        MixTransitionPresets.smoothstep(0.25f, 0.95f, x) * 0.62f
                    MixTransitionPresets.MixTransitionStyle.DUB_THROW ->
                        MixTransitionPresets.smoothstep(0.45f, 0.95f, x) * 0.68f
                    MixTransitionPresets.MixTransitionStyle.DISSOLVE ->
                        MixTransitionPresets.smoothstep(0.30f, 0.95f, x) * 0.55f
                    MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF ->
                        MixTransitionPresets.smoothstep(0.65f, 0.96f, x) * 0.52f
                    else -> {
                        val clashBell = if (clashOrDistantVibe) {
                            MixTransitionPresets.smoothstep(0.20f, 0.55f, x) *
                                (1f - MixTransitionPresets.smoothstep(0.75f, 1.0f, x) * 0.25f) * 0.42f
                        } else 0f
                        val vocalBell = if (vOut[i] >= 0.55f && vIn[i] >= 0.55f) 0.36f else 0f
                        max(clashBell, vocalBell)
                    }
                }
                if (vOut[i] >= 0.60f && vIn[i] >= 0.60f) {
                    intensity = (intensity + 0.14f).coerceAtMost(0.88f)
                    filterPocketUsed = true
                }
                fOut[i] = if (outIsHpf) intensity.coerceIn(0f, 0.90f) else (1f - intensity).coerceIn(0.10f, 1f)
            }
            smoothInterior(fOut)
            filterOutPts = decimateCurve(xs, fOut)

            if (filterMode == FilterMode.LOW_PASS_OUT_HIGH_PASS_IN) {
                val fIn = FloatArray(n + 1)
                for (i in 0..n) {
                    val intensity = (1f - MixTransitionPresets.smoothstep(0.0f, 0.42f, xs[i])) * 0.65f
                    fIn[i] = if (inIsHpf) intensity.coerceIn(0f, 0.85f) else (1f - intensity).coerceIn(0.15f, 1f)
                }
                smoothInterior(fIn)
                filterInPts = decimateCurve(xs, fIn)
            }
        }

        val effectMode = when (input.style) {
            MixTransitionPresets.MixTransitionStyle.DISSOLVE -> EffectTransitionMode.ECHO_HALF_OUT_END
            MixTransitionPresets.MixTransitionStyle.ECHO_OUT -> EffectTransitionMode.ECHO_HALF_CUT_END
            MixTransitionPresets.MixTransitionStyle.DUB_THROW -> EffectTransitionMode.DELAY_HALF_CUT_END
            MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> EffectTransitionMode.REVERB_OUT_END
            MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF -> EffectTransitionMode.REVERB_CUT_END
            else -> EffectTransitionMode.NONE
        }
        var effectPts: List<CurvePoint> = emptyList()
        var fxAnchorPct: Int? = null

        if (effectMode != EffectTransitionMode.NONE) {
            val isEchoOut = input.style == MixTransitionPresets.MixTransitionStyle.ECHO_OUT
            val fx = FloatArray(n + 1)
            if (isEchoOut) {
                fxAnchorPct = 14
                for (i in 0..n) {
                    val up = MixTransitionPresets.smoothstep(0.14f, 0.44f, xs[i])
                    val gate = 1f - MixTransitionPresets.smoothstep(0.44f, 0.50f, xs[i])
                    fx[i] = 0.88f * up * gate
                }
            } else {
                val lastVocalIdx = (3..10).lastOrNull { vOut[it] >= 0.55f }
                val defaultThrowStart = when (input.style) {
                    MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> 0.18f
                    MixTransitionPresets.MixTransitionStyle.DISSOLVE -> 0.25f
                    MixTransitionPresets.MixTransitionStyle.DUB_THROW -> 0.45f
                    else -> 0.72f
                }
                val throwStart = lastVocalIdx?.let { (xs[it] - 0.10f).coerceIn(0.15f, 0.72f) }
                    ?: defaultThrowStart
                val throwPeak = (throwStart + 0.24f).coerceAtMost(0.88f)
                fxAnchorPct = (throwStart * 100f).roundToInt()

                val maxWet = when (input.style) {
                    MixTransitionPresets.MixTransitionStyle.DUB_THROW -> 0.92f
                    MixTransitionPresets.MixTransitionStyle.REVERB_WASH -> 0.82f
                    MixTransitionPresets.MixTransitionStyle.DISSOLVE -> 0.78f
                    else -> 0.70f
                }
                for (i in 0..n) {
                    fx[i] = maxWet * MixTransitionPresets.smoothstep(throwStart, throwPeak, xs[i])
                }
            }
            if (!isEchoOut) {
                smoothInterior(fx)
            }
            effectPts = decimateCurve(xs, fx)
        }

        val synthesizedPlan = input.basePlan.copy(
            eq = if (eqOutPts.isNotEmpty()) EqSwapMode.CENTRE_BASS_SWAP else input.basePlan.eq,
            filter = filterMode,
            effect = effectMode,
            customVolumeOut = decimateCurve(xs, volOut),
            customVolumeIn = decimateCurve(xs, volIn),
            customEqOut = eqOutPts,
            customEqIn = eqInPts,
            customFilterOut = filterOutPts,
            customFilterIn = filterInPts,
            customEffect = effectPts,
        )

        val tags = ArrayList<String>(4)
        bassSwapPct?.let { tags += "bass@$it%" }
        if (energyCompUsed) tags += "energy-eq"
        if (vocalPocketUsed || filterPocketUsed) tags += "vocal-pocket"
        fxAnchorPct?.let { tags += "fx@$it%" }
        val summary = if (tags.isEmpty()) "custom" else tags.joinToString(" ")

        return Result(plan = synthesizedPlan, summary = summary)
    }

    private fun sampleVocal(
        segments: List<VocalActivityAnalyzer.VocalSegment>,
        lyricSpans: List<LongRange>,
        ms: Long,
        threshold: Float,
    ): Float {
        if (lyricSpans.any { ms >= it.first && ms <= it.last }) return 0.90f
        val raw = VocalActivityAnalyzer.valueAt(segments, ms.toDouble()) ?: return 0f
        return if (threshold > 0f) (raw / (threshold * 1.45f)).coerceIn(0f, 1f) else raw.coerceIn(0f, 1f)
    }

    private fun smoothInterior(arr: FloatArray) {
        if (arr.size < 3) return
        val copy = arr.copyOf()
        for (i in 1 until arr.lastIndex) {
            arr[i] = 0.25f * copy[i - 1] + 0.50f * copy[i] + 0.25f * copy[i + 1]
        }
    }

    private fun decimateCurve(xs: FloatArray, ys: FloatArray): List<CurvePoint> {
        val out = ArrayList<CurvePoint>(xs.size)
        val q = { v: Float -> (v.coerceIn(0f, 1f) * 50f).roundToInt() / 50f }
        out += CurvePoint(0f, q(ys.first()))
        var lastKeptIdx = 0
        for (i in 1 until xs.lastIndex) {
            val prevX = xs[lastKeptIdx]
            val prevY = ys[lastKeptIdx]
            val nextX = xs[i + 1]
            val nextY = ys[i + 1]
            val t = if (nextX > prevX) (xs[i] - prevX) / (nextX - prevX) else 0f
            val interp = prevY + (nextY - prevY) * t
            if (abs(ys[i] - interp) >= 0.025f || (i - lastKeptIdx) >= 3) {
                out += CurvePoint(q(xs[i]), q(ys[i]))
                lastKeptIdx = i
            }
        }
        out += CurvePoint(1f, q(ys.last()))
        return out
    }
}
