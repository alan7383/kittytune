package compat

import com.alananasss.kittytune.audio.dsp.Limiter
import com.alananasss.kittytune.audio.dsp.LoudnessMeter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoudnessTest {
    private fun tone(rate: Int, seconds: Int, hz: Double, dbfs: Double, phase: Double = 0.0) = FloatArray(rate * seconds * 2) { (10.0.pow(dbfs / 20) * sin(2 * PI * hz * (it / 2) / rate + phase)).toFloat() }

    /** EBU Tech 3341: a stereo 1 kHz sine at -23 dBFS reads -23 LUFS, at any sample rate. */
    @Test fun readsTheReferenceTone() {
        for (rate in listOf(44100, 48000)) {
            val meter = LoudnessMeter(2, rate).apply { add(tone(rate, 5, 1000.0, -23.0), rate * 5) }
            assertEquals(-23.0, meter.integrated, 0.1); assertEquals(-23.0, meter.momentary, 0.1); assertEquals(-23.0, meter.shortTerm, 0.1)
        }
    }

    /** Tech 3341 case 3: the quiet ends fall under the relative gate. */
    @Test fun gatesQuietPassages() {
        val meter = LoudnessMeter(2, 48000)
        for ((level, seconds) in listOf(-36.0 to 10, -23.0 to 60, -36.0 to 10)) tone(48000, seconds, 1000.0, level).let { meter.add(it, seconds * 48000) }
        assertEquals(-23.0, meter.integrated, 0.1)
    }

    /** Asked at any moment, the running sums say what adding everything up again would. */
    @Test fun followsALevelThatChanges() {
        val rate = 44100; val loud = tone(rate, 4, 1000.0, -10.0); val quiet = tone(rate, 4, 1000.0, -40.0)
        val meter = LoudnessMeter(2, rate)
        for (part in listOf(loud, quiet)) for (from in 0 until part.size step 2048) meter.add(part.copyOfRange(from, minOf(from + 2048, part.size)), (minOf(from + 2048, part.size) - from) / 2)
        assertEquals(-40.0, meter.momentary, 0.1); assertEquals(-40.0, meter.shortTerm, 0.1)
        repeat(4) { meter.add(FloatArray(rate * 2), rate) }
        assertTrue(meter.momentary.isNaN() && meter.shortTerm.isNaN(), "${meter.momentary} ${meter.shortTerm}")
    }

    @Test fun silenceHasNoLoudness() { assertTrue(LoudnessMeter(2, 48000).apply { add(FloatArray(96000), 48000) }.integrated.isNaN()) }

    /** Tech 3341 case 16: samples 3 dB under the real peak of the wave. */
    @Test fun findsPeaksBetweenSamples() {
        val meter = LoudnessMeter(2, 48000, truePeak = true).apply { add(tone(48000, 1, 12000.0, -6.0, PI / 4), 48000) }
        assertEquals(-6.0, 20 * log10(meter.truePeakLinear.toDouble()), 0.4)
    }

    @Test fun limitsWithoutOvershoot() {
        val f = FloatArray(9600) { if (it in 4000..5000) 1.6f else 0.4f }
        val limiter = Limiter(2, 48000)
        for (i in 0 until 4800) limiter.process(f, i * 2, true)
        assertTrue(f.all { abs(it) <= 0.8912510f })
        assertEquals(0.4f, f[2 * 1000], 1e-4f)
        assertEquals(0f, f[2 * 100])
    }

    /** Before a peak and again after it the sound comes out as it went in, 5 ms later, with the limiter on or off. */
    @Test fun leavesAloneWhatNeedsNoLimit() {
        for (active in listOf(true, false)) {
            val late = 240 * 2; val sound = tone(48000, 4, 440.0, -6.0).also { for (i in 48000..48400) it[i] *= 3f }
            val f = sound.copyOf(); val limiter = Limiter(2, 48000)
            for (i in 0 until f.size / 2) limiter.process(f, i * 2, active)
            for (i in (late until 40000) + (300000 until f.size)) assertEquals(sound[i - late], f[i], "sample $i, active $active")
            if (active) assertTrue(f.all { abs(it) <= 0.8912510f }) else assertEquals(sound[48200], f[48200 + late])
        }
    }
}
