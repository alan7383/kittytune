package com.alananasss.kittytune.audio.automix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

object MixTransitionPresets {

    enum class MixTransitionStyle(
        val title: String,
        val defaultPhraseBeats: Int,
        val description: String,
    ) {
        AUTO("Auto", 16, "Picks Blend / Rise / Slam / Dissolve from the pair"),
        BLEND("Blend", 16, "Bass crossover swap on the LR4 grid, exponential mids"),
        RISE("Rise", 8, "High-pass sweep up, hard cut on the downbeat"),
        FADE("Fade", 16, "Equal-power musical crossfade"),
        WAVE("Wave", 16, "Anti-phase band-pass wave across both decks"),
        MELT("Melt", 4, "Tape-stop pitch drop into the downbeat"),
        SLAM("Slam", 4, "Straight cut on beat 1, limiter catches the click"),
        DISSOLVE("Dissolve", 8, "Echo tail freezes, new track rises from underneath"),
        MUFFLE("Muffle", 8, "Low-pass closes over the old song, bass swaps on the drop"),
        BRIDGE("Bridge", 8, "Beatless outro under a beatless intro, clean equal-power weave"),
        LOOP("Beat Roll", 8, "Progressive 1 -> 1/2 -> 1/4 -> 1/8 DJ stutter roll + HPF build into the drop"),

        ECHO_OUT("Echo Out", 8, "Last beat repeats on the beat into the drop"),
        FILTER_SWEEP("Filter Sweep", 16, "Low-pass closes on the old song, high-pass opens on the new"),
        DUB_THROW("Dub Throw", 8, "Dark half-beat echo swallows the old song at the cut"),
        REVERB_WASH("Reverb Wash", 24, "Old song drowns in a reverb wash while the new one rises"),
        VOCAL_HANDOFF("Vocal Handoff", 8, "The last line rings out into the room, new track steps in"),
        TAPE_STOP("Tape Stop", 8, "Short platter stop on the last two beats into the drop"),
    }

    val DEFAULT_STYLE = MixTransitionStyle.BLEND

    data class TransitionFrame(
        val fadeIn: Float,
        val fadeOut: Float,
        val bassDuckOut: Float = 0f,
        val bassDuckIn: Float = 0f,
        val bassSwapOut: Boolean = false,
        val bassSwapIn: Boolean = false,
        val sweepHz: Float? = null,
        val sweepHzIn: Float? = null,
        val sweepQ: Float = 0.7f,
        val speedOut: Float = 1f,
        val limiterHoldMs: Int = 0,
        val echoTailOut: Float = 0f,
        val sweepModeOut: com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode? = null,
        val sweepModeIn: com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor.FilterMode? = null,
        val effectWet: Float = 0f,
        val effectDelayMs: Float = 95f,
        val effectFeedback: Float = 0.30f,
    )


    const val BLEND_BPM_TOLERANCE = 0.04f

    const val MIN_MELT_SPEED = 0.35f

    const val RISE_BPM_JUMP = 0.08f

    const val ENERGY_GAP_SLAM = 0.35f

    internal fun autoSelect(
        outBpm: Float,
        inBpm: Float,
        keyFit: KeyHarmony.Fit?,
        energyGap: Float?,
    ): MixTransitionStyle {
        val hasTempos = outBpm > 0f && inBpm > 0f
        val rawRatio = if (hasTempos) inBpm / outBpm else 1f
        val effectiveRatio = if (hasTempos) {
            val octaveCandidates = listOf(rawRatio, rawRatio * 2f, rawRatio * 0.5f)
            val bestOctave = octaveCandidates.minBy { abs(it - 1f) }
            if (abs(bestOctave - 1f) <= 0.15f) bestOctave else rawRatio
        } else 1f
        val tempoDelta = effectiveRatio - 1f
        val absTempoDiff = abs(tempoDelta)

        val keysCompatible = keyFit == null ||
            keyFit == KeyHarmony.Fit.UNKNOWN ||
            keyFit == KeyHarmony.Fit.SAME ||
            keyFit == KeyHarmony.Fit.NEIGHBOUR ||
            keyFit == KeyHarmony.Fit.DIAGONAL ||
            keyFit == KeyHarmony.Fit.LIFT

        return when {
            hasTempos && tempoDelta > RISE_BPM_JUMP -> MixTransitionStyle.RISE
            !keysCompatible -> {
                if (energyGap != null && energyGap >= ENERGY_GAP_SLAM) MixTransitionStyle.SLAM
                else MixTransitionStyle.DISSOLVE
            }
            hasTempos && tempoDelta < -0.10f -> MixTransitionStyle.DISSOLVE
            hasTempos && absTempoDiff < BLEND_BPM_TOLERANCE && keysCompatible -> {
                if (energyGap != null && energyGap >= 0.22f) MixTransitionStyle.WAVE
                else MixTransitionStyle.BLEND
            }
            else -> MixTransitionStyle.FADE
        }
    }

    internal fun keyFitOf(outCamelot: String?, inCamelot: String?): KeyHarmony.Fit? =
        if (outCamelot == null || inCamelot == null) null else KeyHarmony.between(outCamelot, inCamelot)


    fun frame(
        style: MixTransitionStyle,
        progress: Float,
        beatsTotal: Int,
        bpm: Float,
    ): TransitionFrame {
        val p = progress.coerceIn(0f, 1f)
        return when (style) {
            MixTransitionStyle.AUTO -> frame(DEFAULT_STYLE, p, beatsTotal, bpm)
            MixTransitionStyle.BLEND -> blend(p)
            MixTransitionStyle.RISE -> rise(p, beatsTotal, bpm)
            MixTransitionStyle.FADE -> fade(p)
            MixTransitionStyle.WAVE -> wave(p, beatsTotal)
            MixTransitionStyle.MELT -> melt(p, beatsTotal, bpm)
            MixTransitionStyle.SLAM -> slam(p)
            MixTransitionStyle.DISSOLVE -> dissolve(p, beatsTotal, bpm)
            MixTransitionStyle.MUFFLE -> muffle(p, beatsTotal)
            MixTransitionStyle.BRIDGE -> bridge(p)
            MixTransitionStyle.LOOP -> beatRoll(p, bpm)
            MixTransitionStyle.ECHO_OUT -> echoOut(p, bpm)
            MixTransitionStyle.FILTER_SWEEP -> filterSweep(p)
            MixTransitionStyle.DUB_THROW -> dubThrow(p, bpm)
            MixTransitionStyle.REVERB_WASH -> reverbWash(p)
            MixTransitionStyle.VOCAL_HANDOFF -> vocalHandoff(p)
            MixTransitionStyle.TAPE_STOP -> tapeStop(p)
        }
    }

    private fun blend(p: Float): TransitionFrame {
        val fadeIn = equalPowerIn(p)
        val fadeOut = equalPowerOut(p)
        val bt = smoothstep(0.46f, 0.54f, p)
        val duckOut = 1f - equalPowerOut(bt)
        val duckIn = 1f - equalPowerIn(bt)
        val swapped = p >= 0.5f
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            bassDuckOut = duckOut,
            bassDuckIn = duckIn,
            bassSwapOut = swapped,
            bassSwapIn = swapped,
        )
    }

    private fun rise(p: Float, beatsTotal: Int, bpm: Float): TransitionFrame {
        val sweepBeats = if (beatsTotal <= 8) 4 else 8
        val beatFraction = if (bpm > 0f && beatsTotal > 0) {
            (sweepBeats.toFloat() / beatsTotal).coerceIn(0.25f, 0.55f)
        } else 0.5f

        val seamStart = (beatFraction - 0.08f).coerceAtLeast(0.16f)
        val seamEnd = (beatFraction + 0.08f).coerceAtMost(0.85f)
        val u = if (p < seamStart) {
            0.235f * smoothstep(0.12f, seamStart, p)
        } else {
            0.235f + 0.765f * smoothstep(seamStart, seamEnd, p)
        }
        val fadeIn = equalPowerIn(u)
        val fadeOut = equalPowerOut(u)

        if (p < seamEnd) {
            val t = (p / seamEnd).coerceIn(0f, 1f)
            val cutoff = 40f * (1_800f / 40f).pow(t)
            val q = 0.7f + 0.45f * t
            return TransitionFrame(
                fadeIn = fadeIn,
                fadeOut = fadeOut,
                sweepHz = cutoff,
                sweepQ = q,
                sweepModeOut = MixSweepAudioProcessor.FilterMode.HIGH_PASS,
                limiterHoldMs = if (p >= beatFraction) 50 else 0,
            )
        }

        return TransitionFrame(
            fadeIn = 1f,
            fadeOut = 0f,
            limiterHoldMs = 50,
        )
    }

    private fun fade(p: Float): TransitionFrame = TransitionFrame(
        fadeIn = equalPowerIn(p),
        fadeOut = equalPowerOut(p),
    )

    private fun wave(p: Float, beatsTotal: Int): TransitionFrame {
        val fadeIn = equalPowerIn(p)
        val fadeOut = equalPowerOut(p)
        val lfoPhase = 2f * PI.toFloat() * 2f * p
        val center = 866f
        val centerOut = center * 2f.pow(cos(lfoPhase) * 0.78f)
        val centerIn = center * 2f.pow(-cos(lfoPhase) * 0.78f)
        val clampHz: (Float) -> Float = { it.coerceIn(300f, 2400f) }
        val q = 0.80f
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            bassDuckOut = 0.22f * fadeIn,
            bassDuckIn = 0.22f * fadeOut,
            sweepHz = clampHz(centerOut),
            sweepHzIn = clampHz(centerIn),
            sweepQ = q,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.BAND_PASS,
            sweepModeIn = MixSweepAudioProcessor.FilterMode.BAND_PASS,
        )
    }

    private fun melt(p: Float, beatsTotal: Int, bpm: Float): TransitionFrame {
        val meltBeats = 4
        val meltStart = if (bpm > 0f && beatsTotal > 0) {
            (1f - meltBeats.toFloat() / beatsTotal).coerceIn(0f, 0.9f)
        } else 0.75f

        if (p < meltStart) {
            return TransitionFrame(
                fadeIn = 0f,
                fadeOut = 1f,
            )
        }

        val t = ((p - meltStart) / (1f - meltStart)).coerceIn(0f, 1f)
        val speed = (MIN_MELT_SPEED + (1f - MIN_MELT_SPEED) * (1f - t).pow(2)).coerceIn(MIN_MELT_SPEED, 1f)
        val fadeIn = equalPowerIn((t / 0.85f).coerceIn(0f, 1f))
        val fadeOut = equalPowerOut(t)
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            speedOut = speed,
        )
    }

    private fun slam(p: Float): TransitionFrame = if (p < 0.5f) {
        TransitionFrame(fadeIn = 0f, fadeOut = 1f)
    } else {
        TransitionFrame(fadeIn = 1f, fadeOut = 0f, limiterHoldMs = 50)
    }

    private fun dissolve(p: Float, beatsTotal: Int, bpm: Float): TransitionFrame {
        val tailStart = 0.35f
        val fadeIn = equalPowerIn((p / 0.60f).coerceIn(0f, 1f))
        val effectWet = 0.8f * smoothstep(0.18f, 0.45f, p)
        val effectDelayMs = if (bpm > 0f) 60_000f / bpm else 250f
        return if (p < tailStart) {
            TransitionFrame(fadeIn = fadeIn, fadeOut = 1f, effectWet = effectWet, effectDelayMs = effectDelayMs, effectFeedback = 0.45f)
        } else {
            val t = ((p - tailStart) / (1f - tailStart)).coerceIn(0f, 1f)
            val halfLives = (beatsTotal.coerceAtLeast(1) / 8f) * t * 2f
            val tail = 2f.pow(-halfLives * 3.32f / 2f) * (1f - smoothstep(0.92f, 1f, p))
            TransitionFrame(
                fadeIn = fadeIn,
                fadeOut = tail.coerceIn(0f, 1f),
                echoTailOut = 1f - t,
                bassDuckOut = smoothstep(0.4f, 0.8f, p),
                effectWet = effectWet,
                effectDelayMs = effectDelayMs,
                effectFeedback = 0.45f,
            )
        }
    }

    private fun muffle(p: Float, beatsTotal: Int): TransitionFrame {
        val beats = beatsTotal.coerceAtLeast(4)
        val swap = 0.75f
        val exit = (swap + 2f / beats).coerceAtMost(1f)
        val lead = (swap - 8f / beats).coerceAtLeast(0f)
        val span = (swap - lead).coerceAtLeast(0.05f)
        val t = ((p - lead) / span).coerceIn(0f, 1f)
        val fadeIn = equalPowerIn(t)
        val fadeOut = if (p < swap) 1f - 0.15f * t else 0.85f * (1f - smoothstep(swap, exit, p))
        val cutoff = 16_000f * (180f / 16_000f).pow(t)
        val bassT = smoothstep((swap - 0.04f).coerceAtLeast(0f), (swap + 0.04f).coerceAtMost(1f), p)
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            bassDuckOut = 1f - equalPowerOut(bassT),
            bassDuckIn = 1f - equalPowerIn(bassT),
            bassSwapOut = p >= swap,
            bassSwapIn = p >= swap,
            sweepHz = cutoff,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.LOW_PASS,
            sweepQ = 0.9f,
        )
    }

    private fun beatRoll(p: Float, bpm: Float): TransitionFrame {
        val beatMs = if (bpm > 0f) 60_000f / bpm else 500f
        val dropSeam = smoothstep(0.76f, 0.85f, p)
        val fadeOut = equalPowerOut(dropSeam)
        val teaserIn = 0.28f * smoothstep(0.28f, 0.72f, p)
        val fadeIn = (teaserIn + (1f - teaserIn) * equalPowerIn(dropSeam)).coerceIn(0f, 1f)
        val rollBuild = smoothstep(0.30f, 0.80f, p)
        val hpOutHz = 28f * (1_500f / 28f).pow(rollBuild)
        val hpInHz = entryHighPass(p, topHz = 900f, openBy = 0.82f)
        val echoSend = smoothstep(0.58f, 0.74f, p) * (1f - smoothstep(0.79f, 0.86f, p)) * 0.45f
        val bassSwap = smoothstep(0.72f, 0.82f, p)
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            bassDuckOut = 1f - equalPowerOut(bassSwap),
            bassDuckIn = 1f - equalPowerIn(bassSwap),
            bassSwapOut = p >= 0.78f,
            bassSwapIn = p >= 0.78f,
            sweepHz = hpOutHz,
            sweepHzIn = hpInHz,
            sweepQ = 0.75f + 0.55f * rollBuild,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.HIGH_PASS,
            sweepModeIn = if (hpInHz > 22f) MixSweepAudioProcessor.FilterMode.HIGH_PASS else MixSweepAudioProcessor.FilterMode.BYPASS,
            effectWet = echoSend,
            effectDelayMs = (beatMs * 0.5f).coerceIn(160f, 420f),
            effectFeedback = 0.40f,
            limiterHoldMs = if (p >= 0.76f) 50 else 0,
        )
    }

    private fun bridge(p: Float): TransitionFrame = TransitionFrame(
        fadeIn = equalPowerIn(p),
        fadeOut = equalPowerOut(p),
    )


    private fun entryHighPass(p: Float, topHz: Float, openBy: Float): Float {
        val remaining = 1f - smoothstep(0f, openBy, p)
        if (remaining <= 0f) return 20f
        return 20f * (topHz / 20f).pow(remaining.pow(0.35f))
    }

    private fun echoOut(p: Float, bpm: Float): TransitionFrame {
        val cut = 0.46f
        val beatMs = if (bpm > 0f) 60_000f / bpm else 500f
        val seam = smoothstep(cut - 0.11f, cut + 0.11f, p)
        val fadeOut = equalPowerOut(seam)
        val fadeIn = equalPowerIn(seam)
        val sendUp = smoothstep(0.14f, cut, p)
        val sendCut = 1f - smoothstep(cut, 0.54f, p)
        val wet = 0.86f * sendUp * sendCut
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            effectWet = wet,
            effectDelayMs = (beatMs * 0.5f).coerceIn(180f, 450f),
            effectFeedback = 0.56f,
            limiterHoldMs = if (p in 0.40f..0.50f) 50 else 0,
        )
    }

    private fun filterSweep(p: Float): TransitionFrame {
        val lp = 20_000f * (300f / 20_000f).pow(p.pow(0.6f))
        val hp = entryHighPass(p, 1_200f, 0.36f)
        val q = 0.707f + 0.15f * sin(PI.toFloat() * p)
        return TransitionFrame(
            fadeIn = equalPowerIn(smoothstep(0f, 0.58f, p)),
            fadeOut = equalPowerOut(smoothstep(0.42f, 1f, p)),
            sweepHz = lp,
            sweepHzIn = hp,
            sweepQ = q,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.LOW_PASS,
            sweepModeIn = if (hp > 22f) MixSweepAudioProcessor.FilterMode.HIGH_PASS else MixSweepAudioProcessor.FilterMode.BYPASS,
            bassDuckOut = 1f - equalPowerOut(smoothstep(0.35f, 0.70f, p)),
            bassDuckIn = 1f - equalPowerIn(smoothstep(0.35f, 0.70f, p)),
        )
    }

    private fun dubThrow(p: Float, bpm: Float): TransitionFrame {
        val cut = 0.875f
        val beatMs = if (bpm > 0f) 60_000f / bpm else 500f
        val seam = smoothstep(cut - 0.05f, cut + 0.05f, p)
        val fadeIn = equalPowerIn(seam)
        val fadeOut = equalPowerOut(seam)
        val wet = 0.95f * smoothstep(0.25f, cut, p)
        val lp = 20_000f * (1_800f / 20_000f).pow(smoothstep(0.5f, 1f, p))
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            sweepHz = lp,
            sweepQ = 0.8f,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.LOW_PASS,
            bassDuckOut = smoothstep(0.84f, 0.92f, p),
            effectWet = wet,
            effectDelayMs = beatMs / 2f,
            effectFeedback = 0.72f,
            limiterHoldMs = if (p >= cut) 50 else 0,
        )
    }

    private fun reverbWash(p: Float): TransitionFrame {
        val fadeIn = equalPowerIn(smoothstep(0.20f, 0.90f, p))
        val fadeOut = equalPowerOut(smoothstep(0.15f, 0.90f, p))
        val wet = 0.85f * smoothstep(0f, 0.5f, p)
        val lp = 20_000f * (2_200f / 20_000f).pow(smoothstep(0.3f, 1f, p))
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            sweepHz = lp,
            sweepQ = 0.75f,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.LOW_PASS,
            bassDuckOut = smoothstep(0.4f, 0.8f, p),
            effectWet = wet,
            effectDelayMs = 95f,
            effectFeedback = 0.30f,
        )
    }

    private fun vocalHandoff(p: Float): TransitionFrame {
        val seam = smoothstep(0.22f, 0.88f, p)
        val fadeIn = equalPowerIn(seam)
        val fadeOut = equalPowerOut(seam)
        val wet = 0.65f * smoothstep(0.25f, 0.78f, p)
        val lp = 20_000f * (2_600f / 20_000f).pow(smoothstep(0.30f, 0.95f, p))
        val hpOpen = smoothstep(0.18f, 0.62f, p)
        val hpHz = 320f * (20f / 320f).pow(hpOpen)
        return TransitionFrame(
            fadeIn = fadeIn,
            fadeOut = fadeOut,
            sweepHz = lp,
            sweepHzIn = hpHz,
            sweepQ = 0.75f,
            sweepModeOut = MixSweepAudioProcessor.FilterMode.LOW_PASS,
            sweepModeIn = if (hpHz > 22f) MixSweepAudioProcessor.FilterMode.HIGH_PASS else MixSweepAudioProcessor.FilterMode.BYPASS,
            effectWet = wet,
            effectDelayMs = 95f,
            effectFeedback = 0.30f,
            limiterHoldMs = if (p >= 0.85f) 50 else 0,
        )
    }

    private fun tapeStop(p: Float): TransitionFrame {
        val spinStart = 0.72f
        val t = smoothstep(spinStart, 1f, p)
        val speed = (1f - 0.65f * t * t).coerceAtLeast(MIN_MELT_SPEED)
        val seam = smoothstep(0.84f, 0.98f, p)
        val reverbWet = 0.48f * smoothstep(spinStart, 0.92f, p)
        return TransitionFrame(
            fadeIn = equalPowerIn(seam),
            fadeOut = equalPowerOut(seam),
            speedOut = speed,
            effectWet = reverbWet,
            effectDelayMs = 95f,
            effectFeedback = 0.30f,
            limiterHoldMs = if (p >= 0.84f) 50 else 0,
        )
    }


    data class SpeedStep(val atMs: Long, val speed: Float)

    fun tempoReleaseSchedule(
        fromSpeed: Float,
        toSpeed: Float,
        bpm: Float,
        beats: Int = 32,
    ): List<SpeedStep> {
        val start = fromSpeed.coerceIn(0.5f, 2f)
        val end = toSpeed.coerceIn(0.5f, 2f)
        val totalChange = abs(start - end)
        if (totalChange < 0.0005f) return emptyList()

        val rampMs = if (bpm > 0f) (beats * 60_000f / bpm).toLong().coerceIn(2_000L, 30_000L) else 4_000L

        val minMsForRate = (totalChange / 0.005f * 1000f).toLong()
        val effectiveRampMs = maxOf(rampMs, minMsForRate)

        val stepPeriodMs = 250L
        val stepCount = (effectiveRampMs / stepPeriodMs).toInt().coerceIn(4, 200)
        val steps = ArrayList<SpeedStep>(stepCount)
        for (i in 1..stepCount) {
            val frac = i.toFloat() / stepCount
            val speed = start + (end - start) * frac
            steps.add(SpeedStep(atMs = (effectiveRampMs * frac).toLong(), speed = speed))
        }
        return steps
    }


    fun equalPowerIn(t: Float): Float = sin(t.coerceIn(0f, 1f) * PI.toFloat() / 2f)

    fun equalPowerOut(t: Float): Float = cos(t.coerceIn(0f, 1f) * PI.toFloat() / 2f).coerceAtLeast(0f)

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun loudnessMatchGain(targetLufs: Float?, actualLufs: Float?): Float {
        if (targetLufs == null || actualLufs == null) return 1f
        if (targetLufs.isNaN() || actualLufs.isNaN()) return 1f
        val deltaDb = (targetLufs - actualLufs).coerceIn(-10f, 10f)
        return 10f.pow(deltaDb / 20f)
    }

}
