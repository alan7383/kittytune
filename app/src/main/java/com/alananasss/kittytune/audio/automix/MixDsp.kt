package com.alananasss.kittytune.audio.automix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class MixEffectKind { NONE, REVERB, ECHO }

enum class MixFilterKind { BIPOLAR, BYPASS, LOW_PASS, HIGH_PASS, BAND_PASS }

class MixDspAutomation(
    val startUs: Long,
    val endUs: Long,
    val low: List<CurvePoint>,
    val mid: List<CurvePoint>,
    val high: List<CurvePoint>,
    val filter: List<CurvePoint>,
    val effect: MixEffectKind = MixEffectKind.NONE,
    val send: List<CurvePoint> = FLAT_ZERO,
    val dry: List<CurvePoint> = FLAT_ONE,
    val echoDelayMs: Double = 250.0,
    val echoFeedback: Double = 0.52,
    val loopStartUs: Long = 0L,
    val loopLengthUs: Long = 0L,
    val loopProgressiveRoll: Boolean = false,
    val loopRollSpanUs: Long = 0L,
    val bypassBeforeStart: Boolean = false,
    val muteDryAfterEnd: Boolean = false,
    val filterKind: MixFilterKind = MixFilterKind.BIPOLAR,
    val filterQ: List<CurvePoint> = emptyList(),
    val gain: List<CurvePoint> = FLAT_ONE,
    val muteAfterEnd: Boolean = false,
    val drivesGain: Boolean = false,
    val tailRingUs: Long = 0L,
) {
    private val lowSorted = packCurve(low)
    private val midSorted = packCurve(mid)
    private val highSorted = packCurve(high)
    private val filterSorted = packCurve(filter)
    private val filterQSorted = packCurve(filterQ)
    private val sendSorted = packCurve(send)
    private val drySorted = packCurve(dry)
    private val gainSorted = packCurve(gain)

    val hasLoop: Boolean get() = loopLengthUs > 0L

    val isEqFlat: Boolean = low.all { it.y >= 0.999f } &&
        mid.all { it.y >= 0.999f } &&
        high.all { it.y >= 0.999f }

    fun isBeforeActiveRegion(timeUs: Long): Boolean = bypassBeforeStart && timeUs < startUs

    fun progressAt(timeUs: Long): Float {
        val span = (endUs - startUs).coerceAtLeast(1L)
        return ((timeUs - startUs).toDouble() / span).toFloat().coerceIn(0f, 1f)
    }

    fun lowAt(p: Float): Float = evalPacked(lowSorted, p, 1f)
    fun midAt(p: Float): Float = evalPacked(midSorted, p, 1f)
    fun highAt(p: Float): Float = evalPacked(highSorted, p, 1f)
    fun filterAt(p: Float): Float = evalPacked(filterSorted, p, FILTER_NEUTRAL)

    fun filterQAt(p: Float): Double {
        if (filterQSorted.isEmpty()) return MixDspCore.FILTER_Q
        val norm = evalPacked(filterQSorted, p, 0.05f).toDouble()
        return (0.5 + norm * 5.5).coerceIn(0.5, 6.0)
    }

    fun sendAt(timeUs: Long, p: Float): Float {
        if (effect == MixEffectKind.NONE) return 0f
        if (muteDryAfterEnd && timeUs > endUs) return 0f
        return evalPacked(sendSorted, p, 0f)
    }

    fun dryAt(timeUs: Long, p: Float): Float {
        if (effect == MixEffectKind.NONE) return 1f
        if (muteDryAfterEnd && timeUs > endUs) return 0f
        return evalPacked(drySorted, p, 1f)
    }

    fun gainAt(timeUs: Long, p: Float): Float {
        if (muteAfterEnd && timeUs > endUs) {
            if (tailRingUs <= 0L) return 0f
            val pastUs = timeUs - endUs
            if (pastUs >= tailRingUs) return 0f
            val frac = (pastUs.toFloat() / tailRingUs.toFloat()).coerceIn(0f, 1f)
            return 1f - MixTransitionPresets.smoothstep(0.60f, 1f, frac)
        }
        return evalPacked(gainSorted, p, 1f)
    }

    val isNeutral: Boolean
        get() = !hasLoop &&
            !muteAfterEnd &&
            gain.all { it.y >= 0.999f } &&
            listOf(low, mid, high).all { line -> line.all { it.y >= 0.999f } } &&
            when (filterKind) {
                MixFilterKind.BYPASS -> true
                MixFilterKind.BIPOLAR -> filter.all { abs(it.y - FILTER_NEUTRAL) <= 0.002f }
                MixFilterKind.LOW_PASS -> filter.all { it.y >= 0.996f }
                MixFilterKind.HIGH_PASS -> filter.all { it.y <= 0.014f }
                MixFilterKind.BAND_PASS -> false
            } &&
            (effect == MixEffectKind.NONE || (send.all { it.y <= 0.001f } && dry.all { it.y >= 0.999f }))

    companion object {
        const val FILTER_NEUTRAL = 0.5f
        val FLAT_ONE = listOf(CurvePoint(0f, 1f), CurvePoint(1f, 1f))
        val FLAT_ZERO = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 0f))
        val FLAT_FILTER = listOf(CurvePoint(0f, FILTER_NEUTRAL), CurvePoint(1f, FILTER_NEUTRAL))

        private fun packCurve(points: List<CurvePoint>): FloatArray {
            if (points.isEmpty()) return FloatArray(0)
            val sorted = points.sortedBy { it.x }
            val out = FloatArray(sorted.size * 2)
            for (i in sorted.indices) {
                out[i * 2] = sorted[i].x
                out[i * 2 + 1] = sorted[i].y.coerceIn(0f, 1f)
            }
            return out
        }

        private fun evalPacked(xy: FloatArray, x: Float, fallback: Float): Float {
            val count = xy.size / 2
            if (count == 0) return fallback
            if (count == 1) return xy[1]
            val p = x.coerceIn(0f, 1f)
            if (p <= xy[0]) return xy[1]
            val last = (count - 1) * 2
            if (p >= xy[last]) return xy[last + 1]
            var i = 0
            while (i < last) {
                val ax = xy[i]
                val bx = xy[i + 2]
                if (p >= ax && p <= bx) {
                    val span = (bx - ax).coerceAtLeast(1e-4f)
                    val t = (p - ax) / span
                    return (xy[i + 1] + (xy[i + 3] - xy[i + 1]) * t).coerceIn(0f, 1f)
                }
                i += 2
            }
            return xy[last + 1]
        }
    }
}

class MixDspCore(private val sampleRate: Int, private val channels: Int) {

    private val nyquistGuard = sampleRate * 0.45

    private val lowLp = Array(channels) { arrayOf(Biquad.lowPass(sampleRate, LOW_HZ), Biquad.lowPass(sampleRate, LOW_HZ)) }
    private val lowHp = Array(channels) { arrayOf(Biquad.highPass(sampleRate, LOW_HZ), Biquad.highPass(sampleRate, LOW_HZ)) }
    private val highLp = Array(channels) { arrayOf(Biquad.lowPass(sampleRate, HIGH_HZ), Biquad.lowPass(sampleRate, HIGH_HZ)) }
    private val highHp = Array(channels) { arrayOf(Biquad.highPass(sampleRate, HIGH_HZ), Biquad.highPass(sampleRate, HIGH_HZ)) }

    private val lowAllPass = Array(channels) { Biquad.allPass(sampleRate, HIGH_HZ) }

    private val ic1 = DoubleArray(channels)
    private val ic2 = DoubleArray(channels)
    private val preFxScratch = DoubleArray(channels)
    private val midPocketW0 = 2.0 * PI * MID_POCKET_HZ.coerceAtMost(sampleRate * 0.45) / sampleRate
    private val midPocketCos = cos(midPocketW0)
    private val midPocketAlpha = sin(midPocketW0) / (2.0 * MID_POCKET_Q)
    private val midPocketZ1 = DoubleArray(channels)
    private val midPocketZ2 = DoubleArray(channels)
    private var lastMidDuck = 1.0

    private var wet = 0f
    private val wetStep = 1f / (FADE_MS * sampleRate / 1000f).coerceAtLeast(1f)
    private val eqWetStep = 1f / (EQ_FADE_MS * sampleRate / 1000f).coerceAtLeast(1f)
    private var lr4Active = false
    private var lr4Prewarmed = false

    private var lastLow = 1f
    private var lastMid = 1f
    private var lastHigh = 1f
    private var lastSend = 0f
    private var lastDry = 1f
    private var lastGain = 1f
    private var lastMode = BYPASS
    private var lastG = 0.0
    private var lastQ = FILTER_Q
    private var lastEffect = MixEffectKind.NONE

    @Volatile private var reverb: Array<Reverb>? = null
    @Volatile private var echo: Array<Echo>? = null
    @Volatile private var looper: Looper? = null

    fun isIdle(automation: MixDspAutomation?, startUs: Long = 0L): Boolean {
        if (automation == null) {
            if (wet == 0f) lr4Prewarmed = false
            return wet == 0f
        }
        if (automation.isBeforeActiveRegion(startUs) && wet == 0f) {
            if (automation.hasLoop && startUs >= automation.loopStartUs - LOOP_PREROLL_US) {
                return false
            }
            if (!automation.isEqFlat && startUs >= automation.startUs - EQ_PREWARM_US) {
                return false
            }
            return true
        }
        return false
    }

    fun prepareFor(automation: MixDspAutomation) {
        if (automation.hasLoop) {
            val startFrame = automation.loopStartUs * sampleRate / 1_000_000L
            val lengthFrames = (automation.loopLengthUs * sampleRate / 1_000_000L).toInt()
            val rollSpanFrames = (automation.loopRollSpanUs * sampleRate / 1_000_000L).toInt().coerceAtLeast(0)
            val existing = looper
            if (lengthFrames > 0 &&
                (existing == null || existing.startFrame != startFrame ||
                    existing.lengthFrames != lengthFrames ||
                    existing.progressiveRoll != automation.loopProgressiveRoll)
            ) {
                looper = Looper(
                    channels = channels,
                    startFrame = startFrame,
                    lengthFrames = lengthFrames,
                    seam = (LOOP_SEAM_MS * sampleRate / 1000).toInt(),
                    progressiveRoll = automation.loopProgressiveRoll,
                    rollSpanFrames = rollSpanFrames,
                )
            }
        }
        if (automation.effect == MixEffectKind.REVERB && reverb == null) {
            reverb = Array(channels) {
                Reverb(sampleRate, spread = if (it % 2 == 1) STEREO_SPREAD else 0)
            }
        }
        if (automation.effect == MixEffectKind.ECHO && echo == null) {
            echo = Array(channels) { Echo(sampleRate) }
        }
    }

    fun process(
        buf: FloatArray,
        frames: Int,
        startUs: Long,
        automation: MixDspAutomation?,
        midDuckGain: Float = 1f,
    ) {
        val bufferEndUs = startUs + (frames.toLong() * 1_000_000L / sampleRate)
        if (isIdle(automation, bufferEndUs)) return
        val beforeWindow = automation != null && automation.isBeforeActiveRegion(bufferEndUs)
        val effectiveAuto = if (beforeWindow) null else automation
        var needsWindowReset = wet == 0f && effectiveAuto != null
        val effect = effectiveAuto?.effect ?: lastEffect
        lastEffect = effect
        val reverbs = if (effect == MixEffectKind.REVERB) {
            reverb ?: Array(channels) {
                Reverb(sampleRate, spread = if (it % 2 == 1) STEREO_SPREAD else 0)
            }.also { reverb = it }
        } else null
        val echoes = if (effect == MixEffectKind.ECHO) {
            (echo ?: Array(channels) { Echo(sampleRate) }.also { echo = it }).also { lines ->
                if (effectiveAuto != null) {
                    val delay = (effectiveAuto.echoDelayMs * sampleRate / 1000.0).toInt()
                    val fb = effectiveAuto.echoFeedback.coerceIn(0.0, 0.72)
                    lines.forEach {
                        it.setDelaySamples(delay)
                        it.feedback = fb
                    }
                }
            }
        } else null

        val loop = automation?.takeIf { it.hasLoop }?.let { a ->
            val startFrame = a.loopStartUs * sampleRate / 1_000_000L
            val lengthFrames = (a.loopLengthUs * sampleRate / 1_000_000L).toInt()
            val rollSpanFrames = (a.loopRollSpanUs * sampleRate / 1_000_000L).toInt().coerceAtLeast(0)
            if (lengthFrames > 0) {
                looper?.takeIf {
                    it.startFrame == startFrame &&
                        it.lengthFrames == lengthFrames &&
                        it.progressiveRoll == a.loopProgressiveRoll
                } ?: Looper(
                    channels = channels,
                    startFrame = startFrame,
                    lengthFrames = lengthFrames,
                    seam = (LOOP_SEAM_MS * sampleRate / 1000).toInt(),
                    progressiveRoll = a.loopProgressiveRoll,
                    rollSpanFrames = rollSpanFrames,
                ).also { looper = it }
            } else null
        }
        if (loop != null) {
            val firstFrame = startUs * sampleRate / 1_000_000L
            loop.process(buf, frames, firstFrame)
        }
        if (beforeWindow && wet == 0f) {
            if (automation != null && !automation.isEqFlat && bufferEndUs >= automation.startUs - EQ_PREWARM_US) {
                if (!lr4Prewarmed) {
                    resetLr4State()
                    lr4Prewarmed = true
                }
                warmLr4Range(buf, 0, frames)
            }
            return
        }

        var frame = 0
        while (frame < frames) {
            val n = minOf(BLOCK, frames - frame)
            val blockEndUs = startUs + ((frame + n).toLong() * 1_000_000L / sampleRate)
            val blockActive = automation != null && !automation.isBeforeActiveRegion(blockEndUs)
            val blockAuto = if (blockActive) automation else null
            val blockTarget = if (blockAuto != null) 1f else 0f
            if (blockTarget == 0f && wet == 0f) {
                if (automation != null && !automation.isEqFlat && blockEndUs >= automation.startUs - EQ_PREWARM_US) {
                    if (!lr4Prewarmed) {
                        resetLr4State()
                        lr4Prewarmed = true
                    }
                    warmLr4Range(buf, frame, n)
                }
                frame += n
                continue
            }
            if (blockAuto != null) {
                if (needsWindowReset) {
                    resetFilterAndEffectState(keepLr4 = lr4Prewarmed && !blockAuto.isEqFlat)
                    lr4Prewarmed = false
                    needsWindowReset = false
                }
                lr4Active = !blockAuto.isEqFlat
            }
            val useLr4 = lr4Active
            val stepWet = if (useLr4) eqWetStep else wetStep
            val p = blockAuto?.progressAt(blockEndUs)
            val low = p?.let { blockAuto.lowAt(it) } ?: lastLow
            val mid = p?.let { blockAuto.midAt(it) } ?: lastMid
            val targetMidDuck = midDuckGain.toDouble().coerceIn(0.25, 1.0)
            val curMidDuck = lastMidDuck + (targetMidDuck - lastMidDuck).coerceIn(-0.04, 0.04)
            lastMidDuck = curMidDuck
            val useMidPocket = curMidDuck < 0.999
            val mpB0: Double
            val mpB1: Double
            val mpB2: Double
            val mpA1: Double
            val mpA2: Double
            if (useMidPocket) {
                val aAmp = sqrt(curMidDuck)
                val a0 = 1.0 + midPocketAlpha / aAmp
                mpB0 = (1.0 + midPocketAlpha * aAmp) / a0
                mpB1 = (-2.0 * midPocketCos) / a0
                mpB2 = (1.0 - midPocketAlpha * aAmp) / a0
                mpA1 = mpB1
                mpA2 = (1.0 - midPocketAlpha / aAmp) / a0
            } else {
                mpB0 = 1.0; mpB1 = 0.0; mpB2 = 0.0; mpA1 = 0.0; mpA2 = 0.0
            }
            val high = p?.let { blockAuto.highAt(it) } ?: lastHigh
            val filterV = p?.let { blockAuto.filterAt(it) } ?: MixDspAutomation.FILTER_NEUTRAL
            val send = p?.let { blockAuto.sendAt(blockEndUs, it) } ?: 0f
            val dry = p?.let { blockAuto.dryAt(blockEndUs, it) } ?: 1f
            val gain = p?.let { blockAuto.gainAt(blockEndUs, it) } ?: 1f

            val fKind = blockAuto?.filterKind
            var mode: Int
            var g: Double
            when (fKind) {
                null -> {
                    mode = lastMode
                    g = lastG
                }
                MixFilterKind.BYPASS -> {
                    mode = BYPASS
                    g = 0.0
                }
                MixFilterKind.LOW_PASS -> {
                    val hz = normToHz(filterV)
                    if (hz >= 19_500.0) {
                        mode = BYPASS
                        g = 0.0
                    } else {
                        mode = LOW_PASS
                        g = tanG(hz)
                    }
                }
                MixFilterKind.HIGH_PASS -> {
                    val hz = normToHz(filterV)
                    if (hz <= 22.0) {
                        mode = BYPASS
                        g = 0.0
                    } else {
                        mode = HIGH_PASS
                        g = tanG(hz)
                    }
                }
                MixFilterKind.BAND_PASS -> {
                    mode = BAND_PASS
                    g = tanG(normToHz(filterV).coerceIn(80.0, 12_000.0))
                }
                MixFilterKind.BIPOLAR -> when {
                    filterV < MixDspAutomation.FILTER_NEUTRAL - NEUTRAL_BAND -> {
                        mode = LOW_PASS
                        val amount = (MixDspAutomation.FILTER_NEUTRAL - filterV) / MixDspAutomation.FILTER_NEUTRAL
                        g = tanG(MAX_HZ * (LP_MIN_HZ / MAX_HZ).pow(amount.toDouble()))
                    }
                    filterV > MixDspAutomation.FILTER_NEUTRAL + NEUTRAL_BAND -> {
                        mode = HIGH_PASS
                        val amount = (filterV - MixDspAutomation.FILTER_NEUTRAL) / (1f - MixDspAutomation.FILTER_NEUTRAL)
                        g = tanG(MIN_HZ * (HP_MAX_HZ / MIN_HZ).pow(amount.toDouble()))
                    }
                    else -> {
                        mode = BYPASS
                        g = 0.0
                    }
                }
            }
            val q = p?.let { blockAuto.filterQAt(it) } ?: lastQ
            lastMode = mode
            lastG = g
            lastQ = q
            val k = 1.0 / q
            val a1 = 1.0 / (1.0 + g * (g + k))
            val a2 = g * a1
            val a3 = g * a2

            for (i in 0 until n) {
                val f = (i + 1).toFloat() / n
                val gl = lastLow + (low - lastLow) * f
                val gm = lastMid + (mid - lastMid) * f
                val gh = lastHigh + (high - lastHigh) * f
                val gs = lastSend + (send - lastSend) * f
                val gd = lastDry + (dry - lastDry) * f
                val gg = lastGain + (gain - lastGain) * f
                wet = if (blockTarget > wet) minOf(blockTarget, wet + stepWet) else maxOf(blockTarget, wet - stepWet)
                val base = (frame + i) * channels
                for (c in 0 until channels) {
                    val x = buf[base + c].toDouble()
                    var y = if (useLr4) {
                        val lo = lowAllPass[c].process(lowLp[c][1].process(lowLp[c][0].process(x)))
                        val rest = lowHp[c][1].process(lowHp[c][0].process(x))
                        val mi = highLp[c][1].process(highLp[c][0].process(rest))
                        val hi = highHp[c][1].process(highHp[c][0].process(rest))
                        gl * lo + gm * mi + gh * hi
                    } else {
                        x
                    }
                    if (useMidPocket) {
                        val mpOut = mpB0 * y + midPocketZ1[c]
                        midPocketZ1[c] = mpB1 * y - mpA1 * mpOut + midPocketZ2[c]
                        midPocketZ2[c] = mpB2 * y - mpA2 * mpOut
                        y = mpOut
                    } else {
                        midPocketZ1[c] = 0.0
                        midPocketZ2[c] = 0.0
                    }

                    val v3 = y - ic2[c]
                    val v1 = a1 * ic1[c] + a2 * v3
                    val v2 = ic2[c] + a2 * ic1[c] + a3 * v3
                    if (mode != BYPASS) {
                        ic1[c] = 2.0 * v1 - ic1[c]
                        ic2[c] = 2.0 * v2 - ic2[c]
                        y = when (mode) {
                            LOW_PASS -> v2
                            BAND_PASS -> k * v1
                            else -> y - k * v1 - v2
                        }
                    } else {
                        ic1[c] = 0.0
                        ic2[c] = 0.0
                    }

                    if (echoes != null) {
                        preFxScratch[c] = y
                    } else {
                        y = if (reverbs != null) {
                            softLimit((y * gd + reverbs[c].process(y * gs)) * gg)
                        } else {
                            softLimit(y * gg)
                        }
                        buf[base + c] = (x + (y - x) * wet).toFloat()
                    }
                }
                if (echoes != null) {
                    val fb = echoes[0].feedback
                    if (channels >= 2) {
                        val tap0 = echoes[0].readRawTap()
                        val tap1 = echoes[1].readRawTap()
                        val fb0 = echoes[0].filterFeedback(tap0)
                        val fb1 = echoes[1].filterFeedback(tap1)
                        echoes[0].writeSample(preFxScratch[0] * gs + (fb1 * 0.65 + fb0 * 0.35) * fb)
                        echoes[1].writeSample(preFxScratch[1] * gs + (fb0 * 0.65 + fb1 * 0.35) * fb)
                        val out0 = softLimit((preFxScratch[0] * gd + tap0) * gg)
                        val out1 = softLimit((preFxScratch[1] * gd + tap1) * gg)
                        val x0 = buf[base].toDouble()
                        val x1 = buf[base + 1].toDouble()
                        buf[base] = (x0 + (out0 - x0) * wet).toFloat()
                        buf[base + 1] = (x1 + (out1 - x1) * wet).toFloat()
                        for (c in 2 until channels) {
                            val tapC = echoes[c].readRawTap()
                            val fbC = echoes[c].filterFeedback(tapC)
                            echoes[c].writeSample(preFxScratch[c] * gs + fbC * fb)
                            val outC = softLimit((preFxScratch[c] * gd + tapC) * gg)
                            val xC = buf[base + c].toDouble()
                            buf[base + c] = (xC + (outC - xC) * wet).toFloat()
                        }
                    } else if (channels == 1) {
                        val tap0 = echoes[0].readRawTap()
                        val fb0 = echoes[0].filterFeedback(tap0)
                        echoes[0].writeSample(preFxScratch[0] * gs + fb0 * fb)
                        val out0 = softLimit((preFxScratch[0] * gd + tap0) * gg)
                        val x0 = buf[base].toDouble()
                        buf[base] = (x0 + (out0 - x0) * wet).toFloat()
                    }
                }
            }
            lastLow = low
            lastMid = mid
            lastHigh = high
            lastSend = send
            lastDry = dry
            lastGain = gain
            frame += n
        }
    }

    private fun softLimit(v: Double): Double {
        val a = abs(v)
        if (a <= LIMIT_KNEE) return v
        val room = 1.0 - LIMIT_KNEE
        return sign(v) * (LIMIT_KNEE + room * tanh((a - LIMIT_KNEE) / room))
    }

    private fun tanG(hz: Double): Double = tan(PI * hz.coerceIn(20.0, nyquistGuard) / sampleRate)

    private fun normToHz(norm: Float): Double = 20.0 * (20_000.0 / 20.0).pow(norm.coerceIn(0f, 1f).toDouble())

    private fun resetLr4State() {
        for (c in 0 until channels) {
            lowLp[c].forEach { it.reset() }
            lowHp[c].forEach { it.reset() }
            highLp[c].forEach { it.reset() }
            highHp[c].forEach { it.reset() }
            lowAllPass[c].reset()
        }
    }

    private fun warmLr4Range(buf: FloatArray, startFrame: Int, count: Int) {
        for (i in 0 until count) {
            val base = (startFrame + i) * channels
            for (c in 0 until channels) {
                val x = buf[base + c].toDouble()
                lowAllPass[c].process(lowLp[c][1].process(lowLp[c][0].process(x)))
                val rest = lowHp[c][1].process(lowHp[c][0].process(x))
                highLp[c][1].process(highLp[c][0].process(rest))
                highHp[c][1].process(highHp[c][0].process(rest))
            }
        }
    }

    private fun resetFilterAndEffectState(keepLr4: Boolean = false) {
        if (!keepLr4) {
            resetLr4State()
            lr4Prewarmed = false
        }
        for (c in 0 until channels) {
            ic1[c] = 0.0
            ic2[c] = 0.0
            midPocketZ1[c] = 0.0
            midPocketZ2[c] = 0.0
        }
        lastMidDuck = 1.0
        wet = 0f
        lastLow = 1f
        lastMid = 1f
        lastHigh = 1f
        lastSend = 0f
        lastDry = 1f
        lastGain = 1f
        lastMode = BYPASS
        lastG = 0.0
        lastQ = FILTER_Q
        lastEffect = MixEffectKind.NONE
        reverb?.forEach { it.clear() }
        echo?.forEach { it.clear() }
    }

    fun reset() {
        resetFilterAndEffectState()
        lr4Active = false
        lr4Prewarmed = false
        looper?.reset()
    }

    internal fun hasPreallocatedLooper(): Boolean = looper != null

    private class Looper(
        private val channels: Int,
        val startFrame: Long,
        val lengthFrames: Int,
        seam: Int,
        val progressiveRoll: Boolean = false,
        private val rollSpanFrames: Int = 0,
    ) {
        private val seam = seam.coerceAtMost(lengthFrames / 2).coerceAtLeast(1)
        private val total = this.seam + lengthFrames
        private val buf = FloatArray(total * channels)
        private var captureOrigin = startFrame - this.seam
        private var recorded = -1
        private var nextFrame = Long.MIN_VALUE
        private var rollSubLen = lengthFrames
        private var rollCursor = 0

        fun reset() {
            buf.fill(0f)
            captureOrigin = startFrame - seam
            recorded = -1
            nextFrame = Long.MIN_VALUE
            rollSubLen = lengthFrames
            rollCursor = 0
        }

        private fun targetRollSubLength(playedAfterCapture: Long): Int {
            if (!progressiveRoll || rollSpanFrames <= 0) return lengthFrames
            val frac = (playedAfterCapture.toFloat() / rollSpanFrames.toFloat()).coerceIn(0f, 1f)
            val minSub = (lengthFrames / 8).coerceAtLeast((seam * 2).coerceAtLeast(256))
            return when {
                frac < 0.36f -> lengthFrames
                frac < 0.64f -> (lengthFrames / 2).coerceAtLeast(minSub)
                frac < 0.84f -> (lengthFrames / 4).coerceAtLeast(minSub)
                else -> minSub
            }
        }

        fun process(io: FloatArray, frames: Int, firstFrame: Long) {
            val first = if (nextFrame != Long.MIN_VALUE && abs(firstFrame - nextFrame) <= 2) nextFrame else firstFrame
            nextFrame = first + frames
            if (recorded == -1 && first > captureOrigin && first < startFrame + lengthFrames / 2) {
                captureOrigin = first
            }
            val origin = captureOrigin
            val fadeFrom = lengthFrames - seam
            for (i in 0 until frames) {
                val rel = first + i - origin
                val base = i * channels
                if (rel < 0) {
                    recorded = -1
                    captureOrigin = startFrame - seam
                    rollSubLen = lengthFrames
                    rollCursor = 0
                    continue
                }
                if (rel < total) {
                    val r = rel.toInt()
                    if (r <= recorded + 1) {
                        System.arraycopy(io, base, buf, r * channels, channels)
                        if (r > recorded) recorded = r
                    }
                    val q = r - seam
                    if (q >= fadeFrom && recorded >= r) blendSeam(io, base, q - fadeFrom, seam)
                    rollSubLen = lengthFrames
                    rollCursor = 0
                    continue
                }
                if (recorded < total - 1) continue
                if (!progressiveRoll) {
                    val q = ((rel - seam) % lengthFrames).toInt()
                    System.arraycopy(buf, (seam + q) * channels, io, base, channels)
                    if (q >= fadeFrom) blendSeam(io, base, q - fadeFrom, seam)
                } else {
                    if (rollCursor >= rollSubLen) {
                        rollCursor = 0
                        rollSubLen = targetRollSubLength(rel - total)
                    }
                    val activeSeam = seam.coerceAtMost((rollSubLen / 4).coerceAtLeast(1))
                    val activeFadeFrom = rollSubLen - activeSeam
                    val q = rollCursor.coerceIn(0, lengthFrames - 1)
                    System.arraycopy(buf, (seam + q) * channels, io, base, channels)
                    if (q >= activeFadeFrom) {
                        blendSeam(io, base, q - activeFadeFrom, activeSeam)
                    }
                    rollCursor++
                }
            }
        }

        private fun blendSeam(io: FloatArray, base: Int, k: Int, seamLen: Int) {
            val a = (k + 1).toFloat() / seamLen.coerceAtLeast(1)
            val from = (k.coerceIn(0, seam - 1)) * channels
            for (c in 0 until channels) io[base + c] = io[base + c] * (1f - a) + buf[from + c] * a
        }
    }

    private class Reverb(sampleRate: Int, spread: Int) {
        private val scale = sampleRate / 44_100.0
        private val combs = COMB_LENGTHS.map { DoubleArray(((it + spread) * scale).toInt().coerceAtLeast(1)) }
        private val combIndex = IntArray(combs.size)
        private val combStore = DoubleArray(combs.size)
        private val allPasses = ALLPASS_LENGTHS.map { DoubleArray(((it + spread) * scale).toInt().coerceAtLeast(1)) }
        private val allPassIndex = IntArray(allPasses.size)

        fun clear() {
            combs.forEach { it.fill(0.0) }
            combIndex.fill(0)
            combStore.fill(0.0)
            allPasses.forEach { it.fill(0.0) }
            allPassIndex.fill(0)
        }

        fun process(input: Double): Double {
            val x = input * INPUT_GAIN
            var out = 0.0
            for (i in combs.indices) {
                val buf = combs[i]
                val j = combIndex[i]
                val y = buf[j]
                combStore[i] = y * (1.0 - DAMP) + combStore[i] * DAMP
                buf[j] = x + combStore[i] * FEEDBACK
                combIndex[i] = if (j + 1 == buf.size) 0 else j + 1
                out += y
            }
            for (i in allPasses.indices) {
                val buf = allPasses[i]
                val j = allPassIndex[i]
                val b = buf[j]
                buf[j] = out + b * ALLPASS_GAIN
                out = b - out
                allPassIndex[i] = if (j + 1 == buf.size) 0 else j + 1
            }
            return out * OUTPUT_GAIN
        }

        companion object {
            val COMB_LENGTHS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
            val ALLPASS_LENGTHS = intArrayOf(556, 441, 341, 225)
            const val FEEDBACK = 0.83
            const val DAMP = 0.68
            const val ALLPASS_GAIN = 0.5
            const val INPUT_GAIN = 0.015
            const val OUTPUT_GAIN = 1.35
        }
    }

    private class Echo(sampleRate: Int) {
        private val buf = FloatArray((sampleRate * MAX_DELAY_S).toInt())
        private var write = 0
        private val hpA = exp(-2.0 * PI * ECHO_HPF_HZ / sampleRate.coerceAtLeast(8_000))
        private val lpA = 1.0 - exp(-2.0 * PI * ECHO_LPF_HZ / sampleRate.coerceAtLeast(8_000))
        private var hpPrevIn = 0.0
        private var hpPrevOut = 0.0
        private var lpState = 0.0
        private var delaySamples = sampleRate / 4
        var feedback = 0.52

        private val fadeTotal = (sampleRate / 50).coerceAtLeast(1)
        private var currentDelay = this.delaySamples
        private var nextDelay = this.delaySamples
        private var fadeLeft = 0
        private var primed = false

        fun clear() {
            buf.fill(0f)
            write = 0
            hpPrevIn = 0.0
            hpPrevOut = 0.0
            lpState = 0.0
            currentDelay = delaySamples
            nextDelay = delaySamples
            fadeLeft = 0
            primed = false
        }

        fun setDelaySamples(target: Int) {
            val clamped = target.coerceIn(1, buf.size - 1)
            delaySamples = clamped
            if (!primed) {
                currentDelay = clamped
                nextDelay = clamped
                fadeLeft = 0
                primed = true
            } else if (fadeLeft == 0 && clamped != currentDelay) {
                nextDelay = clamped
                fadeLeft = fadeTotal
            }
        }

        fun readRawTap(): Double {
            val d = currentDelay.coerceIn(1, buf.size - 1)
            var read = write - d
            if (read < 0) read += buf.size
            var raw = buf[read].toDouble()
            if (fadeLeft > 0) {
                val dn = nextDelay.coerceIn(1, buf.size - 1)
                var readN = write - dn
                if (readN < 0) readN += buf.size
                val blend = 1.0 - fadeLeft.toDouble() / fadeTotal.toDouble()
                raw += blend * (buf[readN].toDouble() - raw)
                fadeLeft--
                if (fadeLeft == 0) currentDelay = nextDelay
            }
            return raw
        }

        fun filterFeedback(raw: Double): Double {
            val hpOut = hpA * (hpPrevOut + raw - hpPrevIn)
            hpPrevIn = raw
            hpPrevOut = hpOut
            lpState += lpA * (hpOut - lpState)
            return lpState
        }

        fun writeSample(value: Double) {
            buf[write] = value.coerceIn(-4.0, 4.0).toFloat()
            write = if (write + 1 == buf.size) 0 else write + 1
        }

        companion object {
            const val MAX_DELAY_S = 2.1
            const val ECHO_HPF_HZ = 240.0
            const val ECHO_LPF_HZ = 4_800.0
        }
    }

    private class Biquad(
        private val b0: Double, private val b1: Double, private val b2: Double,
        private val a1: Double, private val a2: Double,
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        fun reset() { z1 = 0.0; z2 = 0.0 }

        companion object {
            private const val BUTTERWORTH_Q = 0.7071067811865476

            private fun w(sampleRate: Int, hz: Double) = 2.0 * PI * hz.coerceAtMost(sampleRate * 0.45) / sampleRate

            fun lowPass(sampleRate: Int, hz: Double): Biquad {
                val w0 = w(sampleRate, hz)
                val alpha = sin(w0) / (2.0 * BUTTERWORTH_Q)
                val cw = cos(w0)
                val a0 = 1.0 + alpha
                return Biquad((1.0 - cw) / 2.0 / a0, (1.0 - cw) / a0, (1.0 - cw) / 2.0 / a0, -2.0 * cw / a0, (1.0 - alpha) / a0)
            }

            fun highPass(sampleRate: Int, hz: Double): Biquad {
                val w0 = w(sampleRate, hz)
                val alpha = sin(w0) / (2.0 * BUTTERWORTH_Q)
                val cw = cos(w0)
                val a0 = 1.0 + alpha
                return Biquad((1.0 + cw) / 2.0 / a0, -(1.0 + cw) / a0, (1.0 + cw) / 2.0 / a0, -2.0 * cw / a0, (1.0 - alpha) / a0)
            }

            fun allPass(sampleRate: Int, hz: Double): Biquad {
                val w0 = w(sampleRate, hz)
                val alpha = sin(w0) / (2.0 * BUTTERWORTH_Q)
                val cw = cos(w0)
                val a0 = 1.0 + alpha
                return Biquad((1.0 - alpha) / a0, -2.0 * cw / a0, (1.0 + alpha) / a0, -2.0 * cw / a0, (1.0 - alpha) / a0)
            }
        }
    }

    companion object {
        const val LOW_HZ = 200.0
        const val HIGH_HZ = 2_000.0
        const val MID_POCKET_HZ = 900.0
        const val MID_POCKET_Q = 0.75
        const val MIN_HZ = 35.0
        const val MAX_HZ = 16_000.0
        const val LP_MIN_HZ = 180.0
        const val HP_MAX_HZ = 2_800.0
        const val MAX_LOOP_MS = 12_000L
        const val FILTER_Q = 0.78
        const val BLOCK = 32
        const val FADE_MS = 25f
        const val EQ_FADE_MS = 3f
        private const val EQ_PREWARM_US = 80_000L
        private const val STEREO_SPREAD = 23
        private const val LIMIT_KNEE = 0.95
        const val LOOP_SEAM_MS = 10
        private const val LOOP_PREROLL_US = 200_000L
        private const val NEUTRAL_BAND = 0.002f
        private const val BYPASS = 0
        private const val LOW_PASS = 1
        private const val HIGH_PASS = 2
        private const val BAND_PASS = 3
    }
}

object MixDspBridge {

    private const val SAMPLE_STEPS = 24

    fun buildStemIncomingAutomation(
        windowStartMs: Long,
        windowDurationMs: Long,
        incomingSpeed: Double = 1.0,
    ): MixDspAutomation? {
        if (windowDurationMs <= 0L) return null
        val startUs = windowStartMs.coerceAtLeast(0L) * 1_000L
        val spanInSongMs = (windowDurationMs * incomingSpeed.coerceIn(0.5, 2.0)).toLong().coerceAtLeast(1L)
        val endUs = startUs + spanInSongMs * 1_000L
        val low = listOf(
            CurvePoint(0.00f, 0.15f),
            CurvePoint(0.18f, 0.15f),
            CurvePoint(0.36f, 1.00f),
            CurvePoint(1.00f, 1.00f),
        )
        val mid = listOf(
            CurvePoint(0.00f, 0.90f),
            CurvePoint(0.24f, 0.86f),
            CurvePoint(0.72f, 0.86f),
            CurvePoint(0.88f, 1.00f),
            CurvePoint(1.00f, 1.00f),
        )
        val high = listOf(
            CurvePoint(0.00f, 0.92f),
            CurvePoint(0.70f, 0.92f),
            CurvePoint(0.86f, 1.00f),
            CurvePoint(1.00f, 1.00f),
        )
        return MixDspAutomation(
            startUs = startUs,
            endUs = endUs,
            low = low,
            mid = mid,
            high = high,
            filter = MixDspAutomation.FLAT_FILTER,
            filterKind = MixFilterKind.BYPASS,
            bypassBeforeStart = false,
        )
    }

    fun buildAutomation(
        plan: TransitionPlan,
        outgoing: Boolean,
        windowStartMs: Long,
        windowDurationMs: Long,
        bpm: Float,
        incomingSpeed: Double = 1.0,
        loopSpanMs: Long = 0L,
        measuredBassSwapFraction: Float? = null,
        styleOverride: MixTransitionPresets.MixTransitionStyle? = null,
        driveGainInDsp: Boolean = false,
    ): MixDspAutomation? {
        if (plan.preset == TransitionPreset.NONE || windowDurationMs <= 0L) return null
        val config = plan.toConfig()
        return buildAutomation(
            config = config,
            outgoing = outgoing,
            windowStartMs = windowStartMs,
            windowDurationMs = windowDurationMs,
            bpm = bpm,
            incomingSpeed = incomingSpeed,
            loopSpanMs = loopSpanMs,
            measuredBassSwapFraction = measuredBassSwapFraction,
            styleOverride = styleOverride,
            driveGainInDsp = driveGainInDsp,
        )
    }

    fun buildAutomation(
        config: TransitionConfig,
        outgoing: Boolean,
        windowStartMs: Long,
        windowDurationMs: Long,
        bpm: Float,
        incomingSpeed: Double = 1.0,
        loopSpanMs: Long = 0L,
        measuredBassSwapFraction: Float? = null,
        styleOverride: MixTransitionPresets.MixTransitionStyle? = null,
        driveGainInDsp: Boolean = false,
    ): MixDspAutomation? {
        if (config.preset == MixPreset.NO_TRANSITION || windowDurationMs <= 0L) return null
        val startUs = if (outgoing) windowStartMs.coerceAtLeast(0L) * 1_000L else windowStartMs * 1_000L
        val spanInSongMs = if (outgoing) {
            windowDurationMs
        } else {
            (windowDurationMs * incomingSpeed.coerceIn(0.5, 2.0)).toLong().coerceAtLeast(1L)
        }
        val endUs = startUs + spanInSongMs * 1_000L

        val canonicalEngineStyle = if (!config.hasAnyCustomCurves && config.preset != MixPreset.CUSTOM) {
            styleOverride?.takeIf { it != MixTransitionPresets.MixTransitionStyle.AUTO }
                ?: engineStyleForMixPreset(config.preset)
        } else null
        if (canonicalEngineStyle != null) {
            return buildEnginePresetAutomation(
                style = canonicalEngineStyle,
                outgoing = outgoing,
                startUs = startUs,
                endUs = endUs,
                windowDurationMs = windowDurationMs,
                bpm = bpm,
                loopSpanMs = loopSpanMs,
                measuredBassSwapFraction = measuredBassSwapFraction,
                driveGainInDsp = driveGainInDsp,
            )
        }

        val isMuffle = styleOverride == MixTransitionPresets.MixTransitionStyle.MUFFLE ||
            config.preset == MixPreset.MUFFLE
        val isBridge = styleOverride == MixTransitionPresets.MixTransitionStyle.BRIDGE ||
            config.preset == MixPreset.BRIDGE

        val customEq = if (outgoing) config.customEqOut else config.customEqIn
        val lowCurve = when {
            customEq.isNotEmpty() -> customEq
            isBridge -> MixDspAutomation.FLAT_ONE
            isMuffle -> {
                val sw = (measuredBassSwapFraction ?: 0.75f).coerceIn(0.25f, 0.85f)
                val half = 0.03f
                if (outgoing) listOf(CurvePoint(0f, 1f), CurvePoint((sw - half).coerceAtLeast(0f), 1f), CurvePoint((sw + half).coerceAtMost(1f), 0f), CurvePoint(1f, 0f))
                else listOf(CurvePoint(0f, 0f), CurvePoint((sw - half).coerceAtLeast(0f), 0f), CurvePoint((sw + half).coerceAtMost(1f), 1f), CurvePoint(1f, 1f))
            }
            config.eqMode == EqTransitionMode.NONE -> MixDspAutomation.FLAT_ONE
            measuredBassSwapFraction != null && config.eqMode in setOf(
                EqTransitionMode.CENTER_BASS_SWAP,
                EqTransitionMode.END_BASS_SWAP,
                EqTransitionMode.START_BASS_SWAP,
            ) -> {
                val sw = measuredBassSwapFraction.coerceIn(0.25f, 0.85f)
                val half = 0.03f
                if (outgoing) listOf(CurvePoint(0f, 1f), CurvePoint((sw - half).coerceAtLeast(0f), 1f), CurvePoint((sw + half).coerceAtMost(1f), 0f), CurvePoint(1f, 0f))
                else listOf(CurvePoint(0f, 0f), CurvePoint((sw - half).coerceAtLeast(0f), 0f), CurvePoint((sw + half).coerceAtMost(1f), 1f), CurvePoint(1f, 1f))
            }
            else -> sampleCurve { x ->
                if (outgoing) bassLevelAt(config.eqMode, x) else bassLevelInAt(config.eqMode, x)
            }
        }
        val midHighCurve = if (customEq.isEmpty() && config.eqMode == EqTransitionMode.THREE_BAND_FADE) {
            if (outgoing) {
                listOf(CurvePoint(0f, 1f), CurvePoint(0.25f, 1f), CurvePoint(0.85f, 0.15f), CurvePoint(1f, 0f))
            } else {
                listOf(CurvePoint(0f, 0f), CurvePoint(0.15f, 0.15f), CurvePoint(0.75f, 1f), CurvePoint(1f, 1f))
            }
        } else {
            MixDspAutomation.FLAT_ONE
        }

        val customFilter = if (outgoing) config.customFilterOut else config.customFilterIn
        val isHpf = filterLegIsHighPass(config.filterMode, isOutgoingDeck = outgoing)
        val filterCurve = when {
            customFilter.isNotEmpty() -> customFilter.map { pt ->
                val y = pt.y.coerceIn(0f, 1f)
                val bipolar = if (isHpf) 0.5f + y * 0.5f else y * 0.5f
                CurvePoint(pt.x, bipolar)
            }
            isBridge -> MixDspAutomation.FLAT_FILTER
            else -> {
                val hasLeg = if (outgoing) {
                    filterOutFractionAt(config.filterMode, 0.5f) != null
                } else {
                    filterInFractionAt(config.filterMode, 0.5f) != null
                }
                if (!hasLeg) {
                    MixDspAutomation.FLAT_FILTER
                } else {
                    sampleCurve { x ->
                        val frac = (if (outgoing) {
                            filterOutFractionAt(config.filterMode, x)
                        } else {
                            filterInFractionAt(config.filterMode, x)
                        }) ?: (if (isHpf) 0f else 1f)
                        if (isHpf) 0.5f + frac * 0.5f else frac * 0.5f
                    }
                }
            }
        }

        val effectActive = outgoing && (config.customEffect.isNotEmpty() || config.effectMode != EffectTransitionMode.NONE)
        val effectKind = if (!effectActive) {
            MixEffectKind.NONE
        } else when (config.effectMode) {
            EffectTransitionMode.REVERB_OUT_CENTER,
            EffectTransitionMode.REVERB_CUT_END,
            EffectTransitionMode.REVERB_OUT_END -> MixEffectKind.REVERB
            else -> MixEffectKind.ECHO
        }
        val beatMs = if (bpm > 0f) 60_000.0 / bpm.coerceIn(60f, 200f) else 500.0
        val delayBeats = effectDelayBeats(config.effectMode)
        val echoDelayMs = when {
            delayBeats > 0f -> delayBeats * beatMs
            else -> 0.5 * beatMs
        }
        val echoFeedback = if (config.effectMode == EffectTransitionMode.NONE) 0.45 else effectFeedback(config.effectMode).toDouble()
        val sendCurve = if (!effectActive) {
            MixDspAutomation.FLAT_ZERO
        } else if (config.customEffect.isNotEmpty()) {
            config.customEffect.map { CurvePoint(it.x, (it.y * 0.75f).coerceIn(0f, 0.75f)) }
        } else {
            sampleCurve { x -> (effectWetAt(config.effectMode, x) * 0.75f).coerceIn(0f, 0.75f) }
        }
        val dryCurve = if (!effectActive) {
            MixDspAutomation.FLAT_ONE
        } else if (driveGainInDsp) {
            sampleCurve { x -> curveLevelAt(config.customVolumeOut, x) ?: volumeOutAt(config.volumeCurve, x) }
        } else {
            sampleCurve { x ->
                val gainA = curveLevelAt(config.customVolumeOut, x) ?: volumeOutAt(config.volumeCurve, x)
                val wet = curveLevelAt(config.customEffect, x) ?: effectWetAt(config.effectMode, x)
                val carrier = if (wet > 0.20f && wet > gainA + 0.05f) maxOf(gainA, wet * 0.85f) else gainA
                if (carrier > 0.02f) (gainA / carrier).coerceIn(0f, 1f) else 0f
            }
        }
        val isEarlyCutEcho = styleOverride == MixTransitionPresets.MixTransitionStyle.ECHO_OUT ||
            config.preset == MixPreset.ECHO_OUT
        val tailRingUs = if (driveGainInDsp && outgoing && effectActive && !isEarlyCutEcho) {
            val baseDelayMs = if (effectKind == MixEffectKind.REVERB) 120.0 else echoDelayMs
            (((baseDelayMs + 150.0) * 3.0).coerceIn(400.0, 1_400.0) * 1_000.0).toLong()
        } else 0L
        val gainCurve = when {
            !driveGainInDsp -> MixDspAutomation.FLAT_ONE
            outgoing && effectActive && tailRingUs > 0L -> MixDspAutomation.FLAT_ONE
            outgoing && effectActive -> sampleCurve { x ->
                1f - MixTransitionPresets.smoothstep(0.92f, 1f, x)
            }
            outgoing -> sampleCurve { x ->
                curveLevelAt(config.customVolumeOut, x) ?: volumeOutAt(config.volumeCurve, x)
            }
            else -> sampleCurve { x ->
                curveLevelAt(config.customVolumeIn, x) ?: volumeInAt(config.volumeCurve, x)
            }
        }

        val needsOverlapHeadroom = (0..SAMPLE_STEPS).any { i ->
            val x = i.toFloat() / SAMPLE_STEPS
            val ga = curveLevelAt(config.customVolumeOut, x) ?: volumeOutAt(config.volumeCurve, x)
            val gb = curveLevelAt(config.customVolumeIn, x) ?: volumeInAt(config.volumeCurve, x)
            ga * ga + gb * gb > 1.08f
        }
        val finalLowCurve = if (needsOverlapHeadroom) {
            sampleCurve { x ->
                val base = curveLevelAt(lowCurve, x) ?: 1f
                base * overlapHeadroomAt(config, x)
            }
        } else lowCurve
        val finalMidHighCurve = if (needsOverlapHeadroom) {
            sampleCurve { x ->
                val base = curveLevelAt(midHighCurve, x) ?: 1f
                base * overlapHeadroomAt(config, x)
            }
        } else midHighCurve

        val cappedLoopMs = loopSpanMs.coerceAtMost(MixDspCore.MAX_LOOP_MS)
        val effLoopStartUs = if (outgoing && cappedLoopMs >= 250L) startUs else 0L
        val effLoopLengthUs = if (outgoing && cappedLoopMs >= 250L) cappedLoopMs * 1_000L else 0L

        val auto = MixDspAutomation(
            startUs = startUs,
            endUs = endUs,
            low = finalLowCurve,
            mid = finalMidHighCurve,
            high = finalMidHighCurve,
            filter = filterCurve,
            effect = effectKind,
            send = sendCurve,
            dry = dryCurve,
            echoDelayMs = echoDelayMs,
            echoFeedback = echoFeedback,
            loopStartUs = effLoopStartUs,
            loopLengthUs = effLoopLengthUs,
            bypassBeforeStart = outgoing,
            muteDryAfterEnd = outgoing && effectKind != MixEffectKind.NONE,
            gain = gainCurve,
            muteAfterEnd = driveGainInDsp && outgoing,
            drivesGain = driveGainInDsp,
            tailRingUs = tailRingUs,
        )
        return auto.takeUnless { it.isNeutral }
    }

    private fun hzToNorm(hz: Float): Float =
        (ln(hz.coerceIn(20f, 20_000f) / 20f) / ln(20_000f / 20f)).coerceIn(0f, 1f)

    private fun qToNorm(q: Float): Float = ((q - 0.5f) / 5.5f).coerceIn(0f, 1f)

    private fun buildEnginePresetAutomation(
        style: MixTransitionPresets.MixTransitionStyle,
        outgoing: Boolean,
        startUs: Long,
        endUs: Long,
        windowDurationMs: Long,
        bpm: Float,
        loopSpanMs: Long,
        measuredBassSwapFraction: Float?,
        driveGainInDsp: Boolean = false,
    ): MixDspAutomation? {
        val beats = if (bpm > 0f) {
            ((windowDurationMs / 60_000f) * bpm).toInt().coerceAtLeast(1)
        } else style.defaultPhraseBeats
        val frames = Array(SAMPLE_STEPS + 1) { i ->
            val x = i.toFloat() / SAMPLE_STEPS
            MixTransitionPresets.frame(style, x, beats, bpm)
        }

        val needsHeadroom = frames.any { f -> f.fadeIn * f.fadeIn + f.fadeOut * f.fadeOut > 1.05f }
        fun headroomAt(i: Int): Float {
            if (!needsHeadroom) return 1f
            val f = frames[i]
            val pSum = f.fadeIn * f.fadeIn + f.fadeOut * f.fadeOut
            return if (pSum > 1.05f) (1f / sqrt(pSum)).coerceIn(0.72f, 1f) else 1f
        }

        val supportsMeasuredSwap = measuredBassSwapFraction != null && style in setOf(
            MixTransitionPresets.MixTransitionStyle.BLEND,
            MixTransitionPresets.MixTransitionStyle.LOOP,
            MixTransitionPresets.MixTransitionStyle.MUFFLE,
            MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP,
        )
        val rawLow = if (supportsMeasuredSwap) {
            val sw = measuredBassSwapFraction!!.coerceIn(0.25f, 0.85f)
            val half = if (style == MixTransitionPresets.MixTransitionStyle.FILTER_SWEEP) 0.12f else 0.04f
            (0..SAMPLE_STEPS).map { i ->
                val x = i.toFloat() / SAMPLE_STEPS
                val bt = MixTransitionPresets.smoothstep((sw - half).coerceAtLeast(0f), (sw + half).coerceAtMost(1f), x)
                val bassGain = if (outgoing) MixTransitionPresets.equalPowerOut(bt) else MixTransitionPresets.equalPowerIn(bt)
                CurvePoint(x, (bassGain * headroomAt(i)).coerceIn(0f, 1f))
            }
        } else {
            (0..SAMPLE_STEPS).map { i ->
                val x = i.toFloat() / SAMPLE_STEPS
                val duck = if (outgoing) frames[i].bassDuckOut else frames[i].bassDuckIn
                val bassGain = (1f - duck).coerceIn(0f, 1f)
                CurvePoint(x, (bassGain * headroomAt(i)).coerceIn(0f, 1f))
            }
        }
        val lowCurve = if (rawLow.all { it.y >= 0.999f }) MixDspAutomation.FLAT_ONE else rawLow
        val midHighCurve = if (needsHeadroom) {
            (0..SAMPLE_STEPS).map { i ->
                CurvePoint(i.toFloat() / SAMPLE_STEPS, headroomAt(i).coerceIn(0f, 1f))
            }
        } else MixDspAutomation.FLAT_ONE

        val activeModes = frames.mapNotNull { f ->
            val m = if (outgoing) f.sweepModeOut else f.sweepModeIn
            m?.takeIf { it != MixSweepAudioProcessor.FilterMode.BYPASS }
        }
        val filterKind = when (activeModes.firstOrNull()) {
            MixSweepAudioProcessor.FilterMode.LOW_PASS -> MixFilterKind.LOW_PASS
            MixSweepAudioProcessor.FilterMode.HIGH_PASS -> MixFilterKind.HIGH_PASS
            MixSweepAudioProcessor.FilterMode.BAND_PASS -> MixFilterKind.BAND_PASS
            else -> MixFilterKind.BYPASS
        }
        val filterCurve = when (filterKind) {
            MixFilterKind.BYPASS -> MixDspAutomation.FLAT_FILTER
            MixFilterKind.LOW_PASS -> (0..SAMPLE_STEPS).map { i ->
                val f = frames[i]
                val m = if (outgoing) f.sweepModeOut else f.sweepModeIn
                val hz = if (m == MixSweepAudioProcessor.FilterMode.LOW_PASS) {
                    (if (outgoing) f.sweepHz else f.sweepHzIn) ?: 20_000f
                } else 20_000f
                CurvePoint(i.toFloat() / SAMPLE_STEPS, hzToNorm(hz))
            }
            MixFilterKind.HIGH_PASS -> (0..SAMPLE_STEPS).map { i ->
                val f = frames[i]
                val m = if (outgoing) f.sweepModeOut else f.sweepModeIn
                val hz = if (m == MixSweepAudioProcessor.FilterMode.HIGH_PASS) {
                    (if (outgoing) f.sweepHz else f.sweepHzIn) ?: 20f
                } else 20f
                CurvePoint(i.toFloat() / SAMPLE_STEPS, hzToNorm(hz))
            }
            MixFilterKind.BAND_PASS -> (0..SAMPLE_STEPS).map { i ->
                val f = frames[i]
                val hz = (if (outgoing) f.sweepHz else f.sweepHzIn) ?: 866f
                CurvePoint(i.toFloat() / SAMPLE_STEPS, hzToNorm(hz))
            }
            MixFilterKind.BIPOLAR -> MixDspAutomation.FLAT_FILTER
        }
        val filterQCurve = if (filterKind != MixFilterKind.BYPASS) {
            (0..SAMPLE_STEPS).map { i ->
                CurvePoint(i.toFloat() / SAMPLE_STEPS, qToNorm(frames[i].sweepQ))
            }
        } else emptyList()

        val hasEffect = outgoing && frames.any { it.effectWet > 0.001f }
        val refEffectFrame = if (hasEffect) frames.firstOrNull { it.effectWet > 0.001f } else null
        val effectKind = when {
            !hasEffect || refEffectFrame == null -> MixEffectKind.NONE
            refEffectFrame.effectDelayMs <= 120f -> MixEffectKind.REVERB
            else -> MixEffectKind.ECHO
        }
        val echoDelayMs = refEffectFrame?.effectDelayMs?.toDouble() ?: 250.0
        val echoFeedback = refEffectFrame?.effectFeedback?.toDouble() ?: 0.45
        val sendCurve = if (!hasEffect) {
            MixDspAutomation.FLAT_ZERO
        } else {
            (0..SAMPLE_STEPS).map { i ->
                CurvePoint(i.toFloat() / SAMPLE_STEPS, (frames[i].effectWet * 0.75f).coerceIn(0f, 0.75f))
            }
        }
        val dryCurve = if (!hasEffect) {
            MixDspAutomation.FLAT_ONE
        } else if (driveGainInDsp) {
            (0..SAMPLE_STEPS).map { i ->
                CurvePoint(i.toFloat() / SAMPLE_STEPS, frames[i].fadeOut.coerceIn(0f, 1f))
            }
        } else {
            (0..SAMPLE_STEPS).map { i ->
                val gainA = frames[i].fadeOut
                val wet = frames[i].effectWet
                val carrier = if (wet > 0.20f && wet > gainA + 0.05f) maxOf(gainA, wet * 0.85f) else gainA
                val dryVal = if (carrier > 0.02f) (gainA / carrier).coerceIn(0f, 1f) else 0f
                CurvePoint(i.toFloat() / SAMPLE_STEPS, dryVal)
            }
        }
        val isEarlyCutEcho = style == MixTransitionPresets.MixTransitionStyle.ECHO_OUT
        val tailRingUs = if (driveGainInDsp && outgoing && hasEffect && !isEarlyCutEcho) {
            val baseDelayMs = if (effectKind == MixEffectKind.REVERB) 120.0 else echoDelayMs
            (((baseDelayMs + 150.0) * 3.0).coerceIn(400.0, 1_400.0) * 1_000.0).toLong()
        } else 0L
        val gainCurve = when {
            !driveGainInDsp -> MixDspAutomation.FLAT_ONE
            outgoing && hasEffect && tailRingUs > 0L -> MixDspAutomation.FLAT_ONE
            outgoing && hasEffect -> sampleCurve { x ->
                1f - MixTransitionPresets.smoothstep(0.92f, 1f, x)
            }
            outgoing -> (0..SAMPLE_STEPS).map { i ->
                CurvePoint(i.toFloat() / SAMPLE_STEPS, frames[i].fadeOut.coerceIn(0f, 1f))
            }
            else -> (0..SAMPLE_STEPS).map { i ->
                CurvePoint(i.toFloat() / SAMPLE_STEPS, frames[i].fadeIn.coerceIn(0f, 1f))
            }
        }

        val isBeatRoll = outgoing && style == MixTransitionPresets.MixTransitionStyle.LOOP
        val beatMs = if (bpm > 0f) (60_000.0 / bpm.toDouble()).toLong().coerceIn(280L, 1_100L) else 480L
        val cappedLoopMs = if (isBeatRoll) {
            val rollUnitMs = if (bpm >= 135f) beatMs * 2L else beatMs
            rollUnitMs.coerceIn(280L, 1_200L)
        } else {
            loopSpanMs.coerceAtMost(MixDspCore.MAX_LOOP_MS)
        }
        val windowSpanUs = (endUs - startUs).coerceAtLeast(1L)
        val effLoopStartUs = when {
            isBeatRoll -> startUs + (windowSpanUs * 0.28).toLong()
            outgoing && cappedLoopMs >= 250L -> startUs
            else -> 0L
        }
        val effLoopLengthUs = if (outgoing && cappedLoopMs >= 250L) cappedLoopMs * 1_000L else 0L
        val effLoopRollSpanUs = if (isBeatRoll) {
            ((windowSpanUs * 0.54).toLong() - effLoopLengthUs).coerceAtLeast(effLoopLengthUs)
        } else 0L

        val auto = MixDspAutomation(
            startUs = startUs,
            endUs = endUs,
            low = lowCurve,
            mid = midHighCurve,
            high = midHighCurve,
            filter = filterCurve,
            effect = effectKind,
            send = sendCurve,
            dry = dryCurve,
            echoDelayMs = echoDelayMs,
            echoFeedback = echoFeedback,
            loopStartUs = effLoopStartUs,
            loopLengthUs = effLoopLengthUs,
            loopProgressiveRoll = isBeatRoll,
            loopRollSpanUs = effLoopRollSpanUs,
            bypassBeforeStart = outgoing,
            muteDryAfterEnd = outgoing && effectKind != MixEffectKind.NONE,
            filterKind = filterKind,
            filterQ = filterQCurve,
            gain = gainCurve,
            muteAfterEnd = driveGainInDsp && outgoing,
            drivesGain = driveGainInDsp,
            tailRingUs = tailRingUs,
        )
        return auto.takeUnless { it.isNeutral }
    }

    private fun overlapHeadroomAt(config: TransitionConfig, x: Float): Float {
        val ga = curveLevelAt(config.customVolumeOut, x) ?: volumeOutAt(config.volumeCurve, x)
        val gb = curveLevelAt(config.customVolumeIn, x) ?: volumeInAt(config.volumeCurve, x)
        val sumPower = ga * ga + gb * gb
        return if (sumPower > 1.05f) (1f / sqrt(sumPower)).coerceIn(0.72f, 1f) else 1f
    }

    private fun sampleCurve(fn: (Float) -> Float): List<CurvePoint> =
        (0..SAMPLE_STEPS).map { i ->
            val x = i.toFloat() / SAMPLE_STEPS
            CurvePoint(x, fn(x).coerceIn(0f, 1f))
        }
}
