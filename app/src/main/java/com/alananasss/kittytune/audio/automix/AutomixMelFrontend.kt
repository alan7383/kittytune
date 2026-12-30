package com.alananasss.kittytune.audio.automix

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object AutomixMelFrontend {

    const val SAMPLE_RATE = 22050
    const val N_FFT = 1024
    const val HOP = 441
    const val N_MELS = 128
    const val FPS = 50.0f
    const val N_BINS = N_FFT / 2 + 1

    private val invSqrtN = (1.0 / sqrt(N_FFT.toDouble())).toFloat()

    private val hannWindow = FloatArray(N_FFT) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / N_FFT)).toFloat()
    }

    private val melStartBin = IntArray(N_MELS)
    private val melEndBin = IntArray(N_MELS)
    private val melWeights = Array(N_MELS) { FloatArray(0) }

    private val bitRev = IntArray(N_FFT)
    private val cosTable = FloatArray(N_FFT / 2)
    private val sinTable = FloatArray(N_FFT / 2)

    init {
        buildSlaneyFilterbank()
        buildFftTables()
    }

    private fun hzToMelSlaney(hz: Double): Double {
        val fSp = 200.0 / 3.0
        return if (hz < 1000.0) hz / fSp
        else 1000.0 / fSp + ln(hz / 1000.0) / (ln(6.4) / 27.0)
    }

    private fun melToHzSlaney(mel: Double): Double {
        val fSp = 200.0 / 3.0
        return if (mel < 1000.0 / fSp) mel * fSp
        else 1000.0 * exp((ln(6.4) / 27.0) * (mel - 1000.0 / fSp))
    }

    private fun buildSlaneyFilterbank() {
        val m0 = hzToMelSlaney(30.0)
        val m1 = hzToMelSlaney(11000.0)
        val edges = DoubleArray(N_MELS + 2) { i ->
            melToHzSlaney(m0 + (m1 - m0) * i / (N_MELS + 1))
        }
        for (m in 0 until N_MELS) {
            val l = edges[m]
            val c = edges[m + 1]
            val r = edges[m + 2]
            val bStart = max(0, floor(l * N_FFT / SAMPLE_RATE).toInt())
            val bEnd = min(N_BINS - 1, ceil(r * N_FFT / SAMPLE_RATE).toInt())
            melStartBin[m] = bStart
            melEndBin[m] = bEnd
            val w = FloatArray(max(0, bEnd - bStart + 1))
            for (b in bStart..bEnd) {
                val hz = b.toDouble() * SAMPLE_RATE / N_FFT
                val left = if (c > l) (hz - l) / (c - l) else 0.0
                val right = if (r > c) (r - hz) / (r - c) else 0.0
                w[b - bStart] = max(0.0, min(left, right)).toFloat()
            }
            melWeights[m] = w
        }
    }

    private fun buildFftTables() {
        val bits = Integer.numberOfTrailingZeros(N_FFT)
        for (i in 0 until N_FFT) {
            bitRev[i] = Integer.reverse(i) ushr (32 - bits)
        }
        for (i in 0 until N_FFT / 2) {
            val angle = -2.0 * PI * i / N_FFT
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }
    }

    fun computeMel(pcm22050: FloatArray): Pair<FloatArray, Int> {
        val pad = N_FFT / 2
        val n = pcm22050.size
        if (n <= pad + 1) return FloatArray(0) to 0

        val paddedLen = n + 2 * pad
        val frames = (paddedLen - N_FFT) / HOP + 1
        val out = FloatArray(frames * N_MELS)

        val re = FloatArray(N_FFT)
        val im = FloatArray(N_FFT)
        val mag = FloatArray(N_BINS)

        for (f in 0 until frames) {
            val base = f * HOP
            for (k in 0 until N_FFT) {
                val idx = base + k - pad
                val sample = when {
                    idx < 0 -> pcm22050[-idx]
                    idx >= n -> pcm22050[2 * n - 2 - idx]
                    else -> pcm22050[idx]
                }
                re[k] = sample * hannWindow[k]
                im[k] = 0f
            }

            fftRadix2(re, im)

            for (b in 0 until N_BINS) {
                mag[b] = hypot(re[b].toDouble(), im[b].toDouble()).toFloat() * invSqrtN
            }

            val rowOffset = f * N_MELS
            for (m in 0 until N_MELS) {
                val b0 = melStartBin[m]
                val b1 = melEndBin[m]
                val w = melWeights[m]
                var acc = 0.0
                for (b in b0..b1) {
                    acc += mag[b] * w[b - b0]
                }
                out[rowOffset + m] = ln1p(1000.0 * max(acc, 1e-10)).toFloat()
            }
        }
        return out to frames
    }

    private fun fftRadix2(re: FloatArray, im: FloatArray) {
        for (i in 0 until N_FFT) {
            val j = bitRev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= N_FFT) {
            val half = size ushr 1
            val step = N_FFT / size
            var i = 0
            while (i < N_FFT) {
                var tableIdx = 0
                for (j in i until i + half) {
                    val wr = cosTable[tableIdx]
                    val wi = sinTable[tableIdx]
                    val k = j + half
                    val tr = wr * re[k] - wi * im[k]
                    val ti = wr * im[k] + wi * re[k]
                    re[k] = re[j] - tr
                    im[k] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    tableIdx += step
                }
                i += size
            }
            size = size shl 1
        }
    }
}
