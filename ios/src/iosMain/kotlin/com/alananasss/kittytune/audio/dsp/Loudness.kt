package com.alananasss.kittytune.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * EBU R128 loudness, the part of libebur128 the Android library calls: momentary, short-term and gated
 * integrated loudness with the histogram, and the true peak. Same filters, same gates, same bins.
 */
internal class LoudnessMeter(private val channels: Int, private val sampleRate: Int, truePeak: Boolean = false) {
    private val tenth = (sampleRate + 5) / 10
    private val block = tenth * 4
    /** Three seconds, rounded up to whole tenths, as a ring of filtered samples. */
    private val ringFrames = tenth * 30
    private val ring = DoubleArray(ringFrames * channels)
    private var at = 0
    private var needed = block
    /** The sums of the last 0.4 and 3 seconds, kept up sample by sample: they are asked for at every buffer. */
    private var short = 0.0
    private var long = 0.0
    private val b = DoubleArray(5)
    private val a = DoubleArray(5)
    private val state = Array(channels) { DoubleArray(5) }
    private val histogram = LongArray(1000)
    /** Surround channels count 1.5 dB more, and the bass channel not at all. */
    private val weight = DoubleArray(channels) { c ->
        when (channels) {
            4 -> if (c < 2) 1.0 else 1.41
            5 -> if (c < 3) 1.0 else 1.41
            else -> when (c) { 0, 1, 2 -> 1.0; 4, 5 -> 1.41; else -> 0.0 }
        }
    }
    private val oversampler = if (!truePeak) null else when { sampleRate < 96_000 -> Oversampler(channels, 4); sampleRate < 192_000 -> Oversampler(channels, 2); else -> null }
    private var peak = 0f
    val truePeakLinear: Float get() = max(peak, oversampler?.peak ?: 0f)

    init {
        var k = tan(PI * 1681.974450955533 / sampleRate)
        var q = 0.7071752369554196
        val vh = 10.0.pow(3.999843853973347 / 20)
        val vb = vh.pow(0.4996667741545416)
        val a0 = 1 + k / q + k * k
        val pb = doubleArrayOf((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0)
        val pa = doubleArrayOf(1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
        q = 0.5003270373238773
        k = tan(PI * 38.13547087602444 / sampleRate)
        val rb = doubleArrayOf(1.0, -2.0, 1.0)
        val ra = doubleArrayOf(1.0, 2 * (k * k - 1) / (1 + k / q + k * k), (1 - k / q + k * k) / (1 + k / q + k * k))
        for (i in 0..2) for (j in 0..2) { b[i + j] += pb[i] * rb[j]; a[i + j] += pa[i] * ra[j] }
    }

    fun add(samples: FloatArray, frames: Int) {
        for (i in 0 until frames * channels) { val v = abs(samples[i]); if (v > peak) peak = v }
        oversampler?.add(samples, frames)
        val ring = ring; val b0 = b[0]; val b1 = b[1]; val b2 = b[2]; val b3 = b[3]; val b4 = b[4]
        val a1 = a[1]; val a2 = a[2]; val a3 = a[3]; val a4 = a[4]
        for (f in 0 until frames) {
            val leaving = if (at >= block) at - block else at - block + ringFrames
            for (c in 0 until channels) {
                val w = weight[c]
                if (w == 0.0) continue
                val v = state[c]; val v1 = v[1]; val v2 = v[2]; val v3 = v[3]; val v4 = v[4]
                val old = ring[at * channels + c]; val gone = ring[leaving * channels + c]
                val x = samples[f * channels + c] - a1 * v1 - a2 * v2 - a3 * v3 - a4 * v4
                val new = b0 * x + b1 * v1 + b2 * v2 + b3 * v3 + b4 * v4
                ring[at * channels + c] = new
                val in2 = new * new
                short += (in2 - gone * gone) * w; long += (in2 - old * old) * w
                v[4] = v3; v[3] = v2; v[2] = v1
                // Silence decays into denormals, which are slow to compute with.
                v[1] = if (abs(x) < 1.17549435e-38) 0.0 else x
            }
            if (++at == ringFrames) { at = 0; long = total(ringFrames) }  // what rounding added is taken out again
            if (--needed == 0) { needed = tenth; short = total(block); (short / block).let { if (it >= EDGES[0]) histogram[bin(it)]++ } }
        }
    }

    val momentary: Double get() = loudness(short / block)
    val shortTerm: Double get() = loudness(long / ringFrames)
    /** NaN until something louder than the absolute gate has been heard. */
    val integrated: Double get() {
        var count = 0L; var sum = 0.0
        for (i in 0 until 1000) { count += histogram[i]; sum += histogram[i] * ENERGIES[i] }
        if (count == 0L) return Double.NaN
        val gate = sum / count * 0.1
        var from = 0
        if (gate >= EDGES[0]) { from = bin(gate); if (gate > ENERGIES[from]) from++ }
        count = 0; sum = 0.0
        for (i in from until 1000) { count += histogram[i]; sum += histogram[i] * ENERGIES[i] }
        return if (count == 0L) Double.NaN else loudness(sum / count)
    }

    private fun total(frames: Int): Double {
        var total = 0.0
        for (c in 0 until channels) {
            if (weight[c] == 0.0) continue
            var sum = 0.0
            var i = at - frames
            if (i < 0) i += ringFrames
            repeat(frames) { val v = ring[i * channels + c]; sum += v * v; if (++i == ringFrames) i = 0 }
            total += sum * weight[c]
        }
        return total
    }

    private fun loudness(energy: Double) = if (energy < 1e-14) Double.NaN else 10 * log10(energy) - 0.691

    private companion object {
        val ENERGIES = DoubleArray(1000) { 10.0.pow((it / 10.0 - 69.95 + 0.691) / 10) }
        val EDGES = DoubleArray(1001) { 10.0.pow((it / 10.0 - 70.0 + 0.691) / 10) }
        fun bin(energy: Double): Int {
            var low = 0; var high = 1000
            while (high - low > 1) { val mid = (low + high) / 2; if (energy >= EDGES[mid]) low = mid else high = mid }
            return low
        }
    }
}

/** The peaks between the samples: a 49-tap windowed sinc, [factor] points per sample. */
private class Oversampler(private val channels: Int, private val factor: Int) {
    var peak = 0f; private set
    private val delay = (49 + factor - 1) / factor
    private val history = Array(channels) { FloatArray(delay) }
    private var at = 0
    private val taps: List<List<Pair<Int, Double>>> = List(factor) { ArrayList<Pair<Int, Double>>() }.also { filters ->
        for (j in 0 until 49) {
            val m = j - 24.0
            var c = if (abs(m) > 1e-6) sin(m * PI / factor) / (m * PI / factor) else 1.0
            c *= 0.5 * (1 - cos(2 * PI * j / 48))
            if (abs(c) > 1e-6) filters[j % factor] += j / factor to c
        }
    }
    private val index = Array(factor) { f -> IntArray(taps[f].size) { taps[f][it].first } }
    private val coefficient = Array(factor) { f -> DoubleArray(taps[f].size) { taps[f][it].second } }

    fun add(samples: FloatArray, frames: Int) {
        for (frame in 0 until frames) {
            for (c in 0 until channels) {
                val z = history[c]
                z[at] = samples[frame * channels + c]
                for (f in 0 until factor) {
                    var sum = 0.0
                    val from = index[f]; val by = coefficient[f]
                    for (t in from.indices) { var i = at - from[t]; if (i < 0) i += delay; sum += z[i] * by[t] }
                    val v = abs(sum.toFloat())
                    if (v > peak) peak = v
                }
            }
            if (++at == delay) at = 0
        }
    }
}
