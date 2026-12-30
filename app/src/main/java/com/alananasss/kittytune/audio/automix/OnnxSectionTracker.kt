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
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToLong

object OnnxSectionTracker {

    private const val TAG = "OnnxSectionTracker"
    const val TARGET_SR = 22_050
    const val HOP = 256
    const val N_FFT = 1024
    const val MEL_SIZE = 64
    const val MEL_ELEMENTS = MEL_SIZE * MEL_SIZE
    const val WINDOW_SAMPLES = 16_382
    private const val HALF_WINDOW = WINDOW_SAMPLES / 2
    private const val MIN_WINDOWS = 4
    private const val MAX_WINDOWS = 144
    private const val PEAK_RADIUS_SEC = 8.0

    enum class Label {
        SILENCE,
        VERSE,
        CHORUS,
        INTRO,
        OUTRO,
        INSTRUMENTAL,
        BRIDGE,
    }

    data class Section(
        val startMs: Long,
        val endMs: Long,
        val label: Label,
        val confidence: Float,
        val boundaryActivation: Float = -1f,
    )

    data class AudioWindow(
        val samples: FloatArray,
        val sampleRate: Int,
        val startMs: Long,
    )

    private val inferenceThreads: Int by lazy {
        (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
    }

    private val hannWindow: FloatArray by lazy {
        FloatArray(N_FFT) { i -> (0.5 - 0.5 * cos(2.0 * PI * i / N_FFT)).toFloat() }
    }

    @Volatile private var session: OrtSession? = null
    @Volatile private var boundOutputIdx: Int = 0
    @Volatile private var labelOutputIdx: Int = 1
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
        if (!AutomixModels.isModelPresent(AutomixModels.SECTIONS)) return null
        return runCatching {
            val path = File(AutomixModels.path(AutomixModels.SECTIONS)).absolutePath
            val sess = runCatching { open(path, OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                .recoverCatching { open(path, OrtSession.SessionOptions.OptLevel.BASIC_OPT) }
                .getOrThrow()
            try {
                val outNames = sess.outputNames.toList()
                val bIdx = outNames.indexOfFirst { it.equals("bound", ignoreCase = true) }
                val lIdx = outNames.indexOfFirst { it.equals("label", ignoreCase = true) }
                boundOutputIdx = if (bIdx >= 0) bIdx else 0
                labelOutputIdx = if (lIdx >= 0) lIdx else if (boundOutputIdx == 0) 1 else 0
                session = sess
                sess
            } catch (t: Throwable) {
                runCatching { sess.close() }
                throw t
            }
        }.onFailure { t ->
            setDiag("open ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "LinkSeg ONNX session unavailable ($lastDiagnostic)")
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

    fun analyzeWindows(
        windows: List<AudioWindow>,
        firstBeatOffsetMs: Long,
        periodMs: Double,
        totalDurationMs: Long,
    ): List<Section> {
        if (disabledByFatalError || windows.isEmpty() || periodMs <= 100.0 || totalDurationMs <= 2_000L) {
            return emptyList()
        }
        if (!AutomixModels.isModelPresent(AutomixModels.SECTIONS)) {
            setDiag("model missing")
            return emptyList()
        }
        return runCatching {
            analyzeWindowsInternal(windows, firstBeatOffsetMs, periodMs, totalDurationMs)
        }.onFailure { t ->
            setDiag("run ERR: ${t.javaClass.simpleName}: ${t.message?.take(48)}")
            Log.w(TAG, "LinkSeg inference failed ($lastDiagnostic)")
            if (t is LinkageError || t is NoClassDefFoundError || t is UnsatisfiedLinkError) {
                disabledByFatalError = true
            }
        }.getOrDefault(emptyList())
    }

    private data class ResampledSpan(
        val pcm22k: FloatArray,
        val startMs: Long,
        val endMs: Long,
    )

    private fun analyzeWindowsInternal(
        windows: List<AudioWindow>,
        firstBeatOffsetMs: Long,
        periodMs: Double,
        totalDurationMs: Long,
    ): List<Section> {
        val t0 = SystemClock.elapsedRealtime()
        val spans = windows
            .filter { it.samples.isNotEmpty() && it.sampleRate > 0 }
            .sortedBy { it.startMs }
            .map { w ->
                val pcm22k = if (abs(w.sampleRate - TARGET_SR) <= 50) {
                    w.samples
                } else {
                    AutomixNative.resample(w.samples, w.sampleRate.toDouble(), TARGET_SR.toDouble())
                        ?: OnnxKeyTracker.linearResample(w.samples, w.sampleRate, TARGET_SR)
                }
                val durMs = (pcm22k.size * 1000.0 / TARGET_SR).roundToLong()
                ResampledSpan(pcm22k, w.startMs, w.startMs + durMs)
            }
        if (spans.isEmpty()) return emptyList()

        val rawBeats = ArrayList<Pair<Double, ResampledSpan>>()
        for (span in spans) {
            val kStart = ceil((span.startMs - firstBeatOffsetMs) / periodMs).toLong().coerceAtLeast(0L)
            var tMs = firstBeatOffsetMs + kStart * periodMs
            if (span.startMs == 0L && (rawBeats.isEmpty() || rawBeats.first().first > 0.05)) {
                rawBeats.add(0.0 to span)
            }
            while (tMs < span.endMs && tMs < totalDurationMs) {
                val sec = tMs / 1000.0
                val quantSec = floor(sec * TARGET_SR / HOP) * HOP / TARGET_SR.toDouble()
                if (rawBeats.isEmpty() || quantSec - rawBeats.last().first >= 0.05) {
                    rawBeats.add(quantSec to span)
                }
                tMs += periodMs
            }
        }
        if (rawBeats.size < MIN_WINDOWS) {
            setDiag("few beats (${rawBeats.size})")
            return emptyList()
        }

        var stride = 1
        while ((rawBeats.size - 1) / stride + 1 > MAX_WINDOWS) stride *= 2
        val selected = ArrayList<Pair<Double, ResampledSpan>>((rawBeats.size - 1) / stride + 1)
        var idx = 0
        while (idx < rawBeats.size) {
            selected.add(rawBeats[idx])
            idx += stride
        }
        if (selected.size < MIN_WINDOWS) return emptyList()

        val n = selected.size
        val melBatch = FloatArray(n * MEL_ELEMENTS)
        val winBuf = FloatArray(WINDOW_SAMPLES)
        val re = FloatArray(N_FFT)
        val im = FloatArray(N_FFT)
        val beatTimesSec = DoubleArray(n)

        for (i in 0 until n) {
            val (sec, span) = selected[i]
            beatTimesSec[i] = sec
            val centerInSpan = floor((sec - span.startMs / 1000.0) * TARGET_SR).toInt()
            val src = span.pcm22k
            val lastIdx = src.size - 1
            val startOff = centerInSpan - HALF_WINDOW
            for (k in 0 until WINDOW_SAMPLES) {
                winBuf[k] = src[(startOff + k).coerceIn(0, lastIdx)]
            }
            computeMelWindow(winBuf, melBatch, i * MEL_ELEMENTS, re, im)
        }

        val (boundArr, labelArr) = synchronized(AutomixModels.onnxLock) {
            val sess = getOrOpenSessionLocked() ?: return emptyList()
            val env = OrtEnvironment.getEnvironment()
            val inputName = sess.inputNames.firstOrNull() ?: "mel"
            val shape = longArrayOf(n.toLong(), 1L, MEL_SIZE.toLong(), MEL_SIZE.toLong())
            OnnxTensor.createTensor(env, FloatBuffer.wrap(melBatch), shape).use { tensor ->
                sess.run(mapOf(inputName to tensor)).use { outputs ->
                    val bRaw = OnnxTensorIo.floatsOf(outputs.get(boundOutputIdx) as OnnxTensor)
                    val lRaw = OnnxTensorIo.floatsOf(outputs.get(labelOutputIdx) as OnnxTensor)
                    val bExpected = n - 1
                    val lExpected = n * Label.entries.size
                    if (bRaw.size < bExpected || lRaw.size < lExpected) {
                        return emptyList()
                    }
                    val b = FloatArray(bExpected) { bRaw[it] }
                    val l = FloatArray(lExpected) { lRaw[it] }
                    b to l
                }
            }
        }

        val sections = decodeSections(boundArr, labelArr, beatTimesSec, totalDurationMs / 1000.0)
        val elapsed = SystemClock.elapsedRealtime() - t0
        setDiag("OK ${elapsed}ms (${sections.size} sec, ${n}w)")
        return sections
    }

    internal fun computeMelWindow(
        pcm: FloatArray,
        output: FloatArray,
        outOffset: Int,
        re: FloatArray = FloatArray(N_FFT),
        im: FloatArray = FloatArray(N_FFT),
    ) {
        val hann = hannWindow
        val halfFft = N_FFT / 2
        for (frame in 0 until MEL_SIZE) {
            val frameBase = frame * HOP - halfFft
            for (s in 0 until N_FFT) {
                var srcIdx = frameBase + s
                if (srcIdx < 0) srcIdx = -srcIdx
                if (srcIdx >= WINDOW_SAMPLES) srcIdx = 2 * (WINDOW_SAMPLES - 1) - srcIdx
                re[s] = pcm[srcIdx.coerceIn(0, pcm.size - 1)] * hann[s]
                im[s] = 0f
            }
            AudioFft.transform(re, im)
            for (band in 0 until MEL_SIZE) {
                var power = 0.0
                val offStart = MEL_OFFSETS[band]
                val offEnd = MEL_OFFSETS[band + 1]
                for (wIdx in offStart until offEnd) {
                    val bin = MEL_BINS[wIdx]
                    val r = re[bin].toDouble()
                    val m = im[bin].toDouble()
                    power += MEL_VALUES[wIdx].toDouble() * (r * r + m * m)
                }
                output[outOffset + band * MEL_SIZE + frame] = (10.0 * log10(max(power, 1e-10))).toFloat()
            }
        }
    }

    internal fun decodeSections(
        bound: FloatArray,
        labelLogits: FloatArray,
        beatTimesSec: DoubleArray,
        durationSec: Double,
    ): List<Section> {
        val n = beatTimesSec.size
        val classCount = Label.entries.size
        if (n < MIN_WINDOWS || bound.size != n - 1 || labelLogits.size != n * classCount) {
            return emptyList()
        }
        val effectiveDur = max(durationSec, beatTimesSec.last() + 0.1)

        val diffs = DoubleArray(n - 1) { i -> (beatTimesSec[i + 1] - beatTimesSec[i]).coerceAtLeast(0.0) }
        val sortedDiffs = diffs.sortedArray()
        val medianStep = sortedDiffs[sortedDiffs.size / 2].coerceAtLeast(0.1)
        val gapThresholdSec = max(2.5, 3.0 * medianStep)

        val runs = ArrayList<IntRange>(4)
        var runStart = 0
        for (i in 0 until (n - 1)) {
            if (diffs[i] > gapThresholdSec) {
                runs.add(runStart..i)
                runStart = i + 1
            }
        }
        runs.add(runStart..(n - 1))

        val sections = ArrayList<Section>()
        val counts = IntArray(classCount)
        val meanSoftmax = FloatArray(classCount)
        val probs = FloatArray(classCount)

        fun emitSection(
            startRow: Int,
            endRowExclusive: Int,
            startSec: Double,
            endSec: Double,
            act: Float,
        ) {
            if (endRowExclusive <= startRow) return
            counts.fill(0)
            meanSoftmax.fill(0f)
            for (row in startRow until endRowExclusive) {
                val base = row * classCount
                var bestIdx = 0
                var bestVal = labelLogits[base]
                for (c in 1 until classCount) {
                    val v = labelLogits[base + c]
                    if (v > bestVal) {
                        bestVal = v
                        bestIdx = c
                    }
                }
                counts[bestIdx]++
                var sum = 0f
                for (c in 0 until classCount) {
                    val p = exp((labelLogits[base + c] - bestVal).toDouble()).toFloat()
                    probs[c] = p
                    sum += p
                }
                val inv = if (sum > 0f) 1f / sum else 0f
                for (c in 0 until classCount) {
                    meanSoftmax[c] += probs[c] * inv
                }
            }
            val rows = (endRowExclusive - startRow).toFloat()
            var winnerIdx = 0
            for (c in 1 until classCount) {
                if (counts[c] > counts[winnerIdx]) winnerIdx = c
            }
            val conf = (meanSoftmax[winnerIdx] / rows).coerceIn(0f, 1f)
            sections.add(
                Section(
                    startMs = (startSec * 1000.0).roundToLong().coerceAtLeast(0L),
                    endMs = (endSec * 1000.0).roundToLong().coerceAtLeast(0L),
                    label = Label.entries[winnerIdx],
                    confidence = conf,
                    boundaryActivation = act,
                )
            )
        }

        for ((runIdx, run) in runs.withIndex()) {
            val rStart = run.first
            val rEnd = run.last
            val isFirstRun = runIdx == 0
            val isLastRun = runIdx == runs.lastIndex
            val runStartSec = if (isFirstRun && beatTimesSec[rStart] <= gapThresholdSec) 0.0 else beatTimesSec[rStart]
            val runEndSec = if (isLastRun) effectiveDur else beatTimesSec[rEnd]
            val localSize = rEnd - rStart

            if (localSize < 3) {
                emitSection(rStart, rEnd + 1, runStartSec, runEndSec, -1f)
                continue
            }

            val localMid = DoubleArray(localSize) { k ->
                0.5 * (beatTimesSec[rStart + k] + beatTimesSec[rStart + k + 1])
            }
            val localPeaks = ArrayList<Int>()
            for (k in 1 until localSize - 1) {
                var left = 0
                var right = localSize - 1
                for (j in k downTo 1) {
                    if (localMid[k] - localMid[j] > PEAK_RADIUS_SEC) {
                        left = j - 1
                        break
                    }
                }
                for (j in k until localSize) {
                    if (localMid[j] - localMid[k] > PEAK_RADIUS_SEC) {
                        right = j - 1
                        break
                    }
                }
                var leftMax = 0f
                if (k - 1 > left) {
                    leftMax = Float.NEGATIVE_INFINITY
                    for (m in (left + 1) until k) {
                        val b = bound[rStart + m]
                        if (b > leftMax) leftMax = b
                    }
                }
                var rightMax = 0f
                if (k + 1 < right) {
                    rightMax = Float.NEGATIVE_INFINITY
                    for (m in (k + 1) until right) {
                        val b = bound[rStart + m]
                        if (b > rightMax) rightMax = b
                    }
                }
                val bVal = bound[rStart + k]
                if (bVal > 0f && bVal > leftMax && bVal > rightMax) {
                    localPeaks.add(k)
                }
            }

            if (localPeaks.isEmpty()) {
                emitSection(rStart, rEnd + 1, runStartSec, runEndSec, -1f)
            } else {
                val firstPeak = localPeaks.first()
                emitSection(rStart, rStart + firstPeak, runStartSec, localMid[firstPeak], -1f)
                for (pIdx in 1 until localPeaks.size) {
                    val prevPeak = localPeaks[pIdx - 1]
                    val curPeak = localPeaks[pIdx]
                    emitSection(
                        rStart + prevPeak,
                        rStart + curPeak,
                        localMid[prevPeak],
                        localMid[curPeak],
                        bound[rStart + prevPeak],
                    )
                }
                val lastPeak = localPeaks.last()
                emitSection(
                    rStart + lastPeak,
                    rEnd + 1,
                    localMid[lastPeak],
                    runEndSec,
                    bound[rStart + lastPeak],
                )
            }
        }
        return sections
    }

    internal fun refineMixInMs(
        sections: List<Section>,
        fallbackMixInMs: Long?,
        phraseAnchorMs: Long,
        periodMs: Float,
        maxIntroSkipMs: Long = 20_000L,
    ): Long? {
        if (sections.isEmpty() || periodMs <= 0f) return fallbackMixInMs
        val head = sections.first()
        if (head.startMs <= 2_500L && head.confidence >= 0.55f &&
            (head.label == Label.CHORUS || head.label == Label.VERSE)
        ) {
            return null
        }
        if (head.label == Label.INTRO || head.label == Label.SILENCE) {
            val body = sections.firstOrNull {
                it.startMs >= 2_000L && it.startMs <= maxIntroSkipMs &&
                    it.label != Label.INTRO && it.label != Label.SILENCE
            }
            if (body != null && body.confidence >= 0.40f) {
                val barMs = BeatAnalyzer.BEATS_PER_BAR * periodMs.toDouble()
                val k = ((body.startMs - phraseAnchorMs) / barMs).roundToLong().coerceAtLeast(0L)
                val snapped = (phraseAnchorMs + k * barMs).roundToLong()
                if (snapped in 1_500L..maxIntroSkipMs) return snapped
            }
        }
        return fallbackMixInMs
    }

    internal fun refineMixOutMs(
        sections: List<Section>,
        fallbackMixOutMs: Long?,
        tailStartMs: Long,
        durationMs: Long,
        phraseAnchorMs: Long,
        periodMs: Float,
        maxOutroCutMs: Long = 45_000L,
    ): Long? {
        if (sections.isEmpty() || periodMs <= 0f || durationMs <= 10_000L) return fallbackMixOutMs
        val earliestOutro = max(tailStartMs, durationMs - maxOutroCutMs)
        val latestOutro = durationMs - 4_000L
        val outro = sections.lastOrNull {
            (it.label == Label.OUTRO || it.label == Label.SILENCE) &&
                it.confidence >= 0.45f &&
                it.startMs in earliestOutro..latestOutro
        }
        if (outro != null) {
            val barMs = BeatAnalyzer.BEATS_PER_BAR * periodMs.toDouble()
            val k = ((outro.startMs - phraseAnchorMs) / barMs).roundToLong().coerceAtLeast(0L)
            val snapped = (phraseAnchorMs + k * barMs).roundToLong()
            if (snapped in earliestOutro..latestOutro) return snapped
        }
        if (fallbackMixOutMs != null) {
            val chorusHit = sections.firstOrNull {
                it.label == Label.CHORUS && it.confidence >= 0.55f &&
                    fallbackMixOutMs > it.startMs + 2_000L && fallbackMixOutMs < it.endMs - 2_000L
            }
            if (chorusHit != null && chorusHit.endMs in earliestOutro..(durationMs - 3_000L)) {
                val barMs = BeatAnalyzer.BEATS_PER_BAR * periodMs.toDouble()
                val k = ((chorusHit.endMs - phraseAnchorMs) / barMs).roundToLong().coerceAtLeast(0L)
                val snapped = (phraseAnchorMs + k * barMs).roundToLong()
                if (snapped in earliestOutro..(durationMs - 3_000L)) return snapped
            }
        }
        return fallbackMixOutMs
    }

    private val MEL_OFFSETS = intArrayOf(
        0, 2, 5, 9, 12, 15, 19, 23, 27, 31, 35, 40, 45, 50, 55, 60,
        66, 72, 78, 84, 91, 98, 105, 113, 121, 129, 138, 147, 156, 166, 177, 188,
        199, 211, 223, 236, 250, 264, 278, 293, 309, 326, 344, 362, 381, 401, 421, 443,
        466, 489, 514, 540, 567, 595, 624, 655, 687, 720, 755, 791, 829, 869, 910, 953,
        998,
    )

    private val MEL_BINS = intArrayOf(
        1, 2, 2, 3, 4, 3, 4, 5, 6, 5, 6, 7, 7, 8, 9, 8,
        9, 10, 11, 10, 11, 12, 13, 12, 13, 14, 15, 14, 15, 16, 17, 16,
        17, 18, 19, 18, 19, 20, 21, 22, 20, 21, 22, 23, 24, 23, 24, 25,
        26, 27, 25, 26, 27, 28, 29, 28, 29, 30, 31, 32, 30, 31, 32, 33,
        34, 35, 33, 34, 35, 36, 37, 38, 36, 37, 38, 39, 40, 41, 39, 40,
        41, 42, 43, 44, 42, 43, 44, 45, 46, 47, 48, 45, 46, 47, 48, 49,
        50, 51, 49, 50, 51, 52, 53, 54, 55, 52, 53, 54, 55, 56, 57, 58,
        59, 56, 57, 58, 59, 60, 61, 62, 63, 60, 61, 62, 63, 64, 65, 66,
        67, 64, 65, 66, 67, 68, 69, 70, 71, 72, 68, 69, 70, 71, 72, 73,
        74, 75, 76, 73, 74, 75, 76, 77, 78, 79, 80, 81, 77, 78, 79, 80,
        81, 82, 83, 84, 85, 86, 82, 83, 84, 85, 86, 87, 88, 89, 90, 91,
        92, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 93, 94, 95, 96,
        97, 98, 99, 100, 101, 102, 103, 98, 99, 100, 101, 102, 103, 104, 105, 106,
        107, 108, 109, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 110,
        111, 112, 113, 114, 115, 116, 117, 118, 119, 120, 121, 122, 116, 117, 118, 119,
        120, 121, 122, 123, 124, 125, 126, 127, 128, 129, 123, 124, 125, 126, 127, 128,
        129, 130, 131, 132, 133, 134, 135, 136, 130, 131, 132, 133, 134, 135, 136, 137,
        138, 139, 140, 141, 142, 143, 137, 138, 139, 140, 141, 142, 143, 144, 145, 146,
        147, 148, 149, 150, 151, 144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154,
        155, 156, 157, 158, 159, 152, 153, 154, 155, 156, 157, 158, 159, 160, 161, 162,
        163, 164, 165, 166, 167, 168, 160, 161, 162, 163, 164, 165, 166, 167, 168, 169,
        170, 171, 172, 173, 174, 175, 176, 177, 169, 170, 171, 172, 173, 174, 175, 176,
        177, 178, 179, 180, 181, 182, 183, 184, 185, 186, 178, 179, 180, 181, 182, 183,
        184, 185, 186, 187, 188, 189, 190, 191, 192, 193, 194, 195, 196, 187, 188, 189,
        190, 191, 192, 193, 194, 195, 196, 197, 198, 199, 200, 201, 202, 203, 204, 205,
        206, 197, 198, 199, 200, 201, 202, 203, 204, 205, 206, 207, 208, 209, 210, 211,
        212, 213, 214, 215, 216, 207, 208, 209, 210, 211, 212, 213, 214, 215, 216, 217,
        218, 219, 220, 221, 222, 223, 224, 225, 226, 227, 228, 217, 218, 219, 220, 221,
        222, 223, 224, 225, 226, 227, 228, 229, 230, 231, 232, 233, 234, 235, 236, 237,
        238, 239, 229, 230, 231, 232, 233, 234, 235, 236, 237, 238, 239, 240, 241, 242,
        243, 244, 245, 246, 247, 248, 249, 250, 251, 240, 241, 242, 243, 244, 245, 246,
        247, 248, 249, 250, 251, 252, 253, 254, 255, 256, 257, 258, 259, 260, 261, 262,
        263, 264, 252, 253, 254, 255, 256, 257, 258, 259, 260, 261, 262, 263, 264, 265,
        266, 267, 268, 269, 270, 271, 272, 273, 274, 275, 276, 277, 265, 266, 267, 268,
        269, 270, 271, 272, 273, 274, 275, 276, 277, 278, 279, 280, 281, 282, 283, 284,
        285, 286, 287, 288, 289, 290, 291, 278, 279, 280, 281, 282, 283, 284, 285, 286,
        287, 288, 289, 290, 291, 292, 293, 294, 295, 296, 297, 298, 299, 300, 301, 302,
        303, 304, 305, 292, 293, 294, 295, 296, 297, 298, 299, 300, 301, 302, 303, 304,
        305, 306, 307, 308, 309, 310, 311, 312, 313, 314, 315, 316, 317, 318, 319, 320,
        306, 307, 308, 309, 310, 311, 312, 313, 314, 315, 316, 317, 318, 319, 320, 321,
        322, 323, 324, 325, 326, 327, 328, 329, 330, 331, 332, 333, 334, 335, 336, 321,
        322, 323, 324, 325, 326, 327, 328, 329, 330, 331, 332, 333, 334, 335, 336, 337,
        338, 339, 340, 341, 342, 343, 344, 345, 346, 347, 348, 349, 350, 351, 352, 337,
        338, 339, 340, 341, 342, 343, 344, 345, 346, 347, 348, 349, 350, 351, 352, 353,
        354, 355, 356, 357, 358, 359, 360, 361, 362, 363, 364, 365, 366, 367, 368, 369,
        353, 354, 355, 356, 357, 358, 359, 360, 361, 362, 363, 364, 365, 366, 367, 368,
        369, 370, 371, 372, 373, 374, 375, 376, 377, 378, 379, 380, 381, 382, 383, 384,
        385, 386, 387, 370, 371, 372, 373, 374, 375, 376, 377, 378, 379, 380, 381, 382,
        383, 384, 385, 386, 387, 388, 389, 390, 391, 392, 393, 394, 395, 396, 397, 398,
        399, 400, 401, 402, 403, 404, 405, 388, 389, 390, 391, 392, 393, 394, 395, 396,
        397, 398, 399, 400, 401, 402, 403, 404, 405, 406, 407, 408, 409, 410, 411, 412,
        413, 414, 415, 416, 417, 418, 419, 420, 421, 422, 423, 424, 425, 406, 407, 408,
        409, 410, 411, 412, 413, 414, 415, 416, 417, 418, 419, 420, 421, 422, 423, 424,
        425, 426, 427, 428, 429, 430, 431, 432, 433, 434, 435, 436, 437, 438, 439, 440,
        441, 442, 443, 444, 445, 426, 427, 428, 429, 430, 431, 432, 433, 434, 435, 436,
        437, 438, 439, 440, 441, 442, 443, 444, 445, 446, 447, 448, 449, 450, 451, 452,
        453, 454, 455, 456, 457, 458, 459, 460, 461, 462, 463, 464, 465, 466, 446, 447,
        448, 449, 450, 451, 452, 453, 454, 455, 456, 457, 458, 459, 460, 461, 462, 463,
        464, 465, 466, 467, 468, 469, 470, 471, 472, 473, 474, 475, 476, 477, 478, 479,
        480, 481, 482, 483, 484, 485, 486, 487, 488, 467, 468, 469, 470, 471, 472, 473,
        474, 475, 476, 477, 478, 479, 480, 481, 482, 483, 484, 485, 486, 487, 488, 489,
        490, 491, 492, 493, 494, 495, 496, 497, 498, 499, 500, 501, 502, 503, 504, 505,
        506, 507, 508, 509, 510, 511,
    )

    private val MEL_VALUES = floatArrayOf(
        0.694179416f, 0.628119826f, 0.371880203f, 0.964948714f, 0.328431219f, 0.0350513123f, 0.671568811f, 0.704987586f,
        0.095481135f, 0.295012444f, 0.904518843f, 0.507785022f, 0.492214978f, 0.927359343f, 0.368481278f, 0.0726406798f,
        0.631518722f, 0.817682445f, 0.282519519f, 0.182317555f, 0.717480481f, 0.758076906f, 0.245622337f, 0.241923079f,
        0.754377663f, 0.744490802f, 0.253782362f, 0.255509168f, 0.746217608f, 0.773126781f, 0.303239256f, 0.226873219f,
        0.696760714f, 0.840423703f, 0.390476495f, 0.159576297f, 0.609523475f, 0.943052769f, 0.512197793f, 0.0813428089f,
        0.0569472313f, 0.487802207f, 0.918657184f, 0.665318727f, 0.252746254f, 0.334681302f, 0.747253776f, 0.846955895f,
        0.451890618f, 0.0568253472f, 0.153044119f, 0.548109412f, 0.94317466f, 0.676112413f, 0.297810704f, 0.323887587f,
        0.702189267f, 0.922924399f, 0.560674787f, 0.198425114f, 0.0770755932f, 0.439325243f, 0.801574886f, 0.843127728f,
        0.496251017f, 0.149374291f, 0.156872243f, 0.503748953f, 0.850625694f, 0.810877621f, 0.478718966f, 0.146560296f,
        0.189122364f, 0.521281004f, 0.853439689f, 0.822277129f, 0.504212916f, 0.186148703f, 0.177722886f, 0.495787084f,
        0.813851297f, 0.873682439f, 0.56911546f, 0.26454851f, 0.12631759f, 0.43088454f, 0.73545146f, 0.961679697f,
        0.670036674f, 0.37839362f, 0.0867505744f, 0.0383203067f, 0.329963356f, 0.62160641f, 0.913249433f, 0.803801775f,
        0.524534106f, 0.245266378f, 0.196198225f, 0.475465924f, 0.754733622f, 0.96744132f, 0.700022757f, 0.432604134f,
        0.165185556f, 0.0325586684f, 0.299977273f, 0.567395866f, 0.834814429f, 0.902105451f, 0.646035433f, 0.389965355f,
        0.133895308f, 0.0978945345f, 0.353964597f, 0.610034645f, 0.866104662f, 0.883009613f, 0.637805641f, 0.392601609f,
        0.147397622f, 0.116990387f, 0.362194389f, 0.607398391f, 0.852602363f, 0.906343699f, 0.671544135f, 0.436744541f,
        0.201944947f, 0.0936562866f, 0.328455865f, 0.563255489f, 0.798055053f, 0.968539476f, 0.743703246f, 0.518867016f,
        0.294030756f, 0.0691945031f, 0.031460505f, 0.256296754f, 0.481133014f, 0.705969274f, 0.930805504f, 0.850963175f,
        0.635668159f, 0.420373201f, 0.205078229f, 0.149036855f, 0.364331812f, 0.579626799f, 0.794921756f, 0.990216732f,
        0.784056246f, 0.577895701f, 0.371735215f, 0.1655747f, 0.00978327449f, 0.215943784f, 0.422104299f, 0.628264785f,
        0.834425271f, 0.96113652f, 0.763724804f, 0.566313088f, 0.368901402f, 0.171489671f, 0.0388634726f, 0.236275181f,
        0.433686912f, 0.631098628f, 0.828510344f, 0.975177884f, 0.786142528f, 0.597107232f, 0.408071935f, 0.219036624f,
        0.0300013181f, 0.0248221364f, 0.213857442f, 0.402892768f, 0.591928065f, 0.780963361f, 0.969998658f, 0.847714841f,
        0.666701555f, 0.485688239f, 0.304674953f, 0.123661637f, 0.152285144f, 0.333298445f, 0.514311731f, 0.695325077f,
        0.876338363f, 0.94508183f, 0.771749139f, 0.598416448f, 0.425083727f, 0.251751006f, 0.078418307f, 0.0549181662f,
        0.228250876f, 0.401583582f, 0.574916303f, 0.748248994f, 0.921581686f, 0.909113348f, 0.743136048f, 0.577158749f,
        0.41118145f, 0.245204166f, 0.0792268664f, 0.0908866823f, 0.256863981f, 0.422841251f, 0.58881855f, 0.754795849f,
        0.920773149f, 0.916930676f, 0.757996261f, 0.599061906f, 0.440127522f, 0.281193137f, 0.122258745f, 0.0830693468f,
        0.242003724f, 0.400938123f, 0.559872508f, 0.718806863f, 0.877741277f, 0.964880645f, 0.812690437f, 0.660500288f,
        0.50831008f, 0.356119871f, 0.203929678f, 0.0517394878f, 0.0351193547f, 0.187309548f, 0.339499742f, 0.49168992f,
        0.643880129f, 0.796070337f, 0.948260486f, 0.903811336f, 0.758078516f, 0.612345636f, 0.466612816f, 0.320879936f,
        0.175147101f, 0.029414244f, 0.0961886421f, 0.241921499f, 0.387654334f, 0.533387184f, 0.679120064f, 0.824852884f,
        0.970585763f, 0.888617277f, 0.749068499f, 0.60951972f, 0.469970912f, 0.330422103f, 0.190873325f, 0.0513245277f,
        0.111382723f, 0.250931501f, 0.39048031f, 0.530029118f, 0.669577897f, 0.809126675f, 0.948675454f, 0.915519655f,
        0.781892776f, 0.648265958f, 0.51463908f, 0.381012261f, 0.247385412f, 0.113758564f, 0.0844803452f, 0.218107194f,
        0.351734042f, 0.485360891f, 0.618987739f, 0.752614558f, 0.886241436f, 0.980974793f, 0.853018165f, 0.725061536f,
        0.597104847f, 0.469148219f, 0.34119159f, 0.213234946f, 0.0852783099f, 0.0190252084f, 0.14698185f, 0.274938494f,
        0.402895123f, 0.530851781f, 0.65880841f, 0.786765039f, 0.914721668f, 0.959132671f, 0.836605787f, 0.714078903f,
        0.591552019f, 0.469025135f, 0.346498251f, 0.223971367f, 0.101444483f, 0.0408673026f, 0.163394183f, 0.285921067f,
        0.408447951f, 0.530974865f, 0.653501749f, 0.776028633f, 0.898555517f, 0.979812145f, 0.862484396f, 0.745156586f,
        0.627828777f, 0.510500968f, 0.393173158f, 0.275845379f, 0.158517569f, 0.0411897749f, 0.0201878306f, 0.137515634f,
        0.254843444f, 0.372171223f, 0.489499032f, 0.606826842f, 0.724154651f, 0.841482401f, 0.95881021f, 0.92709285f,
        0.814743698f, 0.702394605f, 0.590045512f, 0.477696419f, 0.365347296f, 0.252998203f, 0.14064911f, 0.0283000004f,
        0.0729071796f, 0.185256287f, 0.297605395f, 0.409954488f, 0.522303581f, 0.634652674f, 0.747001767f, 0.85935092f,
        0.971700013f, 0.91951704f, 0.811934769f, 0.704352558f, 0.596770346f, 0.489188105f, 0.381605864f, 0.274023652f,
        0.166441426f, 0.0588591881f, 0.0804829746f, 0.188065201f, 0.295647442f, 0.403229654f, 0.510811865f, 0.618394136f,
        0.725976348f, 0.833558559f, 0.941140831f, 0.953344703f, 0.850328147f, 0.747311592f, 0.644295037f, 0.541278481f,
        0.438261896f, 0.335245341f, 0.232228771f, 0.129212201f, 0.0261956397f, 0.0466552898f, 0.149671853f, 0.252688408f,
        0.355704993f, 0.458721548f, 0.561738133f, 0.664754689f, 0.767771244f, 0.870787799f, 0.973804355f, 0.926438093f,
        0.82779187f, 0.729145586f, 0.630499363f, 0.531853139f, 0.433206886f, 0.334560633f, 0.235914394f, 0.137268141f,
        0.0386219062f, 0.0735619143f, 0.17220816f, 0.270854384f, 0.369500637f, 0.46814689f, 0.566793144f, 0.665439367f,
        0.764085591f, 0.862731874f, 0.961378098f, 0.942523241f, 0.848063767f, 0.753604352f, 0.659144878f, 0.564685464f,
        0.47022599f, 0.375766546f, 0.281307101f, 0.186847642f, 0.0923881978f, 0.0574767552f, 0.151936203f, 0.246395648f,
        0.340855092f, 0.435314566f, 0.52977401f, 0.624233425f, 0.718692899f, 0.813152373f, 0.907611787f, 0.998016655f,
        0.907565296f, 0.817113996f, 0.726662636f, 0.636211276f, 0.545759976f, 0.455308646f, 0.364857286f, 0.274405956f,
        0.183954626f, 0.0935032964f, 0.0030519634f, 0.00198336598f, 0.0924346969f, 0.182886034f, 0.273337364f, 0.363788694f,
        0.454240024f, 0.544691384f, 0.635142684f, 0.725594044f, 0.816045344f, 0.906496704f, 0.996948063f, 0.916309357f,
        0.829696298f, 0.743083239f, 0.65647018f, 0.569857061f, 0.483244002f, 0.396630943f, 0.310017854f, 0.22340478f,
        0.136791706f, 0.0501786284f, 0.083690621f, 0.170303702f, 0.256916761f, 0.34352985f, 0.430142909f, 0.516755998f,
        0.603369057f, 0.689982176f, 0.776595235f, 0.863208294f, 0.949821353f, 0.965111554f, 0.882173598f, 0.799235702f,
        0.716297746f, 0.633359849f, 0.550421953f, 0.467483997f, 0.384546101f, 0.301608175f, 0.218670249f, 0.135732323f,
        0.0527944043f, 0.034888465f, 0.117826387f, 0.200764313f, 0.283702224f, 0.366640151f, 0.449578077f, 0.532516003f,
        0.615453899f, 0.698391855f, 0.781329751f, 0.864267647f, 0.947205603f, 0.971135497f, 0.891716659f, 0.812297881f,
        0.732879043f, 0.653460205f, 0.574041367f, 0.494622558f, 0.41520375f, 0.335784942f, 0.256366104f, 0.176947296f,
        0.0975284725f, 0.0181096513f, 0.0288645085f, 0.108283326f, 0.187702149f, 0.267120957f, 0.346539795f, 0.425958604f,
        0.505377412f, 0.58479625f, 0.664215088f, 0.743633866f, 0.823052704f, 0.902471542f, 0.981890321f, 0.941292703f,
        0.865244329f, 0.789195955f, 0.713147581f, 0.637099206f, 0.561050832f, 0.485002428f, 0.408954054f, 0.33290568f,
        0.256857276f, 0.180808902f, 0.104760528f, 0.0287121441f, 0.0587072819f, 0.134755656f, 0.210804045f, 0.286852419f,
        0.362900794f, 0.438949198f, 0.514997542f, 0.591045976f, 0.66709435f, 0.743142724f, 0.819191098f, 0.895239472f,
        0.971287847f, 0.954672277f, 0.881850779f, 0.809029222f, 0.736207664f, 0.663386106f, 0.590564549f, 0.517743051f,
        0.444921494f, 0.372099936f, 0.299278378f, 0.226456851f, 0.153635293f, 0.0808137506f, 0.00799220614f, 0.0453276969f,
        0.118149243f, 0.190970793f, 0.263792336f, 0.336613894f, 0.409435421f, 0.482256979f, 0.555078506f, 0.627900064f,
        0.700721622f, 0.773543179f, 0.846364677f, 0.919186234f, 0.992007792f, 0.937921464f, 0.868189931f, 0.798458338f,
        0.728726745f, 0.658995152f, 0.589263558f, 0.519531965f, 0.449800372f, 0.380068779f, 0.310337186f, 0.240605608f,
        0.170874014f, 0.101142429f, 0.0314108394f, 0.0620785058f, 0.131810099f, 0.201541692f, 0.271273285f, 0.341004848f,
        0.410736442f, 0.480468035f, 0.550199628f, 0.619931221f, 0.689662814f, 0.759394407f, 0.829126f, 0.898857594f,
        0.968589187f, 0.963305414f, 0.896532953f, 0.829760551f, 0.762988091f, 0.69621563f, 0.629443169f, 0.562670708f,
        0.495898277f, 0.429125816f, 0.362353355f, 0.295580894f, 0.228808448f, 0.162036002f, 0.0952635482f, 0.0284910947f,
        0.0366945677f, 0.103467017f, 0.170239478f, 0.237011924f, 0.30378437f, 0.370556831f, 0.437329292f, 0.504101753f,
        0.570874214f, 0.637646616f, 0.704419076f, 0.771191537f, 0.837963998f, 0.904736459f, 0.97150892f, 0.963342965f,
        0.899403811f, 0.835464656f, 0.771525443f, 0.707586288f, 0.643647134f, 0.579707921f, 0.515768766f, 0.451829582f,
        0.387890399f, 0.323951244f, 0.26001206f, 0.196072891f, 0.132133707f, 0.0681945384f, 0.00425536232f, 0.0366570093f,
        0.100596182f, 0.164535359f, 0.228474542f, 0.292413712f, 0.356352895f, 0.42029205f, 0.484231234f, 0.548170388f,
        0.612109601f, 0.676048756f, 0.73998791f, 0.803927124f, 0.867866278f, 0.931805491f, 0.995744646f, 0.942848861f,
        0.88162291f, 0.82039696f, 0.759171069f, 0.697945118f, 0.636719167f, 0.575493217f, 0.514267325f, 0.453041375f,
        0.391815454f, 0.330589503f, 0.269363582f, 0.208137631f, 0.146911696f, 0.0856857672f, 0.0244598296f, 0.0571511462f,
        0.118377082f, 0.17960301f, 0.240828946f, 0.302054882f, 0.363280833f, 0.424506754f, 0.485732704f, 0.546958625f,
        0.608184576f, 0.669410467f, 0.730636418f, 0.791862369f, 0.853088319f, 0.91431421f, 0.975540161f, 0.964793921f,
        0.906165898f, 0.847537875f, 0.788909853f, 0.73028183f, 0.671653807f, 0.613025784f, 0.554397762f, 0.495769739f,
        0.437141716f, 0.378513694f, 0.319885671f, 0.261257648f, 0.202629626f, 0.144001588f, 0.085373573f, 0.0267455466f,
        0.0352060609f, 0.0938340873f, 0.15246211f, 0.211090133f, 0.26971817f, 0.328346193f, 0.386974216f, 0.445602238f,
        0.504230261f, 0.562858284f, 0.621486306f, 0.680114329f, 0.738742352f, 0.797370374f, 0.855998397f, 0.91462642f,
        0.973254442f, 0.969470203f, 0.913329661f, 0.857189059f, 0.801048458f, 0.744907856f, 0.688767314f, 0.632626712f,
        0.576486111f, 0.520345569f, 0.464204967f, 0.408064395f, 0.351923794f, 0.295783222f, 0.239642635f, 0.183502048f,
        0.127361476f, 0.0712208822f, 0.015080303f, 0.030529784f, 0.0866703689f, 0.142810956f, 0.198951527f, 0.255092114f,
        0.311232686f, 0.367373288f, 0.42351386f, 0.479654461f, 0.535795033f, 0.591935635f, 0.648076177f, 0.704216778f,
        0.76035738f, 0.816497922f, 0.872638524f, 0.928779125f, 0.984919727f, 0.960682333f, 0.906924427f, 0.853166461f,
        0.799408555f, 0.745650589f, 0.691892684f, 0.638134718f, 0.584376812f, 0.530618846f, 0.47686094f, 0.423103005f,
        0.369345069f, 0.315587133f, 0.261829197f, 0.208071247f, 0.154313311f, 0.100555375f, 0.0467974395f, 0.0393176526f,
        0.0930755883f, 0.146833524f, 0.20059146f, 0.254349381f, 0.308107316f, 0.361865252f, 0.415623188f, 0.469381124f,
        0.52313906f, 0.576897025f, 0.630654931f, 0.684412897f, 0.738170803f, 0.791928768f, 0.845686674f, 0.89944464f,
        0.953202546f, 0.99333483f, 0.941857994f, 0.890381157f, 0.838904321f, 0.787427485f, 0.735950649f, 0.684473813f,
        0.632996976f, 0.58152014f, 0.530043304f, 0.478566498f, 0.427089661f, 0.375612825f, 0.324135989f, 0.272659153f,
        0.221182317f, 0.16970548f, 0.118228637f, 0.0667518005f, 0.0152749633f, 0.00666514132f, 0.0581419766f, 0.109618813f,
        0.161095649f, 0.212572485f, 0.264049321f, 0.315526158f, 0.367002994f, 0.41847983f, 0.469956666f, 0.521433532f,
        0.572910368f, 0.624387205f, 0.675864041f, 0.727340877f, 0.778817713f, 0.830294549f, 0.881771386f, 0.933248222f,
        0.984725058f, 0.965334058f, 0.916041315f, 0.866748512f, 0.817455709f, 0.768162906f, 0.718870103f, 0.669577301f,
        0.620284498f, 0.570991695f, 0.521698892f, 0.472406089f, 0.423113286f, 0.373820484f, 0.324527681f, 0.275234908f,
        0.22594209f, 0.176649302f, 0.127356499f, 0.0780636966f, 0.0287708994f, 0.0346659161f, 0.0839587152f, 0.133251518f,
        0.182544306f, 0.231837109f, 0.281129926f, 0.330422699f, 0.379715502f, 0.429008305f, 0.478301108f, 0.527593911f,
        0.576886714f, 0.626179516f, 0.675472319f, 0.724765122f, 0.774057925f, 0.823350728f, 0.87264353f, 0.921936274f,
        0.971229076f, 0.980349004f, 0.933148086f, 0.885947168f, 0.83874625f, 0.791545391f, 0.744344473f, 0.697143555f,
        0.649942636f, 0.602741718f, 0.5555408f, 0.508339882f, 0.461138994f, 0.413938075f, 0.366737157f, 0.319536239f,
        0.272335351f, 0.225134432f, 0.177933514f, 0.130732611f, 0.0835317001f, 0.0363307856f, 0.019650992f, 0.066851899f,
        0.114052817f, 0.161253721f, 0.208454639f, 0.255655557f, 0.302856445f, 0.350057364f, 0.397258282f, 0.4444592f,
        0.491660088f, 0.538861036f, 0.586061895f, 0.633262813f, 0.680463731f, 0.727664649f, 0.774865568f, 0.822066486f,
        0.869267404f, 0.916468322f, 0.96366924f, 0.989591122f, 0.944393218f, 0.899195254f, 0.85399729f, 0.808799326f,
        0.763601422f, 0.718403459f, 0.673205495f, 0.628007531f, 0.582809627f, 0.537611663f, 0.4924137f, 0.447215766f,
        0.402017802f, 0.356819868f, 0.311621934f, 0.26642397f, 0.221226022f, 0.176028073f, 0.130830124f, 0.0856321752f,
        0.0404342301f, 0.0104088522f, 0.0556068011f, 0.100804746f, 0.146002695f, 0.191200644f, 0.236398593f, 0.281596541f,
        0.326794505f, 0.371992439f, 0.417190403f, 0.462388337f, 0.5075863f, 0.552784264f, 0.597982168f, 0.643180132f,
        0.688378096f, 0.733576f, 0.778773963f, 0.823971927f, 0.869169891f, 0.914367795f, 0.959565759f, 0.995438397f,
        0.952158391f, 0.908878386f, 0.865598381f, 0.822318375f, 0.77903831f, 0.735758305f, 0.692478299f, 0.649198294f,
        0.605918288f, 0.562638283f, 0.519358218f, 0.476078212f, 0.432798207f, 0.389518201f, 0.346238166f, 0.302958161f,
        0.259678125f, 0.21639812f, 0.1731181f, 0.129838094f, 0.0865580738f, 0.0432780534f,
    )
}
