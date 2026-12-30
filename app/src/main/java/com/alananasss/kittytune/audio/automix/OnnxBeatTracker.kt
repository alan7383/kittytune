package com.alananasss.kittytune.audio.automix

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.os.Process
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

object OnnxBeatTracker {

    private const val TAG = "OnnxBeatTracker"

    const val CHUNK_FRAMES = 1500
    const val N_MELS = AutomixMelFrontend.N_MELS
    const val FPS = AutomixMelFrontend.FPS
    const val BORDER = 6

    const val PEAK_THRESH = 0.0f
    const val PEAK_RADIUS = 3
    const val PEAK_MIN_DIST = 12
    const val GATE_MS = 28.0
    const val MIN_INLIER_RATIO = 0.70
    const val PERIOD_STABILITY_TOL = 0.055

    private const val MIN_BEATS = 8
    private const val MIN_CANONICAL_ONNX_BPM = 75.0
    private const val MAX_CANONICAL_ONNX_BPM = 185.0

    data class BeatAnalysisResult(
        val bpm: Double?,
        val periodSec: Double?,
        val phaseSec: Double?,
        val beatTimesSec: FloatArray,
        val downbeatTimesSec: FloatArray,
        val gridBeatTimesSec: FloatArray,
        val gridDownbeatTimesSec: FloatArray,
        val meter: Int,
        val downbeatPhaseOffset: Int,
        val downbeatIntervalModal: Int?,
        val medianResidualMs: Double,
        val maxResidualMs: Double,
        val inliers: Int,
        val strictLsqLock: Boolean,
        val projectedFromAnchor: Boolean = false
    )

    data class TempoPhaseFit(
        val bpm: Double,
        val periodSec: Double,
        val phaseSec: Double,
        val medianResidualMs: Double,
        val maxResidualMs: Double,
        val inliers: Int,
        val lsqFit: Boolean
    )

    private val inferenceThreads: Int by lazy {
        (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
    }

    @Volatile private var session: OrtSession? = null
    @Volatile private var loadedModelFile: String? = null
    @Volatile private var fixedInputFrames: Int = CHUNK_FRAMES
    @Volatile private var inputName: String = "input_spectrogram"
    @Volatile private var beatOutputName: String = "beat"
    @Volatile private var downbeatOutputName: String = "downbeat"
    @Volatile private var disabledByFatalError: Boolean = false

    private const val FINAL0_SLOW_CHUNK_MS = 4_500L
    private const val FINAL0_SLOW_WINDOW_MS = 9_000L

    private val failedModelFiles: MutableSet<String> =
        java.util.Collections.synchronizedSet(HashSet())

    @Volatile private var final0DemotedToSmall: Boolean = false

    fun isModelBroken(fileName: String): Boolean = fileName in failedModelFiles

    fun isFinal0Demoted(): Boolean = final0DemotedToSmall

    fun clearFinal0Demotion() {
        final0DemotedToSmall = false
    }

    fun resetModelFailure(fileName: String) {
        failedModelFiles.remove(fileName)
        if (fileName == AutomixModels.BEAT.fileName) {
            final0DemotedToSmall = false
        }
    }

    private val _diagnosticFlow = MutableStateFlow("idle")
    val diagnosticFlow: StateFlow<String> = _diagnosticFlow.asStateFlow()
    val lastDiagnostic: String get() = _diagnosticFlow.value

    private val inputBuffer = FloatArray(CHUNK_FRAMES * N_MELS)
    private var dynamicInputBuffer = FloatArray(0)

    private fun setDiag(msg: String) {
        _diagnosticFlow.value = msg
    }

    private fun getOrOpenSessionLocked(model: AutomixModels.ModelSpec): OrtSession? {
        if (disabledByFatalError) return null
        if (session != null && loadedModelFile == model.fileName) return session
        if (model.fileName in failedModelFiles) {
            setDiag("model unusable: ${model.fileName}")
            return null
        }
        if (session != null) {
            runCatching { session?.close() }
            session = null
            loadedModelFile = null
        }
        if (!AutomixModels.isModelPresent(model)) return null
        return runCatching {
            val path = File(AutomixModels.path(model)).absolutePath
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
            val opened = runCatching { openWithLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                .recoverCatching { openWithLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT) }
                .getOrThrow()
            try {
                val inName = opened.inputNames.firstOrNull()
                    ?: throw IllegalStateException("beat model has no inputs")
                val tInfo = opened.inputInfo[inName]?.info as? TensorInfo
                val tDim = tInfo?.shape?.getOrNull(1) ?: CHUNK_FRAMES.toLong()
                val outNames = opened.outputNames.toList()
                val bName = outNames.firstOrNull {
                    it.contains("beat", ignoreCase = true) && !it.contains("down", ignoreCase = true)
                }
                val dName = outNames.firstOrNull { it.contains("down", ignoreCase = true) }
                inputName = inName
                fixedInputFrames = if (tDim > 0L) tDim.toInt() else 0
                beatOutputName = bName ?: outNames.getOrNull(0) ?: "beat"
                downbeatOutputName = dName ?: outNames.getOrNull(1) ?: "downbeat"
                loadedModelFile = model.fileName
                session = opened
                opened
            } catch (t: Throwable) {
                runCatching { opened.close() }
                throw t
            }
        }.onFailure { t ->
            setDiag("open ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "Beat ONNX session unavailable ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            } else {
                failedModelFiles += model.fileName
                if (model == AutomixModels.BEAT) {
                    final0DemotedToSmall = true
                }
            }
        }.getOrNull()
    }

    fun release() {
        synchronized(AutomixModels.onnxLock) {
            runCatching { session?.close() }
            session = null
            loadedModelFile = null
        }
    }

    private class MelAnalysis(
        val result: BeatAnalysisResult,
        val beatLogits: FloatArray,
    )

    private fun analyzeMelInternal(
        melFlat: FloatArray,
        totalFrames: Int,
        activeModel: AutomixModels.ModelSpec = AutomixModels.activeBeatModel(),
    ): MelAnalysis {
        val framesInBuffer = melFlat.size / N_MELS
        var frames = totalFrames
        if (framesInBuffer < totalFrames) {
            frames = framesInBuffer
            setDiag("mel buffer short: ${melFlat.size} floats for $totalFrames frames")
        }
        if (frames < 2 * BORDER + 16) {
            return MelAnalysis(emptyResult(), FloatArray(0))
        }

        val active = getOrOpenSessionLocked(activeModel) ?: run {
            if (!AutomixModels.isModelPresent(activeModel)) setDiag("model missing")
            return MelAnalysis(emptyResult(), FloatArray(0))
        }

        val beatLogits = FloatArray(frames) { -1000f }
        val downLogits = FloatArray(frames) { -1000f }
        val chunkLen = if (fixedInputFrames > 0) fixedInputFrames else CHUNK_FRAMES
        val ok = inferChunked(
            session = active,
            model = activeModel,
            melFlat = melFlat,
            totalFrames = frames,
            chunkFrames = chunkLen,
            padToFixedChunk = fixedInputFrames > 0,
            beatLogits = beatLogits,
            downLogits = downLogits,
        )
        if (!ok) {
            return MelAnalysis(emptyResult(), FloatArray(0))
        }
        val analyzedFrames = frames

        val beatPeaks = pickPeaks(beatLogits)
        val downPeaks = pickPeaks(downLogits)
        val fit = refineTempoAndPhaseStrict(beatPeaks)
        val modalDb = computeDownbeatModalInterval(beatPeaks, downPeaks)
        val windowDurSec = analyzedFrames / FPS.toDouble()

        val gridBeats = if (fit != null) buildRegularGrid(fit.periodSec, fit.phaseSec, windowDurSec) else beatPeaks
        val (meter, dbPhase, gridDownbeats) = selectGlobalDownbeatPhase(gridBeats, downLogits, modalDb)

        val result = BeatAnalysisResult(
            bpm = fit?.bpm,
            periodSec = fit?.periodSec,
            phaseSec = fit?.phaseSec,
            beatTimesSec = beatPeaks,
            downbeatTimesSec = downPeaks,
            gridBeatTimesSec = gridBeats,
            gridDownbeatTimesSec = gridDownbeats,
            meter = meter,
            downbeatPhaseOffset = dbPhase,
            downbeatIntervalModal = modalDb,
            medianResidualMs = fit?.medianResidualMs ?: 999.0,
            maxResidualMs = fit?.maxResidualMs ?: 999.0,
            inliers = fit?.inliers ?: 0,
            strictLsqLock = fit?.lsqFit ?: false,
            projectedFromAnchor = false
        )
        return MelAnalysis(result, beatLogits)
    }

    fun analyzeWindow(pcm22050: FloatArray): BeatAnalysisResult {
        val prevPrio = Process.getThreadPriority(Process.myTid())
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val (melFlat, totalFrames) = AutomixMelFrontend.computeMel(pcm22050)
            return analyzeMel(melFlat, totalFrames)
        } finally {
            runCatching { Process.setThreadPriority(prevPrio) }
        }
    }

    fun analyzeMel(melFlat: FloatArray, totalFrames: Int): BeatAnalysisResult =
        synchronized(AutomixModels.onnxLock) {
            analyzeMelInternal(melFlat, totalFrames).result
        }

    fun analyzeWindow(samples: FloatArray, sampleRate: Int, windowStartMs: Long): BeatAnalyzer.Grid? {
        if (disabledByFatalError) return null
        if (samples.isEmpty() || sampleRate <= 0) return null
        var attemptedFile: String? = null
        for (attempt in 0 until 2) {
            val targetModel = AutomixModels.activeBeatModel()
            if (targetModel.fileName == attemptedFile) break
            if (!AutomixModels.isModelPresent(targetModel)) {
                setDiag("model missing")
                return null
            }
            attemptedFile = targetModel.fileName
            val grid = runCatching {
                analyzeWindowInternal(samples, sampleRate, windowStartMs, targetModel)
            }.onFailure { t ->
                setDiag("run ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
                Log.w(TAG, "Beat ONNX analyzeWindow failed ($lastDiagnostic)")
                if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                    disabledByFatalError = true
                } else if (t is OutOfMemoryError || t is ai.onnxruntime.OrtException || t is IllegalStateException) {
                    failedModelFiles += targetModel.fileName
                    if (targetModel == AutomixModels.BEAT) {
                        final0DemotedToSmall = true
                        runCatching { release() }
                        if (!AutomixModels.isBeatSmallReady) {
                            AutomixModels.download(AutomixModels.BEAT_SMALL)
                        }
                    }
                }
            }.getOrNull()
            if (grid != null) return grid
            if (disabledByFatalError || targetModel.fileName !in failedModelFiles) return null
        }
        return null
    }

    private fun analyzeWindowInternal(
        samples: FloatArray,
        sampleRate: Int,
        windowStartMs: Long,
        targetModel: AutomixModels.ModelSpec = AutomixModels.activeBeatModel(),
    ): BeatAnalyzer.Grid? {
        val t0 = android.os.SystemClock.elapsedRealtime()
        val prevPrio = Process.getThreadPriority(Process.myTid())
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try {
            val pcm22k = resampleToMelRate(samples, sampleRate) ?: run {
                setDiag("resample failed")
                return null
            }
            val (melFlat, frames) = AutomixMelFrontend.computeMel(pcm22k)
            val mel = synchronized(AutomixModels.onnxLock) { analyzeMelInternal(melFlat, frames, targetModel) }
            val res = mel.result
            val rawBpm = res.bpm?.takeIf { it in 40.0..220.0 } ?: run {
                setDiag("no tempo lock")
                return null
            }
            val rawPeriodSec = res.periodSec?.takeIf { it > 0.0 } ?: return null
            val rawPeriodMs = rawPeriodSec * 1000.0
            val offsetSec = windowStartMs / 1000.0

            val beatsGlobalSec = res.beatTimesSec.map { it + offsetSec }
            val minRequiredInliers = maxOf(MIN_BEATS / 2, (beatsGlobalSec.size * 0.45).toInt())
            if (beatsGlobalSec.size < MIN_BEATS || res.inliers < minRequiredInliers) {
                setDiag("weak grid (${res.inliers}/${beatsGlobalSec.size})")
                return null
            }

            val peakLogits = res.beatTimesSec.map { sec ->
                mel.beatLogits.getOrElse((sec * FPS).roundToInt()) { 0f }.toDouble()
            }
            val confidence = gridConfidence(beatsGlobalSec, peakLogits)

            val firstAnchorMs = windowStartMs.toDouble() + (res.phaseSec ?: 0.0) * 1000.0
            var sumPhase = 0.0
            var inliers = 0
            for (bSec in beatsGlobalSec) {
                val bMs = bSec * 1000.0
                val k = ((bMs - firstAnchorMs) / rawPeriodMs).roundToLong()
                val residual = bMs - (firstAnchorMs + k * rawPeriodMs)
                if (abs(residual) <= rawPeriodMs * 0.12) {
                    sumPhase += residual
                    inliers++
                }
            }
            val refinedAnchorMs = firstAnchorMs + if (inliers > 0) sumPhase / inliers else 0.0
            var firstBeatMs = refinedAnchorMs - floor(refinedAnchorMs / rawPeriodMs) * rawPeriodMs

            val downbeatsGlobalSec = res.downbeatTimesSec.map { it + offsetSec }.sorted()
            var bpm = rawBpm
            var periodMs = rawPeriodMs
            if (bpm > MAX_CANONICAL_ONNX_BPM) {
                while (bpm > MAX_CANONICAL_ONNX_BPM) {
                    var evenVotes = 0
                    var oddVotes = 0
                    for (dSec in downbeatsGlobalSec) {
                        val dMs = dSec * 1000.0
                        val idx = ((dMs - firstBeatMs) / periodMs).roundToLong()
                        if (abs(dMs - (firstBeatMs + idx * periodMs)) <= periodMs * 0.18) {
                            if (Math.floorMod(idx, 2L) == 0L) evenVotes++ else oddVotes++
                        }
                    }
                    if (evenVotes == 0 && oddVotes == 0) {
                        val firstGridDb = res.gridDownbeatTimesSec.firstOrNull()?.let { (it + offsetSec) * 1000.0 }
                        if (firstGridDb != null) {
                            val idx = ((firstGridDb - firstBeatMs) / periodMs).roundToLong()
                            if (Math.floorMod(idx, 2L) == 1L) oddVotes = 1
                        }
                    }
                    val aligned = if (oddVotes > evenVotes) firstBeatMs + periodMs else firstBeatMs
                    bpm *= 0.5
                    periodMs *= 2.0
                    firstBeatMs = aligned - floor(aligned / periodMs) * periodMs
                }
            } else if (bpm < MIN_CANONICAL_ONNX_BPM) {
                while (bpm < MIN_CANONICAL_ONNX_BPM) {
                    bpm *= 2.0
                    periodMs *= 0.5
                    firstBeatMs -= floor(firstBeatMs / periodMs) * periodMs
                }
            }

            val barBeats = BeatAnalyzer.BEATS_PER_BAR
            val votes = IntArray(barBeats)
            for (dSec in downbeatsGlobalSec) {
                val dMs = dSec * 1000.0
                val idx = ((dMs - firstBeatMs) / periodMs).roundToLong()
                val residual = abs(dMs - (firstBeatMs + idx * periodMs))
                if (residual <= periodMs * 0.15) {
                    votes[Math.floorMod(idx, barBeats.toLong()).toInt()]++
                }
            }
            val totalVotes = votes.sum()
            val bestBarPhase = if (totalVotes >= 2) {
                votes.indices.maxByOrNull { votes[it] } ?: 0
            } else {
                val firstGridDb = res.gridDownbeatTimesSec.firstOrNull()?.let { (it + offsetSec) * 1000.0 }
                if (firstGridDb != null) {
                    Math.floorMod(((firstGridDb - firstBeatMs) / periodMs).roundToLong(), barBeats.toLong()).toInt()
                } else {
                    0
                }
            }
            val downbeatConf = if (totalVotes >= 2) {
                val winnerShare = votes[bestBarPhase].toFloat() / totalVotes.toFloat()
                (0.45f + 0.50f * winnerShare).coerceIn(0f, 0.95f)
            } else {
                0.35f
            }
            val downbeatMs = firstBeatMs + bestBarPhase * periodMs

            val barMs = periodMs * barBeats
            val windowDurMs = samples.size * 1000.0 / sampleRate
            val firstBarInWin = downbeatMs + ceil((windowStartMs - downbeatMs) / barMs) * barMs
            val barEnergies = ArrayList<Pair<Long, Double>>()
            var bt = firstBarInWin
            while (bt + barMs <= windowStartMs + windowDurMs) {
                val s0 = ((bt - windowStartMs) * sampleRate / 1000.0).toInt().coerceIn(0, samples.size)
                val s1 = ((bt + barMs - windowStartMs) * sampleRate / 1000.0).toInt().coerceIn(s0, samples.size)
                if (s1 > s0) {
                    var e = 0.0
                    for (i in s0 until s1) e += samples[i] * samples[i]
                    val barIndex = ((bt - downbeatMs) / barMs).roundToLong()
                    barEnergies.add(barIndex to sqrt(e / (s1 - s0)))
                }
                bt += barMs
            }
            val phraseScores = DoubleArray(BeatAnalyzer.BARS_PER_PHRASE)
            for (i in 1 until barEnergies.size) {
                val diff = abs(barEnergies[i].second - barEnergies[i - 1].second)
                val pIdx = Math.floorMod(barEnergies[i].first, BeatAnalyzer.BARS_PER_PHRASE.toLong()).toInt()
                phraseScores[pIdx] += diff
            }
            val bestPhraseBar = phraseScores.indices.maxByOrNull { phraseScores[it] } ?: 0
            val phraseSum = phraseScores.sum()
            val phraseConf = if (phraseSum > 1e-6 && barEnergies.size >= 4) {
                ((phraseScores[bestPhraseBar] / phraseSum) * 2.0).toFloat().coerceIn(0.25f, 0.85f)
            } else {
                0.30f
            }
            val phraseMs = downbeatMs + bestPhraseBar * barMs

            val elapsed = android.os.SystemClock.elapsedRealtime() - t0
            if (targetModel == AutomixModels.BEAT && elapsed > FINAL0_SLOW_WINDOW_MS) {
                final0DemotedToSmall = true
                Log.w(TAG, "Beat This! final0 took ${elapsed}ms (> ${FINAL0_SLOW_WINDOW_MS}ms); switching to small0")
                if (!AutomixModels.isBeatSmallReady) {
                    AutomixModels.download(AutomixModels.BEAT_SMALL)
                }
            }
            val modelTag = if (targetModel == AutomixModels.BEAT_SMALL) "small0" else "final0"
            setDiag(
                "OK ${elapsed}ms [$modelTag] (${"%.1f".format(bpm)} bpm, " +
                    "${beatsGlobalSec.size}b/${downbeatsGlobalSec.size}db)"
            )
            return BeatAnalyzer.Grid(
                bpm = bpm.toFloat(),
                periodMs = periodMs,
                confidence = confidence.toFloat(),
                firstBeatOffsetMs = firstBeatMs.roundToLong().coerceAtLeast(0L),
                downbeatOffsetMs = downbeatMs.roundToLong().coerceAtLeast(0L),
                phraseOffsetMs = phraseMs.roundToLong().coerceAtLeast(0L),
                downbeatConfidence = downbeatConf,
                phraseConfidence = phraseConf,
            )
        } finally {
            runCatching { Process.setThreadPriority(prevPrio) }
        }
    }

    internal fun computeChunkStarts(
        frames: Int,
        chunkFrames: Int = CHUNK_FRAMES,
        border: Int = BORDER,
    ): List<Int> {
        val starts = ArrayList<Int>()
        val step = (chunkFrames - 2 * border).coerceAtLeast(1)
        var start = -border
        while (start < frames - border) {
            starts.add(start)
            start += step
        }
        if (starts.isEmpty()) starts.add(-border)
        if (frames > step) {
            starts[starts.size - 1] = frames - (chunkFrames - border)
        }
        while (starts.size > 1 &&
            starts[starts.size - 2] + chunkFrames - border >= frames
        ) {
            starts.removeAt(starts.size - 1)
        }
        return starts
    }

    private fun inferChunked(
        session: OrtSession,
        model: AutomixModels.ModelSpec,
        melFlat: FloatArray,
        totalFrames: Int,
        chunkFrames: Int,
        padToFixedChunk: Boolean,
        beatLogits: FloatArray,
        downLogits: FloatArray,
    ): Boolean = runCatching {
        val env = OrtEnvironment.getEnvironment()
        val border = if (chunkFrames >= 2 * BORDER + 16) BORDER else 0
        var sawRealOutput = false
        for (start in computeChunkStarts(totalFrames, chunkFrames, border).asReversed()) {
            val from = max(start, 0)
            val to = minOf((start + chunkFrames).coerceAtLeast(0), totalFrames)
            val left = (-start).coerceAtLeast(0)
            val right = minOf((start + chunkFrames - totalFrames).coerceAtLeast(0), border)
            val validChunkFrames = to - from + left + right
            val tensorFrames = if (padToFixedChunk) chunkFrames else validChunkFrames.coerceIn(1, chunkFrames)
            val neededSize = tensorFrames * N_MELS
            val chunk = if (tensorFrames == CHUNK_FRAMES) {
                inputBuffer
            } else {
                if (dynamicInputBuffer.size != neededSize) {
                    dynamicInputBuffer = FloatArray(neededSize)
                }
                dynamicInputBuffer
            }
            chunk.fill(0f)
            if (to > from) {
                val copyFrames = minOf(to - from, (tensorFrames - left).coerceAtLeast(0))
                if (copyFrames > 0) {
                    System.arraycopy(
                        melFlat, from * N_MELS,
                        chunk, left * N_MELS,
                        copyFrames * N_MELS
                    )
                }
            }
            val shape = longArrayOf(1L, tensorFrames.toLong(), N_MELS.toLong())
            val chunkT0 = android.os.SystemClock.elapsedRealtime()
            OnnxTensor.createTensor(env, FloatBuffer.wrap(chunk), shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { outputs ->
                    val chunkMs = android.os.SystemClock.elapsedRealtime() - chunkT0
                    if (model == AutomixModels.BEAT && chunkMs > FINAL0_SLOW_CHUNK_MS && AutomixModels.isBeatSmallReady) {
                        final0DemotedToSmall = true
                        Log.w(TAG, "Beat This! final0 chunk took ${chunkMs}ms (> ${FINAL0_SLOW_CHUNK_MS}ms); demoting to small0")
                    }
                    val beatRaw = OnnxTensorIo.floatsOf(outputs.get(beatOutputName).get() as OnnxTensor)
                    val downRaw = OnnxTensorIo.floatsOf(outputs.get(downbeatOutputName).get() as OnnxTensor)
                    val activeBorder = if (validChunkFrames < 2 * border + 1) 0 else border
                    val beatLim = beatRaw.size
                    val downLim = downRaw.size
                    var i = activeBorder
                    while (i < validChunkFrames - activeBorder) {
                        val target = start + i
                        if (target >= 0 && target < totalFrames && i < beatLim && i < downLim) {
                            beatLogits[target] = beatRaw[i]
                            downLogits[target] = downRaw[i]
                            sawRealOutput = true
                        }
                        i++
                    }
                }
            }
        }
        sawRealOutput
    }.onFailure {
        setDiag("infer ERR: ${it.javaClass.simpleName}: ${it.message?.take(48)}")
        Log.w(TAG, "Beat ONNX inference failed: $lastDiagnostic")
        if (it is OutOfMemoryError || it is ai.onnxruntime.OrtException || it is IllegalStateException) {
            failedModelFiles += model.fileName
            if (model == AutomixModels.BEAT) {
                final0DemotedToSmall = true
            }
        }
    }.getOrDefault(false)

    private fun gridConfidence(beats: List<Double>, peakLogits: List<Double>): Double {
        if (beats.size < MIN_BEATS) return 0.0
        val gaps = beats.zipWithNext { a, b -> b - a }
        val sorted = gaps.sorted()
        val interval = sorted[sorted.size / 2]
        if (interval <= 0.0) return 0.0
        val regular = gaps.count { abs(it - interval) <= interval * 0.1 }.toDouble() / gaps.size
        val lSorted = peakLogits.sorted()
        val medLogit = if (lSorted.isEmpty()) 0.0 else lSorted[lSorted.size / 2]
        val strength = 1.0 / (1.0 + exp(-(medLogit - 0.5)))
        return (0.65 * regular + 0.35 * strength).coerceIn(0.0, 0.95)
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
        return native ?: linearResample(samples, sampleRate, target)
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

    fun selectGlobalDownbeatPhase(
        gridBeatsSec: FloatArray,
        downLogits: FloatArray,
        rawModalInterval: Int?
    ): Triple<Int, Int, FloatArray> {
        if (gridBeatsSec.size < 4 || downLogits.isEmpty()) {
            return Triple(4, 0, FloatArray(0))
        }

        fun bestPhaseForMeter(m: Int): Pair<Int, Double> {
            val sums = DoubleArray(m)
            val counts = IntArray(m)
            for (i in gridBeatsSec.indices) {
                val frame = (gridBeatsSec[i] * FPS).roundToInt()
                if (frame !in downLogits.indices) continue
                var bestLogit = downLogits[frame].toDouble()
                if (frame - 1 >= 0) bestLogit = maxOf(bestLogit, downLogits[frame - 1].toDouble())
                if (frame + 1 < downLogits.size) bestLogit = maxOf(bestLogit, downLogits[frame + 1].toDouble())
                val slot = i % m
                sums[slot] += bestLogit
                counts[slot]++
            }
            val means = DoubleArray(m) { s -> if (counts[s] > 0) sums[s] / counts[s] else -10.0 }
            var bestSlot = 0
            for (s in 1 until m) {
                if (means[s] > means[bestSlot]) bestSlot = s
            }
            val otherMean = means.withIndex().filter { it.index != bestSlot }.map { it.value }.average()
            return bestSlot to (means[bestSlot] - otherMean)
        }

        val (phase4, contrast4) = bestPhaseForMeter(4)
        val (phase3, contrast3) = bestPhaseForMeter(3)

        val useWaltz3 = (rawModalInterval == 3) && (contrast3 > contrast4 + 0.65)
        val meter = if (useWaltz3) 3 else 4
        val bestPhase = if (useWaltz3) phase3 else phase4

        val out = ArrayList<Float>(gridBeatsSec.size / meter + 1)
        for (i in bestPhase until gridBeatsSec.size step meter) {
            out.add(gridBeatsSec[i])
        }
        return Triple(meter, bestPhase, out.toFloatArray())
    }

    private fun buildRegularGrid(periodSec: Double, phaseSec: Double, durSec: Double): FloatArray {
        if (periodSec <= 0.05 || durSec <= 0.0) return FloatArray(0)
        var t = phaseSec
        while (t - periodSec >= 0.0) t -= periodSec
        while (t < 0.0) t += periodSec
        val out = ArrayList<Float>(ceil(durSec / periodSec).toInt() + 2)
        while (t < durSec) {
            out.add(t.toFloat())
            t += periodSec
        }
        return out.toFloatArray()
    }

    fun runSilenceSelfTest(): Boolean {
        val silence = FloatArray(AutomixMelFrontend.SAMPLE_RATE * 20)
        val res = analyzeWindow(silence)
        return res.beatTimesSec.isEmpty() && res.downbeatTimesSec.isEmpty()
    }

    fun pickPeaks(
        logits: FloatArray,
        thresh: Float = PEAK_THRESH,
        radius: Int = PEAK_RADIUS,
        minDist: Int = PEAK_MIN_DIST
    ): FloatArray {
        val n = logits.size
        if (n < 2 * radius + 1) return FloatArray(0)

        val candidates = ArrayList<Int>(64)
        for (i in radius until (n - radius)) {
            val v = logits[i]
            if (v <= thresh) continue
            var isMax = true
            for (k in (i - radius)..(i + radius)) {
                if (logits[k] > v) {
                    isMax = false
                    break
                }
            }
            if (!isMax) continue
            if (i > 0 && logits[i] == logits[i - 1]) continue
            candidates.add(i)
        }
        if (candidates.isEmpty()) return FloatArray(0)

        candidates.sortByDescending { logits[it] }
        val kept = ArrayList<Int>(candidates.size)
        for (idx in candidates) {
            var tooClose = false
            for (k in kept) {
                if (abs(idx - k) < minDist) {
                    tooClose = true
                    break
                }
            }
            if (!tooClose) kept.add(idx)
        }
        kept.sort()

        val out = FloatArray(kept.size)
        for (j in kept.indices) {
            val i = kept[j]
            val y0 = logits[i - 1].toDouble()
            val y1 = logits[i].toDouble()
            val y2 = logits[i + 1].toDouble()
            val denom = y0 - 2.0 * y1 + y2
            val delta = if (abs(denom) > 1e-6) (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5) else 0.0
            out[j] = ((i + delta) / FPS).toFloat()
        }
        return out
    }

    internal fun refineTempoAndPhase(beats: List<Double>): Pair<Double, Double> {
        if (beats.size < MIN_BEATS) return 0.0 to -1.0
        val beatsF = FloatArray(beats.size) { beats[it].toFloat() }
        val fit = refineTempoAndPhaseStrict(beatsF)
            ?: return 0.0 to -1.0
        val periodMs = fit.periodSec * 1000.0
        val anchorMs = ((fit.phaseSec * 1000.0) % periodMs + periodMs) % periodMs
        return fit.bpm to anchorMs
    }

    fun refineTempoAndPhaseStrict(
        peaks: FloatArray,
        gateMs: Double = GATE_MS,
        minInlierRatio: Double = MIN_INLIER_RATIO,
        periodStabilityTol: Double = PERIOD_STABILITY_TOL
    ): TempoPhaseFit? {
        if (peaks.size < 8) return null
        val minPeriod = 60.0 / 220.0
        val maxPeriod = 60.0 / 40.0

        val rawDiffs = ArrayList<Double>(peaks.size)
        for (i in 1 until peaks.size) {
            val d = (peaks[i] - peaks[i - 1]).toDouble()
            if (d in minPeriod..maxPeriod) rawDiffs.add(d)
        }
        if (rawDiffs.size < 4) return null

        var pRef = medianOf(rawDiffs)
        var pCur = pRef
        var phCur = peaks[0].toDouble()

        var bestInl = -1
        val step = maxOf(1, peaks.size / 16)
        for (i in peaks.indices step step) {
            val anchor = peaks[i].toDouble()
            var inl = 0
            for (pk in peaks) {
                val idx = round((pk - anchor) / pCur)
                if (abs(pk - (anchor + idx * pCur)) * 1000.0 <= gateMs) inl++
            }
            if (inl > bestInl) {
                bestInl = inl
                phCur = anchor
            }
        }

        for (pass in 0 until 2) {
            for (iter in 0 until 2) {
                val xi = ArrayList<Double>(peaks.size)
                val yi = ArrayList<Double>(peaks.size)
                for (pk in peaks) {
                    val idx = round((pk - phCur) / pCur)
                    if (abs(pk - (phCur + idx * pCur)) * 1000.0 <= gateMs) {
                        xi.add(idx)
                        yi.add(pk.toDouble())
                    }
                }
                if (xi.size < 6) break
                val xMean = xi.average()
                val yMean = yi.average()
                var num = 0.0
                var den = 0.0
                for (k in xi.indices) {
                    val dx = xi[k] - xMean
                    num += dx * (yi[k] - yMean)
                    den += dx * dx
                }
                if (den < 1e-6) break
                val slope = num / den
                val intercept = yMean - slope * xMean
                if (slope in minPeriod..maxPeriod) {
                    pCur = slope
                    phCur = intercept
                }
            }

            if (pass == 0) {
                val inlierPeaks = ArrayList<Double>(peaks.size)
                for (pk in peaks) {
                    val idx = round((pk - phCur) / pCur)
                    if (abs(pk - (phCur + idx * pCur)) * 1000.0 <= gateMs) {
                        inlierPeaks.add(pk.toDouble())
                    }
                }
                val inlierDiffs = ArrayList<Double>(inlierPeaks.size)
                for (i in 1 until inlierPeaks.size) {
                    val d = inlierPeaks[i] - inlierPeaks[i - 1]
                    if (d in minPeriod..maxPeriod) inlierDiffs.add(d)
                }
                if (inlierDiffs.size >= 4) {
                    pRef = medianOf(inlierDiffs)
                }
            }
        }

        val residualsMs = ArrayList<Double>(peaks.size)
        var inliers = 0
        var maxRes = 0.0
        for (pk in peaks) {
            val idx = round((pk - phCur) / pCur)
            val resMs = abs(pk - (phCur + idx * pCur)) * 1000.0
            residualsMs.add(resMs)
            if (resMs <= gateMs) inliers++
            if (resMs > maxRes) maxRes = resMs
        }

        val medRes = medianOf(residualsMs)
        val bpm = 60.0 / pCur
        val minInliers = maxOf(8, ceil(minInlierRatio * peaks.size).toInt())
        val periodStable = abs(pCur - pRef) / pRef <= periodStabilityTol
        val ok = (bpm in 40.0..220.0) && (inliers >= minInliers) && (maxRes <= gateMs) && periodStable

        return TempoPhaseFit(
            bpm = bpm,
            periodSec = pCur,
            phaseSec = phCur,
            medianResidualMs = medRes,
            maxResidualMs = maxRes,
            inliers = inliers,
            lsqFit = ok
        )
    }

    private fun computeDownbeatModalInterval(beats: FloatArray, downbeats: FloatArray): Int? {
        if (beats.size < 8 || downbeats.size < 3) return null
        val beatIdx = IntArray(downbeats.size) { di ->
            var bestJ = 0
            var bestD = Float.MAX_VALUE
            val dt = downbeats[di]
            for (bi in beats.indices) {
                val d = abs(beats[bi] - dt)
                if (d < bestD) {
                    bestD = d
                    bestJ = bi
                }
            }
            bestJ
        }
        val counts = HashMap<Int, Int>()
        for (i in 0 until beatIdx.size - 1) {
            val diff = beatIdx[i + 1] - beatIdx[i]
            if (diff > 0) counts[diff] = (counts[diff] ?: 0) + 1
        }
        return counts.maxByOrNull { it.value }?.key
    }

    private fun medianOf(values: List<Double>): Double {
        val sorted = values.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[m] else 0.5 * (sorted[m - 1] + sorted[m])
    }

    private fun emptyResult() = BeatAnalysisResult(
        bpm = null,
        periodSec = null,
        phaseSec = null,
        beatTimesSec = FloatArray(0),
        downbeatTimesSec = FloatArray(0),
        gridBeatTimesSec = FloatArray(0),
        gridDownbeatTimesSec = FloatArray(0),
        meter = 4,
        downbeatPhaseOffset = 0,
        downbeatIntervalModal = null,
        medianResidualMs = 999.0,
        maxResidualMs = 999.0,
        inliers = 0,
        strictLsqLock = false,
        projectedFromAnchor = false
    )
}
