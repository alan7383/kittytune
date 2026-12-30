package com.alananasss.kittytune.audio.automix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.os.Process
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
import kotlin.math.sin

object OnnxKeyTracker {

    private const val TAG = "OnnxKeyTracker"
    private const val TARGET_SR = KeyshCqtFrontend.SR
    private const val MIN_EXCERPT_SAMPLES = TARGET_SR
    private const val MIN_CONFIDENCE = 0.18f
    private const val MIN_LOW_CONF_MARGIN = 0.025f
    private const val HIGH_CONFIDENCE_BYPASS = 0.32f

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
        if (!AutomixModels.isModelPresent(AutomixModels.KEY)) return null
        return runCatching {
            val path = File(AutomixModels.path(AutomixModels.KEY)).absolutePath
            runCatching { open(path, OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                .recoverCatching { open(path, OrtSession.SessionOptions.OptLevel.BASIC_OPT) }
                .getOrThrow()
                .also { session = it }
        }.onFailure { t ->
            setDiag("open ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Keysh ONNX session unavailable ($lastDiagnostic)")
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

    fun estimateKey(samples: FloatArray, sampleRate: Int): Pair<Int, Boolean>? {
        if (disabledByFatalError || samples.isEmpty() || sampleRate <= 0) return null
        val excerpts = KeyshCqtFrontend.extractExcerpts(samples, sampleRate)
        if (excerpts.isEmpty()) return null
        return estimateKeyExcerpts(excerpts, sampleRate)
    }

    fun estimateKeyExcerpts(excerpts: List<FloatArray>, sampleRate: Int): Pair<Int, Boolean>? {
        if (disabledByFatalError || excerpts.isEmpty() || sampleRate <= 0) return null
        if (!AutomixModels.isModelPresent(AutomixModels.KEY)) {
            setDiag("model missing")
            return null
        }
        return runCatching {
            estimateKeyExcerptsInternal(excerpts, sampleRate)
        }.onFailure { t ->
            setDiag("run ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Keysh ONNX inference failed ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    private fun estimateKeyExcerptsInternal(excerpts: List<FloatArray>, sampleRate: Int): Pair<Int, Boolean>? {
        val t0 = SystemClock.elapsedRealtime()
        val prevPrio = Process.getThreadPriority(Process.myTid())
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try {
            val cqtBlocks = ArrayList<Pair<FloatArray, Int>>(excerpts.size)
            for (raw in excerpts) {
                if (raw.isEmpty()) continue
                val trimmed = if (raw.size > sampleRate * KeyshCqtFrontend.EXCERPT_S * 2) {
                    KeyshCqtFrontend.extractExcerpts(raw, sampleRate)
                } else {
                    listOf(raw)
                }
                for (chunk in trimmed) {
                    val pcm22k = if (abs(sampleRate - TARGET_SR) <= 50) {
                        chunk
                    } else {
                        AutomixNative.resample(chunk, sampleRate.toDouble(), TARGET_SR.toDouble())
                            ?: linearResample(chunk, sampleRate, TARGET_SR)
                    }
                    if (pcm22k.size < MIN_EXCERPT_SAMPLES) continue
                    var peak = 0f
                    for (s in pcm22k) {
                        val a = abs(s)
                        if (a > peak) peak = a
                    }
                    if (peak < 1e-4f) continue
                    val block = KeyshCqtFrontend.computeCqtLog1p(pcm22k)
                    if (block.second > 0) cqtBlocks.add(block)
                }
            }
            if (cqtBlocks.isEmpty()) {
                setDiag("too short/silent")
                return null
            }

            val (cqtFlat, totalFrames) = KeyshCqtFrontend.concatFrames(cqtBlocks)
            if (totalFrames <= 0 || cqtFlat.size < KeyshCqtFrontend.N_BINS * totalFrames) {
                setDiag("empty cqt")
                return null
            }

            val logits = synchronized(AutomixModels.onnxLock) {
                val sess = getOrOpenSessionLocked() ?: return null
                val env = OrtEnvironment.getEnvironment()
                val inputName = sess.inputNames.firstOrNull() ?: "x"
                val keyOutName = sess.outputNames.firstOrNull { it.equals("key24", ignoreCase = true) }
                    ?: sess.outputNames.firstOrNull()
                    ?: "key24"
                val shape = longArrayOf(1L, 1L, KeyshCqtFrontend.N_BINS.toLong(), totalFrames.toLong())
                OnnxTensor.createTensor(env, FloatBuffer.wrap(cqtFlat), shape).use { tensor ->
                    sess.run(mapOf(inputName to tensor)).use { outputs ->
                        val outTensor = outputs.get(keyOutName).orElse(null) as? OnnxTensor
                            ?: outputs.get(0) as? OnnxTensor
                            ?: return null
                        OnnxTensorIo.floatsOf(outTensor)
                    }
                }
            } ?: return null

            val pred = KeyshCqtFrontend.decodeKey24(logits, KeyshCqtFrontend.TEMPERATURE) ?: return null
            val margin = pred.confidence - pred.runnerUpConfidence
            if (pred.confidence < MIN_CONFIDENCE || (pred.confidence < HIGH_CONFIDENCE_BYPASS && margin < MIN_LOW_CONF_MARGIN)) {
                setDiag("low conf %.2f (d=%.2f)".format(pred.confidence, margin))
                return null
            }
            val elapsed = SystemClock.elapsedRealtime() - t0
            setDiag("OK ${elapsed}ms ${pred.camelot ?: pred.pitchClass} p=%.2f (%df)".format(pred.confidence, totalFrames))
            return pred.pitchClass to pred.isMinor
        } finally {
            runCatching { Process.setThreadPriority(prevPrio) }
        }
    }

    internal fun linearResample(src: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        if (src.isEmpty() || srcRate <= 0 || dstRate <= 0) return FloatArray(0)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstLen = (src.size / ratio).toInt().coerceAtLeast(1)
        val src2 = if (ratio > 1.0) antiAliasBeforeDecimate(src, srcRate, dstRate) else src
        val out = FloatArray(dstLen)
        val last = src2.size - 1
        for (i in 0 until dstLen) {
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, last)
            val next = (idx + 1).coerceAtMost(last)
            val frac = (pos - idx).toFloat()
            out[i] = src2[idx] + (src2[next] - src2[idx]) * frac
        }
        return out
    }

    private fun antiAliasBeforeDecimate(src: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        val fc = (dstRate.toDouble() / srcRate.toDouble()) * 0.5
        val n = 15
        val mid = (n - 1) / 2.0
        val raw = DoubleArray(n) { i ->
            val x = i - mid
            val sinc = if (x == 0.0) 2.0 * fc else sin(2.0 * PI * fc * x) / (PI * x)
            val w = 0.5 - 0.5 * cos(2.0 * PI * i / (n - 1))
            sinc * w
        }
        val sum = raw.sum()
        val taps = DoubleArray(n) { raw[it] / sum }
        val m = n / 2
        val out = FloatArray(src.size)
        for (i in src.indices) {
            var acc = 0.0
            for (j in 0 until n) {
                val k = i + j - m
                if (k in src.indices) acc += src[k] * taps[j]
            }
            out[i] = acc.toFloat()
        }
        return out
    }
}
