package com.alananasss.kittytune.audio.automix

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import com.alananasss.kittytune.data.zapret.ZapretManager

object BeatAnalyzer {

    data class Result(
        val bpm: Float,
        val firstBeatOffsetMs: Long,
        val confidence: Float,
        val mixInPointMs: Long? = null,
        val mixOutPointMs: Long? = null,
        val keyPitchClass: Int? = null,
        val keyIsMinor: Boolean? = null,
        val downbeatOffsetMs: Long = 0L,
        val phraseOffsetMs: Long = 0L,
        val downbeatConfidence: Float = 0f,
        val phraseConfidence: Float = 0f,
        val energy: Float? = null,
        val vocalSegments: List<VocalActivityAnalyzer.VocalSegment> = emptyList(),
        val kickProfile: KickLockAnalyzer.KickProfile? = null,
        val bassSegments: List<BassSwapAnalyzer.BassSegment> = emptyList(),
        val chromaSegments: List<BassSwapAnalyzer.ChromaSegment> = emptyList(),
        val usedOnnx: Boolean = false,
        val tailFirstBeatOffsetMs: Long? = null,
        val tailDownbeatOffsetMs: Long? = null,
        val tailPhraseOffsetMs: Long? = null,
        val silenceSpans: List<LongRange> = emptyList(),
        val energySegments: List<EnergySegment> = emptyList(),
        val styleEmbedding: FloatArray? = null,
        val measuredLufs: Float? = null,
        val measuredPeakDb: Float? = null,
        val measuredLoudnessSec: Float = 0f,
        val sections: List<OnnxSectionTracker.Section> = emptyList(),
    )

    class EnergySegment(val startMs: Long, val values: FloatArray)

    private const val TAG = "BeatAnalyzer"

    private val TITLE_BPM_REGEX = Regex("""\b(\d{2,3}(?:[.,]\d)?)\s*bpm\b""", RegexOption.IGNORE_CASE)

    fun disambiguateOctaveWithTitle(measuredBpm: Float, title: String?): Float {
        if (measuredBpm <= 0f || title.isNullOrBlank()) return measuredBpm
        val hint: Float = TITLE_BPM_REGEX.find(title)?.groupValues?.getOrNull(1)
            ?.replace(',', '.')?.toFloatOrNull()?.takeIf { it in 60f..220f }
            ?: run {
                val lower = title.lowercase()
                when {
                    lower.contains("drum and bass") || lower.contains("dnb") || lower.contains("d&b") -> 174f
                    lower.contains("hardtekk") || lower.contains("tekk") -> 160f
                    lower.contains("psytrance") || lower.contains("psy trance") -> 142f
                    else -> return measuredBpm
                }
            }
        if (abs(measuredBpm - hint) <= 3f) return measuredBpm
        for (factor in floatArrayOf(2f, 0.5f)) {
            val candidate = measuredBpm * factor
            if (candidate in 60f..220f && abs(candidate - hint) <= 3.5f) {
                return candidate
            }
        }
        return measuredBpm
    }

    fun rescaleResultForOctaveFold(result: Result, newBpm: Float): Result {
        if (newBpm <= 0f || result.bpm <= 0f || abs(newBpm - result.bpm) < 0.05f) return result
        val newPeriod = 60_000.0 / newBpm.toDouble()
        val newBarMs = newPeriod * BEATS_PER_BAR

        fun positiveMod(v: Double, m: Double): Double = ((v % m) + m) % m

        val baseDownbeat = if (result.downbeatConfidence >= 0.30f) {
            result.downbeatOffsetMs.toDouble()
        } else {
            result.firstBeatOffsetMs.toDouble()
        }
        val newFirstBeat = positiveMod(baseDownbeat, newPeriod)
        val newDownbeat = if (result.downbeatConfidence >= 0.30f) {
            val dbOffsetBeats = Math.floorMod(
                ((baseDownbeat - newFirstBeat) / newPeriod).roundToLong(),
                BEATS_PER_BAR.toLong(),
            )
            newFirstBeat + dbOffsetBeats * newPeriod
        } else {
            newFirstBeat
        }
        val newPhrase = if (result.phraseConfidence > 0.25f) {
            val phBars = Math.floorMod(
                ((result.phraseOffsetMs - newDownbeat) / newBarMs).roundToLong(),
                BARS_PER_PHRASE.toLong(),
            )
            newDownbeat + phBars * newBarMs
        } else {
            newDownbeat
        }

        fun snapTailAnchor(origMs: Long?, gridAnchor: Double, stepMs: Double): Long? {
            if (origMs == null) return null
            val k = ((origMs - gridAnchor) / stepMs).roundToLong().coerceAtLeast(0L)
            return (gridAnchor + k * stepMs).roundToLong().coerceAtLeast(0L)
        }

        val newTailBeat = snapTailAnchor(result.tailFirstBeatOffsetMs, newFirstBeat, newPeriod)
        val newTailDownbeat = if (result.tailDownbeatOffsetMs != null) {
            val ref = result.tailDownbeatOffsetMs.toDouble()
            val tb = newTailBeat?.toDouble() ?: ref
            val k = kotlin.math.ceil((tb - ref) / newBarMs).toLong()
            val aligned = ref + k * newBarMs
            val bIdx = ((aligned - newFirstBeat) / newPeriod).roundToLong().coerceAtLeast(0L)
            (newFirstBeat + bIdx * newPeriod).roundToLong().coerceAtLeast(0L)
        } else null
        val newTailPhrase = if (result.tailPhraseOffsetMs != null && newTailDownbeat != null) {
            val phBars = Math.floorMod(
                ((result.tailPhraseOffsetMs - newTailDownbeat) / newBarMs).roundToLong(),
                BARS_PER_PHRASE.toLong(),
            )
            (newTailDownbeat + phBars * newBarMs).roundToLong().coerceAtLeast(0L)
        } else null

        return result.copy(
            bpm = newBpm,
            firstBeatOffsetMs = newFirstBeat.roundToLong().coerceAtLeast(0L),
            downbeatOffsetMs = newDownbeat.roundToLong().coerceAtLeast(0L),
            phraseOffsetMs = newPhrase.roundToLong().coerceAtLeast(0L),
            tailFirstBeatOffsetMs = newTailBeat,
            tailDownbeatOffsetMs = newTailDownbeat,
            tailPhraseOffsetMs = newTailPhrase,
            kickProfile = null,
        )
    }

    private const val FFT_SIZE = 1024
    private const val HOP_SIZE = 512
    private const val MIN_BPM = 60f
    private const val MAX_BPM = 195f

    private const val WINDOW_US = 24_000_000L

    private const val HEAD_WINDOW_US = 20_000_000L
    private const val TAIL_WINDOW_US = 24_000_000L
    private const val SILENCE_SCAN_END_US = 45_000_000L

    private const val MIN_CANONICAL_BPM = 90f
    private const val MAX_CANONICAL_BPM = 190f

    private const val PREFERRED_BPM = 124f
    private const val TEMPO_PRIOR_OCTAVES = 1.10f

    const val BEATS_PER_BAR = 4
    const val BARS_PER_PHRASE = 4
    const val BEATS_PER_PHRASE = BEATS_PER_BAR * BARS_PER_PHRASE

    private const val ENERGY_BLOCK_MS = 500
    private const val MAX_INTRO_SKIP_MS = 20_000L
    private const val MAX_OUTRO_CUT_MS = 45_000L

    private const val MAX_FETCH_BYTES = 5L * 1024 * 1024

    private val httpClient: OkHttpClient by lazy {
        ZapretManager.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(22, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun analyzeUri(
        context: Context,
        uri: Uri,
        shouldCancel: () -> Boolean = { false },
    ): Result? =
        analyze(shouldCancel) { extractor -> extractor.setDataSource(context, uri, null) }

    fun analyzeFile(
        filePath: String,
        shouldCancel: () -> Boolean = { false },
    ): Result? =
        analyze(shouldCancel) { extractor -> extractor.setDataSource(filePath) }

    class CachedAnalysis(val result: Result?, val complete: Boolean)

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun analyzeDrmStream(
        context: Context,
        streamUrl: String,
        licenseAuthToken: String? = null,
        totalDurationMs: Long = 0L,
        shouldCancel: () -> Boolean = { false },
    ): CachedAnalysis? {
        Log.d(TAG, "Starting DRM stream beat analysis: url=$streamUrl, hasToken=${!licenseAuthToken.isNullOrEmpty()}, durationMs=$totalDurationMs")

        val windowMs = WINDOW_US / 1000L
        val preferredSeekMs = if (totalDurationMs > 45_000L) {
            (totalDurationMs / 2L - windowMs / 2L).coerceAtLeast(0L)
        } else 0L
        var usedMiddleSeek = preferredSeekMs > 0L
        var pcm = ExoBeatDecoder.decodeMono(
            context = context,
            streamUrl = streamUrl,
            licenseAuthToken = licenseAuthToken,
            seekToMs = preferredSeekMs,
            maxDurationMs = windowMs,
            shouldCancel = shouldCancel
        )
        if ((pcm == null || pcm.samples.size < FFT_SIZE * 8) && preferredSeekMs > 0L && !shouldCancel()) {
            Log.d(TAG, "ExoBeatDecoder middle pass had ${pcm?.samples?.size ?: 0} samples; retrying from 0:00")
            usedMiddleSeek = false
            pcm = ExoBeatDecoder.decodeMono(
                context = context,
                streamUrl = streamUrl,
                licenseAuthToken = licenseAuthToken,
                seekToMs = 0L,
                maxDurationMs = windowMs,
                shouldCancel = shouldCancel
            )
        }

        if (pcm == null || pcm.samples.size < FFT_SIZE * 8) {
            Log.w(TAG, "ExoBeatDecoder pass failed or had insufficient samples (${pcm?.samples?.size ?: 0})")
            return null
        }
        val effectiveDurationMs = max(totalDurationMs, pcm.streamDurationMs)

        if (shouldCancel()) return null
        val useOnnxBeat = AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady
        val useOnnxVocal = AutomixEngineConfig.useOnnxModels() && AutomixModels.isVocalsReady
        val useOnnxKey = AutomixEngineConfig.useOnnxKey()
        val useOnnxStyle = AutomixEngineConfig.useOnnxVibe()
        val useOnnxStems = AutomixEngineConfig.useOnnxStems()
        val useOnnxSections = AutomixEngineConfig.useOnnxSections()
        val styleEmbedding = if (useOnnxStyle && !shouldCancel()) {
            OnnxStyleTracker.extractEmbedding(pcm.samples, pcm.sampleRate)
        } else null
        var usedOnnxBeat = false
        val vocalSegments = ArrayList<VocalActivityAnalyzer.VocalSegment>()
        val bassSegments = ArrayList<BassSwapAnalyzer.BassSegment>()
        val chromaSegments = ArrayList<BassSwapAnalyzer.ChromaSegment>()
        val silenceSpans = ArrayList<LongRange>()
        val energySegments = ArrayList<EnergySegment>()
        val midStartMs = pcm.actualStartUs / 1000L
        val bodyRefRms = bodyReferenceRms(pcm.samples, pcm.sampleRate)
        val midVocal = analyzeVocalsForWindow(pcm.samples, pcm.sampleRate, midStartMs, useOnnxVocal && !shouldCancel(), alignToEnd = false)
            ?: VocalActivityAnalyzer.analyze(pcm.samples, pcm.sampleRate, midStartMs)
        midVocal?.let(vocalSegments::add)
        BassSwapAnalyzer.analyze(pcm.samples, pcm.sampleRate, midStartMs)?.let(bassSegments::add)
        BassSwapAnalyzer.chromaOf(pcm.samples, pcm.sampleRate, midStartMs)?.let(chromaSegments::add)
        silenceSpans.addAll(detectSilenceSpans(pcm.samples, pcm.sampleRate, midStartMs))
        computeEnergySegment(pcm.samples, pcm.sampleRate, midStartMs, bodyRefRms)?.let(energySegments::add)

        if (shouldCancel()) return null
        val onnxGrid = if (useOnnxBeat) OnnxBeatTracker.analyzeWindow(pcm.samples, pcm.sampleRate, midStartMs) else null
        if (onnxGrid != null) usedOnnxBeat = true
        var grid = onnxGrid ?: computeGrid(pcm.samples, pcm.sampleRate, midStartMs) ?: return null
        var classicalTailGrid: Grid? = null

        val headSamples = if (usedMiddleSeek && !shouldCancel()) {
            runCatching {
                ExoBeatDecoder.decodeMono(
                    context = context,
                    streamUrl = streamUrl,
                    licenseAuthToken = licenseAuthToken,
                    seekToMs = 0L,
                    maxDurationMs = HEAD_WINDOW_US / 1000L,
                    timeoutMs = 10_000L,
                    shouldCancel = shouldCancel
                )
            }.getOrNull()
        } else pcm

        var tailPcm: ExoBeatDecoder.DecodedMonoPcm? = null
        if (effectiveDurationMs > 45_000L && !shouldCancel()) {
            val tailSeekMs = max(0L, effectiveDurationMs - (TAIL_WINDOW_US / 1000L))
            try {
                tailPcm = ExoBeatDecoder.decodeMono(
                    context = context,
                    streamUrl = streamUrl,
                    licenseAuthToken = licenseAuthToken,
                    seekToMs = tailSeekMs,
                    maxDurationMs = TAIL_WINDOW_US / 1000L,
                    timeoutMs = 10_000L,
                    shouldCancel = shouldCancel
                )?.takeIf { it.complete }
            } catch (e: Exception) {
                Log.d(TAG, "DRM stream outro scan skipped: ${e.message}")
            }
        }

        var headGrid: Grid? = null
        var headStartMs = 0L
        if (headSamples != null && headSamples !== pcm && headSamples.samples.size >= FFT_SIZE * 8) {
            headStartMs = headSamples.actualStartUs / 1000L
            val runHeadOnnx = useOnnxBeat && (!usedOnnxBeat || grid.confidence < 0.75f)
            headGrid = if (runHeadOnnx) {
                OnnxBeatTracker.analyzeWindow(headSamples.samples, headSamples.sampleRate, headStartMs)
                    ?: computeGrid(headSamples.samples, headSamples.sampleRate, headStartMs)
            } else {
                computeGrid(headSamples.samples, headSamples.sampleRate, headStartMs)
            }
        }

        if (!usedOnnxBeat && grid.confidence < 0.45f) {
            val tailGrid = tailPcm?.takeIf { it.samples.size >= FFT_SIZE * 8 }
                ?.let { computeGrid(it.samples, it.sampleRate, it.actualStartUs / 1000L) }
            classicalTailGrid = tailGrid
            val midGrid = grid
            val consensus = chooseConsensusGrid(midGrid, headGrid, tailGrid)
            grid = reanchorConsensusToHead(consensus, midGrid, headGrid, tailGrid)
        }
        if (headGrid != null && headGrid.confidence >= 0.45f) {
            grid = mergeHeadWindow(grid, midStartMs, headGrid, headStartMs)
        }
        var tailAnchors: TailAnchors? = null
        if (tailPcm != null && tailPcm.samples.size >= FFT_SIZE * 8) {
            val tailStartMs = tailPcm.actualStartUs / 1000L
            val tailGrid = if (useOnnxBeat) {
                OnnxBeatTracker.analyzeWindow(tailPcm.samples, tailPcm.sampleRate, tailStartMs)
                    ?: classicalTailGrid
                    ?: computeGrid(tailPcm.samples, tailPcm.sampleRate, tailStartMs)
            } else {
                classicalTailGrid ?: computeGrid(tailPcm.samples, tailPcm.sampleRate, tailStartMs)
            }
            if (tailGrid != null && tailGrid.confidence >= 0.45f) {
                val merged = mergeTailWindow(grid, midStartMs, tailGrid, tailStartMs)
                grid = merged.first
                tailAnchors = merged.second
            }
        }
        val key = (if (useOnnxKey && !shouldCancel()) {
            val keyExcerpts = buildList {
                if (headSamples != null && headSamples !== pcm && headSamples.sampleRate == pcm.sampleRate) {
                    add(headSamples.samples)
                }
                add(pcm.samples)
                if (tailPcm != null && tailPcm !== pcm && tailPcm.sampleRate == pcm.sampleRate) {
                    add(tailPcm.samples)
                }
            }
            OnnxKeyTracker.estimateKeyExcerpts(keyExcerpts, pcm.sampleRate)
        } else null) ?: estimateKey(pcm.samples, pcm.sampleRate)

        val bpm = grid.bpm
        val periodMs = grid.periodMs.toFloat()

        val kickAccumulator = KickLockAnalyzer.Accumulator()
        kickAccumulator.add(pcm.samples, pcm.sampleRate, midStartMs, grid.firstBeatOffsetMs, grid.periodMs)

        val mixInPointMs = if (headSamples != null && headSamples.samples.size >= FFT_SIZE * 4) {
            if (headSamples !== pcm) {
                val headStartMs = headSamples.actualStartUs / 1000L
                val headVocBase = analyzeVocalsForWindow(headSamples.samples, headSamples.sampleRate, headStartMs, useOnnxVocal && !shouldCancel(), alignToEnd = false)
                val headBassBase = BassSwapAnalyzer.analyze(headSamples.samples, headSamples.sampleRate, headStartMs)
                val (headVocRef, headBassRef) = refineTransitionWithScnet(
                    headSamples.samples, headSamples.sampleRate, headStartMs, alignToEnd = false,
                    enabled = useOnnxStems && !shouldCancel(), vocal = headVocBase, bass = headBassBase,
                )
                headVocRef?.let(vocalSegments::add)
                headBassRef?.let(bassSegments::add)
                BassSwapAnalyzer.chromaOf(headSamples.samples, headSamples.sampleRate, headStartMs)?.let(chromaSegments::add)
                silenceSpans.addAll(detectSilenceSpans(headSamples.samples, headSamples.sampleRate, headStartMs))
                computeEnergySegment(headSamples.samples, headSamples.sampleRate, headStartMs, bodyRefRms)?.let(energySegments::add)
                kickAccumulator.add(headSamples.samples, headSamples.sampleRate, headStartMs, grid.firstBeatOffsetMs, grid.periodMs)
            }
            detectMixIn(
                energyEnvelope(headSamples.samples, headSamples.sampleRate),
                grid.phraseOffsetMs,
                periodMs
            )
        } else null

        var mixOutPointMs: Long? = null
        if (tailPcm != null && tailPcm.samples.size >= FFT_SIZE * 4) {
            val tailEnv = energyEnvelope(tailPcm.samples, tailPcm.sampleRate)
            val tailStartMs = tailPcm.actualStartUs / 1000L
            val tailVocBase = analyzeVocalsForWindow(tailPcm.samples, tailPcm.sampleRate, tailStartMs, useOnnxVocal && !shouldCancel(), alignToEnd = true)
            val tailBassBase = BassSwapAnalyzer.analyze(tailPcm.samples, tailPcm.sampleRate, tailStartMs)
            val (tailVocRef, tailBassRef) = refineTransitionWithScnet(
                tailPcm.samples, tailPcm.sampleRate, tailStartMs, alignToEnd = true,
                enabled = useOnnxStems && !shouldCancel(), vocal = tailVocBase, bass = tailBassBase,
            )
            tailVocRef?.let(vocalSegments::add)
            tailBassRef?.let(bassSegments::add)
            BassSwapAnalyzer.chromaOf(tailPcm.samples, tailPcm.sampleRate, tailStartMs)?.let(chromaSegments::add)
            silenceSpans.addAll(detectSilenceSpans(tailPcm.samples, tailPcm.sampleRate, tailStartMs))
            computeEnergySegment(tailPcm.samples, tailPcm.sampleRate, tailStartMs, bodyRefRms)?.let(energySegments::add)
            kickAccumulator.add(tailPcm.samples, tailPcm.sampleRate, tailStartMs, grid.firstBeatOffsetMs, grid.periodMs)
            mixOutPointMs = detectMixOut(tailEnv, tailStartMs, effectiveDurationMs, tailAnchors?.phraseMs ?: grid.phraseOffsetMs, periodMs)
            Log.d(TAG, "DRM stream mix-out point detected: $mixOutPointMs ms")
        }

        val scanEndMs = SILENCE_SCAN_END_US / 1000L
        val headEndMs = HEAD_WINDOW_US / 1000L
        if (effectiveDurationMs > headEndMs + 5_000L && !shouldCancel()) {
            val maxEntryScanMs = (min(effectiveDurationMs, scanEndMs) - headEndMs).coerceAtLeast(0L)
            if (maxEntryScanMs >= 1_000L) {
                runCatching {
                    ExoBeatDecoder.decodeMono(
                        context = context,
                        streamUrl = streamUrl,
                        licenseAuthToken = licenseAuthToken,
                        seekToMs = headEndMs,
                        maxDurationMs = maxEntryScanMs,
                        timeoutMs = 6_000L,
                        shouldCancel = shouldCancel,
                    )
                }.getOrNull()?.let { entryScan ->
                    val entryStartMs = entryScan.actualStartUs / 1000L
                    silenceSpans.addAll(
                        detectSilenceSpans(entryScan.samples, entryScan.sampleRate, entryStartMs)
                    )
                    computeEnergySegment(entryScan.samples, entryScan.sampleRate, entryStartMs, bodyRefRms)
                        ?.let(energySegments::add)
                    if (!shouldCancel()) {
                        analyzeVocalsForWindow(
                            entryScan.samples, entryScan.sampleRate, entryStartMs,
                            useOnnxVocal && !shouldCancel(), alignToEnd = false,
                        )?.let(vocalSegments::add)
                        BassSwapAnalyzer.analyze(entryScan.samples, entryScan.sampleRate, entryStartMs)
                            ?.let(bassSegments::add)
                    }
                }
            }
        }

        var finalMixInMs = mixInPointMs
        var finalMixOutMs = mixOutPointMs
        var detectedSections: List<OnnxSectionTracker.Section> = emptyList()
        if (useOnnxSections && !shouldCancel() && effectiveDurationMs > 10_000L) {
            val secWindows = ArrayList<OnnxSectionTracker.AudioWindow>(3)
            if (headSamples != null && headSamples !== pcm) {
                secWindows.add(OnnxSectionTracker.AudioWindow(headSamples.samples, headSamples.sampleRate, headSamples.actualStartUs / 1000L))
            }
            secWindows.add(OnnxSectionTracker.AudioWindow(pcm.samples, pcm.sampleRate, midStartMs))
            if (tailPcm != null) {
                secWindows.add(OnnxSectionTracker.AudioWindow(tailPcm.samples, tailPcm.sampleRate, tailPcm.actualStartUs / 1000L))
            }
            val secs = OnnxSectionTracker.analyzeWindows(
                windows = secWindows,
                firstBeatOffsetMs = grid.firstBeatOffsetMs,
                periodMs = grid.periodMs,
                totalDurationMs = effectiveDurationMs,
            )
            if (secs.isNotEmpty()) {
                detectedSections = secs
                finalMixInMs = OnnxSectionTracker.refineMixInMs(
                    sections = secs,
                    fallbackMixInMs = finalMixInMs,
                    phraseAnchorMs = grid.phraseOffsetMs,
                    periodMs = periodMs,
                    maxIntroSkipMs = MAX_INTRO_SKIP_MS,
                )
                if (tailPcm != null) {
                    finalMixOutMs = OnnxSectionTracker.refineMixOutMs(
                        sections = secs,
                        fallbackMixOutMs = finalMixOutMs,
                        tailStartMs = tailPcm.actualStartUs / 1000L,
                        durationMs = effectiveDurationMs,
                        phraseAnchorMs = tailAnchors?.phraseMs ?: grid.phraseOffsetMs,
                        periodMs = periodMs,
                        maxOutroCutMs = MAX_OUTRO_CUT_MS,
                    )
                }
            }
        }

        val lufsWindows = ArrayList<FloatArray>(3).apply {
            if (headSamples != null && headSamples !== pcm && headSamples.sampleRate == pcm.sampleRate) add(headSamples.samples)
            add(pcm.samples)
            if (tailPcm != null && tailPcm.sampleRate == pcm.sampleRate) add(tailPcm.samples)
        }
        val lufsTriple = measureLoudnessSafe(lufsWindows, pcm.sampleRate)
        val result = Result(
            bpm = bpm,
            firstBeatOffsetMs = grid.firstBeatOffsetMs,
            confidence = grid.confidence,
            mixInPointMs = finalMixInMs,
            mixOutPointMs = finalMixOutMs,
            keyPitchClass = key?.first,
            keyIsMinor = key?.second,
            downbeatOffsetMs = grid.downbeatOffsetMs,
            phraseOffsetMs = grid.phraseOffsetMs,
            downbeatConfidence = grid.downbeatConfidence,
            phraseConfidence = grid.phraseConfidence,
            energy = bodyEnergy(pcm.samples, bpm),
            vocalSegments = vocalSegments,
            kickProfile = kickAccumulator.build(),
            bassSegments = bassSegments,
            chromaSegments = chromaSegments,
            usedOnnx = usedOnnxBeat,
            tailFirstBeatOffsetMs = tailAnchors?.beatMs,
            tailDownbeatOffsetMs = tailAnchors?.downbeatMs,
            tailPhraseOffsetMs = tailAnchors?.phraseMs,
            silenceSpans = mergeSilenceSpans(silenceSpans),
            energySegments = energySegments,
            styleEmbedding = styleEmbedding,
            measuredLufs = lufsTriple?.first,
            measuredPeakDb = lufsTriple?.second,
            measuredLoudnessSec = lufsTriple?.third ?: 0f,
            sections = detectedSections,
        )
        return CachedAnalysis(result, complete = true)
    }

    fun analyzeStream(
        url: String,
        tempDir: File,
        headers: Map<String, String>? = null,
        context: Context? = null,
        licenseAuthToken: String? = null,
        totalDurationMs: Long = 0L,
        shouldCancel: () -> Boolean = { false },
    ): CachedAnalysis? {
        if (context != null && (!licenseAuthToken.isNullOrEmpty() || url.contains("cenc") || url.contains("encrypted-hls"))) {
            Log.d(TAG, "Directly using ExoBeatDecoder for DRM/CENC stream ($url)")
            return analyzeDrmStream(context, url, licenseAuthToken, totalDurationMs, shouldCancel)
        }

        val tempFile = File(tempDir, "beat_${url.hashCode().toLong() and 0xFFFFFFFFL}.tmp")
        try {
            var copied = 0L
            var reachedEnd = false
            var cancelledDuringFetch = false

            val requestBuilder = Request.Builder().url(url)
            headers?.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
            val request = requestBuilder.build()

            val call = httpClient.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.d(TAG, "Stream fetch for $url failed with HTTP ${response.code}")
                        return null
                    }
                    val body = response.body ?: return null
                    val inputStream = body.byteStream()
                    FileOutputStream(tempFile).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (copied < MAX_FETCH_BYTES) {
                            if (shouldCancel()) {
                                cancelledDuringFetch = true
                                Log.d(TAG, "Stream fetch cancelled at $copied bytes; aborting analysis")
                                break
                            }
                            val read = inputStream.read(buf, 0, buf.size)
                            if (read < 0) {
                                reachedEnd = true
                                break
                            }
                            out.write(buf, 0, read)
                            copied += read
                        }
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Stream fetch for $url stopped at $copied bytes (${e.message})")
            }

            if (cancelledDuringFetch || shouldCancel()) {
                return null
            }
            Log.d(TAG, "Stream fetch: $copied bytes, complete=$reachedEnd")
            if (copied in 1..256 * 1024) {
                val header = try {
                    val bytes = tempFile.readBytes().take(200).toByteArray()
                    String(bytes)
                } catch (_: Exception) { "" }

                if (header.startsWith("#EXTM3U")) {
                    Log.d(TAG, "Fetched file is HLS playlist; delegating full stream analysis...")
                    if (context != null) {
                        return analyzeDrmStream(context, url, licenseAuthToken, totalDurationMs, shouldCancel)
                    }
                    val text = try { tempFile.readText() } catch (_: Exception) { "" }
                    if (text.contains("METHOD=SAMPLE-AES") || text.contains("METHOD=AES-128") || text.contains("init.mp4")) {
                        return null
                    }
                    val segmentLine = text.lines().firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                    if (!segmentLine.isNullOrEmpty()) {
                        val segmentUrl = if (segmentLine.startsWith("http")) segmentLine else {
                            val base = url.substringBeforeLast('/') + "/"
                            base + segmentLine
                        }
                        Log.d(TAG, "Fetching single HLS audio segment fallback (partial): $segmentUrl")
                        try {
                            val segReq = Request.Builder().url(segmentUrl).build()
                            httpClient.newCall(segReq).execute().use { segResp ->
                                if (segResp.isSuccessful) {
                                    val segBody = segResp.body ?: return null
                                    FileOutputStream(tempFile).use { out ->
                                        segBody.byteStream().copyTo(out)
                                    }
                                    copied = tempFile.length()
                                    reachedEnd = false
                                    Log.d(TAG, "Fetched HLS segment (partial): $copied bytes")
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed fetching HLS segment: ${e.message}")
                            return null
                        }
                    }
                }
            }

            if (shouldCancel()) return null
            if (copied < 64 * 1024) {
                Log.d(TAG, "Insufficient bytes fetched: $copied")
                return null
            }

            val isPartial = !reachedEnd
            Log.d(TAG, "Stream fetch: $copied bytes, complete=$reachedEnd → analyzing (partial=$isPartial)")
            val result = analyze(
                shouldCancel = shouldCancel,
                isPartialData = isPartial,
                fallbackDurationMs = totalDurationMs,
            ) { extractor ->
                extractor.setDataSource(tempFile.absolutePath)
            }
            return CachedAnalysis(result, reachedEnd)
        } finally {
            try { tempFile.delete() } catch (_: Exception) {}
        }
    }

    private fun analyze(
        shouldCancel: () -> Boolean = { false },
        isPartialData: Boolean = false,
        fallbackDurationMs: Long = 0L,
        setSource: (MediaExtractor) -> Unit,
    ): Result? {
        val extractor = MediaExtractor()
        try {
            if (shouldCancel()) return null
            setSource(extractor)

            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null

            extractor.selectTrack(trackIndex)
            val fmtDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L
            val durationUs = if (fmtDurationUs > 0L) fmtDurationUs else (fallbackDurationMs * 1_000L).coerceAtLeast(0L)

            var actualStartUs = 0L
            var pcm: MonoPcm? = null

            if (!isPartialData) {
                val windowStartUs = max(0L, durationUs / 2 - WINDOW_US / 2)
                extractor.seekTo(windowStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                actualStartUs = max(0L, extractor.sampleTime)
                if (shouldCancel()) return null
                pcm = decodeMono(extractor, format, WINDOW_US, shouldCancel)

                if (pcm == null || pcm.samples.size < FFT_SIZE * 8) {
                    Log.d(TAG, "decodeMono at middle had ${pcm?.samples?.size ?: 0} samples. Retrying from 0...")
                    extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    actualStartUs = max(0L, extractor.sampleTime)
                    pcm = decodeMono(extractor, format, WINDOW_US, shouldCancel)
                }
            } else {
                Log.d(TAG, "Analyzing partial data from position 0 (isPartialData=true)")
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                actualStartUs = max(0L, extractor.sampleTime)
                if (shouldCancel()) return null
                pcm = decodeMono(extractor, format, WINDOW_US, shouldCancel)
            }

            if (pcm == null || pcm.samples.size < FFT_SIZE * 8) {
                Log.d(TAG, "Insufficient PCM frames for beat analysis (${pcm?.samples?.size ?: 0})")
                return null
            }

            if (shouldCancel()) return null
            val useOnnxBeat = AutomixEngineConfig.useOnnxModels() && AutomixModels.isBeatReady
            val useOnnxVocal = AutomixEngineConfig.useOnnxModels() && AutomixModels.isVocalsReady
            val useOnnxKey = AutomixEngineConfig.useOnnxKey()
            val useOnnxStyle = AutomixEngineConfig.useOnnxVibe()
            val useOnnxStems = AutomixEngineConfig.useOnnxStems()
            val useOnnxSections = AutomixEngineConfig.useOnnxSections()
            val styleEmbedding = if (useOnnxStyle && !shouldCancel()) {
                OnnxStyleTracker.extractEmbedding(pcm.samples, pcm.sampleRate)
            } else null
            var usedOnnxBeat = false
            val vocalSegments = ArrayList<VocalActivityAnalyzer.VocalSegment>()
            val bassSegments = ArrayList<BassSwapAnalyzer.BassSegment>()
            val chromaSegments = ArrayList<BassSwapAnalyzer.ChromaSegment>()
            val silenceSpans = ArrayList<LongRange>()
            val energySegments = ArrayList<EnergySegment>()
            val midStartMs = actualStartUs / 1000L
            val bodyRefRms = bodyReferenceRms(pcm.samples, pcm.sampleRate)
            val midVocal = analyzeVocalsForWindow(pcm.samples, pcm.sampleRate, midStartMs, useOnnxVocal && !shouldCancel(), alignToEnd = false)
                ?: VocalActivityAnalyzer.analyze(pcm.samples, pcm.sampleRate, midStartMs)
            midVocal?.let(vocalSegments::add)
            BassSwapAnalyzer.analyze(pcm.samples, pcm.sampleRate, midStartMs)?.let(bassSegments::add)
            BassSwapAnalyzer.chromaOf(pcm.samples, pcm.sampleRate, midStartMs)?.let(chromaSegments::add)
            silenceSpans.addAll(detectSilenceSpans(pcm.samples, pcm.sampleRate, midStartMs))
            computeEnergySegment(pcm.samples, pcm.sampleRate, midStartMs, bodyRefRms)?.let(energySegments::add)

            if (shouldCancel()) return null
            val onnxGrid = if (useOnnxBeat) OnnxBeatTracker.analyzeWindow(pcm.samples, pcm.sampleRate, midStartMs) else null
            if (onnxGrid != null) usedOnnxBeat = true
            var grid = onnxGrid ?: computeGrid(pcm.samples, pcm.sampleRate, midStartMs) ?: return null

            var headActualStartMs = 0L
            val headPcm = if (!isPartialData && durationUs > HEAD_WINDOW_US) {
                extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                headActualStartMs = max(0L, extractor.sampleTime) / 1000
                decodeMono(extractor, format, HEAD_WINDOW_US, shouldCancel)
            } else null

            val durationMs = durationUs / 1000
            var tailActualStartMs = 0L
            val tailPcm = if (!isPartialData && durationUs > TAIL_WINDOW_US) {
                val tailStartUs = durationUs - TAIL_WINDOW_US
                extractor.seekTo(tailStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                tailActualStartMs = max(0L, extractor.sampleTime) / 1000
                decodeMono(extractor, format, TAIL_WINDOW_US, shouldCancel)
            } else null

            var headGrid: Grid? = null
            if (headPcm != null && headPcm.samples.size >= FFT_SIZE * 8) {
                val runHeadOnnx = useOnnxBeat && (!usedOnnxBeat || grid.confidence < 0.75f)
                headGrid = if (runHeadOnnx) {
                    OnnxBeatTracker.analyzeWindow(headPcm.samples, headPcm.sampleRate, headActualStartMs)
                        ?: computeGrid(headPcm.samples, headPcm.sampleRate, headActualStartMs)
                } else {
                    computeGrid(headPcm.samples, headPcm.sampleRate, headActualStartMs)
                }
            }

            var classicalTailGrid: Grid? = null
            if (!usedOnnxBeat && grid.confidence < 0.45f) {
                val tailGrid = tailPcm?.takeIf { it.samples.size >= FFT_SIZE * 8 }
                    ?.let { computeGrid(it.samples, it.sampleRate, tailActualStartMs) }
                classicalTailGrid = tailGrid
                val midGrid = grid
                val consensus = chooseConsensusGrid(midGrid, headGrid, tailGrid)
                grid = reanchorConsensusToHead(consensus, midGrid, headGrid, tailGrid)
            }
            if (headGrid != null && headGrid.confidence >= 0.45f) {
                grid = mergeHeadWindow(grid, midStartMs, headGrid, headActualStartMs)
            }
            var tailAnchors: TailAnchors? = null
            if (tailPcm != null && tailPcm.samples.size >= FFT_SIZE * 8) {
                val tailGrid = if (useOnnxBeat) {
                    OnnxBeatTracker.analyzeWindow(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs)
                        ?: classicalTailGrid
                        ?: computeGrid(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs)
                } else {
                    classicalTailGrid ?: computeGrid(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs)
                }
                if (tailGrid != null && tailGrid.confidence >= 0.45f) {
                    val merged = mergeTailWindow(grid, midStartMs, tailGrid, tailActualStartMs)
                    grid = merged.first
                    tailAnchors = merged.second
                }
            }
            val key = (if (useOnnxKey && !shouldCancel()) {
                val keyExcerpts = buildList {
                    if (headPcm != null && headPcm !== pcm && headPcm.sampleRate == pcm.sampleRate) {
                        add(headPcm.samples)
                    }
                    add(pcm.samples)
                    if (tailPcm != null && tailPcm !== pcm && tailPcm.sampleRate == pcm.sampleRate) {
                        add(tailPcm.samples)
                    }
                }
                OnnxKeyTracker.estimateKeyExcerpts(keyExcerpts, pcm.sampleRate)
            } else null) ?: estimateKey(pcm.samples, pcm.sampleRate)

            val bpm = grid.bpm
            val periodMs = grid.periodMs.toFloat()

            val kickAccumulator = KickLockAnalyzer.Accumulator()
            kickAccumulator.add(pcm.samples, pcm.sampleRate, midStartMs, grid.firstBeatOffsetMs, grid.periodMs)

            var mixInPointMs: Long? = null
            if (headPcm != null) {
                val headVocBase = analyzeVocalsForWindow(headPcm.samples, headPcm.sampleRate, headActualStartMs, useOnnxVocal && !shouldCancel(), alignToEnd = false)
                val headBassBase = BassSwapAnalyzer.analyze(headPcm.samples, headPcm.sampleRate, headActualStartMs)
                val (headVocRef, headBassRef) = refineTransitionWithScnet(
                    headPcm.samples, headPcm.sampleRate, headActualStartMs, alignToEnd = false,
                    enabled = useOnnxStems && !shouldCancel(), vocal = headVocBase, bass = headBassBase,
                )
                headVocRef?.let(vocalSegments::add)
                headBassRef?.let(bassSegments::add)
                BassSwapAnalyzer.chromaOf(headPcm.samples, headPcm.sampleRate, headActualStartMs)?.let(chromaSegments::add)
                silenceSpans.addAll(detectSilenceSpans(headPcm.samples, headPcm.sampleRate, headActualStartMs))
                computeEnergySegment(headPcm.samples, headPcm.sampleRate, headActualStartMs, bodyRefRms)?.let(energySegments::add)
                kickAccumulator.add(headPcm.samples, headPcm.sampleRate, headActualStartMs, grid.firstBeatOffsetMs, grid.periodMs)
                mixInPointMs = detectMixIn(
                    energyEnvelope(headPcm.samples, headPcm.sampleRate),
                    grid.phraseOffsetMs,
                    periodMs,
                )
            }

            var mixOutPointMs: Long? = null
            if (tailPcm != null) {
                val tailVocBase = analyzeVocalsForWindow(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs, useOnnxVocal && !shouldCancel(), alignToEnd = true)
                val tailBassBase = BassSwapAnalyzer.analyze(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs)
                val (tailVocRef, tailBassRef) = refineTransitionWithScnet(
                    tailPcm.samples, tailPcm.sampleRate, tailActualStartMs, alignToEnd = true,
                    enabled = useOnnxStems && !shouldCancel(), vocal = tailVocBase, bass = tailBassBase,
                )
                tailVocRef?.let(vocalSegments::add)
                tailBassRef?.let(bassSegments::add)
                BassSwapAnalyzer.chromaOf(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs)?.let(chromaSegments::add)
                silenceSpans.addAll(detectSilenceSpans(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs))
                computeEnergySegment(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs, bodyRefRms)?.let(energySegments::add)
                kickAccumulator.add(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs, grid.firstBeatOffsetMs, grid.periodMs)
                mixOutPointMs = detectMixOut(
                    energyEnvelope(tailPcm.samples, tailPcm.sampleRate),
                    tailActualStartMs,
                    durationMs,
                    tailAnchors?.phraseMs ?: grid.phraseOffsetMs,
                    periodMs
                )
            }

            if (!isPartialData && durationUs > HEAD_WINDOW_US + 5_000_000L && !shouldCancel()) {
                val scanDurUs = (min(durationUs, SILENCE_SCAN_END_US) - HEAD_WINDOW_US).coerceAtLeast(0L)
                if (scanDurUs >= 1_000_000L) {
                    runCatching {
                        extractor.seekTo(HEAD_WINDOW_US, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                        val scanStartMs = max(0L, extractor.sampleTime) / 1000L
                        val entryScan = decodeMono(extractor, format, scanDurUs, shouldCancel)
                        if (entryScan != null) {
                            silenceSpans.addAll(
                                detectSilenceSpans(entryScan.samples, entryScan.sampleRate, scanStartMs)
                            )
                            computeEnergySegment(entryScan.samples, entryScan.sampleRate, scanStartMs, bodyRefRms)
                                ?.let(energySegments::add)
                            if (!shouldCancel()) {
                                analyzeVocalsForWindow(
                                    entryScan.samples, entryScan.sampleRate, scanStartMs,
                                    useOnnxVocal && !shouldCancel(), alignToEnd = false,
                                )?.let(vocalSegments::add)
                                BassSwapAnalyzer.analyze(entryScan.samples, entryScan.sampleRate, scanStartMs)
                                    ?.let(bassSegments::add)
                            }
                        }
                    }
                }
            }

            var finalMixInMs = mixInPointMs
            var finalMixOutMs = mixOutPointMs
            var detectedSections: List<OnnxSectionTracker.Section> = emptyList()
            if (useOnnxSections && !shouldCancel() && durationMs > 10_000L) {
                val secWindows = ArrayList<OnnxSectionTracker.AudioWindow>(3)
                if (headPcm != null) {
                    secWindows.add(OnnxSectionTracker.AudioWindow(headPcm.samples, headPcm.sampleRate, headActualStartMs))
                }
                secWindows.add(OnnxSectionTracker.AudioWindow(pcm.samples, pcm.sampleRate, midStartMs))
                if (tailPcm != null) {
                    secWindows.add(OnnxSectionTracker.AudioWindow(tailPcm.samples, tailPcm.sampleRate, tailActualStartMs))
                }
                val secs = OnnxSectionTracker.analyzeWindows(
                    windows = secWindows,
                    firstBeatOffsetMs = grid.firstBeatOffsetMs,
                    periodMs = grid.periodMs,
                    totalDurationMs = durationMs,
                )
                if (secs.isNotEmpty()) {
                    detectedSections = secs
                    finalMixInMs = OnnxSectionTracker.refineMixInMs(
                        sections = secs,
                        fallbackMixInMs = finalMixInMs,
                        phraseAnchorMs = grid.phraseOffsetMs,
                        periodMs = periodMs,
                        maxIntroSkipMs = MAX_INTRO_SKIP_MS,
                    )
                    if (tailPcm != null) {
                        finalMixOutMs = OnnxSectionTracker.refineMixOutMs(
                            sections = secs,
                            fallbackMixOutMs = finalMixOutMs,
                            tailStartMs = tailActualStartMs,
                            durationMs = durationMs,
                            phraseAnchorMs = tailAnchors?.phraseMs ?: grid.phraseOffsetMs,
                            periodMs = periodMs,
                            maxOutroCutMs = MAX_OUTRO_CUT_MS,
                        )
                    }
                }
            }

            val lufsWindows = ArrayList<FloatArray>(3).apply {
                if (headPcm != null && headPcm.sampleRate == pcm.sampleRate) add(headPcm.samples)
                add(pcm.samples)
                if (tailPcm != null && tailPcm.sampleRate == pcm.sampleRate) add(tailPcm.samples)
            }
            val lufsTriple = measureLoudnessSafe(lufsWindows, pcm.sampleRate)
            return Result(
                bpm = bpm,
                firstBeatOffsetMs = grid.firstBeatOffsetMs,
                confidence = grid.confidence,
                mixInPointMs = finalMixInMs,
                mixOutPointMs = finalMixOutMs,
                keyPitchClass = key?.first,
                keyIsMinor = key?.second,
                downbeatOffsetMs = grid.downbeatOffsetMs,
                phraseOffsetMs = grid.phraseOffsetMs,
                downbeatConfidence = grid.downbeatConfidence,
                phraseConfidence = grid.phraseConfidence,
                energy = bodyEnergy(pcm.samples, bpm),
                vocalSegments = vocalSegments,
                kickProfile = kickAccumulator.build(),
                bassSegments = bassSegments,
                chromaSegments = chromaSegments,
                usedOnnx = usedOnnxBeat,
                tailFirstBeatOffsetMs = tailAnchors?.beatMs,
                tailDownbeatOffsetMs = tailAnchors?.downbeatMs,
                tailPhraseOffsetMs = tailAnchors?.phraseMs,
                silenceSpans = mergeSilenceSpans(silenceSpans),
                energySegments = energySegments,
                styleEmbedding = styleEmbedding,
                measuredLufs = lufsTriple?.first,
                measuredPeakDb = lufsTriple?.second,
                measuredLoudnessSec = lufsTriple?.third ?: 0f,
                sections = detectedSections,
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Beat analysis failed (${t.javaClass.simpleName}): ${t.message}")
            return null
        } finally {
            extractor.release()
        }
    }

    class Grid(
        val bpm: Float,
        val periodMs: Double,
        val confidence: Float,
        val firstBeatOffsetMs: Long,
        val downbeatOffsetMs: Long,
        val phraseOffsetMs: Long,
        val downbeatConfidence: Float,
        val phraseConfidence: Float,
    )

    private fun measureLoudnessSafe(
        windows: List<FloatArray>,
        sampleRate: Int,
    ): Triple<Float, Float, Float>? {
        if (windows.isEmpty() || sampleRate <= 0) return null
        val totalSamples = windows.sumOf { it.size }
        if (totalSamples < sampleRate) return null
        val measured = runCatching {
            com.alananasss.kittytune.data.AudioScannerManager.measureWindows(windows, sampleRate, 1)
        }.getOrNull() ?: return null
        val seconds = totalSamples.toFloat() / sampleRate.toFloat()
        return Triple(measured.first, measured.second, seconds)
    }

    private fun analyzeVocalsForWindow(
        samples: FloatArray,
        sampleRate: Int,
        startMs: Long,
        useOnnx: Boolean,
        alignToEnd: Boolean = false,
    ): VocalActivityAnalyzer.VocalSegment? {
        if (useOnnx) {
            OnnxVocalTracker.analyzeWindow(samples, sampleRate, startMs, alignToEnd)?.let { return it }
        }
        return VocalActivityAnalyzer.analyze(samples, sampleRate, startMs)
    }

    private fun refineTransitionWithScnet(
        samples: FloatArray,
        sampleRate: Int,
        startMs: Long,
        alignToEnd: Boolean,
        enabled: Boolean,
        vocal: VocalActivityAnalyzer.VocalSegment?,
        bass: BassSwapAnalyzer.BassSegment?,
    ): Pair<VocalActivityAnalyzer.VocalSegment?, BassSwapAnalyzer.BassSegment?> {
        if (!enabled) return vocal to bass
        val env = OnnxStemSeparator.extractTransitionEnvelopes(samples, sampleRate, startMs, alignToEnd)
            ?: return vocal to bass
        val refinedVocal = if (vocal != null) {
            OnnxStemSeparator.refineVocalSegment(vocal, env.vocal)
        } else {
            env.vocal
        }
        val refinedBass = if (bass != null) {
            OnnxStemSeparator.refineBassSegment(bass, env.bass)
        } else {
            env.bass
        }
        return refinedVocal to refinedBass
    }

    internal fun chooseConsensusGrid(mid: Grid, head: Grid?, tail: Grid?): Grid {
        if (mid.confidence >= 0.45f) return mid
        val extras = listOfNotNull(head, tail).filter { it.bpm > 0f }
        if (extras.isEmpty()) return mid
        if (head != null && tail != null && head.bpm > 0f && tail.bpm > 0f) {
            val foldedTail = listOf(tail.bpm, tail.bpm * 2f, tail.bpm * 0.5f)
                .minByOrNull { abs(head.bpm - it) } ?: tail.bpm
            val relDiff = abs(head.bpm - foldedTail) / max(head.bpm, foldedTail).coerceAtLeast(1f)
            if (relDiff <= 0.035f) {
                val winner = if (head.confidence >= tail.confidence) head else tail
                if (winner.confidence >= mid.confidence + 0.05f) return winner
            }
        }
        val bestExtra = extras.maxByOrNull { it.confidence } ?: return mid
        return if (bestExtra.confidence >= mid.confidence + 0.12f) bestExtra else mid
    }

    class TailAnchors(
        val beatMs: Long,
        val downbeatMs: Long,
        val phraseMs: Long,
    )

    private fun reanchorConsensusToHead(consensus: Grid, mid: Grid, head: Grid?, tail: Grid?): Grid {
        if (consensus !== tail || head == null || head.confidence < 0.35f) return consensus
        val sameOctave = consensus.periodMs > 0.0 && head.periodMs > 0.0 &&
            abs(head.periodMs - consensus.periodMs) / consensus.periodMs <= 0.035
        if (sameOctave) {
            return Grid(
                bpm = consensus.bpm,
                periodMs = consensus.periodMs,
                confidence = consensus.confidence,
                firstBeatOffsetMs = head.firstBeatOffsetMs,
                downbeatOffsetMs = head.downbeatOffsetMs,
                phraseOffsetMs = head.phraseOffsetMs,
                downbeatConfidence = head.downbeatConfidence,
                phraseConfidence = head.phraseConfidence,
            )
        }
        return reanchorGridForPeriod(
            source = consensus,
            anchorAbsBeatMs = head.firstBeatOffsetMs.toDouble(),
            newPeriodMs = consensus.periodMs,
            newConfidence = consensus.confidence,
        )
    }

    internal fun mergeTailWindow(
        grid: Grid,
        midWindowStartMs: Long,
        tail: Grid,
        tailWindowStartMs: Long,
    ): Pair<Grid, TailAnchors> {
        val basePeriod = grid.periodMs
        val foldedTailBpm = listOf(tail.bpm, tail.bpm * 2f, tail.bpm * 0.5f)
            .minByOrNull { abs(it - grid.bpm) } ?: tail.bpm
        val familiesAgree = grid.bpm > 0f && abs(foldedTailBpm - grid.bpm) / grid.bpm <= 0.035f

        var refined = grid
        val tailAbsBeat = firstBeatAtOrAfter(tail, tailWindowStartMs)
        if (familiesAgree && tailAbsBeat != null && basePeriod > 0.0) {
            val midAbsBeat = firstBeatAtOrAfter(grid, midWindowStartMs)
            if (midAbsBeat != null) {
                val gap = tailAbsBeat - midAbsBeat
                val n = (gap / basePeriod).roundToLong()
                if (n >= 8 && abs(gap - n * basePeriod) <= 0.35 * basePeriod) {
                    val refinedPeriod = gap / n
                    if (refinedPeriod / basePeriod in 0.98..1.02) {
                        refined = reanchorGridForPeriod(
                            source = grid,
                            anchorAbsBeatMs = midAbsBeat,
                            newPeriodMs = refinedPeriod,
                            newConfidence = maxOf(grid.confidence, tail.confidence),
                        )
                    }
                }
            }
        }
        val period = refined.periodMs
        val barMs = period * BEATS_PER_BAR

        val anchorBeat = tailAbsBeat ?: tailWindowStartMs.toDouble()
        val tailBeatMs = anchorBeat.roundToLong().coerceAtLeast(0L)

        val tailSameOctave = tail.periodMs > 0.0 && abs(tail.periodMs - period) / period <= 0.035
        val useTailDownbeat = tail.downbeatConfidence >= 0.45f && tailSameOctave
        val dbRef = if (useTailDownbeat) tail else refined
        val dbPeriod = if (useTailDownbeat) tail.periodMs else period
        val dbRefPhase = Math.floorMod(
            ((dbRef.downbeatOffsetMs - dbRef.firstBeatOffsetMs) / dbPeriod).roundToLong(),
            BEATS_PER_BAR.toLong(),
        )
        val anchorBeatIdx = ((anchorBeat - dbRef.firstBeatOffsetMs) / dbPeriod).roundToLong()
        val beatsToDownbeat = Math.floorMod(dbRefPhase - anchorBeatIdx, BEATS_PER_BAR.toLong())
        val tailDownbeatExact = anchorBeat + beatsToDownbeat * period
        val tailDownbeatMs = tailDownbeatExact.roundToLong().coerceAtLeast(0L)

        val useTailPhrase = tail.phraseConfidence > 0.30f && tailSameOctave
        val phRef = if (useTailPhrase) tail else refined
        val phBarMs = (if (useTailPhrase) tail.periodMs else period) * BEATS_PER_BAR
        val phRefBars = Math.floorMod(
            ((phRef.phraseOffsetMs - phRef.downbeatOffsetMs) / phBarMs).roundToLong(),
            BARS_PER_PHRASE.toLong(),
        )
        val downbeatBarIdx = ((tailDownbeatExact - phRef.downbeatOffsetMs) / phBarMs).roundToLong()
        val barsToPhrase = Math.floorMod(phRefBars - downbeatBarIdx, BARS_PER_PHRASE.toLong())
        val tailPhraseMs = (tailDownbeatExact + barsToPhrase * barMs).roundToLong().coerceAtLeast(0L)

        return refined to TailAnchors(tailBeatMs, tailDownbeatMs, tailPhraseMs)
    }

    internal fun mergeHeadWindow(
        grid: Grid,
        midWindowStartMs: Long,
        head: Grid,
        headWindowStartMs: Long,
    ): Grid {
        val basePeriod = grid.periodMs
        val foldedHeadBpm = listOf(head.bpm, head.bpm * 2f, head.bpm * 0.5f)
            .minByOrNull { abs(it - grid.bpm) } ?: head.bpm
        val familiesAgree = grid.bpm > 0f && foldedHeadBpm > 0f &&
            abs(foldedHeadBpm - grid.bpm) / grid.bpm <= 0.035f
        if (!familiesAgree || head.confidence < 0.45f) return grid

        var refinedPeriod = basePeriod
        val headAbsBeat = firstBeatAtOrAfter(head, headWindowStartMs)
        val midAbsBeat = firstBeatAtOrAfter(grid, midWindowStartMs)
        if (basePeriod > 0.0 && headAbsBeat != null && midAbsBeat != null) {
            val gap = midAbsBeat - headAbsBeat
            val n = (gap / basePeriod).roundToLong()
            if (n >= 8 && abs(gap - n * basePeriod) <= 0.35 * basePeriod) {
                val candidate = gap / n
                if (candidate / basePeriod in 0.98..1.02) refinedPeriod = candidate
            }
        }

        val headSameOctave = head.periodMs > 0.0 &&
            abs(head.periodMs - refinedPeriod) / refinedPeriod <= 0.035
        val anchorSource = if (headSameOctave) head else grid
        val anchorAbsBeat = if (headSameOctave) {
            headAbsBeat ?: head.firstBeatOffsetMs.toDouble()
        } else {
            midAbsBeat ?: grid.firstBeatOffsetMs.toDouble()
        }
        return reanchorGridForPeriod(
            source = anchorSource,
            anchorAbsBeatMs = anchorAbsBeat,
            newPeriodMs = refinedPeriod,
            newConfidence = maxOf(grid.confidence, head.confidence),
        )
    }

    private fun reanchorGridForPeriod(
        source: Grid,
        anchorAbsBeatMs: Double,
        newPeriodMs: Double,
        newConfidence: Float,
    ): Grid {
        if (newPeriodMs <= 0.0 || source.periodMs <= 0.0) {
            return Grid(
                bpm = source.bpm,
                periodMs = source.periodMs,
                confidence = newConfidence,
                firstBeatOffsetMs = source.firstBeatOffsetMs,
                downbeatOffsetMs = source.downbeatOffsetMs,
                phraseOffsetMs = source.phraseOffsetMs,
                downbeatConfidence = source.downbeatConfidence,
                phraseConfidence = source.phraseConfidence,
            )
        }
        fun posMod(v: Double, m: Double): Double = ((v % m) + m) % m

        val oldPeriod = source.periodMs
        val oldBarMs = oldPeriod * BEATS_PER_BAR
        val newBarMs = newPeriodMs * BEATS_PER_BAR
        val newPhraseMs = newBarMs * BARS_PER_PHRASE

        val anchorBeatIdx = ((anchorAbsBeatMs - source.firstBeatOffsetMs) / oldPeriod).roundToLong()
        val oldDbPhase = Math.floorMod(
            ((source.downbeatOffsetMs - source.firstBeatOffsetMs) / oldPeriod).roundToLong(),
            BEATS_PER_BAR.toLong(),
        )
        val beatsToDb = Math.floorMod(oldDbPhase - anchorBeatIdx, BEATS_PER_BAR.toLong())
        val oldAnchorDb = anchorAbsBeatMs + beatsToDb * oldPeriod
        val newAnchorDb = anchorAbsBeatMs + beatsToDb * newPeriodMs

        val oldDbBarIdx = ((oldAnchorDb - source.downbeatOffsetMs) / oldBarMs).roundToLong()
        val oldPhBars = Math.floorMod(
            ((source.phraseOffsetMs - source.downbeatOffsetMs) / oldBarMs).roundToLong(),
            BARS_PER_PHRASE.toLong(),
        )
        val barsToPh = Math.floorMod(oldPhBars - oldDbBarIdx, BARS_PER_PHRASE.toLong())
        val newAnchorPh = newAnchorDb + barsToPh * newBarMs

        val newFirstBeat = posMod(anchorAbsBeatMs, newPeriodMs)
        val newDownbeat = posMod(newAnchorDb, newBarMs)
        val newPhrase = posMod(newAnchorPh, newPhraseMs)

        return Grid(
            bpm = (60_000.0 / newPeriodMs).toFloat(),
            periodMs = newPeriodMs,
            confidence = newConfidence,
            firstBeatOffsetMs = newFirstBeat.roundToLong().coerceAtLeast(0L),
            downbeatOffsetMs = newDownbeat.roundToLong().coerceAtLeast(0L),
            phraseOffsetMs = newPhrase.roundToLong().coerceAtLeast(0L),
            downbeatConfidence = source.downbeatConfidence,
            phraseConfidence = source.phraseConfidence,
        )
    }

    private fun firstBeatAtOrAfter(grid: Grid, windowStartMs: Long): Double? {
        val period = grid.periodMs
        if (period <= 0.0) return null
        val phase = ((grid.firstBeatOffsetMs % period) + period) % period
        val k = kotlin.math.floor((windowStartMs - phase) / period).toLong()
        var beat = phase + k * period
        while (beat < windowStartMs) beat += period
        return beat
    }

    fun computeGrid(samples: FloatArray, sampleRate: Int, windowStartMs: Long): Grid? {
        val onsets = multiBandFlux(samples, sampleRate)
        if (onsets.size < 8) return null
        val frameRate = onsets.frameRate

        val rhythmFlux = FloatArray(onsets.size) { i ->
            0.40f * onsets.full[i] + 0.40f * onsets.low[i] + 0.20f * onsets.high[i]
        }
        val (rawPeriodFrames, confidence) = estimateTempoPeriod(rhythmFlux, frameRate) ?: return null
        val periodFrames = resolveTempoOctave(rhythmFlux, frameRate, rawPeriodFrames)
        if (periodFrames <= 0f) return null
        val phaseFrames = estimateBeatPhase(rhythmFlux, periodFrames)

        val periodMs = periodFrames / frameRate * 1000.0
        if (periodMs <= 0.0) return null
        val bpm = (60_000.0 / periodMs).toFloat()

        val downbeat = DownbeatTracker.estimate(
            onsets = onsets,
            periodFrames = periodFrames,
            beatPhaseFrames = phaseFrames,
            beatsPerBar = BEATS_PER_BAR,
            barsPerPhrase = BARS_PER_PHRASE,
        )

        val anchorMs = windowStartMs + phaseFrames / frameRate * 1000.0
        val firstBeatMs = anchorMs - kotlin.math.floor(anchorMs / periodMs) * periodMs

        val anchorBeatIndex = ((anchorMs - firstBeatMs) / periodMs).roundToLong()

        val firstDownbeatIndex = Math.floorMod(anchorBeatIndex + downbeat.barPhaseBeats, BEATS_PER_BAR.toLong())
        val downbeatMs = firstBeatMs + firstDownbeatIndex * periodMs

        val barsFromDownbeat = (anchorBeatIndex + downbeat.barPhaseBeats - firstDownbeatIndex) / BEATS_PER_BAR
        val firstPhraseBar = Math.floorMod(barsFromDownbeat + downbeat.phrasePhaseBars, BARS_PER_PHRASE.toLong())
        val phraseMs = downbeatMs + firstPhraseBar * BEATS_PER_BAR * periodMs

        return Grid(
            bpm = bpm,
            periodMs = periodMs,
            confidence = confidence,
            firstBeatOffsetMs = firstBeatMs.roundToLong().coerceAtLeast(0L),
            downbeatOffsetMs = downbeatMs.roundToLong().coerceAtLeast(0L),
            phraseOffsetMs = phraseMs.roundToLong().coerceAtLeast(0L),
            downbeatConfidence = downbeat.confidence,
            phraseConfidence = downbeat.phraseConfidence,
        )
    }

    private class MonoPcm(val samples: FloatArray, val sampleRate: Int)

    private fun decodeMono(
        extractor: MediaExtractor,
        format: MediaFormat,
        maxDurationUs: Long,
        shouldCancel: () -> Boolean = { false },
    ): MonoPcm? {
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        val codec = MediaCodec.createDecoderByType(mime)
        val out = ArrayList<FloatArray>()
        var sampleRate = 0
        var decodedUs = 0L
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            var inputDone = false
            var outputDone = false
            val info = MediaCodec.BufferInfo()
            val decodeStartMs = android.os.SystemClock.elapsedRealtime()
            val decodeTimeoutMs = ((maxDurationUs / 1_000L) + 15_000L).coerceIn(15_000L, 45_000L)
            var idlePolls = 0

            while (!outputDone && decodedUs < maxDurationUs) {
                if (shouldCancel()) return null
                if (android.os.SystemClock.elapsedRealtime() - decodeStartMs > decodeTimeoutMs) {
                    Log.w(TAG, "decodeMono wall-clock timeout after ${decodeTimeoutMs}ms (decodedUs=$decodedUs)")
                    break
                }
                var progressed = false
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        progressed = true
                        val buffer = codec.getInputBuffer(inIndex) ?: continue
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    progressed = true
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    if (info.size > 0) {
                        val outFormat = codec.outputFormat
                        val channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val pcmEncoding = if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else AudioFormat.ENCODING_PCM_16BIT

                        val buf = codec.getOutputBuffer(outIndex) ?: run { codec.releaseOutputBuffer(outIndex, false); continue }
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)

                        when (pcmEncoding) {
                            AudioFormat.ENCODING_PCM_FLOAT -> {
                                val floats = buf.asFloatBuffer()
                                val frames = floats.remaining() / max(1, channels)
                                val mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var acc = 0f
                                    for (c in 0 until channels) acc += floats.get(f * channels + c)
                                    mono[f] = acc / channels
                                }
                                out.add(mono)
                                decodedUs += frames * 1_000_000L / max(1, sampleRate)
                            }
                            21  -> {
                                val bytesPerFrame = max(1, channels) * 3
                                val frames = buf.remaining() / bytesPerFrame
                                val mono = FloatArray(frames)
                                val base = buf.position()
                                for (f in 0 until frames) {
                                    var acc = 0f
                                    var idx = base + f * bytesPerFrame
                                    for (c in 0 until channels) {
                                        val b0 = buf.get(idx).toInt() and 0xFF
                                        val b1 = buf.get(idx + 1).toInt() and 0xFF
                                        val b2 = buf.get(idx + 2).toInt()
                                        val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                                        acc += sample24 / 8388608f
                                        idx += 3
                                    }
                                    mono[f] = acc / channels
                                }
                                out.add(mono)
                                decodedUs += frames * 1_000_000L / max(1, sampleRate)
                            }
                            22  -> {
                                val ints = buf.asIntBuffer()
                                val frames = ints.remaining() / max(1, channels)
                                val mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var acc = 0f
                                    for (c in 0 until channels) acc += ints.get(f * channels + c) / 2147483648f
                                    mono[f] = acc / channels
                                }
                                out.add(mono)
                                decodedUs += frames * 1_000_000L / max(1, sampleRate)
                            }
                            else -> {
                                val shorts = buf.asShortBuffer()
                                val frames = shorts.remaining() / max(1, channels)
                                val mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var acc = 0f
                                    for (c in 0 until channels) acc += shorts.get(f * channels + c) / 32768f
                                    mono[f] = acc / channels
                                }
                                out.add(mono)
                                decodedUs += frames * 1_000_000L / max(1, sampleRate)
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                }
                if (progressed) {
                    idlePolls = 0
                } else if (++idlePolls >= 200) {
                    Log.w(TAG, "decodeMono stalled after $idlePolls idle polls (inputDone=$inputDone, decodedUs=$decodedUs)")
                    break
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Decode failed (${t.javaClass.simpleName}): ${t.message}")
            return null
        } finally {
            try {
                codec.stop()
            } catch (_: Exception) {
            }
            codec.release()
        }
        if (sampleRate == 0 || out.isEmpty()) return null

        val total = out.sumOf { it.size }
        val samples = FloatArray(total)
        var pos = 0
        for (chunk in out) {
            chunk.copyInto(samples, pos)
            pos += chunk.size
        }
        return MonoPcm(samples, sampleRate)
    }

    fun bodyEnergy(samples: FloatArray, bpm: Float): Float? {
        if (samples.isEmpty() || bpm <= 0f) return null
        var sumSquares = 0.0
        for (s in samples) sumSquares += (s.toDouble() * s.toDouble())
        val rms = kotlin.math.sqrt(sumSquares / samples.size).toFloat()
        val loud = (rms / 0.25f).coerceIn(0f, 1f)
        val pace = ((bpm - 70f) / (140f - 70f)).coerceIn(0f, 1f)
        return (0.65f * loud + 0.35f * pace).coerceIn(0f, 1f)
    }

    fun energyEnvelope(samples: FloatArray, sampleRate: Int): FloatArray {
        val blockSize = (sampleRate * ENERGY_BLOCK_MS / 1000).coerceAtLeast(1)
        val numBlocks = samples.size / blockSize
        val env = FloatArray(numBlocks)
        for (b in 0 until numBlocks) {
            var sum = 0f
            val offset = b * blockSize
            for (i in 0 until blockSize) {
                val s = samples[offset + i]
                sum += s * s
            }
            env[b] = sqrt(sum / blockSize)
        }
        return env
    }

    fun detectSilenceSpans(
        samples: FloatArray,
        sampleRate: Int,
        windowStartMs: Long,
        blockMs: Int = 50,
        rmsThreshold: Float = 0.005f,
        minRunMs: Long = 150L,
    ): List<LongRange> {
        if (samples.isEmpty() || sampleRate <= 0) return emptyList()
        val blockSize = (sampleRate * blockMs / 1000).coerceAtLeast(1)
        val numBlocks = samples.size / blockSize
        if (numBlocks == 0) return emptyList()
        val minBlocks = ((minRunMs + blockMs - 1L) / blockMs).toInt().coerceAtLeast(1)
        val spans = ArrayList<LongRange>()
        var runStartMs = -1L
        var runBlocks = 0
        for (b in 0 until numBlocks) {
            var sum = 0f
            val offset = b * blockSize
            for (i in 0 until blockSize) {
                val s = samples[offset + i]
                sum += s * s
            }
            val rms = sqrt(sum / blockSize)
            val atMs = windowStartMs + b.toLong() * blockMs
            if (rms < rmsThreshold) {
                if (runStartMs < 0L) runStartMs = atMs
                runBlocks++
            } else {
                if (runStartMs >= 0L && runBlocks >= minBlocks) {
                    spans.add(runStartMs..atMs)
                }
                runStartMs = -1L
                runBlocks = 0
            }
        }
        if (runStartMs >= 0L && runBlocks >= minBlocks) {
            spans.add(runStartMs..(windowStartMs + numBlocks.toLong() * blockMs))
        }
        return spans
    }

    private const val ENERGY_CURVE_STEP_MS = 250

    private fun bodyReferenceRms(samples: FloatArray, sampleRate: Int): Float {
        if (samples.isEmpty() || sampleRate <= 0) return 0.15f
        val blockSize = (sampleRate * ENERGY_CURVE_STEP_MS / 1000).coerceAtLeast(1)
        val numBlocks = samples.size / blockSize
        if (numBlocks == 0) return 0.15f
        val blocks = FloatArray(numBlocks)
        for (b in 0 until numBlocks) {
            var sum = 0f
            val offset = b * blockSize
            for (i in 0 until blockSize) {
                val s = samples[offset + i]
                sum += s * s
            }
            blocks[b] = sqrt(sum / blockSize)
        }
        return percentile(blocks, 0.75f).coerceAtLeast(0.02f)
    }

    fun computeEnergySegment(
        samples: FloatArray,
        sampleRate: Int,
        windowStartMs: Long,
        refRms: Float,
    ): EnergySegment? {
        if (samples.isEmpty() || sampleRate <= 0 || refRms <= 0f) return null
        val blockSize = (sampleRate * ENERGY_CURVE_STEP_MS / 1000).coerceAtLeast(1)
        val numBlocks = samples.size / blockSize
        if (numBlocks < 2) return null
        val values = FloatArray(numBlocks)
        val invRef = 1f / refRms.coerceAtLeast(0.02f)
        for (b in 0 until numBlocks) {
            var sum = 0f
            val offset = b * blockSize
            for (i in 0 until blockSize) {
                val s = samples[offset + i]
                sum += s * s
            }
            values[b] = (sqrt(sum / blockSize) * invRef).coerceIn(0f, 1.5f)
        }
        return EnergySegment(startMs = windowStartMs, values = values)
    }

    fun energyLevelAt(segments: List<EnergySegment>, ms: Long): Float? {
        if (segments.isEmpty()) return null
        var sum = 0f
        var count = 0
        for (seg in segments) {
            val idx = ((ms - seg.startMs) / ENERGY_CURVE_STEP_MS).toInt()
            if (idx in seg.values.indices) {
                sum += seg.values[idx]
                count++
            }
        }
        return if (count > 0) sum / count else null
    }

    private fun mergeSilenceSpans(raw: List<LongRange>): List<LongRange> {
        if (raw.size <= 1) return raw
        val sorted = raw.sortedBy { it.first }
        val merged = ArrayList<LongRange>(sorted.size)
        var cur = sorted[0]
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.first <= cur.last + 50L) {
                cur = cur.first..maxOf(cur.last, next.last)
            } else {
                merged.add(cur)
                cur = next
            }
        }
        merged.add(cur)
        return merged
    }

    private fun percentile(values: FloatArray, p: Float): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        return sorted[((sorted.size - 1) * p).roundToInt().coerceIn(0, sorted.size - 1)]
    }

    fun detectMixIn(env: FloatArray, phraseAnchorMs: Long, periodMs: Float): Long? {
        if (env.size < 8 || periodMs <= 0f) return null
        val ref = percentile(env, 0.75f)
        if (ref <= 0f) return null

        val triggerLevel = maxOf(0.28f * ref, 0.015f)
        val sustainLevel = maxOf(0.22f * ref, 0.012f)
        val maxSearchBlock = minOf(env.size - 4, (MAX_INTRO_SKIP_MS / ENERGY_BLOCK_MS).toInt())

        var candidateBlock = -1
        for (i in 0 until maxSearchBlock) {
            if (env[i] >= triggerLevel &&
                env[i + 1] >= sustainLevel &&
                env[i + 2] >= sustainLevel &&
                env[i + 3] >= sustainLevel
            ) {
                candidateBlock = i
                break
            }
        }
        if (candidateBlock <= 0) return null

        val candidateMs = candidateBlock.toLong() * ENERGY_BLOCK_MS
        if (candidateMs < LyricsIntroGuard.MIN_USEFUL_INTRO_SKIP_MS || candidateMs > MAX_INTRO_SKIP_MS) return null

        val barMs = BEATS_PER_BAR * periodMs.toDouble()
        val barIndex = kotlin.math.floor((candidateMs - phraseAnchorMs) / barMs).toLong()
        val dropInMs = (phraseAnchorMs + max(0L, barIndex) * barMs).roundToLong()

        return dropInMs.takeIf {
            it >= LyricsIntroGuard.MIN_USEFUL_INTRO_SKIP_MS && it <= MAX_INTRO_SKIP_MS
        }
    }

    fun detectMixOut(
        env: FloatArray,
        windowStartMs: Long,
        durationMs: Long,
        phraseAnchorMs: Long = 0L,
        periodMs: Float = 0f
    ): Long? {
        if (env.size < 8 || durationMs <= 0) return null
        val ref = percentile(env, 0.75f)
        if (ref <= 0f) return null

        var lastLoudBlock = -1
        for (i in (env.size - 1) downTo 1) {
            if (env[i] >= 0.5f * ref && env[i - 1] >= 0.5f * ref) {
                lastLoudBlock = i
                break
            }
        }
        if (lastLoudBlock < 0) {
            for (i in env.indices.reversed()) {
                if (env[i] >= 0.5f * ref) {
                    lastLoudBlock = i
                    break
                }
            }
        }
        if (lastLoudBlock < 0) return null

        val rawMixOutMs = windowStartMs + (lastLoudBlock + 1).toLong() * ENERGY_BLOCK_MS
        if (durationMs - rawMixOutMs < 3_000) return null

        val mixOutMs = max(rawMixOutMs, durationMs - MAX_OUTRO_CUT_MS)
        if (periodMs > 0f) {
            val phraseMs = BEATS_PER_PHRASE * periodMs.toDouble()
            val k = kotlin.math.floor((mixOutMs - phraseAnchorMs) / phraseMs).toLong()
            val quantized = (phraseAnchorMs + max(0L, k) * phraseMs).roundToLong()
            return quantized.coerceIn(phraseAnchorMs, durationMs - 3_000L)
        }
        return mixOutMs
    }

    private const val DEFAULT_ANALYSIS_RATE = 44100

    private const val LOW_BAND_LO_HZ = 20f
    private const val LOW_BAND_HZ = 120f
    private const val MID_BAND_LO_HZ = 150f
    private const val MID_BAND_HI_HZ = 800f
    private const val HIGH_BAND_LO_HZ = 2000f
    private const val HIGH_BAND_HI_HZ = 8000f

    fun multiBandFlux(samples: FloatArray, sampleRate: Int): DownbeatTracker.BandOnsets {
        val window = FloatArray(FFT_SIZE) { 0.5f - 0.5f * cos(2.0 * Math.PI * it / FFT_SIZE).toFloat() }
        val numFrames = max(0, (samples.size - FFT_SIZE) / HOP_SIZE)
        val bins = FFT_SIZE / 2
        val rate = if (sampleRate > 0) sampleRate else DEFAULT_ANALYSIS_RATE
        val binHz = rate.toFloat() / FFT_SIZE

        fun binOf(hz: Float) = (hz / binHz).toInt().coerceIn(0, bins - 1)
        val lowLo = binOf(LOW_BAND_LO_HZ).coerceAtLeast(1)
        val lowHi = binOf(LOW_BAND_HZ).coerceAtLeast(lowLo)
        val midLo = binOf(MID_BAND_LO_HZ)
        val midHi = binOf(MID_BAND_HI_HZ)
        val highLo = binOf(HIGH_BAND_LO_HZ)
        val highHi = binOf(HIGH_BAND_HI_HZ)

        val full = FloatArray(numFrames)
        val low = FloatArray(numFrames)
        val mid = FloatArray(numFrames)
        val high = FloatArray(numFrames)
        val prevMag = FloatArray(bins)
        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)

        for (frame in 0 until numFrames) {
            val offset = frame * HOP_SIZE
            for (i in 0 until FFT_SIZE) {
                re[i] = samples[offset + i] * window[i]
                im[i] = 0f
            }
            fft(re, im)
            var sum = 0f
            var lowSum = 0f
            var midSum = 0f
            var highSum = 0f
            for (b in 0 until bins) {
                val mag = ln(1f + 10f * sqrt(re[b] * re[b] + im[b] * im[b]))
                val diff = mag - prevMag[b]
                prevMag[b] = mag
                if (diff <= 0) continue
                sum += diff
                if (b >= lowLo && b <= lowHi) lowSum += diff
                if (b in midLo..midHi) midSum += diff
                if (b in highLo..highHi) highSum += diff
            }
            full[frame] = sum
            low[frame] = lowSum
            mid[frame] = midSum
            high[frame] = highSum
        }

        val meanWindow = (0.5f * FFT_SIZE / HOP_SIZE * 8).roundToInt().coerceAtLeast(8)
        return DownbeatTracker.BandOnsets(
            low = detrend(low, meanWindow),
            mid = detrend(mid, meanWindow),
            high = detrend(high, meanWindow),
            full = detrend(full, meanWindow),
            frameRate = rate.toFloat() / HOP_SIZE,
        )
    }

    private fun detrend(values: FloatArray, meanWindow: Int): FloatArray {
        val out = FloatArray(values.size)
        for (i in values.indices) {
            val lo = max(0, i - meanWindow)
            val hi = min(values.size - 1, i + meanWindow)
            var mean = 0f
            for (j in lo..hi) mean += values[j]
            mean /= hi - lo + 1
            out[i] = max(0f, values[i] - mean)
        }
        return out
    }

    fun tempoPrior(bpm: Float): Float {
        if (bpm <= 0f) return 0f
        val octaves = (ln(bpm / PREFERRED_BPM) / ln(2f))
        return kotlin.math.exp(-0.5f * (octaves / TEMPO_PRIOR_OCTAVES) * (octaves / TEMPO_PRIOR_OCTAVES))
    }

    fun resolveTempoOctave(flux: FloatArray, frameRate: Float, periodFrames: Float): Float {
        if (periodFrames <= 0f || frameRate <= 0f || flux.isEmpty()) return periodFrames

        fun correlationAt(lag: Float): Float {
            val l = lag.roundToInt()
            if (l < 2 || l >= flux.size) return 0f
            var sum = 0f
            var energy = 1e-9f
            for (i in 0 until flux.size - l) {
                sum += flux[i] * flux[i + l]
                energy += flux[i] * flux[i]
            }
            return sum / energy
        }

        val candidates = arrayOf(
            0.25f to 0.90f,
            (1f / 3f) to 0.52f,
            0.5f to 1.00f,
            (2f / 3f) to 0.52f,
            0.75f to 0.55f,
            1f to 1.00f,
            (4f / 3f) to 0.55f,
            1.5f to 0.52f,
            2f to 1.00f,
            3f to 0.52f,
            4f to 0.90f,
        )
        var bestPeriod = periodFrames
        var bestScore = Float.NEGATIVE_INFINITY
        for ((factor, relationWeight) in candidates) {
            val candidate = periodFrames * factor
            val bpm = 60f * frameRate / candidate
            val minAllowedBpm = if (factor == 1f) MIN_BPM else MIN_CANONICAL_BPM
            if (bpm < minAllowedBpm || bpm > MAX_CANONICAL_BPM) continue
            val score = correlationAt(candidate) * tempoPrior(bpm) * relationWeight
            if (score > bestScore) {
                bestScore = score
                bestPeriod = candidate
            }
        }

        if (bestScore == Float.NEGATIVE_INFINITY) {
            var period = periodFrames
            var bpm = 60f * frameRate / period
            while (bpm < MIN_BPM) { bpm *= 2f; period /= 2f }
            while (bpm > MAX_CANONICAL_BPM) { bpm /= 2f; period *= 2f }
            return period
        }
        return bestPeriod
    }

    fun estimateTempoPeriod(flux: FloatArray, frameRate: Float): Pair<Float, Float>? {
        val minLag = (frameRate * 60f / MAX_BPM).roundToInt()
        val maxLag = (frameRate * 60f / MIN_BPM).roundToInt()
        if (flux.size < maxLag * 2) return null

        val ac = FloatArray(maxLag + 1)
        for (lag in minLag..maxLag) {
            var sum = 0f
            for (i in 0 until flux.size - lag) sum += flux[i] * flux[i + lag]
            ac[lag] = sum / (flux.size - lag)
        }

        var mean = 0f
        for (lag in minLag..maxLag) mean += ac[lag]
        mean /= maxLag - minLag + 1
        if (mean <= 0f) return null

        var bestLag = -1
        var bestScore = 0f
        for (lag in minLag..maxLag) {
            if (lag > minLag && lag < maxLag && (ac[lag] < ac[lag - 1] || ac[lag] < ac[lag + 1])) continue
            var score = ac[lag]
            val doubleLag = lag * 2
            if (doubleLag <= maxLag) score += 0.50f * ac[doubleLag]
            val tripleLag = lag * 3
            if (tripleLag <= maxLag) score += 0.20f * ac[tripleLag]
            val quadLag = lag * 4
            if (quadLag <= maxLag) score += 0.35f * ac[quadLag]
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        if (bestLag < 0) return null

        val refined = if (bestLag in minLag + 1 until maxLag) {
            val y0 = ac[bestLag - 1]
            val y1 = ac[bestLag]
            val y2 = ac[bestLag + 1]
            val denom = y0 - 2 * y1 + y2
            if (denom != 0f) bestLag + 0.5f * (y0 - y2) / denom else bestLag.toFloat()
        } else bestLag.toFloat()

        val sortedAc = ac.copyOfRange(minLag, maxLag + 1).sorted()
        val median = sortedAc[sortedAc.size / 2]
        val confidence = if (ac[bestLag] > 0f) ((ac[bestLag] - median) / ac[bestLag]).coerceIn(0f, 1f) else 0f
        return refined to confidence
    }

    private val MAJOR_PROFILE = floatArrayOf(6.35f, 2.23f, 3.48f, 2.33f, 4.38f, 4.09f, 2.52f, 5.19f, 2.39f, 3.66f, 2.29f, 2.88f)
    private val MINOR_PROFILE = floatArrayOf(6.33f, 2.68f, 3.52f, 5.38f, 2.60f, 3.53f, 2.54f, 4.75f, 3.98f, 2.69f, 3.34f, 3.17f)

    private const val KEY_TARGET_BIN_HZ = 5f
    private const val KEY_MIN_FFT = 2048
    private const val KEY_MAX_FFT = 8192

    private const val KEY_MIN_HZ = 100f
    private const val KEY_MAX_HZ = 2000f

    private fun keyFftSize(sampleRate: Int, numSamples: Int): Int {
        var n = KEY_MIN_FFT
        while (n * 2 <= KEY_MAX_FFT && n * 2 <= sampleRate / KEY_TARGET_BIN_HZ) n *= 2
        while (n > KEY_MIN_FFT && numSamples < n * 4) n /= 2
        return if (numSamples < n * 4) 0 else n
    }

    fun estimateKey(samples: FloatArray, sampleRate: Int): Pair<Int, Boolean>? {
        if (sampleRate <= 0) return null
        val n = keyFftSize(sampleRate, samples.size)
        if (n == 0) return null
        val window = FloatArray(n) { 0.5f - 0.5f * cos(2.0 * Math.PI * it / n).toFloat() }
        val hop = n / 2
        val numFrames = (samples.size - n) / hop
        if (numFrames < 4) return null

        val chroma = FloatArray(12)
        val re = FloatArray(n)
        val im = FloatArray(n)
        val binHz = sampleRate.toFloat() / n
        val minBin = (KEY_MIN_HZ / binHz).toInt().coerceAtLeast(1)
        val maxBin = (KEY_MAX_HZ / binHz).toInt().coerceAtMost(n / 2 - 1)
        if (maxBin <= minBin) return null

        val pitchClassOfBin = IntArray(maxBin + 1)
        for (b in minBin..maxBin) {
            val midi = 69.0 + 12.0 * (ln(b * binHz / 440.0) / ln(2.0))
            pitchClassOfBin[b] = ((midi.roundToInt() % 12) + 12) % 12
        }

        for (frame in 0 until numFrames) {
            val offset = frame * hop
            for (i in 0 until n) {
                re[i] = samples[offset + i] * window[i]
                im[i] = 0f
            }
            fft(re, im)
            for (b in minBin..maxBin) {
                chroma[pitchClassOfBin[b]] += re[b] * re[b] + im[b] * im[b]
            }
        }

        val sum = chroma.sum()
        if (!(sum > 0f) || sum.isInfinite()) return null
        for (i in chroma.indices) chroma[i] /= sum

        var bestScore = Float.NEGATIVE_INFINITY
        var bestPitchClass = 0
        var bestIsMinor = false
        for (tonic in 0 until 12) {
            val majorScore = correlateChroma(chroma, MAJOR_PROFILE, tonic)
            if (majorScore > bestScore) {
                bestScore = majorScore; bestPitchClass = tonic; bestIsMinor = false
            }
            val minorScore = correlateChroma(chroma, MINOR_PROFILE, tonic)
            if (minorScore > bestScore) {
                bestScore = minorScore; bestPitchClass = tonic; bestIsMinor = true
            }
        }
        if (!(bestScore > 0f)) return null
        return bestPitchClass to bestIsMinor
    }

    private fun correlateChroma(chroma: FloatArray, profile: FloatArray, tonic: Int): Float {
        var meanX = 0f
        var meanP = 0f
        for (i in 0 until 12) { meanX += chroma[i]; meanP += profile[i] }
        meanX /= 12f
        meanP /= 12f
        var num = 0f
        var dx = 0f
        var dp = 0f
        for (degree in 0 until 12) {
            val x = chroma[(degree + tonic) % 12] - meanX
            val p = profile[degree] - meanP
            num += x * p
            dx += x * x
            dp += p * p
        }
        return if (dx <= 0f || dp <= 0f) 0f else num / sqrt(dx * dp)
    }

    fun estimateBeatPhase(flux: FloatArray, periodFrames: Float): Float {
        if (flux.isEmpty()) return 0f
        val period = periodFrames.coerceAtLeast(1f)
        val n = flux.size
        val step = 0.5f
        val candidateCount = kotlin.math.ceil(period / step).toInt().coerceAtLeast(1)

        fun sampleLinear(pos: Float): Float {
            if (pos < 0f || pos >= n) return 0f
            val i0 = pos.toInt()
            val frac = pos - i0
            val v0 = flux[i0]
            val v1 = if (i0 + 1 < n) flux[i0 + 1] else v0
            return v0 + (v1 - v0) * frac
        }

        var bestPhase = 0f
        var bestSum = -1f
        for (idx in 0 until candidateCount) {
            val phase = (idx * step).coerceAtMost(period - 1e-4f)
            var sum = 0f
            var pos = phase
            var k = 0
            while (pos < n) {
                sum += sampleLinear(pos)
                k += 1
                pos = phase + k * period
            }
            if (sum > bestSum) {
                bestSum = sum
                bestPhase = phase
            }
        }
        return bestPhase
    }

    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * Math.PI / len
            val wRe = cos(ang).toFloat()
            val wIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var curRe = 1f
                var curIm = 0f
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * curRe - im[i + k + len / 2] * curIm
                    val vIm = re[i + k + len / 2] * curIm + im[i + k + len / 2] * curRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe
                    im[i + k + len / 2] = uIm - vIm
                    val nRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
