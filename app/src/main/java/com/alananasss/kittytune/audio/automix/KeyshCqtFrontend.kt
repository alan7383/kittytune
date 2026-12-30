package com.alananasss.kittytune.audio.automix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object KeyshCqtFrontend {

    const val SR = 22_050
    const val HOP = 4096
    const val N_BINS = 144
    const val BPO = 24
    const val N_OCTAVES = N_BINS / BPO
    const val FMIN = 41.2
    const val TEMPERATURE = 0.9f

    const val SILENCE_DB = -60.0
    val SILENCE_THRESHOLD: Float = 10.0.pow(SILENCE_DB / 20.0).toFloat()
    const val STEP_S = 5
    const val EXCERPT_S = 30
    const val MIDDLE_EXCERPTS = 2

    private const val N_FFT = 1024
    private const val HALF_FFT = N_FFT / 2
    private const val N_RFFT_BINS = N_FFT / 2 + 1

    private val alpha: Double = 2.0.pow(1.0 / BPO) - 1.0
    private val qFactor: Double = 1.0 / alpha

    private val HALF_BAND_LPF = floatArrayOf(
        -3.756881424e-06f, -5.718889046e-05f, -1.705733430e-05f, 1.764214386e-04f, 1.332759093e-04f,
        -3.570528596e-04f, -4.512175431e-04f, 5.257295043e-04f, 1.088897475e-03f, -5.050464571e-04f,
        -2.119527384e-03f, 3.056601914e-18f, 3.490963222e-03f, 1.375193627e-03f, -4.939515403e-03f,
        -4.021582126e-03f, 5.922982807e-03f, 8.240002855e-03f, -5.591259281e-03f, -1.410311132e-02f,
        2.785319358e-03f, 2.135514577e-02f, 4.010690450e-03f, -2.937983280e-02f, -1.702013230e-02f,
        3.726182947e-02f, 4.081780483e-02f, -4.394016848e-02f, -9.127860207e-02f, 4.842185239e-02f,
        3.131748688e-01f, 4.500081465e-01f, 3.131748688e-01f, 4.842185239e-02f, -9.127860207e-02f,
        -4.394016848e-02f, 4.081780483e-02f, 3.726182947e-02f, -1.702013230e-02f, -2.937983280e-02f,
        4.010690450e-03f, 2.135514577e-02f, 2.785319358e-03f, -1.410311132e-02f, -5.591259281e-03f,
        8.240002855e-03f, 5.922982807e-03f, -4.021582126e-03f, -4.939515403e-03f, 1.375193627e-03f,
        3.490963222e-03f, 3.056601914e-18f, -2.119527384e-03f, -5.050464571e-04f, 1.088897475e-03f,
        5.257295043e-04f, -4.512175431e-04f, -3.570528596e-04f, 1.332759093e-04f, 1.764214386e-04f,
        -1.705733430e-05f, -5.718889046e-05f, -3.756881424e-06f,
    )

    private class SparseCqtFilter(
        val firstBin: Int,
        val re: FloatArray,
        val im: FloatArray,
        val topLength: Double,
    )

    private val bitRev = IntArray(N_FFT)
    private val cosTable = DoubleArray(HALF_FFT)
    private val sinTable = DoubleArray(HALF_FFT)
    private val topOctaveFilters: Array<SparseCqtFilter>

    init {
        val bits = Integer.numberOfTrailingZeros(N_FFT)
        for (i in 0 until N_FFT) {
            bitRev[i] = Integer.reverse(i) ushr (32 - bits)
        }
        for (i in 0 until HALF_FFT) {
            val angle = -2.0 * PI * i / N_FFT
            cosTable[i] = cos(angle)
            sinTable[i] = sin(angle)
        }
        topOctaveFilters = buildTopOctaveFilters()
    }

    data class KeyPrediction(
        val pitchClass: Int,
        val isMinor: Boolean,
        val confidence: Float,
        val runnerUpConfidence: Float,
        val camelot: String?,
        val probabilities: FloatArray,
    )

    fun spans(startSec: Double, endSec: Double, k: Int = MIDDLE_EXCERPTS): List<Pair<Double, Double>> {
        val length = endSec - startSec
        if (length <= 0.0) return emptyList()
        if (length <= 2.0 * EXCERPT_S) {
            return listOf(startSec to endSec)
        }
        val raw = ArrayList<Pair<Double, Double>>(2 + k)
        raw.add(startSec to (startSec + EXCERPT_S))
        raw.add((endSec - EXCERPT_S) to endSec)
        for (i in 1..k) {
            val centre = startSec + EXCERPT_S + (length - 2.0 * EXCERPT_S) * i / (k + 1).toDouble()
            val a = max(startSec, centre - EXCERPT_S / 2.0)
            val b = min(endSec, centre + EXCERPT_S / 2.0)
            raw.add(a to b)
        }
        raw.sortWith(compareBy<Pair<Double, Double>> { it.first }.thenBy { it.second })
        val merged = ArrayList<Pair<Double, Double>>(raw.size)
        for ((a, b) in raw) {
            if (merged.isNotEmpty() && a <= merged.last().second) {
                val prev = merged.last()
                merged[merged.lastIndex] = prev.first to max(b, prev.second)
            } else {
                merged.add(a to b)
            }
        }
        return merged
    }

    fun extractExcerpts(samples: FloatArray, sampleRate: Int): List<FloatArray> {
        if (samples.isEmpty() || sampleRate <= 0) return emptyList()
        val n = samples.size
        val step = (STEP_S * sampleRate).coerceAtLeast(1)
        var startSec: Double? = null
        var endSec = n.toDouble() / sampleRate.toDouble()

        var a = 0
        while (a < n) {
            val limit = min(n, a + step)
            var found = -1
            for (i in a until limit) {
                if (abs(samples[i]) > SILENCE_THRESHOLD) {
                    found = i
                    break
                }
            }
            if (found >= 0) {
                startSec = found.toDouble() / sampleRate.toDouble()
                break
            }
            a += step
        }

        val resolvedStart: Double
        if (startSec == null) {
            resolvedStart = 0.0
            endSec = n.toDouble() / sampleRate.toDouble()
        } else {
            resolvedStart = startSec
            var b = n
            while (b > 0) {
                val lo = max(0, b - step)
                var found = -1
                for (i in (b - 1) downTo lo) {
                    if (abs(samples[i]) > SILENCE_THRESHOLD) {
                        found = i
                        break
                    }
                }
                if (found >= 0) {
                    endSec = (found + 1).toDouble() / sampleRate.toDouble()
                    break
                }
                b = lo
            }
        }

        val intervals = spans(resolvedStart, endSec)
        val out = ArrayList<FloatArray>(intervals.size)
        for ((s0, s1) in intervals) {
            val i0 = (s0 * sampleRate).roundToInt().coerceIn(0, n)
            val i1 = (s1 * sampleRate).roundToInt().coerceIn(i0, n)
            if (i1 > i0) {
                out.add(samples.copyOfRange(i0, i1))
            }
        }
        return out
    }

    fun computeCqtLog1p(pcm22050: FloatArray): Pair<FloatArray, Int> {
        if (pcm22050.isEmpty()) return FloatArray(0) to 0
        val nFrames = 1 + pcm22050.size / HOP
        val out = FloatArray(N_BINS * nFrames)

        var myY = pcm22050
        var myHop = HOP
        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)

        for (octIdx in 0 until N_OCTAVES) {
            val binBase = (N_OCTAVES - 1 - octIdx) * BPO
            val octFactor = (1 shl octIdx).toDouble()
            val yLen = myY.size
            val tOct = min(nFrames, 1 + yLen / myHop)

            for (m in 0 until tOct) {
                val center = m * myHop
                val start = center - HALF_FFT
                for (k in 0 until N_FFT) {
                    val idx = start + k
                    re[k] = if (idx in 0 until yLen) myY[idx].toDouble() else 0.0
                    im[k] = 0.0
                }
                fftRadix2(re, im)

                for (j in 0 until BPO) {
                    val flt = topOctaveFilters[j]
                    val fRe = flt.re
                    val fIm = flt.im
                    val b0 = flt.firstBin
                    var accRe = 0.0
                    var accIm = 0.0
                    for (u in fRe.indices) {
                        val bin = b0 + u
                        val xr = re[bin]
                        val xi = im[bin]
                        val wr = fRe[u].toDouble()
                        val wi = fIm[u].toDouble()
                        accRe += wr * xr - wi * xi
                        accIm += wr * xi + wi * xr
                    }
                    val mag = hypot(accRe, accIm) * sqrt(octFactor / flt.topLength)
                    out[(binBase + j) * nFrames + m] = ln1p(mag).toFloat()
                }
            }

            if (octIdx < N_OCTAVES - 1) {
                myY = decimateBy2(myY)
                myHop /= 2
            }
        }

        return out to nFrames
    }

    fun concatFrames(blocks: List<Pair<FloatArray, Int>>): Pair<FloatArray, Int> {
        var totalT = 0
        for ((arr, t) in blocks) {
            if (t > 0 && arr.size >= N_BINS * t) totalT += t
        }
        if (totalT <= 0) return FloatArray(0) to 0
        val out = FloatArray(N_BINS * totalT)
        var tOff = 0
        for ((arr, t) in blocks) {
            if (t <= 0 || arr.size < N_BINS * t) continue
            for (b in 0 until N_BINS) {
                System.arraycopy(arr, b * t, out, b * totalT + tOff, t)
            }
            tOff += t
        }
        return out to totalT
    }

    fun decodeKey24(logits: FloatArray, temperature: Float = TEMPERATURE): KeyPrediction? {
        if (logits.size < 24 || temperature <= 0f) return null
        var maxScaled = Double.NEGATIVE_INFINITY
        val scaled = DoubleArray(24)
        for (i in 0 until 24) {
            val v = logits[i]
            if (!v.isFinite()) return null
            val s = v.toDouble() / temperature.toDouble()
            scaled[i] = s
            if (s > maxScaled) maxScaled = s
        }
        var sumExp = 0.0
        val exps = DoubleArray(24)
        for (i in 0 until 24) {
            val e = exp(scaled[i] - maxScaled)
            exps[i] = e
            sumExp += e
        }
        if (sumExp <= 0.0 || !sumExp.isFinite()) return null
        val probs = FloatArray(24) { (exps[it] / sumExp).toFloat() }

        var bestIdx = 0
        var bestProb = -1f
        var secondProb = -1f
        for (i in 0 until 24) {
            val p = probs[i]
            if (p > bestProb) {
                secondProb = bestProb
                bestProb = p
                bestIdx = i
            } else if (p > secondProb) {
                secondProb = p
            }
        }
        val isMinor = bestIdx >= 12
        val pitchClass = bestIdx % 12
        val camelot = CamelotKey.fromPitchClass(pitchClass, isMinor)?.code
        return KeyPrediction(
            pitchClass = pitchClass,
            isMinor = isMinor,
            confidence = bestProb,
            runnerUpConfidence = secondProb.coerceAtLeast(0f),
            camelot = camelot,
            probabilities = probs,
        )
    }

    private fun decimateBy2(src: FloatArray): FloatArray {
        val n = src.size
        if (n <= 1) return FloatArray(0)
        val outLen = (n + 1) / 2
        val out = FloatArray(outLen)
        val halfTaps = HALF_BAND_LPF.size / 2
        val taps = HALF_BAND_LPF
        val tapLen = taps.size
        for (o in 0 until outLen) {
            val center = o shl 1
            var acc = 0.0
            val kMin = max(0, halfTaps - center)
            val kMax = min(tapLen - 1, n - 1 + halfTaps - center)
            for (k in kMin..kMax) {
                acc += src[center + k - halfTaps] * taps[k]
            }
            out[o] = acc.toFloat()
        }
        return out
    }

    private fun buildTopOctaveFilters(): Array<SparseCqtFilter> {
        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)
        val topBaseFreq = FMIN * (1 shl (N_OCTAVES - 1))

        return Array(BPO) { j ->
            val fk = topBaseFreq * 2.0.pow(j.toDouble() / BPO.toDouble())
            val lenExact = qFactor * SR.toDouble() / fk
            val halfLo = floor(-lenExact / 2.0).toInt()
            val halfHi = ceil(lenExact / 2.0).toInt()
            val nW = (halfHi - halfLo).coerceAtLeast(1)

            val wRe = DoubleArray(nW)
            val wIm = DoubleArray(nW)
            var l1Norm = 0.0
            for (idx in 0 until nW) {
                val t = (halfLo + idx).toDouble()
                val win = 0.5 - 0.5 * cos(2.0 * PI * idx.toDouble() / nW.toDouble())
                val phase = 2.0 * PI * fk * t / SR.toDouble()
                val r = win * cos(phase)
                val imv = win * sin(phase)
                wRe[idx] = r
                wIm[idx] = imv
                l1Norm += hypot(r, imv)
            }

            re.fill(0.0)
            im.fill(0.0)
            val padLeft = ((N_FFT - nW) / 2).coerceAtLeast(0)
            val invL1 = if (l1Norm > 0.0) 1.0 / l1Norm else 0.0
            for (idx in 0 until nW) {
                val dst = padLeft + idx
                if (dst in 0 until N_FFT) {
                    re[dst] = wRe[idx] * invL1
                    im[dst] = wIm[idx] * invL1
                }
            }

            fftRadix2(re, im)

            val scale = lenExact / N_FFT.toDouble()
            var peakMag = 0.0
            for (b in 0 until N_RFFT_BINS) {
                re[b] *= scale
                im[b] *= scale
                val m = hypot(re[b], im[b])
                if (m > peakMag) peakMag = m
            }

            val thresh = peakMag * 1e-4
            var first = N_RFFT_BINS - 1
            var last = 0
            for (b in 0 until N_RFFT_BINS) {
                if (hypot(re[b], im[b]) >= thresh) {
                    if (b < first) first = b
                    if (b > last) last = b
                }
            }
            if (last < first) {
                first = 0
                last = 0
            }
            val count = last - first + 1
            SparseCqtFilter(
                firstBin = first,
                re = FloatArray(count) { re[first + it].toFloat() },
                im = FloatArray(count) { im[first + it].toFloat() },
                topLength = lenExact,
            )
        }
    }

    private fun fftRadix2(re: DoubleArray, im: DoubleArray) {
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
