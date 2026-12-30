package com.alananasss.kittytune

import com.alananasss.kittytune.audio.automix.AiTransitionPlanner
import com.alananasss.kittytune.audio.automix.BeatAnalyzer
import com.alananasss.kittytune.audio.automix.KeyHarmony
import com.alananasss.kittytune.audio.automix.LoopTransitionMode
import com.alananasss.kittytune.audio.automix.MixDspBridge
import com.alananasss.kittytune.audio.automix.MixFilterKind
import com.alananasss.kittytune.audio.automix.MixSweepAudioProcessor
import com.alananasss.kittytune.audio.automix.MixTransitionPresets
import com.alananasss.kittytune.audio.automix.TransitionGates
import com.alananasss.kittytune.audio.automix.toTransitionPreset
import com.alananasss.kittytune.audio.automix.TransitionPlan
import com.alananasss.kittytune.audio.automix.TransitionPreset
import com.alananasss.kittytune.audio.automix.planFrameAt
import com.alananasss.kittytune.data.local.GridTrust
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MixTransitionPresetsTest {

    private fun frame(style: MixTransitionPresets.MixTransitionStyle, p: Float) =
        MixTransitionPresets.frame(style, p, beatsTotal = 16, bpm = 124f)


    @Test
    fun `fade keeps constant power`() {
        var p = 0f
        while (p <= 1f) {
            val f = frame(MixTransitionPresets.MixTransitionStyle.FADE, p)
            val power = f.fadeIn * f.fadeIn + f.fadeOut * f.fadeOut
            assertEquals(1f, power, absoluteTolerance = 0.002f, message = "at p=$p")
            p += 0.05f
        }
    }

    @Test
    fun `fade starts silent in and ends silent out`() {
        val start = frame(MixTransitionPresets.MixTransitionStyle.FADE, 0f)
        val end = frame(MixTransitionPresets.MixTransitionStyle.FADE, 1f)
        assertEquals(0f, start.fadeIn, absoluteTolerance = 1e-4f)
        assertEquals(1f, start.fadeOut, absoluteTolerance = 1e-4f)
        assertEquals(1f, end.fadeIn, absoluteTolerance = 1e-4f)
        assertEquals(0f, end.fadeOut, absoluteTolerance = 1e-4f)
    }

    @Test
    fun `slam is a hard cut with limiter only at the seam`() {
        val before = frame(MixTransitionPresets.MixTransitionStyle.SLAM, 0.49f)
        val after = frame(MixTransitionPresets.MixTransitionStyle.SLAM, 0.51f)
        assertEquals(1f, before.fadeOut)
        assertEquals(0f, before.fadeIn)
        assertEquals(0, before.limiterHoldMs)
        assertEquals(0f, after.fadeOut)
        assertEquals(1f, after.fadeIn)
        assertEquals(50, after.limiterHoldMs)
    }


    @Test
    fun `blend swaps bass at the midpoint`() {
        val before = frame(MixTransitionPresets.MixTransitionStyle.BLEND, 0.45f)
        val after = frame(MixTransitionPresets.MixTransitionStyle.BLEND, 0.55f)
        assertTrue(!before.bassSwapOut)
        assertTrue(!before.bassSwapIn)
        assertTrue(after.bassSwapOut)
        assertTrue(after.bassSwapIn)
        assertTrue(before.bassDuckOut < after.bassDuckOut)
        assertTrue(before.bassDuckIn > after.bassDuckIn)
        val power = before.fadeIn * before.fadeIn + before.fadeOut * before.fadeOut
        assertEquals(1f, power, absoluteTolerance = 0.002f)
    }


    @Test
    fun `rise sweeps the cutoff up and cuts on the drop`() {
        var previousHz = 0f
        var p = 0.02f
        while (p < 0.45f) {
            val f = frame(MixTransitionPresets.MixTransitionStyle.RISE, p)
            val hz = f.sweepHz ?: 0f
            assertTrue(hz > previousHz, "sweep must rise, at p=$p hz=$hz")
            assertTrue(hz >= 40f && hz <= 3000f)
            assertTrue(f.sweepQ >= 0.7f)
            previousHz = hz
            p += 0.05f
        }
        val drop = frame(MixTransitionPresets.MixTransitionStyle.RISE, 0.9f)
        assertEquals(1f, drop.fadeIn)
        assertEquals(0f, drop.fadeOut)
        assertEquals(50, drop.limiterHoldMs)
    }


    @Test
    fun `wave sweeps both decks in counter-phase`() {
        val start = frame(MixTransitionPresets.MixTransitionStyle.WAVE, 0.0f)
        val crossing = frame(MixTransitionPresets.MixTransitionStyle.WAVE, 0.125f)
        val swapped = frame(MixTransitionPresets.MixTransitionStyle.WAVE, 0.25f)
        val out0 = start.sweepHz ?: 0f
        val in0 = start.sweepHzIn ?: 0f
        assertTrue((out0 - in0) > 600f, "counter-phase start, got $out0 vs $in0")
        val midGap = kotlin.math.abs((crossing.sweepHz ?: 0f) - (crossing.sweepHzIn ?: 0f))
        assertTrue(midGap < 100f, "crossing the middle, got gap $midGap")
        val outS = swapped.sweepHz ?: 0f
        val inS = swapped.sweepHzIn ?: 0f
        assertTrue((inS - outS) > 600f, "roles swapped, got $outS vs $inS")
        assertTrue(out0 in 300f..2400f && in0 in 300f..2400f)
    }


    @Test
    fun `melt slows monotonically and never leaves silence under the platter`() {
        val meltStart = 0.75f
        val before = frame(MixTransitionPresets.MixTransitionStyle.MELT, meltStart - 0.1f)
        assertEquals(1f, before.speedOut)

        var previous = Float.MAX_VALUE
        var p = meltStart
        while (p <= 1f) {
            val f = frame(MixTransitionPresets.MixTransitionStyle.MELT, p)
            assertTrue(f.speedOut <= previous, "monotonic slowdown at p=$p")
            assertTrue(f.speedOut in 0f..1f)
            previous = f.speedOut
            p += 0.05f
        }
        val stopped = frame(MixTransitionPresets.MixTransitionStyle.MELT, 1f)
        assertEquals(MixTransitionPresets.MIN_MELT_SPEED, stopped.speedOut, absoluteTolerance = 1e-4f)
        assertEquals(1f, stopped.fadeIn)
        assertEquals(0f, stopped.fadeOut)
    }

    @Test
    fun `melt raises the incoming deck under the platter so the seam is never silent`() {
        val meltStart = 0.75f
        var p = meltStart
        while (p < 1f) {
            val f = frame(MixTransitionPresets.MixTransitionStyle.MELT, p)
            assertTrue(f.fadeIn >= 0f)
            if (p > meltStart + 0.2f) assertTrue(f.fadeIn > 0f, "deck B audible at p=$p")
            p += 0.05f
        }
        val drop = frame(MixTransitionPresets.MixTransitionStyle.MELT, 1f)
        assertEquals(1f, drop.fadeIn)
        val mid = frame(MixTransitionPresets.MixTransitionStyle.MELT, 0.9f)
        val power = mid.fadeIn * mid.fadeIn + mid.fadeOut * mid.fadeOut
        assertTrue(power in 0.8f..1.2f, "power at the handover, got $power")
    }

    @Test
    fun `melt hands over cleanly at every transition length`() {
        for (beats in intArrayOf(4, 8, 16, 32, 64)) {
            val end = MixTransitionPresets.frame(
                MixTransitionPresets.MixTransitionStyle.MELT, 1f, beatsTotal = beats, bpm = 124f,
            )
            assertEquals(1f, end.fadeIn, absoluteTolerance = 1e-4f, message = "beats=$beats")
            assertEquals(0f, end.fadeOut, absoluteTolerance = 1e-4f, message = "beats=$beats")
            val meltStart = (1f - 4f / beats).coerceIn(0f, 0.9f)
            var p = meltStart
            while (p <= 1f) {
                val f = MixTransitionPresets.frame(
                    MixTransitionPresets.MixTransitionStyle.MELT, p, beatsTotal = beats, bpm = 124f,
                )
                val power = f.fadeIn * f.fadeIn + f.fadeOut * f.fadeOut
                assertTrue(power <= 1.2f, "power overshoot ${power} at beats=$beats p=$p")
                p += 0.02f
            }
        }
    }


    @Test
    fun `dissolve decays the tail exponentially under the incoming track`() {
        var previousOut = Float.MAX_VALUE
        var p = 0.4f
        while (p <= 1f) {
            val f = frame(MixTransitionPresets.MixTransitionStyle.DISSOLVE, p)
            assertTrue(f.fadeOut <= previousOut, "tail must decay, at p=$p")
            assertTrue(f.fadeIn >= previousOut * 0f)
            previousOut = f.fadeOut
            p += 0.05f
        }
        val under = frame(MixTransitionPresets.MixTransitionStyle.DISSOLVE, 0.5f)
        assertTrue(under.fadeIn > 0.4f)
    }


    @Test
    fun `auto picks blend for a tight harmonic pair`() {
        val style = MixTransitionPresets.autoSelect(
            outBpm = 124f, inBpm = 125f,
            keyFit = KeyHarmony.Fit.SAME, energyGap = 0.1f,
        )
        assertEquals(MixTransitionPresets.MixTransitionStyle.BLEND, style)
    }

    @Test
    fun `auto picks rise for a fast incoming track`() {
        val style = MixTransitionPresets.autoSelect(
            outBpm = 120f, inBpm = 132f,
            keyFit = KeyHarmony.Fit.SAME, energyGap = 0.1f,
        )
        assertEquals(MixTransitionPresets.MixTransitionStyle.RISE, style)
    }

    @Test
    fun `auto picks slam when keys clash and energy jumps`() {
        val style = MixTransitionPresets.autoSelect(
            outBpm = 124f, inBpm = 124f,
            keyFit = KeyHarmony.Fit.CLASH, energyGap = 0.5f,
        )
        assertEquals(MixTransitionPresets.MixTransitionStyle.SLAM, style)
    }

    @Test
    fun `auto picks dissolve for a clash without an energy jump`() {
        val style = MixTransitionPresets.autoSelect(
            outBpm = 124f, inBpm = 124f,
            keyFit = KeyHarmony.Fit.CLASH, energyGap = 0.1f,
        )
        assertEquals(MixTransitionPresets.MixTransitionStyle.DISSOLVE, style)
    }

    @Test
    fun `auto falls back to fade for mild drift with unknown keys`() {
        val style = MixTransitionPresets.autoSelect(
            outBpm = 124f, inBpm = 129f,
            keyFit = null, energyGap = null,
        )
        assertEquals(MixTransitionPresets.MixTransitionStyle.FADE, style)
    }


    @Test
    fun `tempo release never exceeds half a percent per second`() {
        val schedule = MixTransitionPresets.tempoReleaseSchedule(
            fromSpeed = 1.06f, toSpeed = 1.0f, bpm = 124f, beats = 32,
        )
        assertTrue(schedule.isNotEmpty())
        var previousAtMs = 0L
        var previousSpeed = 1.06f
        for (step in schedule) {
            val dtSeconds = (step.atMs - previousAtMs) / 1000f
            val rate = kotlin.math.abs(previousSpeed - step.speed) / dtSeconds
            assertTrue(rate <= 0.0055f, "rate $rate/s above 0.5 %/s at ${step.atMs}ms")
            previousAtMs = step.atMs
            previousSpeed = step.speed
        }
        assertEquals(1.0f, schedule.last().speed, absoluteTolerance = 1e-4f)
    }

    @Test
    fun `tempo release is empty when there is nothing to release`() {
        val schedule = MixTransitionPresets.tempoReleaseSchedule(1f, 1f, 124f)
        assertTrue(schedule.isEmpty())
    }


    @Test
    fun `loudness match is unity without data and -6dB for a loud target`() {
        assertEquals(1f, MixTransitionPresets.loudnessMatchGain(null, null))
        assertEquals(0.501f, MixTransitionPresets.loudnessMatchGain(-14f, -8f), absoluteTolerance = 0.01f)
    }

    @Test
    fun `auto selects dissolve for slowdowns and never picks melt`() {
        val style = MixTransitionPresets.autoSelect(
            outBpm = 128f, inBpm = 112f,
            keyFit = KeyHarmony.Fit.SAME, energyGap = 0.1f,
        )
        assertEquals(MixTransitionPresets.MixTransitionStyle.DISSOLVE, style)
    }

    @Test
    fun `all 17 engine styles produce finite bounded frames and clean endpoints`() {
        val styles = MixTransitionPresets.MixTransitionStyle.entries
            .filter { it != MixTransitionPresets.MixTransitionStyle.AUTO }
        for (style in styles) {
            var p = 0f
            while (p <= 1.0001f) {
                val f = MixTransitionPresets.frame(style, p.coerceAtMost(1f), beatsTotal = 16, bpm = 124f)
                assertTrue(f.fadeIn.isFinite() && f.fadeIn in 0f..1f, "$style fadeIn=${f.fadeIn} at p=$p")
                assertTrue(f.fadeOut.isFinite() && f.fadeOut in 0f..1f, "$style fadeOut=${f.fadeOut} at p=$p")
                assertTrue(f.speedOut.isFinite() && f.speedOut in MixTransitionPresets.MIN_MELT_SPEED..1f, "$style speed=${f.speedOut} at p=$p")
                p += 0.05f
            }
            val end = MixTransitionPresets.frame(style, 1f, beatsTotal = 16, bpm = 124f)
            assertEquals(1f, end.fadeIn, absoluteTolerance = 1e-3f, message = "$style end fadeIn")
            assertTrue(end.fadeOut <= 0.15f, "$style end fadeOut=${end.fadeOut}")
        }
        val tapeEnd = MixTransitionPresets.frame(MixTransitionPresets.MixTransitionStyle.TAPE_STOP, 1f, beatsTotal = 8, bpm = 120f)
        assertEquals(MixTransitionPresets.MIN_MELT_SPEED, tapeEnd.speedOut, absoluteTolerance = 1e-3f)
    }

    @Test
    fun `planFrameAt delegates uncustomized engine presets including tape stop`() {
        val plan = TransitionPlan().withPresetSelected(TransitionPreset.TAPE_STOP)
        val end = planFrameAt(plan, 1f, beatsTotal = 8, bpm = 120f)
        assertEquals(MixTransitionPresets.MIN_MELT_SPEED, end.speedOut, absoluteTolerance = 1e-3f)
        assertEquals(1f, end.fadeIn, absoluteTolerance = 1e-3f)
        assertEquals(0f, end.fadeOut, absoluteTolerance = 1e-3f)
    }

    @Test
    fun `detectSilenceSpans catches a 400ms dead-air gap inside active audio`() {
        val sr = 1000
        val pcm = FloatArray(1000) { idx ->
            if (idx in 200 until 600) 0f else 0.5f
        }
        val spans = BeatAnalyzer.detectSilenceSpans(pcm, sr, windowStartMs = 34_850L)
        assertEquals(1, spans.size)
        assertEquals(35_050L..35_450L, spans.first())
    }

    @Test
    fun `ai planner avoids incoming silence spans and never picks melt`() {
        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 120f,
                inBpm = 122f,
                keyFit = KeyHarmony.Fit.SAME,
                outEnergy = 0.7f,
                inEnergy = 0.7f,
                outPeriodMs = 500.0,
                inPeriodMs = 491.8,
                tempoRatio = 120f / 122f,
                baseOverlapMs = 8_000L,
                baseIncomingStartMs = 0L,
                nextDurationMs = 180_000L,
                naturalEndMs = 180_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                inSilenceSpans = listOf(0L..1_000L),
            )
        )
        assertTrue(plan != null)
        assertTrue(plan.style != MixTransitionPresets.MixTransitionStyle.MELT)
        assertTrue(plan.incomingStartMs >= 1_000L, "expected planner to skip leading silence, got ${plan.incomingStartMs}ms")
    }

    @Test
    fun `ai planner places exit inside clean instrumental outro and preserves clean intro`() {
        val outEnergyVals = FloatArray(160) { i ->
            when {
                i < 84 -> 0.95f
                i < 136 -> 0.70f
                i < 148 -> 0.45f
                else -> 0.02f
            }
        }
        val outVocalVals = FloatArray(160) { i ->
            when {
                i < 84 -> 0.85f
                i < 136 -> 0.05f
                i < 148 -> 0.80f
                else -> 0.0f
            }
        }
        val inEnergyVals = FloatArray(160) { i -> if (i < 40) 0.75f else 0.90f }
        val inVocalVals = FloatArray(160) { i -> if (i < 40) 0.05f else 0.85f }

        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 117f,
                inBpm = 123f,
                keyFit = KeyHarmony.Fit.SAME,
                outEnergy = 0.8f,
                inEnergy = 0.8f,
                outPeriodMs = 60_000.0 / 117.0,
                inPeriodMs = 60_000.0 / 123.0,
                tempoRatio = 117f / 123f,
                tempoStretchViable = true,
                outTailAnchorMs = 145_000L,
                inHeadAnchorMs = 0L,
                earliestLegalTriggerMs = 120_000L,
                baseMixOutMs = 176_000L,
                baseOverlapMs = 8_200L,
                baseIncomingStartMs = 0L,
                allowAutoEntry = true,
                nextDurationMs = 208_000L,
                naturalEndMs = 185_000L,
                outVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(145_000L, outVocalVals)),
                inVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(0L, inVocalVals)),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outEnergySegments = listOf(BeatAnalyzer.EnergySegment(145_000L, outEnergyVals)),
                inEnergySegments = listOf(BeatAnalyzer.EnergySegment(0L, inEnergyVals)),
                outSilenceSpans = listOf(182_000L..185_000L),
                inSilenceSpans = emptyList(),
            )
        )
        assertTrue(plan != null)
        assertTrue(plan.triggerTimeMs in 165_000L..173_000L, "unexpected AI exit ${plan.triggerTimeMs}ms")
        assertTrue(plan.incomingStartMs <= 500L, "expected AI to keep clean 0:00 intro, got ${plan.incomingStartMs}ms")
        assertTrue(plan.clashBeats < 0.5f, "expected zero vocal clash, got ${plan.clashBeats}b")
    }

    @Test
    fun `ai planner pulls exit earlier to avoid a quiet fading outro`() {
        val outEnergyVals = FloatArray(160) { i ->
            when {
                i < 80 -> 0.90f
                i < 100 -> 0.55f
                i < 140 -> 0.10f
                else -> 0.02f
            }
        }
        val inEnergyVals = FloatArray(160) { 0.85f }
        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 124f,
                inBpm = 126f,
                keyFit = KeyHarmony.Fit.NEIGHBOUR,
                outEnergy = 0.8f,
                inEnergy = 0.8f,
                outPeriodMs = 60_000.0 / 124.0,
                inPeriodMs = 60_000.0 / 126.0,
                tempoRatio = 124f / 126f,
                tempoStretchViable = true,
                outTailAnchorMs = 145_000L,
                inHeadAnchorMs = 0L,
                earliestLegalTriggerMs = 120_000L,
                baseMixOutMs = 175_000L,
                baseOverlapMs = 7_740L,
                baseIncomingStartMs = 0L,
                allowAutoEntry = true,
                nextDurationMs = 190_000L,
                naturalEndMs = 185_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outEnergySegments = listOf(BeatAnalyzer.EnergySegment(145_000L, outEnergyVals)),
                inEnergySegments = listOf(BeatAnalyzer.EnergySegment(0L, inEnergyVals)),
                outSilenceSpans = listOf(180_000L..185_000L),
            )
        )
        assertTrue(plan != null)
        assertTrue(plan.triggerTimeMs <= 166_000L, "expected AI to pull exit before quiet fadeout, got ${plan.triggerTimeMs}ms")
    }

    @Test
    fun `all 16 named presets share single source of truth across planFrameAt and MixDspBridge`() {
        val namedPresets = listOf(
            TransitionPreset.FADE,
            TransitionPreset.BRIDGE,
            TransitionPreset.BLEND,
            TransitionPreset.LOOP,
            TransitionPreset.RISE,
            TransitionPreset.WAVE,
            TransitionPreset.SLAM,
            TransitionPreset.MUFFLE,
            TransitionPreset.MELT,
            TransitionPreset.DISSOLVE,
            TransitionPreset.ECHO_OUT,
            TransitionPreset.FILTER_SWEEP,
            TransitionPreset.DUB_THROW,
            TransitionPreset.REVERB_WASH,
            TransitionPreset.VOCAL_HANDOFF,
            TransitionPreset.TAPE_STOP,
        )
        for (preset in namedPresets) {
            val plan = TransitionPlan().withPresetSelected(preset)
            val style = plan.toEngineStyle()!!
            val outAuto = MixDspBridge.buildAutomation(
                plan = plan, outgoing = true, windowStartMs = 60_000L, windowDurationMs = 8_000L, bpm = 120f,
            )
            val inAuto = MixDspBridge.buildAutomation(
                plan = plan, outgoing = false, windowStartMs = 0L, windowDurationMs = 8_000L, bpm = 120f,
            )
            for (step in 0..20) {
                val p = step / 20f
                val pf = planFrameAt(plan, p, beatsTotal = 16, bpm = 120f)
                val ef = MixTransitionPresets.frame(style, p, beatsTotal = 16, bpm = 120f)
                assertEquals(ef.fadeIn, pf.fadeIn, absoluteTolerance = 1e-4f, message = "$preset fadeIn mismatch at p=$p")
                assertEquals(ef.fadeOut, pf.fadeOut, absoluteTolerance = 1e-4f, message = "$preset fadeOut mismatch at p=$p")
                val midOut = outAuto?.midAt(p) ?: 1f
                val midIn = inAuto?.midAt(p) ?: 1f
                val lowOut = outAuto?.lowAt(p) ?: 1f
                val lowIn = inAuto?.lowAt(p) ?: 1f
                val totalPower = (pf.fadeOut * midOut) * (pf.fadeOut * midOut) +
                    (pf.fadeIn * midIn) * (pf.fadeIn * midIn)
                assertTrue(totalPower in 0.85f..1.10f, "$preset power=$totalPower out of [0.85..1.10] at p=$p")
                val totalBass = kotlin.math.sqrt(
                    (pf.fadeOut * lowOut) * (pf.fadeOut * lowOut) +
                        (pf.fadeIn * lowIn) * (pf.fadeIn * lowIn)
                )
                assertTrue(totalBass >= 0.45f, "$preset bass hole=$totalBass at p=$p")
            }
        }
        val waveOut = MixDspBridge.buildAutomation(
            plan = TransitionPlan().withPresetSelected(TransitionPreset.WAVE),
            outgoing = true, windowStartMs = 60_000L, windowDurationMs = 8_000L, bpm = 120f,
        )
        assertEquals(MixFilterKind.BAND_PASS, waveOut?.filterKind)
        val riseOut = MixDspBridge.buildAutomation(
            plan = TransitionPlan().withPresetSelected(TransitionPreset.RISE),
            outgoing = true, windowStartMs = 60_000L, windowDurationMs = 8_000L, bpm = 120f,
        )
        assertEquals(MixFilterKind.HIGH_PASS, riseOut?.filterKind)
        assertEquals(MixSweepAudioProcessor.FilterMode.HIGH_PASS, MixTransitionPresets.frame(MixTransitionPresets.MixTransitionStyle.RISE, 0.2f, 16, 120f).sweepModeOut)
        assertEquals(LoopTransitionMode.BEAT_4, TransitionPlan().withPresetSelected(TransitionPreset.LOOP).loop)
    }

    @Test
    fun `ai planner maintains zero bar phase error against TransitionGates and avoids blind-spot cuts`() {
        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 120f,
                inBpm = 122f,
                keyFit = KeyHarmony.Fit.SAME,
                outEnergy = 0.75f,
                inEnergy = 0.75f,
                outPeriodMs = 500.0,
                inPeriodMs = 60_000.0 / 122.0,
                tempoRatio = 120f / 122f,
                tempoStretchViable = true,
                outTailAnchorMs = 156_320L,
                inHeadAnchorMs = 350L,
                earliestLegalTriggerMs = 120_000L,
                baseMixOutMs = 171_000L,
                baseOverlapMs = 8_000L,
                baseIncomingStartMs = 1_111L,
                allowAutoEntry = true,
                nextDurationMs = 190_000L,
                naturalEndMs = 180_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outEnergySegments = emptyList(),
                inEnergySegments = emptyList(),
            )
        )
        assertTrue(plan != null)
        val phaseErr = TransitionGates.phaseEvidence(
            outAnchorMs = 156_320L,
            outBarMs = 2_000.0,
            outTrust = GridTrust.PHRASE,
            pointOutMs = plan.triggerTimeMs,
            inAnchorMs = 350L,
            inBarMs = (60_000.0 / 122.0) * 4.0,
            inTrust = GridTrust.PHRASE,
            pointInMs = plan.incomingStartMs,
        )
        assertTrue(phaseErr != null && phaseErr < 0.005, "expected ~0 phase error, got $phaseErr s")
        assertTrue(plan.triggerTimeMs >= 156_000L, "AI cut too early into blind spot: ${plan.triggerTimeMs}ms")
    }

    @Test
    fun `ai planner respects mixIn and locks onto post-silence drop with RISE on speedup`() {
        val inEnergyVals = FloatArray(160) { i ->
            val ms = i * 250L
            when {
                ms < 5_000L -> 0.30f
                ms < 13_000L -> 0.55f
                ms < 21_200L -> 0.68f
                ms < 22_000L -> 0.02f
                else -> 0.95f
            }
        }
        val inVocalVals = FloatArray(160) { i ->
            val ms = i * 250L
            when {
                ms in 8_000L..21_200L -> 0.80f
                ms in 24_000L..38_000L -> 0.75f
                else -> 0.05f
            }
        }
        val outVocalVals = FloatArray(96) { 0.75f }
        val outEnergyVals = FloatArray(96) { 0.80f }

        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 106.4f,
                inBpm = 129.0f,
                keyFit = KeyHarmony.Fit.CLASH,
                outEnergy = 0.75f,
                inEnergy = 0.85f,
                outPeriodMs = 60_000.0 / 106.4,
                inPeriodMs = 60_000.0 / 129.0,
                tempoRatio = 1f,
                tempoStretchViable = false,
                outTailAnchorMs = 95_000L,
                inHeadAnchorMs = 350L,
                earliestLegalTriggerMs = 90_000L,
                baseMixOutMs = 113_000L,
                baseOverlapMs = 6_000L,
                baseIncomingStartMs = 13_000L,
                allowAutoEntry = true,
                nextDurationMs = 146_000L,
                naturalEndMs = 119_000L,
                outVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(95_000L, outVocalVals)),
                inVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(0L, inVocalVals)),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outEnergySegments = listOf(BeatAnalyzer.EnergySegment(95_000L, outEnergyVals)),
                inEnergySegments = listOf(BeatAnalyzer.EnergySegment(0L, inEnergyVals)),
                inSilenceSpans = listOf(21_200L..22_000L),
            )
        )
        assertTrue(plan != null)
        assertEquals(MixTransitionPresets.MixTransitionStyle.RISE, plan.style)
        assertTrue(plan.incomingStartMs in 22_000L..23_500L, "expected BABYLON drop ~0:22, got ${plan.incomingStartMs}ms")
    }

    @Test
    fun `onnx style cosine similarity returns 1 for identical vectors and 0 for orthogonal`() {
        val a = floatArrayOf(1f, 0f, 0f, 0f)
        val b = floatArrayOf(1f, 0f, 0f, 0f)
        val c = floatArrayOf(0f, 1f, 0f, 0f)
        val same = com.alananasss.kittytune.audio.automix.OnnxStyleTracker.cosineSimilarity(a, b)!!
        val ortho = com.alananasss.kittytune.audio.automix.OnnxStyleTracker.cosineSimilarity(a, c)!!
        assertTrue(kotlin.math.abs(same - 1.0f) < 1e-5f, "expected 1.0f, got $same")
        assertTrue(kotlin.math.abs(ortho - 0.0f) < 1e-5f, "expected 0.0f, got $ortho")
        assertEquals(null, com.alananasss.kittytune.audio.automix.OnnxStyleTracker.cosineSimilarity(null, a))
    }

    @Test
    fun `ai planner includes neural vibe score and prefers smooth blend on high style similarity`() {
        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 124f,
                inBpm = 126f,
                keyFit = KeyHarmony.Fit.NEIGHBOUR,
                outEnergy = 0.72f,
                inEnergy = 0.75f,
                outPeriodMs = 60_000.0 / 124.0,
                inPeriodMs = 60_000.0 / 126.0,
                tempoRatio = 124f / 126f,
                outTailAnchorMs = 170_000L,
                inHeadAnchorMs = 500L,
                earliestLegalTriggerMs = 160_000L,
                baseOverlapMs = 8_000L,
                baseIncomingStartMs = 500L,
                nextDurationMs = 200_000L,
                naturalEndMs = 190_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                styleSimilarity = 0.92f,
            )
        )
        assertTrue(plan != null)
        assertEquals(MixTransitionPresets.MixTransitionStyle.BLEND, plan.style)
        assertTrue(plan.reason.contains("vibe 0.92"), "expected vibe tag in reason: ${plan.reason}")
    }

    @Test
    fun `v57 creative fx toggle blocks ECHO_OUT REVERB_WASH TAPE_STOP and DUB_THROW`() {
        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 128f,
                inBpm = 90f,
                keyFit = KeyHarmony.Fit.CLASH,
                outEnergy = 0.85f,
                inEnergy = 0.35f,
                outPeriodMs = 60_000.0 / 128.0,
                inPeriodMs = 60_000.0 / 90.0,
                tempoRatio = 1f,
                tempoStretchViable = false,
                outTailAnchorMs = 170_000L,
                inHeadAnchorMs = 500L,
                earliestLegalTriggerMs = 160_000L,
                baseOverlapMs = 6_000L,
                baseIncomingStartMs = 500L,
                nextDurationMs = 200_000L,
                naturalEndMs = 190_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                allowCreativeFx = false,
            )
        )
        assertTrue(plan != null)
        assertTrue(
            plan.style !in setOf(
                MixTransitionPresets.MixTransitionStyle.ECHO_OUT,
                MixTransitionPresets.MixTransitionStyle.REVERB_WASH,
                MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
                MixTransitionPresets.MixTransitionStyle.DUB_THROW,
            ),
            "creative FX style should be disabled, got ${plan.style}"
        )
    }

    @Test
    fun `v57 overlap bias steers transition length between shorter and longer`() {
        val shortPlan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 124f,
                inBpm = 125f,
                keyFit = KeyHarmony.Fit.SAME,
                outEnergy = 0.72f,
                inEnergy = 0.74f,
                outPeriodMs = 60_000.0 / 124.0,
                inPeriodMs = 60_000.0 / 125.0,
                tempoRatio = 124f / 125f,
                outTailAnchorMs = 170_000L,
                inHeadAnchorMs = 500L,
                earliestLegalTriggerMs = 160_000L,
                baseOverlapMs = 8_000L,
                baseIncomingStartMs = 500L,
                nextDurationMs = 200_000L,
                naturalEndMs = 190_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                mixCharacter = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.CHARACTER_SMOOTH,
                overlapBias = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.OVERLAP_BIAS_SHORTER,
            )
        )
        val longPlan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 124f,
                inBpm = 125f,
                keyFit = KeyHarmony.Fit.SAME,
                outEnergy = 0.72f,
                inEnergy = 0.74f,
                outPeriodMs = 60_000.0 / 124.0,
                inPeriodMs = 60_000.0 / 125.0,
                tempoRatio = 124f / 125f,
                outTailAnchorMs = 170_000L,
                inHeadAnchorMs = 500L,
                earliestLegalTriggerMs = 160_000L,
                baseOverlapMs = 8_000L,
                baseIncomingStartMs = 500L,
                nextDurationMs = 200_000L,
                naturalEndMs = 190_000L,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                mixCharacter = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.CHARACTER_SMOOTH,
                overlapBias = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.OVERLAP_BIAS_LONGER,
            )
        )
        assertTrue(shortPlan != null && longPlan != null)
        assertTrue(longPlan.lengthBeats >= shortPlan.lengthBeats, "expected longer >= shorter: ${longPlan.lengthBeats} vs ${shortPlan.lengthBeats}")
    }

    @Test
    fun `v60 ai curve synthesizer draws custom volume bass filter and effect curves with flat power`() {
        val triggerMs = 150_000L
        val overlapMs = 8_000L
        val outEnergy = FloatArray(100) { idx -> if (idx < 45) 0.95f else 0.40f }
        val inEnergy = FloatArray(100) { idx -> if (idx < 30) 0.45f else 0.95f }
        val outVocal = FloatArray(100) { idx -> if (idx in 40..75) 0.85f else 0.10f }
        val inVocal = FloatArray(100) { idx -> if (idx in 45..70) 0.85f else 0.10f }
        val outBass = FloatArray(100) { 0.80f }
        val inBass = FloatArray(100) { idx -> if (idx >= 50) 0.85f else 0.10f }

        val base = TransitionPlan().withPresetSelected(TransitionPreset.BLEND)
        val res = com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.synthesize(
            com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.Input(
                basePlan = base,
                style = MixTransitionPresets.MixTransitionStyle.BLEND,
                triggerTimeMs = triggerMs,
                incomingStartMs = 0L,
                overlapMs = overlapMs,
                tempoRatio = 1f,
                beatsTotal = 16,
                outBpm = 124f,
                outVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(triggerMs, outVocal)),
                inVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(0L, inVocal)),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outBassSegments = listOf(com.alananasss.kittytune.audio.automix.BassSwapAnalyzer.BassSegment(triggerMs, outBass)),
                inBassSegments = listOf(com.alananasss.kittytune.audio.automix.BassSwapAnalyzer.BassSegment(0L, inBass)),
                outEnergySegments = listOf(BeatAnalyzer.EnergySegment(triggerMs, outEnergy)),
                inEnergySegments = listOf(BeatAnalyzer.EnergySegment(0L, inEnergy)),
                measuredBassSwapFraction = null,
                keyFit = KeyHarmony.Fit.CLASH,
                styleSimilarity = 0.45f,
                vocalThreshold = 0.50f,
            )
        )

        assertTrue(res != null, "synthesizer should produce custom curves when acoustic evidence is present")
        val plan = res.plan
        assertTrue(plan.customVolumeOut.size in 3..13, "expected clean decimated volume out curve")
        assertTrue(plan.customVolumeIn.size in 3..13, "expected clean decimated volume in curve")
        assertTrue(plan.customEqOut.isNotEmpty() && plan.customEqIn.isNotEmpty(), "expected bespoke bass EQ curves")
        assertTrue(plan.customFilterOut.isNotEmpty(), "expected clash/vocal filter pocket on outgoing deck")
        assertTrue(res.summary.contains("energy-eq"), "summary should tag energy compensation: ${res.summary}")
        assertTrue(res.summary.contains("vocal-pocket"), "summary should tag vocal pocket: ${res.summary}")

        val outAuto = MixDspBridge.buildAutomation(
            plan = plan, outgoing = true, windowStartMs = triggerMs, windowDurationMs = overlapMs, bpm = 124f,
        )
        val inAuto = MixDspBridge.buildAutomation(
            plan = plan, outgoing = false, windowStartMs = 0L, windowDurationMs = overlapMs, bpm = 124f,
        )
        assertTrue(outAuto != null && inAuto != null, "MixDspBridge must build automation for synthesized curves")
        for (step in 0..20) {
            val p = step / 20f
            val f = planFrameAt(plan, p, beatsTotal = 16, bpm = 124f)
            assertTrue(f.fadeIn in 0f..1f && f.fadeOut in 0f..1f)
            val pwr = f.fadeIn * f.fadeIn + f.fadeOut * f.fadeOut
            assertTrue(pwr in 0.80f..1.20f, "synthesized constant power violated at p=$p: $pwr")
        }
    }

    @Test
    fun `v60 ai curve synthesizer locks dissolve effect throw onto last outgoing vocal and skips mechanical styles`() {
        val triggerMs = 120_000L
        val overlapMs = 8_000L
        val outVocal = FloatArray(100) { idx -> if (idx in 45..62) 0.90f else 0.05f }

        val dissolveRes = com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.synthesize(
            com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.Input(
                basePlan = TransitionPlan().withPresetSelected(TransitionPreset.DISSOLVE),
                style = MixTransitionPresets.MixTransitionStyle.DISSOLVE,
                triggerTimeMs = triggerMs,
                incomingStartMs = 0L,
                overlapMs = overlapMs,
                tempoRatio = 1f,
                beatsTotal = 16,
                outBpm = 120f,
                outVocalSegments = listOf(com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(triggerMs, outVocal)),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outBassSegments = emptyList(),
                inBassSegments = emptyList(),
                outEnergySegments = emptyList(),
                inEnergySegments = emptyList(),
                measuredBassSwapFraction = null,
                keyFit = KeyHarmony.Fit.SAME,
                styleSimilarity = 0.80f,
                vocalThreshold = 0.50f,
            )
        )
        assertTrue(dissolveRes != null)
        assertTrue(dissolveRes.plan.customEffect.isNotEmpty(), "DISSOLVE must synthesize phrase-locked effect curve")
        assertTrue(dissolveRes.summary.contains("fx@"), "summary should report effect throw anchor: ${dissolveRes.summary}")

        for (mech in listOf(
            MixTransitionPresets.MixTransitionStyle.WAVE,
            MixTransitionPresets.MixTransitionStyle.RISE,
            MixTransitionPresets.MixTransitionStyle.MELT,
            MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
            MixTransitionPresets.MixTransitionStyle.SLAM,
            MixTransitionPresets.MixTransitionStyle.BRIDGE,
        )) {
            assertTrue(!com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.supports(mech), "$mech should stay canonical")
        }
    }

    @Test
    fun `v60 rise on 8 beats opens incoming smoothly before 60 percent instead of waiting until 75 percent`() {
        val mid = MixTransitionPresets.frame(MixTransitionPresets.MixTransitionStyle.RISE, 0.50f, beatsTotal = 8, bpm = 120f)
        assertTrue(mid.fadeIn > 0.35f, "8-beat RISE should already be crossing smoothly at p=0.50, got fadeIn=${mid.fadeIn}")
        val after = MixTransitionPresets.frame(MixTransitionPresets.MixTransitionStyle.RISE, 0.65f, beatsTotal = 8, bpm = 120f)
        assertEquals(1f, after.fadeIn, absoluteTolerance = 1e-3f)
        assertEquals(0f, after.fadeOut, absoluteTolerance = 1e-3f)
    }

    @Test
    fun `v60 dissolve reverb wash vocal handoff and melt use smooth crossfade in editor preview`() {
        for (preset in listOf(
            TransitionPreset.DISSOLVE,
            TransitionPreset.REVERB_WASH,
            TransitionPreset.VOCAL_HANDOFF,
            TransitionPreset.MELT,
        )) {
            val plan = TransitionPlan().withPresetSelected(preset)
            assertEquals(
                com.alananasss.kittytune.audio.automix.VolumeCurve.SMOOTH_CROSSFADE,
                plan.volume,
                "$preset should use SMOOTH_CROSSFADE (no mid-silence dip in editor)",
            )
        }
    }

    @Test
    fun `v61 equal power midpoint invariant matches 0_707 on both legs`() {
        val midIn = MixTransitionPresets.equalPowerIn(0.5f)
        val midOut = MixTransitionPresets.equalPowerOut(0.5f)
        assertEquals(0.7071f, midIn, absoluteTolerance = 1e-3f)
        assertEquals(0.7071f, midOut, absoluteTolerance = 1e-3f)
        assertEquals(1.0f, midIn * midIn + midOut * midOut, absoluteTolerance = 1e-3f)
    }

    @Test
    fun `v61 rise brings incoming softly underneath before drop and caps Q to avoid hiss`() {
        val early = MixTransitionPresets.frame(MixTransitionPresets.MixTransitionStyle.RISE, 0.30f, beatsTotal = 8, bpm = 120f)
        assertTrue(early.fadeIn > 0.15f, "RISE should avoid dead air before drop, got fadeIn=${early.fadeIn}")
        assertTrue(early.sweepQ <= 1.85f, "RISE Q should stay musical without whistling hiss, got Q=${early.sweepQ}")
        assertTrue((early.sweepHz ?: 0f) <= 1_850f, "RISE HPF cutoff should stay <= 1850 Hz, got ${early.sweepHz}")
    }

    @Test
    fun `v61 ai planner applies gentle anti-repeat variety when recentStyles is supplied`() {
        val baseInput = AiTransitionPlanner.Input(
            outBpm = 122f,
            inBpm = 124f,
            keyFit = KeyHarmony.Fit.CLASH,
            outEnergy = 0.72f,
            inEnergy = 0.74f,
            outPeriodMs = 60_000.0 / 122.0,
            inPeriodMs = 60_000.0 / 124.0,
            tempoRatio = 122f / 124f,
            outTailAnchorMs = 170_000L,
            inHeadAnchorMs = 500L,
            earliestLegalTriggerMs = 160_000L,
            baseOverlapMs = 8_000L,
            baseIncomingStartMs = 500L,
            nextDurationMs = 200_000L,
            naturalEndMs = 190_000L,
            outVocalSegments = emptyList(),
            inVocalSegments = emptyList(),
            outLyricsSpans = emptyList(),
            inLyricsSpans = emptyList(),
        )
        val first = AiTransitionPlanner.plan(baseInput)
        assertTrue(first != null)
        val second = AiTransitionPlanner.plan(baseInput.copy(recentStyles = listOf(first.style)))
        assertTrue(second != null)
        assertTrue(second.overlapMs in 4_000L..20_000L)
    }

    @Test
    fun `v61 ai curve synthesizer still produces curves on cold start with keyFit alone`() {
        val res = com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.synthesize(
            com.alananasss.kittytune.audio.automix.AiCurveSynthesizer.Input(
                basePlan = TransitionPlan().withPresetSelected(TransitionPreset.BLEND),
                style = MixTransitionPresets.MixTransitionStyle.BLEND,
                triggerTimeMs = 140_000L,
                incomingStartMs = 0L,
                overlapMs = 8_000L,
                tempoRatio = 1f,
                beatsTotal = 16,
                outBpm = 120f,
                outVocalSegments = emptyList(),
                inVocalSegments = emptyList(),
                outLyricsSpans = emptyList(),
                inLyricsSpans = emptyList(),
                outBassSegments = emptyList(),
                inBassSegments = emptyList(),
                outEnergySegments = emptyList(),
                inEnergySegments = emptyList(),
                measuredBassSwapFraction = null,
                keyFit = KeyHarmony.Fit.CLASH,
                styleSimilarity = null,
                vocalThreshold = 0.50f,
            )
        )
        assertTrue(res != null, "cold-start keyFit evidence should still synthesize custom curves")
        assertTrue(res.plan.customVolumeOut.isNotEmpty() && res.plan.customFilterOut.isNotEmpty())
    }

    @Test
    fun `v62 vocal handoff starts incoming smoothly before midpoint instead of waiting until 81 percent`() {
        val f = MixTransitionPresets.frame(MixTransitionPresets.MixTransitionStyle.VOCAL_HANDOFF, 0.50f, beatsTotal = 8, bpm = 120f)
        assertTrue(f.fadeIn > 0.50f, "VOCAL_HANDOFF should be actively blending at p=0.50, got fadeIn=${f.fadeIn}")
        assertEquals(1.0f, f.fadeIn * f.fadeIn + f.fadeOut * f.fadeOut, absoluteTolerance = 1e-3f)
    }

    @Test
    fun `v64 fast autopilot defaults select fp32 beat model and keep heavy SCNet stems opt-in`() {
        assertEquals(
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.BEAT_MODEL_SMALL,
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.DEFAULT_BEAT_MODEL,
        )
        assertTrue(!com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isAiStemsEnabled())
    }

    @Test
    fun `v63 beat model specs and developer toggle constants are valid`() {
        val final0 = com.alananasss.kittytune.audio.automix.AutomixModels.BEAT
        assertEquals("beat_this_final0.onnx", final0.fileName)
        assertEquals(83_106_082L, final0.bytes)
        assertEquals("72981de84ee18c8034b526e192a8d5da1f17ea566c27f578c7774777a7b5a0be", final0.sha256)
        val small0 = com.alananasss.kittytune.audio.automix.AutomixModels.BEAT_SMALL
        assertEquals("beat_this_small0.onnx", small0.fileName)
        assertEquals(10_499_024L, small0.bytes)
        assertEquals("a23f37cd9db3a65f4be0e91c2d5dc6886cd4ba9ef2ec70158d0223e3710006db", small0.sha256)
        val vocals = com.alananasss.kittytune.audio.automix.AutomixModels.VOCALS
        assertEquals("voxtcn_int8.onnx", vocals.fileName)
        assertEquals(2_696_531L, vocals.bytes)
        assertEquals("4f276dc7f91e0677853ec7eb6f12e4072fa5b6258995c24ca53ca1e6749744cd", vocals.sha256)
        val key = com.alananasss.kittytune.audio.automix.AutomixModels.KEY
        assertEquals("keysh-162k.onnx", key.fileName)
        assertEquals(665_948L, key.bytes)
        assertEquals("b3dc1a9780f796c15bedac4318c1a455cc82967d4b981f0535b70e88d151debb", key.sha256)
        assertEquals(0, com.alananasss.kittytune.audio.automix.AutomixEngineConfig.BEAT_MODEL_FINAL)
        assertEquals(1, com.alananasss.kittytune.audio.automix.AutomixEngineConfig.BEAT_MODEL_SMALL)
    }

    @Test
    fun `v641 dissolve fades smoothly to exact zero on 4 8 and 16 beats with no end step`() {
        for (beats in intArrayOf(4, 8, 16, 32, 64)) {
            val end = MixTransitionPresets.frame(
                MixTransitionPresets.MixTransitionStyle.DISSOLVE, 1f, beatsTotal = beats, bpm = 124f,
            )
            assertEquals(1f, end.fadeIn, absoluteTolerance = 1e-4f, message = "beats=$beats end fadeIn")
            assertEquals(0f, end.fadeOut, absoluteTolerance = 1e-4f, message = "beats=$beats end fadeOut")
        }
    }

    @Test
    fun `v641 melt slows smoothly across the full 4-beat window instead of flatlining early`() {
        val meltStart = 0.75f
        val mid = MixTransitionPresets.frame(
            MixTransitionPresets.MixTransitionStyle.MELT,
            progress = meltStart + 0.5f * (1f - meltStart),
            beatsTotal = 16,
            bpm = 124f,
        )
        val late = MixTransitionPresets.frame(
            MixTransitionPresets.MixTransitionStyle.MELT,
            progress = meltStart + 0.75f * (1f - meltStart),
            beatsTotal = 16,
            bpm = 124f,
        )
        val end = MixTransitionPresets.frame(
            MixTransitionPresets.MixTransitionStyle.MELT,
            progress = 1f,
            beatsTotal = 16,
            bpm = 124f,
        )
        assertTrue(mid.speedOut > 0.45f, "MELT should still be actively slowing at midpoint, got ${mid.speedOut}")
        assertTrue(
            late.speedOut < mid.speedOut && late.speedOut > MixTransitionPresets.MIN_MELT_SPEED,
            "MELT should keep decelerating past 75% of window, got ${late.speedOut}",
        )
        assertEquals(MixTransitionPresets.MIN_MELT_SPEED, end.speedOut, absoluteTolerance = 1e-4f)
    }

    @Test
    fun `v641 TransitionDurationBars supports 64 beats cleanly up to BARS_16`() {
        val bars16 = com.alananasss.kittytune.audio.automix.TransitionDurationBars.BARS_16
        assertEquals(64, bars16.beats)
        assertEquals(64, bars16.beats.coerceIn(4, 64))
    }

    @Test
    fun `v645 confidence policy tiers cap mid confidence to DJ crossfade and preserve full beatmatch above 0_55`() {
        assertEquals(0.55f, TransitionGates.MIN_BEATMATCH_CONFIDENCE, absoluteTolerance = 1e-4f)
        assertEquals(0.20f, TransitionGates.MIN_DJ_CROSSFADE_CONFIDENCE, absoluteTolerance = 1e-4f)

        val midConfInput = com.alananasss.kittytune.audio.automix.PairGateInput(
            outBpm = 124f,
            inBpm = 124f,
            outConfidence = 0.40f,
            inConfidence = 0.85f,
            beatmatchAttempted = false,
            beatmatchViable = false,
            keyFit = com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.SAME,
            keysTrusted = true,
            pitchCorrected = false,
            outGridTrust = com.alananasss.kittytune.data.local.GridTrust.PHRASE,
            inGridTrust = com.alananasss.kittytune.data.local.GridTrust.PHRASE,
            outDownbeatConfidence = 0.8f,
            inDownbeatConfidence = 0.8f,
            outEnergy = 0.6f,
            inEnergy = 0.6f,
            beatIntervalSec = 60.0 / 124.0,
        )
        val midVerdict = TransitionGates.evaluate(midConfInput)
        assertEquals(com.alananasss.kittytune.audio.automix.TransitionClass.SIMPLE_XFADE, midVerdict.transitionClass)
        assertTrue(
            midVerdict.gates.any { it.code == com.alananasss.kittytune.audio.automix.GateCode.BEAT_CONFIDENCE },
            "Mid confidence (0.40) must trigger BEAT_CONFIDENCE cap to SIMPLE_XFADE",
        )

        val highVerdict = TransitionGates.evaluate(
            midConfInput.copy(outConfidence = 0.82f, beatmatchAttempted = true, beatmatchViable = true),
        )
        assertEquals(com.alananasss.kittytune.audio.automix.TransitionClass.FULL_BEATMATCH, highVerdict.transitionClass)
    }

    @Test
    fun `v645 standard vocal guard degrades dual vocal clash to SIMPLE_XFADE instead of dropping transition`() {
        val prevAutopilot = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.isAutopilotEnabled()
        val prevGuard = com.alananasss.kittytune.audio.automix.AutomixEngineConfig.getStoredVocalGuardLevel()
        try {
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setAutopilotEnabled(false)
            val clashInput = com.alananasss.kittytune.audio.automix.PairGateInput(
                outBpm = 124f,
                inBpm = 124f,
                outConfidence = 0.85f,
                inConfidence = 0.85f,
                beatmatchAttempted = true,
                beatmatchViable = true,
                keyFit = com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.SAME,
                keysTrusted = true,
                pitchCorrected = false,
                outGridTrust = com.alananasss.kittytune.data.local.GridTrust.PHRASE,
                inGridTrust = com.alananasss.kittytune.data.local.GridTrust.PHRASE,
                outDownbeatConfidence = 0.8f,
                inDownbeatConfidence = 0.8f,
                outEnergy = 0.6f,
                inEnergy = 0.6f,
                beatIntervalSec = 60.0 / 124.0,
                vocal = com.alananasss.kittytune.audio.automix.VocalEvidence(
                    outgoing = 0.82f,
                    incoming = 0.80f,
                    simultaneousMean = 0.65f,
                    longestRunBeats = 8,
                    activeFraction = 0.70f,
                    coverage = 0.90f,
                ),
            )

            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setVocalGuardLevel(
                com.alananasss.kittytune.audio.automix.AutomixEngineConfig.VOCAL_GUARD_STANDARD,
            )
            val stdVerdict = TransitionGates.evaluate(clashInput)
            assertEquals(com.alananasss.kittytune.audio.automix.TransitionClass.SIMPLE_XFADE, stdVerdict.transitionClass)

            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setVocalGuardLevel(
                com.alananasss.kittytune.audio.automix.AutomixEngineConfig.VOCAL_GUARD_STRICT,
            )
            val strictVerdict = TransitionGates.evaluate(clashInput)
            assertEquals(com.alananasss.kittytune.audio.automix.TransitionClass.NORMAL_BOUNDARY, strictVerdict.transitionClass)
        } finally {
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setVocalGuardLevel(prevGuard)
            com.alananasss.kittytune.audio.automix.AutomixEngineConfig.setAutopilotEnabled(prevAutopilot)
        }
    }

    @Test
    fun `v650 dj set sequencer orders tracks by bpm harmony and energy arc while respecting lockFirst`() {
        val items = listOf(
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("t_fast_clash", bpm = 136f, camelotCode = "1A", energy = 0.90f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("t_slow_a", bpm = 118f, camelotCode = "8A", energy = 0.42f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("t_mid_b", bpm = 122f, camelotCode = "9A", energy = 0.65f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("t_slow_b", bpm = 120f, camelotCode = "8B", energy = 0.52f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("t_mid_a", bpm = 124f, camelotCode = "10A", energy = 0.78f),
        )
        val rawCost = (0 until items.size - 1).sumOf {
            com.alananasss.kittytune.audio.automix.DjSetSequencer.pairCost(items[it], items[it + 1]).toDouble()
        }
        val ordered = com.alananasss.kittytune.audio.automix.DjSetSequencer.orderTracks(items, items)
        val optCost = (0 until ordered.size - 1).sumOf {
            com.alananasss.kittytune.audio.automix.DjSetSequencer.pairCost(ordered[it], ordered[it + 1]).toDouble()
        }
        assertTrue(optCost < rawCost, "DJ set order cost ($optCost) must beat scrambled order ($rawCost)")
        assertEquals(items.size, ordered.size)

        assertEquals(0f, com.alananasss.kittytune.audio.automix.DjSetSequencer.bpmDistance(140f, 70f), absoluteTolerance = 1e-4f)

        val locked = com.alananasss.kittytune.audio.automix.DjSetSequencer.orderTracks(
            items,
            items,
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderOptions(lockFirst = true),
        )
        assertEquals("t_fast_clash", locked.first().id)
    }

    @Test
    fun `v650 onnx beat tracker least squares refinement recovers sub-frame tempo from 20ms quantized beats`() {
        val trueBpm = 123.45
        val periodSec = 60.0 / trueBpm
        val fps = 50.0
        val quantizedBeats = List(60) { k ->
            val exact = 0.137 + k * periodSec
            kotlin.math.round(exact * fps) / fps
        }
        val (bpm, anchorMs) = com.alananasss.kittytune.audio.automix.OnnxBeatTracker.refineTempoAndPhase(quantizedBeats)
        assertTrue(kotlin.math.abs(bpm - trueBpm) < 0.05, "Expected ~$trueBpm BPM, got $bpm")
        assertTrue(kotlin.math.abs(anchorMs - 137.0) < 5.0, "Expected ~137 ms anchor, got $anchorMs")
    }

    @Test
    fun `v650 beat analyzer skips cold open hit in detectMixIn and ignores single tail spike in detectMixOut`() {
        val headEnv = FloatArray(40) { i ->
            when {
                i in 0..3 -> 0.85f
                i in 4..13 -> 0.10f
                else -> 0.90f
            }
        }
        val mixIn = com.alananasss.kittytune.audio.automix.BeatAnalyzer.detectMixIn(
            env = headEnv,
            phraseAnchorMs = 0L,
            periodMs = 500f,
        )
        assertTrue(mixIn != null && mixIn >= 7_000L, "Cold open must be skipped to real drop-in, got $mixIn")

        val tailEnv = FloatArray(30) { i ->
            when {
                i <= 11 -> 0.90f
                i == 28 -> 0.65f
                else -> 0.15f
            }
        }
        val mixOut = com.alananasss.kittytune.audio.automix.BeatAnalyzer.detectMixOut(
            env = tailEnv,
            windowStartMs = 100_000L,
            durationMs = 115_000L,
            phraseAnchorMs = 0L,
            periodMs = 0f,
        )
        assertTrue(mixOut != null && mixOut <= 107_000L, "Single tail spike must not pull mixOut into fade-out, got $mixOut")
    }

    @Test
    fun `v651 linkseg decoder splits peak boundaries and refines mixIn and mixOut cleanly`() {
        val n = 40
        val beats = DoubleArray(n) { it * 0.5 }
        val bound = FloatArray(n - 1) { 0f }
        bound[12] = 0.92f
        bound[30] = 0.88f

        val classCount = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.entries.size
        val logits = FloatArray(n * classCount) { -2.0f }
        for (i in 0 until n) {
            val lbl = when {
                i < 12 -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.INTRO
                i < 30 -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.CHORUS
                else -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.OUTRO
            }
            logits[i * classCount + lbl.ordinal] = 4.0f
        }

        val sections = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.decodeSections(
            bound = bound,
            labelLogits = logits,
            beatTimesSec = beats,
            durationSec = 20.0,
        )
        assertEquals(3, sections.size)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.INTRO, sections[0].label)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.CHORUS, sections[1].label)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.OUTRO, sections[2].label)

        val refinedIn = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.refineMixInMs(
            sections = sections,
            fallbackMixInMs = null,
            phraseAnchorMs = 0L,
            periodMs = 500f,
            maxIntroSkipMs = 20_000L,
        )
        assertEquals(6_000L, refinedIn)

        val refinedOut = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.refineMixOutMs(
            sections = sections,
            fallbackMixOutMs = null,
            tailStartMs = 0L,
            durationMs = 20_000L,
            phraseAnchorMs = 0L,
            periodMs = 500f,
            maxOutroCutMs = 20_000L,
        )
        assertTrue(refinedOut != null && refinedOut in 14_000L..16_000L, "Expected outro bar ~15s, got $refinedOut")

        val win = FloatArray(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.WINDOW_SAMPLES) { i ->
            kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / com.alananasss.kittytune.audio.automix.OnnxSectionTracker.TARGET_SR).toFloat() * 0.5f
        }
        val mel = FloatArray(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.MEL_ELEMENTS)
        com.alananasss.kittytune.audio.automix.OnnxSectionTracker.computeMelWindow(win, mel, 0)
        assertTrue(mel.all { it.isFinite() && it >= -100.1f }, "Mel window must produce finite dB values >= -100 dB")
    }

    @Test
    fun `v653 style preset roundtrip and NONE toEngineStyle contract`() {
        assertEquals(
            MixTransitionPresets.MixTransitionStyle.SLAM,
            com.alananasss.kittytune.audio.automix.TransitionPlan(
                preset = com.alananasss.kittytune.audio.automix.TransitionPreset.NONE,
            ).toEngineStyle(),
        )
        for (style in MixTransitionPresets.MixTransitionStyle.entries) {
            if (style == MixTransitionPresets.MixTransitionStyle.AUTO) continue
            val preset = style.toTransitionPreset()
            val back = com.alananasss.kittytune.audio.automix.TransitionPlan(preset = preset).toEngineStyle()
            assertEquals(style, back, "Roundtrip failed for $style -> $preset -> $back")
        }
        try {
            com.alananasss.kittytune.audio.automix.AutomixManager.setTransitionStyleOverride(
                MixTransitionPresets.MixTransitionStyle.MELT,
            )
            assertEquals(
                MixTransitionPresets.MixTransitionStyle.MELT,
                com.alananasss.kittytune.audio.automix.AutomixManager.currentTransitionStyle.value,
            )
        } finally {
            com.alananasss.kittytune.audio.automix.AutomixManager.setTransitionStyleOverride(null)
        }
        assertEquals(
            MixTransitionPresets.MixTransitionStyle.AUTO,
            com.alananasss.kittytune.audio.automix.AutomixManager.currentTransitionStyle.value,
        )
    }

    @Test
    fun `v656 linkseg decoder splits multi-window gaps so tail outro stays anchored inside tail window`() {
        val beats = DoubleArray(160) { i ->
            when {
                i < 40 -> i * 0.5
                i < 100 -> 85.0 + (i - 40) * 0.5
                else -> 170.0 + (i - 100) * 0.5
            }
        }
        val bound = FloatArray(159) { 0f }
        bound[12] = 0.90f
        bound[99] = 0.95f

        val classCount = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.entries.size
        val logits = FloatArray(160 * classCount) { -2.0f }
        for (i in 0 until 160) {
            val lbl = when {
                i < 12 -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.INTRO
                i < 40 -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.VERSE
                i < 100 -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.CHORUS
                else -> com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.OUTRO
            }
            logits[i * classCount + lbl.ordinal] = 4.0f
        }

        val sections = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.decodeSections(
            bound = bound,
            labelLogits = logits,
            beatTimesSec = beats,
            durationSec = 200.0,
        )
        assertEquals(4, sections.size)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.INTRO, sections[0].label)
        assertEquals(0L, sections[0].startMs)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.VERSE, sections[1].label)
        assertEquals(19_500L, sections[1].endMs)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.CHORUS, sections[2].label)
        assertEquals(85_000L, sections[2].startMs)
        assertEquals(114_500L, sections[2].endMs)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.OUTRO, sections[3].label)
        assertEquals(170_000L, sections[3].startMs)
        assertEquals(200_000L, sections[3].endMs)

        val refinedOut = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.refineMixOutMs(
            sections = sections,
            fallbackMixOutMs = null,
            tailStartMs = 170_000L,
            durationMs = 200_000L,
            phraseAnchorMs = 0L,
            periodMs = 500f,
            maxOutroCutMs = 45_000L,
        )
        assertEquals(170_000L, refinedOut)
    }

    @Test
    fun `v657 dj set sequencer keeps lockLast fixed even when closer has lowest bpm and energy`() {
        val items = listOf(
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("a", bpm = 128f, camelotCode = "8A", energy = 0.80f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("b", bpm = 124f, camelotCode = "9A", energy = 0.70f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("c", bpm = 126f, camelotCode = "8B", energy = 0.75f),
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderItem("locked_slow_closer", bpm = 92f, camelotCode = "5A", energy = 0.20f),
        )
        val ordered = com.alananasss.kittytune.audio.automix.DjSetSequencer.orderTracks(
            items,
            items,
            com.alananasss.kittytune.audio.automix.DjSetSequencer.OrderOptions(lockLast = true),
        )
        assertEquals("locked_slow_closer", ordered.last().id)
        assertEquals(items.size, ordered.map { it.id }.distinct().size)
    }

    @Test
    fun `v657 linkseg symmetric right sentinel detects late boundary within final 8 seconds`() {
        val n = 30
        val beats = DoubleArray(n) { it * 0.5 }
        val bound = FloatArray(n - 1) { 0f }
        bound[27] = 0.85f
        val classCount = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.entries.size
        val logits = FloatArray(n * classCount) { -2.0f }
        for (i in 0 until n) {
            val lbl = if (i < 27) com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.CHORUS
            else com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.OUTRO
            logits[i * classCount + lbl.ordinal] = 4.0f
        }
        val sections = com.alananasss.kittytune.audio.automix.OnnxSectionTracker.decodeSections(
            bound = bound,
            labelLogits = logits,
            beatTimesSec = beats,
            durationSec = 15.0,
        )
        assertEquals(2, sections.size)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.CHORUS, sections[0].label)
        assertEquals(com.alananasss.kittytune.audio.automix.OnnxSectionTracker.Label.OUTRO, sections[1].label)
    }

    @Test
    fun `v657 ai planner caps entry candidates inside 45s measured window`() {
        val plan = AiTransitionPlanner.plan(
            AiTransitionPlanner.Input(
                outBpm = 120f,
                inBpm = 120f,
                keyFit = com.alananasss.kittytune.audio.automix.KeyHarmony.Fit.SAME,
                outEnergy = 0.7f,
                inEnergy = 0.7f,
                outPeriodMs = 500.0,
                inPeriodMs = 500.0,
                tempoRatio = 1f,
                tempoStretchViable = true,
                outTailAnchorMs = 0L,
                inHeadAnchorMs = 0L,
                earliestLegalTriggerMs = 150_000L,
                baseMixOutMs = 170_000L,
                baseOverlapMs = 8_000L,
                baseIncomingStartMs = 0L,
                allowAutoEntry = true,
                nextDurationMs = 240_000L,
                naturalEndMs = 180_000L,
                inSilenceSpans = listOf(52_000L..53_000L),
            )
        )
        assertTrue(plan.incomingStartMs <= 45_000L, "Auto entry must stay within 45 s measured window, got ${plan.incomingStartMs}")
    }
}
