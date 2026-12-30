package com.alananasss.kittytune.audio.automix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

object OnnxStemSeparator {

    private const val TAG = "OnnxStemSeparator"
    const val TARGET_SR = 44_100
    const val SEGMENT_SAMPLES = 485_100
    const val MAX_DUAL_SEGMENT_SAMPLES = 750_000
    internal const val N_FFT = 4096
    internal const val HOP = 1024
    internal const val PAD = N_FFT / 2
    internal const val BINS = N_FFT / 2 + 1
    internal const val FRAMES = 476
    internal const val PADDED_LEN = (FRAMES - 1) * HOP + N_FFT
    internal const val INV_SQRT_N = 1f / 64f

    data class TransitionEnvelopes(
        val vocal: VocalActivityAnalyzer.VocalSegment,
        val bass: BassSwapAnalyzer.BassSegment,
        val elapsedMs: Long,
    )

    enum class StemMode { VOCAL, MELODY }

    data class SeparatedStem(
        val mode: StemMode,
        val stemInterleaved: FloatArray,
        val sampleRate: Int,
        val frames: Int,
        val stemShare: Float,
        val vocalShare: Float,
        val melodyShare: Float,
        val rhythmShare: Float,
        val elapsedMs: Long,
    )

    private val hannWindow: FloatArray by lazy { AudioFft.hannWindow(N_FFT) }

    private val inferenceThreads: Int by lazy {
        (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
    }

    @Volatile private var session: OrtSession? = null
    @Volatile private var disabledByFatalError: Boolean = false

    private val _diagnosticFlow = MutableStateFlow("idle")
    val diagnosticFlow: StateFlow<String> = _diagnosticFlow.asStateFlow()
    val lastDiagnostic: String get() = _diagnosticFlow.value

    private fun setDiag(msg: String) {
        _diagnosticFlow.value = msg
    }

    private fun getOrOpenSessionLocked(): OrtSession? {
        if (disabledByFatalError) return null
        session?.let { return it }
        if (!AutomixModels.isModelPresent(AutomixModels.STEMS)) return null
        return runCatching {
            val path = File(AutomixModels.path(AutomixModels.STEMS)).absolutePath
            runCatching { open(path, OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                .recoverCatching { open(path, OrtSession.SessionOptions.OptLevel.BASIC_OPT) }
                .getOrThrow()
                .also { session = it }
        }.onFailure { t ->
            setDiag("open ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "SCNet ONNX session unavailable ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    private fun open(path: String, level: OrtSession.SessionOptions.OptLevel): OrtSession {
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(inferenceThreads)
            options.setInterOpNumThreads(1)
            options.setOptimizationLevel(level)
            options.setCPUArenaAllocator(false)
            options.setMemoryPatternOptimization(false)
            runCatching { options.addConfigEntry("session.intra_op.allow_spinning", "0") }
            OrtEnvironment.getEnvironment().createSession(path, options)
        }
    }

    fun release() {
        synchronized(AutomixModels.onnxLock) {
            runCatching { session?.close() }
            session = null
        }
    }

    internal fun reflectPad(src: FloatArray): FloatArray {
        val dst = FloatArray(PADDED_LEN)
        val n = src.size
        if (n == 0) return dst
        val last = n - 1
        for (i in 0 until PAD) {
            val srcIdx = (PAD - i).coerceIn(0, last)
            dst[i] = src[srcIdx]
        }
        System.arraycopy(src, 0, dst, PAD, n)
        val rightStart = PAD + n
        for (i in rightStart until PADDED_LEN) {
            val d = i - rightStart + 1
            dst[i] = if (d <= last) src[last - d] else 0f
        }
        return dst
    }

    internal fun computeComplexStft(
        padded: FloatArray,
        re: FloatArray,
        im: FloatArray,
        dst: FloatArray,
        rePlaneOff: Int,
        imPlaneOff: Int,
    ) {
        for (t in 0 until FRAMES) {
            val off = t * HOP
            System.arraycopy(padded, off, re, 0, N_FFT)
            im.fill(0f)
            AudioFft.transform(re, im)
            for (b in 0 until BINS) {
                val idx = b * FRAMES + t
                dst[rePlaneOff + idx] = re[b] * INV_SQRT_N
                dst[imPlaneOff + idx] = im[b] * INV_SQRT_N
            }
        }
    }

    fun extractTransitionEnvelopes(
        mono: FloatArray,
        sampleRate: Int,
        windowStartMs: Long,
        alignToEnd: Boolean,
    ): TransitionEnvelopes? {
        if (disabledByFatalError || mono.isEmpty() || sampleRate <= 0) return null
        if (!AutomixModels.isModelPresent(AutomixModels.STEMS)) {
            setDiag("model missing")
            return null
        }
        return runCatching {
            val t0 = SystemClock.elapsedRealtime()
            val maxInSamples = ((SEGMENT_SAMPLES.toDouble() * sampleRate) / TARGET_SR).toInt()
                .coerceAtLeast(1)
            val sliceStartSample = if (alignToEnd && mono.size > maxInSamples) {
                mono.size - maxInSamples
            } else {
                0
            }
            val sliceLen = minOf(mono.size - sliceStartSample, maxInSamples)
            if (sliceLen < sampleRate) return null
            val segStartMs = windowStartMs + (sliceStartSample * 1000L / sampleRate)
            val slice = if (sliceStartSample == 0 && sliceLen == mono.size) {
                mono
            } else {
                mono.copyOfRange(sliceStartSample, sliceStartSample + sliceLen)
            }

            val m44 = if (abs(sampleRate - TARGET_SR) <= 50) slice
            else AutomixNative.resample(slice, sampleRate.toDouble(), TARGET_SR.toDouble())
                ?: OnnxKeyTracker.linearResample(slice, sampleRate, TARGET_SR)
            val segLen = minOf(m44.size, SEGMENT_SAMPLES)
            if (segLen < N_FFT) return null

            var sum = 0.0
            for (i in 0 until segLen) sum += m44[i]
            val mean = (sum / segLen).toFloat()
            var varSum = 0.0
            for (i in 0 until segLen) {
                val d = m44[i] - mean
                varSum += d * d
            }
            val std = sqrt(varSum / segLen).toFloat().coerceAtLeast(1e-5f)
            val invStd = 1f / std
            val norm = FloatArray(segLen) { (m44[it] - mean) * invStd }
            val padded = reflectPad(norm)

            val planeSize = BINS * FRAMES
            val mixSpec = FloatArray(4 * planeSize)
            val re = FloatArray(N_FFT)
            val im = FloatArray(N_FFT)
            computeComplexStft(padded, re, im, mixSpec, 0, planeSize)
            System.arraycopy(mixSpec, 0, mixSpec, 2 * planeSize, 2 * planeSize)

            val validFrames = ((segLen + HOP - 1) / HOP).coerceIn(1, FRAMES)
            val frameVocRms = FloatArray(validFrames)
            val frameInstrRms = FloatArray(validFrames)
            val frameBassRms = FloatArray(validFrames)

            val drumsReOff = 0
            val drumsImOff = planeSize
            val bassReOff = 4 * planeSize
            val bassImOff = 5 * planeSize
            val otherReOff = 8 * planeSize
            val otherImOff = 9 * planeSize
            val vocReOff = 12 * planeSize
            val vocImOff = 13 * planeSize

            val vocBinStart = 16
            val vocBinEnd = 420.coerceAtMost(BINS - 1)
            val bassBinStart = 2
            val bassBinEnd = 26.coerceAtMost(BINS - 1)

            val inferred = synchronized(AutomixModels.onnxLock) {
                val sess = getOrOpenSessionLocked() ?: return null
                val env = OrtEnvironment.getEnvironment()
                val inputName = sess.inputNames.firstOrNull() ?: "mix_spec"
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(mixSpec),
                    longArrayOf(1L, 4L, BINS.toLong(), FRAMES.toLong()),
                ).use { tensor ->
                    sess.run(mapOf(inputName to tensor)).use { outputs ->
                        val raw = (outputs.get(0) as? OnnxTensor)?.let(OnnxTensorIo::floatsOf)
                            ?: return null
                        if (raw.size < 16 * planeSize) return null
                        for (t in 0 until validFrames) {
                            var vocE = 0.0
                            var instrMidE = 0.0
                            var bassE = 0.0
                            for (b in bassBinStart..bassBinEnd) {
                                val idx = b * FRAMES + t
                                val br = raw[bassReOff + idx]; val bi = raw[bassImOff + idx]
                                val dr = raw[drumsReOff + idx]; val di = raw[drumsImOff + idx]
                                bassE += (br * br + bi * bi) + 0.45 * (dr * dr + di * di)
                            }
                            for (b in vocBinStart..vocBinEnd) {
                                val idx = b * FRAMES + t
                                val vr = raw[vocReOff + idx]; val vi = raw[vocImOff + idx]
                                val or = raw[otherReOff + idx]; val oi = raw[otherImOff + idx]
                                val dr = raw[drumsReOff + idx]; val di = raw[drumsImOff + idx]
                                val br = raw[bassReOff + idx]; val bi = raw[bassImOff + idx]
                                vocE += (vr * vr + vi * vi)
                                instrMidE += (or * or + oi * oi) + (dr * dr + di * di) + (br * br + bi * bi)
                            }
                            frameVocRms[t] = sqrt(vocE).toFloat() * std
                            frameInstrRms[t] = sqrt(instrMidE).toFloat() * std
                            frameBassRms[t] = sqrt(bassE).toFloat() * std
                        }
                        true
                    }
                }
            }
            if (!inferred) return null

            val durMs = segLen * 1000L / TARGET_SR
            val frameMs = HOP * 1000.0 / TARGET_SR

            val vocSteps = (durMs / VOCAL_STEP_MS).toInt().coerceAtLeast(1)
            val vocCurve = FloatArray(vocSteps)
            val vocNoiseFloor = std * 0.03f
            for (s in 0 until vocSteps) {
                val f0 = ((s * VOCAL_STEP_MS) / frameMs).toInt().coerceIn(0, validFrames - 1)
                val f1 = (((s + 1) * VOCAL_STEP_MS) / frameMs).toInt().coerceIn(f0 + 1, validFrames)
                var vSum = 0f
                var iSum = 0f
                for (f in f0 until f1) {
                    vSum += frameVocRms[f]
                    iSum += frameInstrRms[f]
                }
                val cnt = (f1 - f0).coerceAtLeast(1)
                val vMean = vSum / cnt
                val iMean = iSum / cnt
                val rawShare = if (vMean < vocNoiseFloor) {
                    0f
                } else {
                    val ratio = vMean / (vMean + iMean + 1e-6f)
                    (ratio * 1.45f).coerceIn(0f, 1f)
                }
                vocCurve[s] = rawShare
            }

            val bassSteps = (durMs / BASS_STEP_MS).toInt().coerceAtLeast(1)
            val bassCurve = FloatArray(bassSteps)
            for (s in 0 until bassSteps) {
                val f0 = ((s * BASS_STEP_MS) / frameMs).toInt().coerceIn(0, validFrames - 1)
                val f1 = (((s + 1) * BASS_STEP_MS) / frameMs).toInt().coerceIn(f0 + 1, validFrames)
                var bSum = 0f
                for (f in f0 until f1) bSum += frameBassRms[f]
                bassCurve[s] = bSum / (f1 - f0).coerceAtLeast(1)
            }

            val elapsed = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(0L)
            setDiag("ok ${segLen / TARGET_SR}s 4-stem (${elapsed}ms)")
            TransitionEnvelopes(
                vocal = VocalActivityAnalyzer.VocalSegment(segStartMs, vocCurve),
                bass = BassSwapAnalyzer.BassSegment(segStartMs, bassCurve),
                elapsedMs = elapsed,
            )
        }.onFailure { t ->
            setDiag("run ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "SCNet envelope extraction failed ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    fun refineVocalSegment(
        base: VocalActivityAnalyzer.VocalSegment,
        stemVocal: VocalActivityAnalyzer.VocalSegment,
    ): VocalActivityAnalyzer.VocalSegment {
        if (base.values.isEmpty() || stemVocal.values.isEmpty()) return base
        val out = base.values.copyOf()
        for (i in out.indices) {
            val tMs = base.startMs + i * VOCAL_STEP_MS
            val stemIdx = ((tMs - stemVocal.startMs) / VOCAL_STEP_MS).toInt()
            if (stemIdx in stemVocal.values.indices) {
                val sv = stemVocal.values[stemIdx].coerceIn(0f, 1f)
                val bv = out[i].coerceIn(0f, 1f)
                out[i] = if (sv < 0.14f) {
                    (sv * 0.75f + bv * 0.25f).coerceIn(0f, 1f)
                } else {
                    (sv * 0.55f + bv * 0.45f).coerceIn(0f, 1f)
                }
            }
        }
        return VocalActivityAnalyzer.VocalSegment(base.startMs, out)
    }

    fun refineBassSegment(
        base: BassSwapAnalyzer.BassSegment,
        stemBass: BassSwapAnalyzer.BassSegment,
    ): BassSwapAnalyzer.BassSegment {
        if (base.values.isEmpty() || stemBass.values.isEmpty()) return base
        var baseSum = 0.0
        var stemSum = 0.0
        var overlapCount = 0
        for (i in base.values.indices) {
            val tMs = base.startMs + i * BASS_STEP_MS
            val sIdx = ((tMs - stemBass.startMs) / BASS_STEP_MS).toInt()
            if (sIdx in stemBass.values.indices) {
                baseSum += base.values[i]
                stemSum += stemBass.values[sIdx]
                overlapCount++
            }
        }
        if (overlapCount == 0 || stemSum < 1e-6) return base
        val scale = (baseSum / stemSum).toFloat().coerceIn(0.05f, 20f)
        val out = base.values.copyOf()
        for (i in out.indices) {
            val tMs = base.startMs + i * BASS_STEP_MS
            val sIdx = ((tMs - stemBass.startMs) / BASS_STEP_MS).toInt()
            if (sIdx in stemBass.values.indices) {
                out[i] = (stemBass.values[sIdx] * scale * 0.60f + out[i] * 0.40f).coerceAtLeast(0f)
            }
        }
        return BassSwapAnalyzer.BassSegment(base.startMs, out)
    }

    private fun applyWienerMaskHannIstft(
        padded: FloatArray,
        mask: FloatArray,
        win: FloatArray,
        re: FloatArray,
        im: FloatArray,
        segLen: Int,
        activeFrames: Int,
        scale: Float,
    ): FloatArray {
        val outPadded = FloatArray(PADDED_LEN)
        val winNorm = FloatArray(PADDED_LEN)
        val frameCount = activeFrames.coerceIn(1, FRAMES)
        for (t in 0 until frameCount) {
            val off = t * HOP
            for (i in 0 until N_FFT) {
                re[i] = padded[off + i] * win[i]
                im[i] = 0f
            }
            AudioFft.transform(re, im)

            for (b in 0 until BINS) {
                val m = mask[b * FRAMES + t]
                re[b] = re[b] * INV_SQRT_N * m
                im[b] = -im[b] * INV_SQRT_N * m
            }
            im[0] = 0f
            im[N_FFT / 2] = 0f
            for (b in 1 until N_FFT / 2) {
                re[N_FFT - b] = re[b]
                im[N_FFT - b] = -im[b]
            }

            AudioFft.transform(re, im)
            for (i in 0 until N_FFT) {
                val w = win[i]
                outPadded[off + i] += re[i] * INV_SQRT_N * w
                winNorm[off + i] += w * w
            }
        }
        val out = FloatArray(segLen)
        for (i in 0 until segLen) {
            val pIdx = PAD + i
            val n = winNorm[pIdx]
            val v = if (n > 1e-6f) (outPadded[pIdx] / n) * scale else 0f
            out[i] = if (v.isFinite()) v.coerceIn(-1.0f, 1.0f) else 0f
        }
        return out
    }

    private class SingleWindowStem(
        val mode: StemMode,
        val stemL: FloatArray,
        val stemR: FloatArray,
        val vocalShare: Float,
        val melodyShare: Float,
        val rhythmShare: Float,
    )

    private fun separateSingleWindow44k(
        l44: FloatArray,
        r44: FloatArray,
        offset: Int,
        segLen: Int,
        mean: Float,
        std: Float,
        allowVocal: Boolean,
        forcedMode: StemMode?,
        re: FloatArray,
        im: FloatArray,
        shouldCancel: () -> Boolean,
    ): SingleWindowStem? {
        val invStd = 1f / std
        val normL = FloatArray(segLen) { (l44[offset + it] - mean) * invStd }
        val normR = FloatArray(segLen) { (r44[offset + it] - mean) * invStd }
        val padL = reflectPad(normL)
        val padR = reflectPad(normR)

        val planeSize = BINS * FRAMES
        val validFrames = ((segLen + HOP - 1) / HOP).coerceIn(1, FRAMES)
        val activeFrames = (validFrames + 3).coerceIn(1, FRAMES)
        val rawMask = FloatArray(planeSize)
        var vocalShare = 0f
        var melodyShare = 0f
        var rhythmShare = 0f
        val chosenMode: StemMode = run {
            val scnetOut: FloatArray = run {
                val mixSpec = FloatArray(4 * planeSize)
                computeComplexStft(padL, re, im, mixSpec, 0, planeSize)
                if (shouldCancel()) return null
                computeComplexStft(padR, re, im, mixSpec, 2 * planeSize, 3 * planeSize)
                if (shouldCancel()) return null
                synchronized(AutomixModels.onnxLock) {
                    if (shouldCancel()) return null
                    val sess = getOrOpenSessionLocked() ?: return null
                    val env = OrtEnvironment.getEnvironment()
                    val inputName = sess.inputNames.firstOrNull() ?: "mix_spec"
                    OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(mixSpec),
                        longArrayOf(1L, 4L, BINS.toLong(), FRAMES.toLong()),
                    ).use { tensor ->
                        sess.run(mapOf(inputName to tensor)).use { outputs ->
                            (outputs.get(0) as? OnnxTensor)?.let(OnnxTensorIo::floatsOf)
                        }
                    }
                } ?: return null
            }
            if (shouldCancel() || scnetOut.size < 16 * planeSize) return null

            val dLRe = 0; val dLIm = planeSize; val dRRe = 2 * planeSize; val dRIm = 3 * planeSize
            val bLRe = 4 * planeSize; val bLIm = 5 * planeSize; val bRRe = 6 * planeSize; val bRIm = 7 * planeSize
            val oLRe = 8 * planeSize; val oLIm = 9 * planeSize; val oRRe = 10 * planeSize; val oRIm = 11 * planeSize
            val vLRe = 12 * planeSize; val vLIm = 13 * planeSize; val vRRe = 14 * planeSize; val vRIm = 15 * planeSize

            var totalStemE = 0.0
            var vocalE = 0.0
            var melodyE = 0.0
            var rhythmE = 0.0
            for (t in 0 until validFrames) {
                for (b in 2 until BINS) {
                    val idx = b * FRAMES + t
                    val de = (scnetOut[dLRe + idx] * scnetOut[dLRe + idx] + scnetOut[dLIm + idx] * scnetOut[dLIm + idx] +
                        scnetOut[dRRe + idx] * scnetOut[dRRe + idx] + scnetOut[dRIm + idx] * scnetOut[dRIm + idx]).toDouble()
                    val be = (scnetOut[bLRe + idx] * scnetOut[bLRe + idx] + scnetOut[bLIm + idx] * scnetOut[bLIm + idx] +
                        scnetOut[bRRe + idx] * scnetOut[bRRe + idx] + scnetOut[bRIm + idx] * scnetOut[bRIm + idx]).toDouble()
                    val oe = (scnetOut[oLRe + idx] * scnetOut[oLRe + idx] + scnetOut[oLIm + idx] * scnetOut[oLIm + idx] +
                        scnetOut[oRRe + idx] * scnetOut[oRRe + idx] + scnetOut[oRIm + idx] * scnetOut[oRIm + idx]).toDouble()
                    val ve = (scnetOut[vLRe + idx] * scnetOut[vLRe + idx] + scnetOut[vLIm + idx] * scnetOut[vLIm + idx] +
                        scnetOut[vRRe + idx] * scnetOut[vRRe + idx] + scnetOut[vRIm + idx] * scnetOut[vRIm + idx]).toDouble()
                    val sumE = de + be + oe + ve
                    totalStemE += sumE
                    rhythmE += de + be
                    melodyE += oe
                    vocalE += ve
                }
            }
            if (totalStemE < 1e-8) return null
            vocalShare = sqrt(vocalE / totalStemE).toFloat().coerceIn(0f, 1f)
            melodyShare = sqrt(melodyE / totalStemE).toFloat().coerceIn(0f, 1f)
            rhythmShare = sqrt(rhythmE / totalStemE).toFloat().coerceIn(0f, 1f)

            val mode = forcedMode ?: when {
                allowVocal && vocalShare >= 0.25f && rhythmShare >= 0.20f -> StemMode.VOCAL
                melodyShare >= 0.28f && rhythmShare >= 0.28f && (allowVocal || vocalShare < 0.22f) -> StemMode.MELODY
                else -> {
                    setDiag(
                        "skip no-fit allowVoc=$allowVocal voc=${"%.2f".format(vocalShare)} " +
                            "mel=${"%.2f".format(melodyShare)} rhy=${"%.2f".format(rhythmShare)}",
                    )
                    return null
                }
            }

            val loCutHz = if (mode == StemMode.VOCAL) 160.0 else 180.0
            val binHz = TARGET_SR.toDouble() / N_FFT.toDouble()
            for (b in 0 until BINS) {
                val hz = b * binHz
                val loGain = if (hz < loCutHz) {
                    val u = (hz / loCutHz).toFloat()
                    0.04f + 0.96f * (u * u * (3f - 2f * u))
                } else 1f
                val hiGain = when {
                    hz <= 7_000.0 -> 1f
                    hz < 11_500.0 -> {
                        val u = ((hz - 7_000.0) / 4_500.0).toFloat()
                        1f - 0.70f * (u * u * (3f - 2f * u))
                    }
                    hz < 15_500.0 -> {
                        val u = ((hz - 11_500.0) / 4_000.0).toFloat()
                        0.30f - 0.22f * (u * u * (3f - 2f * u))
                    }
                    else -> 0.08f
                }
                val binScale = loGain * hiGain
                val rowOff = b * FRAMES
                for (t in 0 until activeFrames) {
                    val idx = rowOff + t
                    val de = (scnetOut[dLRe + idx] * scnetOut[dLRe + idx] + scnetOut[dLIm + idx] * scnetOut[dLIm + idx] +
                        scnetOut[dRRe + idx] * scnetOut[dRRe + idx] + scnetOut[dRIm + idx] * scnetOut[dRIm + idx]).toDouble()
                    val be = (scnetOut[bLRe + idx] * scnetOut[bLRe + idx] + scnetOut[bLIm + idx] * scnetOut[bLIm + idx] +
                        scnetOut[bRRe + idx] * scnetOut[bRRe + idx] + scnetOut[bRIm + idx] * scnetOut[bRIm + idx]).toDouble()
                    val oe = (scnetOut[oLRe + idx] * scnetOut[oLRe + idx] + scnetOut[oLIm + idx] * scnetOut[oLIm + idx] +
                        scnetOut[oRRe + idx] * scnetOut[oRRe + idx] + scnetOut[oRIm + idx] * scnetOut[oRIm + idx]).toDouble()
                    val ve = (scnetOut[vLRe + idx] * scnetOut[vLRe + idx] + scnetOut[vLIm + idx] * scnetOut[vLIm + idx] +
                        scnetOut[vRRe + idx] * scnetOut[vRRe + idx] + scnetOut[vRIm + idx] * scnetOut[vRIm + idx]).toDouble()
                    val pd = (de + 1e-12).pow(0.625)
                    val pb = (be + 1e-12).pow(0.625)
                    val po = (oe + 1e-12).pow(0.625)
                    val pv = (ve + 1e-12).pow(0.625)
                    val num = if (mode == StemMode.VOCAL) pv else po
                    val ratio = (num / (pd + pb + po + pv + 1e-10)).toFloat().coerceIn(0f, 1f)
                    rawMask[idx] = ratio * binScale
                }
            }
            mode
        }
        if (shouldCancel()) return null

        val freqSmooth = FloatArray(planeSize)
        for (t in 0 until activeFrames) {
            freqSmooth[t] = rawMask[t]
            for (b in 1 until BINS - 1) {
                val idx = b * FRAMES + t
                freqSmooth[idx] = 0.22f * rawMask[idx - FRAMES] +
                    0.56f * rawMask[idx] +
                    0.22f * rawMask[idx + FRAMES]
            }
            freqSmooth[(BINS - 1) * FRAMES + t] = rawMask[(BINS - 1) * FRAMES + t]
        }
        val smoothMask = rawMask
        for (b in 0 until BINS) {
            val rowOff = b * FRAMES
            smoothMask[rowOff] = freqSmooth[rowOff]
            for (t in 1 until activeFrames - 1) {
                smoothMask[rowOff + t] = 0.22f * freqSmooth[rowOff + t - 1] +
                    0.56f * freqSmooth[rowOff + t] +
                    0.22f * freqSmooth[rowOff + t + 1]
            }
            if (activeFrames > 1) {
                smoothMask[rowOff + activeFrames - 1] = freqSmooth[rowOff + activeFrames - 1]
            }
        }

        val win = hannWindow
        val stemL44 = applyWienerMaskHannIstft(padL, smoothMask, win, re, im, segLen, activeFrames, std)
        if (shouldCancel()) return null
        val stemR44 = applyWienerMaskHannIstft(padR, smoothMask, win, re, im, segLen, activeFrames, std)
        if (shouldCancel()) return null
        return SingleWindowStem(chosenMode, stemL44, stemR44, vocalShare, melodyShare, rhythmShare)
    }

    fun separateTransitionStemStereo(
        interleavedStereo: FloatArray,
        sampleRate: Int,
        allowVocal: Boolean = true,
        shouldCancel: () -> Boolean = { false },
    ): SeparatedStem? {
        if (disabledByFatalError || shouldCancel() || interleavedStereo.size < 2 * 4096 || sampleRate < 8000) {
            return null
        }
        if (!AutomixModels.isModelPresent(AutomixModels.STEMS)) {
            setDiag("model missing")
            return null
        }
        return runCatching {
            val t0 = SystemClock.elapsedRealtime()
            val origFrames = interleavedStereo.size / 2
            val srcL = FloatArray(origFrames) { interleavedStereo[it * 2] }
            val srcR = FloatArray(origFrames) { interleavedStereo[it * 2 + 1] }

            val needsResample = abs(sampleRate - TARGET_SR) > 50
            val l44 = if (!needsResample) srcL else {
                AutomixNative.resample(srcL, sampleRate.toDouble(), TARGET_SR.toDouble())
                    ?: OnnxKeyTracker.linearResample(srcL, sampleRate, TARGET_SR)
            }
            val r44 = if (!needsResample) srcR else {
                AutomixNative.resample(srcR, sampleRate.toDouble(), TARGET_SR.toDouble())
                    ?: OnnxKeyTracker.linearResample(srcR, sampleRate, TARGET_SR)
            }
            if (shouldCancel()) return null

            val totalLen = minOf(l44.size, r44.size, MAX_DUAL_SEGMENT_SAMPLES)
            if (totalLen < N_FFT) return null

            var sum = 0.0
            for (i in 0 until totalLen) sum += l44[i] + r44[i]
            val mean = (sum / (totalLen * 2.0)).toFloat()
            var varSum = 0.0
            for (i in 0 until totalLen) {
                val dl = l44[i] - mean
                val dr = r44[i] - mean
                varSum += dl * dl + dr * dr
            }
            val std = sqrt(varSum / (totalLen * 2.0)).toFloat().coerceAtLeast(1e-5f)

            val re = FloatArray(N_FFT)
            val im = FloatArray(N_FFT)

            val stemL44: FloatArray
            val stemR44: FloatArray
            val chosenMode: StemMode
            val vocalShare: Float
            val melodyShare: Float
            val rhythmShare: Float

            if (totalLen <= SEGMENT_SAMPLES) {
                val w1 = separateSingleWindow44k(
                    l44 = l44, r44 = r44, offset = 0, segLen = totalLen,
                    mean = mean, std = std, allowVocal = allowVocal, forcedMode = null,
                    re = re, im = im, shouldCancel = shouldCancel,
                ) ?: return null
                chosenMode = w1.mode
                stemL44 = w1.stemL
                stemR44 = w1.stemR
                vocalShare = w1.vocalShare
                melodyShare = w1.melodyShare
                rhythmShare = w1.rhythmShare
            } else {
                val w1 = separateSingleWindow44k(
                    l44 = l44, r44 = r44, offset = 0, segLen = SEGMENT_SAMPLES,
                    mean = mean, std = std, allowVocal = allowVocal, forcedMode = null,
                    re = re, im = im, shouldCancel = shouldCancel,
                ) ?: return null
                if (shouldCancel()) return null

                val win2Start = (totalLen - SEGMENT_SAMPLES).coerceAtLeast(0)
                val win2Len = totalLen - win2Start
                val w2 = separateSingleWindow44k(
                    l44 = l44, r44 = r44, offset = win2Start, segLen = win2Len,
                    mean = mean, std = std, allowVocal = allowVocal, forcedMode = w1.mode,
                    re = re, im = im, shouldCancel = shouldCancel,
                ) ?: return null
                if (shouldCancel()) return null

                chosenMode = w1.mode
                vocalShare = 0.5f * (w1.vocalShare + w2.vocalShare)
                melodyShare = 0.5f * (w1.melodyShare + w2.melodyShare)
                rhythmShare = 0.5f * (w1.rhythmShare + w2.rhythmShare)

                stemL44 = FloatArray(totalLen)
                stemR44 = FloatArray(totalLen)
                val overlapEnd = SEGMENT_SAMPLES
                val overlapSpan = (overlapEnd - win2Start).coerceAtLeast(1)
                val edgeMargin = minOf(overlapSpan / 5, (TARGET_SR * 0.35).toInt())
                val fadeStart = win2Start + edgeMargin
                val fadeEnd = (overlapEnd - edgeMargin).coerceAtLeast(fadeStart + 1)
                val fadeLen = (fadeEnd - fadeStart).coerceAtLeast(1)

                System.arraycopy(w1.stemL, 0, stemL44, 0, fadeStart)
                System.arraycopy(w1.stemR, 0, stemR44, 0, fadeStart)
                for (i in fadeStart until fadeEnd) {
                    val u = (i - fadeStart).toDouble() / fadeLen.toDouble()
                    val g2 = (0.5 - 0.5 * cos(PI * u)).toFloat()
                    val g1 = 1f - g2
                    val i2 = i - win2Start
                    stemL44[i] = w1.stemL[i] * g1 + w2.stemL[i2] * g2
                    stemR44[i] = w1.stemR[i] * g1 + w2.stemR[i2] * g2
                }
                val tailStart2 = fadeEnd - win2Start
                val tailCount = totalLen - fadeEnd
                if (tailCount > 0) {
                    System.arraycopy(w2.stemL, tailStart2, stemL44, fadeEnd, tailCount)
                    System.arraycopy(w2.stemR, tailStart2, stemR44, fadeEnd, tailCount)
                }
            }

            val stemL = if (!needsResample) stemL44 else {
                AutomixNative.resample(stemL44, TARGET_SR.toDouble(), sampleRate.toDouble())
                    ?: OnnxKeyTracker.linearResample(stemL44, TARGET_SR, sampleRate)
            }
            val stemR = if (!needsResample) stemR44 else {
                AutomixNative.resample(stemR44, TARGET_SR.toDouble(), sampleRate.toDouble())
                    ?: OnnxKeyTracker.linearResample(stemR44, TARGET_SR, sampleRate)
            }

            val outFrames = minOf(origFrames, stemL.size, stemR.size)
            if (outFrames < sampleRate / 2) return null

            val outInterleaved = FloatArray(outFrames * 2)
            var stemSq = 0.0
            var mixSq = 0.0
            for (i in 0 until outFrames) {
                val sl = stemL[i].coerceIn(-0.999f, 0.999f)
                val srSample = stemR[i].coerceIn(-0.999f, 0.999f)
                outInterleaved[i * 2] = sl
                outInterleaved[i * 2 + 1] = srSample
                val sm = 0.5 * (sl + srSample)
                val mm = 0.5 * (srcL[i] + srcR[i])
                stemSq += sm * sm
                mixSq += mm * mm
            }
            val actualShare = if (mixSq > 1e-8) sqrt(stemSq / mixSq).toFloat().coerceIn(0f, 1f) else 0f
            val elapsed = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(0L)
            setDiag("stem-${chosenMode.name.lowercase()} ${outFrames / sampleRate}s (${elapsed}ms, share=${"%.2f".format(actualShare)})")
            SeparatedStem(
                mode = chosenMode,
                stemInterleaved = outInterleaved,
                sampleRate = sampleRate,
                frames = outFrames,
                stemShare = actualShare,
                vocalShare = vocalShare,
                melodyShare = melodyShare,
                rhythmShare = rhythmShare,
                elapsedMs = elapsed,
            )
        }.onFailure { t ->
            setDiag("sep ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "SCNet 4-stem separation failed ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    private const val VOCAL_STEP_MS = 100L
    private const val BASS_STEP_MS = 100L

}
