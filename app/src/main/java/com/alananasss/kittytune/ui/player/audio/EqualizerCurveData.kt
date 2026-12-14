package com.alananasss.kittytune.ui.player.audio

import kotlin.math.*

/** Display-only response samples. Audio processing and the curve's coordinates stay unchanged. */
internal class EqualizerCurveData(
    bandGains: List<Float>,
    preampDb: Float,
    sampleRate: Float = 48000f,
) {
    companion object { const val SAMPLE_COUNT = 128 }

    val samples: FloatArray
    val nodes: FloatArray

    init {
        val fs = sampleRate.coerceAtLeast(1000f).toDouble()
        val nyquist = fs * 0.5
        // The polynomial terms depend on gain/rate, not the queried frequency.
        val terms = ArrayList<DoubleArray>(EqualizerAudioProcessor.NUM_BANDS)
        for (i in 0 until EqualizerAudioProcessor.NUM_BANDS) {
            val gain = bandGains.getOrElse(i) { 0f }.toDouble()
            if (abs(gain) < 0.05) continue
            val f0 = EqualizerAudioProcessor.BAND_FREQUENCIES[i].toDouble()
            if (f0 >= nyquist - 100.0 || f0 <= 0.0) continue
            val q = EqualizerAudioProcessor.BAND_Q_FACTORS[i].toDouble()
            val aVal = 10.0.pow(gain / 40.0)
            val w0 = 2.0 * PI * f0 / fs
            val sinW0 = sin(w0)
            val cosW0 = cos(w0)
            val alpha = sinW0 / (2.0 * q)
            val b0 = 1.0 + alpha * aVal
            val b1 = -2.0 * cosW0
            val b2 = 1.0 - alpha * aVal
            val a0 = 1.0 + alpha / aVal
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha / aVal
            terms.add(doubleArrayOf(
                b0 * b0 + b1 * b1 + b2 * b2, 2.0 * (b0 * b1 + b1 * b2), 2.0 * b0 * b2,
                a0 * a0 + a1 * a1 + a2 * a2, 2.0 * (a0 * a1 + a1 * a2), 2.0 * a0 * a2,
            ))
        }
        fun response(freqHz: Float): Float {
            val f = freqHz.toDouble().coerceIn(20.0, nyquist - 10.0)
            val w = 2.0 * PI * f / fs
            val cosW = cos(w)
            val cos2W = cos(2.0 * w)
            var totalDb = preampDb.toDouble()
            for (term in terms) {
                val num = term[0] + term[1] * cosW + term[2] * cos2W
                val den = term[3] + term[4] * cosW + term[5] * cos2W
                if (num > 0.0 && den > 0.0) totalDb += 10.0 * log10(num / den)
            }
            return totalDb.toFloat()
        }
        samples = FloatArray(SAMPLE_COUNT + 1) { s ->
            val t = s.toFloat() / SAMPLE_COUNT.toFloat()
            response((25.0 * (20000.0 / 25.0).pow(t.toDouble())).toFloat())
        }
        nodes = FloatArray(EqualizerAudioProcessor.NUM_BANDS) { i ->
            response(EqualizerAudioProcessor.BAND_FREQUENCIES[i])
        }
    }
}
