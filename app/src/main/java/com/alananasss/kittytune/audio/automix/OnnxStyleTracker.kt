package com.alananasss.kittytune.audio.automix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

object OnnxStyleTracker {

    private const val TAG = "OnnxStyleTracker"
    private const val TARGET_SR = 16_000
    private const val N_FFT = 512
    private const val HOP = 256
    private const val N_BINS = N_FFT / 2 + 1
    private const val N_MELS = 96
    private const val PATCH_FRAMES = 128
    private const val MAX_PATCHES = 6
    private const val EMBED_DIM = 1280

    private val inferenceThreads: Int by lazy {
        (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
    }

    private val hannWindow: FloatArray by lazy { AudioFft.hannWindow(N_FFT) }
    private val melFilterbank: Array<FloatArray> by lazy { buildSlaneyMelFilterbank() }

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
        if (!AutomixModels.isModelPresent(AutomixModels.STYLE)) return null
        return runCatching {
            val path = File(AutomixModels.path(AutomixModels.STYLE)).absolutePath
            runCatching { open(path, OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                .recoverCatching { open(path, OrtSession.SessionOptions.OptLevel.BASIC_OPT) }
                .getOrThrow()
                .also { session = it }
        }.onFailure { t ->
            setDiag("open ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Style ONNX session unavailable ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    private fun open(path: String, level: OrtSession.SessionOptions.OptLevel): OrtSession {
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(inferenceThreads)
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

    fun cosineSimilarity(a: FloatArray?, b: FloatArray?): Float? {
        if (a == null || b == null || a.size != b.size || a.isEmpty()) return null
        var dot = 0.0
        for (i in a.indices) dot += a[i].toDouble() * b[i].toDouble()
        return dot.toFloat().coerceIn(0f, 1f)
    }

    fun extractEmbedding(samples: FloatArray, sampleRate: Int): FloatArray? {
        if (disabledByFatalError || samples.isEmpty() || sampleRate <= 0) return null
        if (!AutomixModels.isModelPresent(AutomixModels.STYLE)) {
            setDiag("model missing")
            return null
        }
        return runCatching {
            extractInternal(samples, sampleRate)
        }.onFailure { t ->
            setDiag("run ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Style ONNX inference failed ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    private fun extractInternal(samples: FloatArray, sampleRate: Int): FloatArray? {
        val pcm16k = if (abs(sampleRate - TARGET_SR) <= 50) {
            samples
        } else {
            AutomixNative.resample(samples, sampleRate.toDouble(), TARGET_SR.toDouble())
                ?: OnnxKeyTracker.linearResample(samples, sampleRate, TARGET_SR)
        }
        val totalFrames = (pcm16k.size - N_FFT) / HOP + 1
        if (totalFrames < PATCH_FRAMES) return null

        val maxStart = totalFrames - PATCH_FRAMES
        val patchCount = (totalFrames / PATCH_FRAMES).coerceIn(1, MAX_PATCHES)
        val patchStarts = IntArray(patchCount) { p ->
            if (patchCount == 1) maxStart / 2
            else (p.toLong() * maxStart / (patchCount - 1)).toInt()
        }

        val batchInput = FloatArray(patchCount * PATCH_FRAMES * N_MELS)
        val re = FloatArray(N_FFT)
        val im = FloatArray(N_FFT)
        val power = FloatArray(N_BINS)
        val win = hannWindow
        val fb = melFilterbank

        for (p in 0 until patchCount) {
            val baseFrame = patchStarts[p]
            val patchBase = p * PATCH_FRAMES * N_MELS
            for (f in 0 until PATCH_FRAMES) {
                val sampleOff = (baseFrame + f) * HOP
                for (i in 0 until N_FFT) {
                    re[i] = pcm16k[sampleOff + i] * win[i]
                    im[i] = 0f
                }
                AudioFft.transform(re, im)
                for (b in 0 until N_BINS) {
                    power[b] = re[b] * re[b] + im[b] * im[b]
                }
                val rowOff = patchBase + f * N_MELS
                for (m in 0 until N_MELS) {
                    val weights = fb[m]
                    var acc = 0f
                    for (b in 0 until N_BINS) {
                        val w = weights[b]
                        if (w != 0f) acc += w * power[b]
                    }
                    batchInput[rowOff + m] = log10(10_000.0 * acc.toDouble() + 1.0).toFloat()
                }
            }
        }

        val rawEmbed: FloatArray = synchronized(AutomixModels.onnxLock) {
            val sess = getOrOpenSessionLocked() ?: return null
            val env = OrtEnvironment.getEnvironment()
            val inputName = sess.inputNames.firstOrNull() ?: "melspectrogram"
            val outNames = sess.outputNames.toList()
            val embedIdx = outNames.indexOf("embeddings").let { if (it >= 0) it else 1 }
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(batchInput),
                longArrayOf(patchCount.toLong(), PATCH_FRAMES.toLong(), N_MELS.toLong()),
            ).use { tensor ->
                sess.run(mapOf(inputName to tensor)).use { outputs ->
                    if (embedIdx >= outputs.size()) return null
                    val t = outputs.get(embedIdx) as? OnnxTensor ?: return null
                    OnnxTensorIo.floatsOf(t)
                }
            }
        } ?: return null

        val rows = rawEmbed.size / EMBED_DIM
        if (rows <= 0) return null
        val meanEmbed = FloatArray(EMBED_DIM)
        val inv = 1f / rows
        for (r in 0 until rows) {
            val base = r * EMBED_DIM
            for (i in 0 until EMBED_DIM) {
                meanEmbed[i] += rawEmbed[base + i] * inv
            }
        }

        var normSq = 0.0
        for (v in meanEmbed) normSq += v.toDouble() * v.toDouble()
        if (normSq <= 1e-12) return null
        val invNorm = (1.0 / sqrt(normSq)).toFloat()
        for (i in meanEmbed.indices) meanEmbed[i] *= invNorm
        setDiag("ok ${rows}p ${meanEmbed.size}d")
        return meanEmbed
    }

    private fun hzToSlaneyMel(hz: Double): Double {
        val fSp = 200.0 / 3.0
        val minLogHz = 1000.0
        val minLogMel = minLogHz / fSp
        val logStep = ln(6.4) / 27.0
        return if (hz < minLogHz) hz / fSp else minLogMel + ln(hz / minLogHz) / logStep
    }

    private fun slaneyMelToHz(mel: Double): Double {
        val fSp = 200.0 / 3.0
        val minLogHz = 1000.0
        val minLogMel = minLogHz / fSp
        val logStep = ln(6.4) / 27.0
        return if (mel < minLogMel) mel * fSp else minLogHz * exp(logStep * (mel - minLogMel))
    }

    private fun buildSlaneyMelFilterbank(): Array<FloatArray> {
        val melMin = hzToSlaneyMel(0.0)
        val melMax = hzToSlaneyMel(TARGET_SR / 2.0)
        val melPts = DoubleArray(N_MELS + 2) { i -> melMin + (melMax - melMin) * i / (N_MELS + 1) }
        val hzPts = DoubleArray(N_MELS + 2) { i -> slaneyMelToHz(melPts[i]) }
        val binFreqs = DoubleArray(N_BINS) { b -> b.toDouble() * TARGET_SR / N_FFT }
        return Array(N_MELS) { m ->
            val fLeft = hzPts[m]
            val fCenter = hzPts[m + 1]
            val fRight = hzPts[m + 2]
            val enorm = 2.0 / (fRight - fLeft).coerceAtLeast(1e-6)
            FloatArray(N_BINS) { b ->
                val f = binFreqs[b]
                val w = when {
                    f >= fLeft && f <= fCenter -> (f - fLeft) / (fCenter - fLeft).coerceAtLeast(1e-6)
                    f > fCenter && f <= fRight -> (fRight - f) / (fRight - fCenter).coerceAtLeast(1e-6)
                    else -> 0.0
                }
                (w * enorm).toFloat()
            }
        }
    }
}
