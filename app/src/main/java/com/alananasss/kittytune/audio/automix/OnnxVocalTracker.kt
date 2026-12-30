package com.alananasss.kittytune.audio.automix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.os.Process
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.roundToInt

object OnnxVocalTracker {

    private const val TAG = "OnnxVocalTracker"

    const val N_MELS = AutomixMelFrontend.N_MELS
    const val FPS = AutomixMelFrontend.FPS
    const val VOCAL_THRESHOLD = 0.50f
    const val MAX_DYNAMIC_FRAMES = 3000

    data class VocalAnalysisResult(
        val presence50Hz: FloatArray,
        val smoothed500ms: FloatArray,
        val meanPresence: Float,
        val activeFraction: Float
    )

    private const val inferenceThreads: Int = 2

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
        if (!AutomixModels.isModelPresent(AutomixModels.VOCALS)) return null
        return runCatching {
            val path = File(AutomixModels.path(AutomixModels.VOCALS)).absolutePath
            fun openWithLevel(level: OrtSession.SessionOptions.OptLevel): OrtSession =
                OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(inferenceThreads)
                    options.setInterOpNumThreads(1)
                    options.setOptimizationLevel(level)
                    options.setCPUArenaAllocator(false)
                    options.setMemoryPatternOptimization(false)
                    runCatching { options.addConfigEntry("session.intra_op.allow_spinning", "0") }
                    OrtEnvironment.getEnvironment().createSession(path, options)
                }
            runCatching { openWithLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                .recoverCatching { openWithLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT) }
                .getOrThrow()
                .also { opened ->
                    session = opened
                }
        }.onFailure { t ->
            setDiag("open ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Vocal ONNX session unavailable ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    fun release() {
        synchronized(AutomixModels.onnxLock) {
            runCatching { session?.close() }
            session = null
        }
    }

    fun analyzeWindow(pcm22050: FloatArray): VocalAnalysisResult {
        val prevPrio = Process.getThreadPriority(Process.myTid())
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val (melFlat, totalFrames) = AutomixMelFrontend.computeMel(pcm22050)
            return analyzeMel(melFlat, totalFrames)
        } finally {
            runCatching { Process.setThreadPriority(prevPrio) }
        }
    }

    fun analyzeMel(
        melFlat: FloatArray,
        totalFrames: Int,
        alignToEnd: Boolean = false,
    ): VocalAnalysisResult = synchronized(AutomixModels.onnxLock) {
        val safeTotalFrames = minOf(totalFrames, melFlat.size / N_MELS)
        if (safeTotalFrames <= 0) {
            return VocalAnalysisResult(FloatArray(0), FloatArray(0), 0f, 0f)
        }
        val active = getOrOpenSessionLocked() ?: run {
            if (!AutomixModels.isModelPresent(AutomixModels.VOCALS)) setDiag("model missing")
            return VocalAnalysisResult(FloatArray(0), FloatArray(0), 0f, 0f)
        }

        val startFrame = if (safeTotalFrames > MAX_DYNAMIC_FRAMES && alignToEnd) {
            safeTotalFrames - MAX_DYNAMIC_FRAMES
        } else {
            0
        }
        val t = minOf(safeTotalFrames - startFrame, MAX_DYNAMIC_FRAMES)
        val buf = FloatBuffer.wrap(melFlat, startFrame * N_MELS, t * N_MELS)
        val shape = longArrayOf(1L, t.toLong(), N_MELS.toLong())

        val inName = active.inputNames.firstOrNull() ?: "mel"
        val outName = active.outputNames.firstOrNull { it.contains("pres", ignoreCase = true) }
            ?: active.outputNames.firstOrNull()
            ?: "presence"
        val env = OrtEnvironment.getEnvironment()

        val presence: FloatArray = OnnxTensor.createTensor(env, buf, shape).use { tensor ->
            active.run(mapOf(inName to tensor)).use { results ->
                OnnxTensorIo.floatsOf(results.get(outName).get() as OnnxTensor)
            }
        }

        val smoothed = smoothBoxcar(presence, window = 25)
        var sum = 0.0
        var activeCount = 0
        for (p in presence) {
            sum += p
            if (p >= VOCAL_THRESHOLD) activeCount++
        }
        val mean = if (presence.isEmpty()) 0f else (sum / presence.size).toFloat()
        val activeFrac = if (presence.isEmpty()) 0f else activeCount.toFloat() / presence.size

        VocalAnalysisResult(
            presence50Hz = presence,
            smoothed500ms = smoothed,
            meanPresence = mean,
            activeFraction = activeFrac
        )
    }

    fun computeOverlapVocalCollision(
        outroA: VocalAnalysisResult,
        outroOffsetSec: Double,
        introB: VocalAnalysisResult,
        introOffsetSec: Double,
        spanSec: Double
    ): Float {
        val aArr = outroA.smoothed500ms
        val bArr = introB.smoothed500ms
        if (aArr.isEmpty() || bArr.isEmpty()) return 0f
        val steps = (spanSec * FPS).roundToInt().coerceAtLeast(1)
        val a0 = (outroOffsetSec * FPS).roundToInt()
        val b0 = (introOffsetSec * FPS).roundToInt()
        var clashSum = 0.0
        var totalVocSum = 0.0
        for (k in 0 until steps) {
            val va = aArr[(a0 + k).coerceIn(0, aArr.lastIndex)].toDouble()
            val vb = bArr[(b0 + k).coerceIn(0, bArr.lastIndex)].toDouble()
            clashSum += (va * vb)
            totalVocSum += 0.20 * (va + vb)
        }
        return ((clashSum + totalVocSum) / steps).toFloat()
    }

    fun findCleanestTransitionOffsetSec(
        result: VocalAnalysisResult,
        spanSec: Float = 8.0f
    ): Pair<Float, Float> {
        val arr = result.smoothed500ms
        val spanFrames = (spanSec * FPS).toInt().coerceAtLeast(1)
        if (arr.size <= spanFrames) return 0f to result.meanPresence

        var winSum = 0.0
        for (i in 0 until spanFrames) winSum += arr[i]
        var bestSum = winSum
        var bestStart = 0

        for (i in spanFrames until arr.size) {
            winSum += arr[i] - arr[i - spanFrames]
            if (winSum < bestSum) {
                bestSum = winSum
                bestStart = i - spanFrames + 1
            }
        }
        return (bestStart / FPS) to (bestSum / spanFrames).toFloat()
    }

    fun runSilenceSelfTest(): Boolean {
        val silence = FloatArray(AutomixMelFrontend.SAMPLE_RATE * 20)
        val res = analyzeWindow(silence)
        val maxVal = res.presence50Hz.maxOrNull() ?: 1f
        return maxVal < 0.01f && maxVal.isFinite()
    }

    fun analyzeWindow(
        samples: FloatArray,
        sampleRate: Int,
        startMs: Long,
        alignToEnd: Boolean = false,
    ): VocalActivityAnalyzer.VocalSegment? {
        if (disabledByFatalError) return null
        if (samples.isEmpty() || sampleRate <= 0) return null
        if (!AutomixModels.isModelPresent(AutomixModels.VOCALS)) {
            setDiag("model missing")
            return null
        }
        return runCatching {
            analyzeSegmentInternal(samples, sampleRate, startMs, alignToEnd)
        }.onFailure { t ->
            setDiag("run ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Vocal ONNX analyzeWindow failed ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrNull()
    }

    private fun analyzeSegmentInternal(
        samples: FloatArray,
        sampleRate: Int,
        startMs: Long,
        alignToEnd: Boolean,
    ): VocalActivityAnalyzer.VocalSegment? {
        val prevPrio = Process.getThreadPriority(Process.myTid())
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try {
            val pcm22k = resampleToMelRate(samples, sampleRate) ?: run {
                setDiag("resample failed")
                return null
            }
            val (melFlat, frames) = AutomixMelFrontend.computeMel(pcm22k)
            val res = analyzeMel(melFlat, frames, alignToEnd)
            val presence = res.presence50Hz
            if (presence.isEmpty()) {
                setDiag("no frames")
                return null
            }

            val fps = FPS.toDouble()
            val skippedFrames = if (alignToEnd && frames > MAX_DYNAMIC_FRAMES) frames - MAX_DYNAMIC_FRAMES else 0
            val effectiveStartMs = startMs + (skippedFrames / fps * 1000.0).toLong()
            val framesPerStep = fps / VocalActivityAnalyzer.CURVE_HZ
            val outLen = ceil(presence.size / framesPerStep).toInt()
            if (outLen < 2) {
                setDiag("short window (${presence.size}f)")
                return null
            }
            val curve = FloatArray(outLen)
            for (i in 0 until outLen) {
                val f0 = (i * framesPerStep).toInt().coerceIn(0, presence.size - 1)
                val f1 = ((i + 1) * framesPerStep).toInt().coerceIn(f0 + 1, presence.size)
                var sum = 0f
                for (f in f0 until f1) sum += presence[f]
                curve[i] = (sum / (f1 - f0)).coerceIn(0f, 1f)
            }
            setDiag("OK (${presence.size}f -> ${curve.size} pts)")
            return VocalActivityAnalyzer.VocalSegment(startMs = effectiveStartMs, values = curve)
        } finally {
            runCatching { Process.setThreadPriority(prevPrio) }
        }
    }

    private fun resampleToMelRate(samples: FloatArray, sampleRate: Int): FloatArray? {
        val target = AutomixMelFrontend.SAMPLE_RATE
        if (sampleRate == target) return samples
        val native = if (AutomixNative.available) {
            runCatching {
                AutomixNative.resample(samples, sampleRate.toDouble(), target.toDouble())
            }.getOrNull()
        } else {
            null
        }
        return native ?: OnnxBeatTracker.linearResample(samples, sampleRate, target)
    }

    private fun smoothBoxcar(src: FloatArray, window: Int): FloatArray {
        val n = src.size
        if (n == 0 || window <= 1) return src.copyOf()
        val half = window / 2
        val out = FloatArray(n)
        for (i in 0 until n) {
            var acc = 0f
            for (k in -half..half) {
                val idx = (i + k).coerceIn(0, n - 1)
                acc += src[idx]
            }
            out[i] = acc / (2 * half + 1)
        }
        return out
    }
}
