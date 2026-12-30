package com.alananasss.kittytune.audio.automix

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.alananasss.kittytune.utils.AppLogManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.math.tanh

@UnstableApi
object SeamPrerenderer {

    private const val TAG = "SeamPrerenderer"
    private const val GLIDE_MS = 1_200L
    private const val RAW_TAIL_MS = 250L
    private const val MAX_SEAM_OVERLAP_MS = 24_000L
    private const val MAX_RING_DRIFT_MS = 2_200L
    private const val EXTRA_HANDOFF_LEAD_MS = 850L
    private const val MAX_STEM_SPAN_MS = 16_500L
    private const val MIN_STEM_OVERLAP_MS = 5_600L
    private const val MAX_STEM_OVERLAP_MS = 18_000L
    private const val MIN_STEM_SHARE = 0.16f

    class PreparedSeam(
        val pcm: FloatArray,
        val sampleRate: Int,
        val channels: Int,
        val seamTotalFrames: Int,
        val overlapMs: Long,
        val glideMs: Long,
        val tailRawMs: Long,
        val refinedInStartMs: Long,
        val handoffSrcMs: Long,
        val parkPosMs: Long,
        val expectedLagFrames: Int,
        val tempoRatio: Double,
        val pitchRatio: Float,
        val beatRefineDeltaMs: Double,
        val beatRefineCorr: Float,
    )

    class PreparedOutgoingStem(
        val mode: OnnxStemSeparator.StemMode,
        val pcm: FloatArray,
        val sampleRate: Int,
        val channels: Int,
        val totalFrames: Int,
        val startTimeMs: Long,
        val overlapMs: Long,
        val stemShare: Float,
        val echoDelayMs: Int,
        val elapsedMs: Long,
    )

    data class PrepareOutcome(
        val refinedInStartMs: Long,
        val beatRefineDeltaMs: Double,
        val beatRefineCorr: Float,
        val preparedSeam: PreparedSeam?,
        val preparedOutgoingStem: PreparedOutgoingStem? = null,
    )

    private fun logSkip(pairLabel: String, reason: String) {
        val msg = "SEAM_PRERENDER_SKIP pair=$pairLabel reason=$reason"
        Log.i("AutomixDiag", msg)
        AppLogManager.recordAutomixDiag('I', msg)
    }

    private fun logStemSkip(pairLabel: String, reason: String) {
        val msg = "SEAM_STEM_SKIP pair=$pairLabel reason=$reason"
        Log.i("AutomixDiag", msg)
        AppLogManager.recordAutomixDiag('I', msg)
    }

    private fun normalizeActualStartMs(actualStartUs: Long): Double {
        val us = if (actualStartUs >= 500_000_000_000L) {
            (actualStartUs - 1_000_000_000_000L).coerceAtLeast(0L)
        } else {
            actualStartUs.coerceAtLeast(0L)
        }
        return us / 1000.0
    }

    private data class SignalHealth(
        val rms: Float,
        val lag1Corr: Float,
        val clipRatio: Float,
        val hasBadValues: Boolean,
    ) {
        val isCleanMusic: Boolean
            get() = !hasBadValues && rms >= 0.0008f && lag1Corr >= 0.35f && clipRatio <= 0.15f
    }

    private fun checkStereoHealth(pcm: FloatArray, startFrame: Int, maxFrames: Int): SignalHealth {
        val totalFrames = pcm.size / 2
        val from = startFrame.coerceIn(0, (totalFrames - 1).coerceAtLeast(0))
        val count = min(maxFrames, totalFrames - from)
        if (count < 256) return SignalHealth(0f, 0f, 1f, true)

        var sumSq = 0.0
        var sumProd = 0.0
        var prev = 0.0
        var clipped = 0
        var bad = false
        for (i in 0 until count) {
            val base = (from + i) * 2
            val l = pcm[base]
            val r = pcm[base + 1]
            if (!l.isFinite() || !r.isFinite()) {
                bad = true
                break
            }
            if (abs(l) >= 0.995f || abs(r) >= 0.995f) clipped++
            val m = 0.5 * (l + r)
            sumSq += m * m
            if (i > 0) sumProd += prev * m
            prev = m
        }
        if (bad) return SignalHealth(0f, 0f, 1f, true)
        val rms = sqrt(sumSq / count).toFloat()
        val lag1 = if (sumSq > 1e-9) (sumProd / sumSq).toFloat().coerceIn(-1f, 1f) else 0f
        val clipRatio = clipped.toFloat() / count.toFloat()
        return SignalHealth(rms = rms, lag1Corr = lag1, clipRatio = clipRatio, hasBadValues = false)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun effectiveGlideMsForTransition(ratio: Double, pitch: Float): Long {
        val tempoDelta = abs(ratio - 1.0)
        val semitones = abs(12.0 * ln(pitch.toDouble().coerceIn(0.5, 2.0)) / ln(2.0))
        val tempoGlide = when {
            tempoDelta >= 0.115 -> 3_200L
            tempoDelta >= 0.080 -> 2_400L
            else -> GLIDE_MS
        }
        val pitchGlide = when {
            semitones >= 1.5 -> 2_600L
            semitones >= 0.5 -> 2_000L
            else -> GLIDE_MS
        }
        return max(tempoGlide, pitchGlide)
    }

    private fun softLimit(x: Float): Float {
        if (!x.isFinite()) return 0f
        val a = abs(x)
        if (a <= 0.86f) return x
        val excess = (a - 0.86f) / 0.14f
        val limited = 0.86f + 0.135f * tanh(excess.toDouble()).toFloat()
        return if (x >= 0f) limited else -limited
    }

    internal fun isStemEligibleStyle(style: MixTransitionPresets.MixTransitionStyle): Boolean = when (style) {
        MixTransitionPresets.MixTransitionStyle.TAPE_STOP,
        MixTransitionPresets.MixTransitionStyle.MELT,
        MixTransitionPresets.MixTransitionStyle.SLAM,
        MixTransitionPresets.MixTransitionStyle.LOOP,
        MixTransitionPresets.MixTransitionStyle.BRIDGE -> false
        else -> true
    }

    fun prepare(
        context: Context,
        pairLabel: String,
        outUrl: String,
        outDrmToken: String?,
        inUrl: String,
        inDrmToken: String?,
        plan: AutomixPlan,
        enablePrerender: Boolean,
        enableStemMix: Boolean = false,
        shouldCancel: () -> Boolean,
        onStage1Ready: ((PrepareOutcome) -> Unit)? = null,
    ): PrepareOutcome? {
        if (shouldCancel()) return null
        if (inUrl.isBlank()) {
            logSkip(pairLabel, "blank_in_url")
            return null
        }
        if (inUrl.startsWith("soundtune://")) {
            logSkip(pairLabel, "unresolved_soundtune_uri")
            return null
        }
        if (plan.isHardCut || plan.overlapMs < 1_500L) return null
        if (plan.overlapMs > MAX_SEAM_OVERLAP_MS) {
            logSkip(pairLabel, "overlap_too_long:${plan.overlapMs}ms")
            return null
        }

        val tStart = SystemClock.elapsedRealtime()
        val ratio = plan.tempoRatio.toDouble().coerceIn(0.5, 2.0)
        val pitch = plan.pitchRatio.coerceIn(0.5f, 2.0f)
        val needsStretch = abs(ratio - 1.0) >= 0.0010 || abs(pitch - 1f) >= 0.001f
        val wantRender = enablePrerender && needsStretch && AutomixNative.available
        val outUrlUsable = outUrl.isNotBlank() && !outUrl.startsWith("soundtune://")
        val wantBeatRefine = plan.tempoSyncEnabled && !plan.incomingStartIsHandPlaced && outUrlUsable

        val manualCustomCurves = plan.aiReason == null &&
            plan.exactCurves?.toConfig()?.let { cfg ->
                cfg.hasAnyCustomCurves || cfg.preset == MixPreset.CUSTOM
            } == true
        val wantStemMix = enableStemMix &&
            AutomixModels.isStemsReady &&
            outUrlUsable &&
            !plan.keyClash &&
            (plan.tempoSyncEnabled || abs(pitch - 1f) >= 0.001f) &&
            abs(ratio - 1.0) <= 0.100 &&
            !manualCustomCurves &&
            plan.overlapMs in MIN_STEM_OVERLAP_MS..MAX_STEM_OVERLAP_MS &&
            isStemEligibleStyle(plan.transitionStyle)
        if (enableStemMix && AutomixModels.isStemsReady && plan.keyClash &&
            (plan.tempoSyncEnabled || abs(pitch - 1f) >= 0.001f) &&
            isStemEligibleStyle(plan.transitionStyle)
        ) {
            logStemSkip(pairLabel, "key_clash")
        }

        if (!wantRender && !wantBeatRefine && !wantStemMix) {
            return null
        }

        val outPcmHolder = AtomicReference<ExoBeatDecoder.DecodedMonoPcm?>(null)
        val outDecodeCancelled = AtomicBoolean(false)
        val outThread = if (wantBeatRefine || wantStemMix) {
            val outSeekMs = (plan.triggerTimeMs - 300L).coerceAtLeast(0L)
            val maxOutSpanMs = if (wantStemMix) {
                plan.overlapMs.coerceAtMost(MAX_STEM_SPAN_MS)
            } else {
                plan.overlapMs.coerceAtMost(7_000L)
            }
            val outDurMs = maxOutSpanMs + 750L
            val outDecodeTimeoutMs = if (maxOutSpanMs > 11_000L) 10_500L else 7_500L
            Thread({
                val decoded = runCatching {
                    ExoBeatDecoder.decodeMono(
                        context = context,
                        streamUrl = outUrl,
                        licenseAuthToken = outDrmToken,
                        seekToMs = outSeekMs,
                        maxDurationMs = outDurMs,
                        timeoutMs = outDecodeTimeoutMs,
                        shouldCancel = { outDecodeCancelled.get() || shouldCancel() },
                        stereo = wantStemMix,
                    )
                }.getOrNull()
                outPcmHolder.set(decoded)
            }, "SeamOutDecode").apply { start() }
        } else null

        val inPcm = if (wantRender || wantBeatRefine) {
            val inMarginBeforeMs = 450L
            val inSeekMs = (plan.incomingStartMs - inMarginBeforeMs).coerceAtLeast(0L)
            val effectiveGlideMs = effectiveGlideMsForTransition(ratio, pitch)
            val glideSrcMs = (effectiveGlideMs * max(1.0, 0.5 * (ratio + 1.0))).roundToLong()
            val stretchSrcSpanMs = if (wantRender) {
                (plan.overlapMs * ratio).roundToLong() + glideSrcMs + RAW_TAIL_MS + 1_800L
            } else {
                (plan.overlapMs.coerceAtMost(7_000L) * ratio).roundToLong() + 900L
            }
            val decodeTimeoutMs = when {
                plan.overlapMs > 9_000L || abs(ratio - 1.0) >= 0.080 -> 11_500L
                else -> 9_000L
            }
            ExoBeatDecoder.decodeMono(
                context = context,
                streamUrl = inUrl,
                licenseAuthToken = inDrmToken,
                seekToMs = inSeekMs,
                maxDurationMs = inMarginBeforeMs + stretchSrcSpanMs,
                timeoutMs = decodeTimeoutMs,
                shouldCancel = shouldCancel,
                stereo = wantRender,
            )
        } else null

        if (outThread != null) {
            if (shouldCancel() || (inPcm == null && !wantStemMix)) {
                outDecodeCancelled.set(true)
                runCatching { outThread.join(500L) }
            } else {
                runCatching { outThread.join(11_500L) }
                if (outThread.isAlive) {
                    outDecodeCancelled.set(true)
                }
            }
        }
        val outPcm = outPcmHolder.get()

        if (inPcm == null && (wantRender || wantBeatRefine)) {
            if (wantRender && !shouldCancel()) logSkip(pairLabel, "in_decode_failed")
            if (!wantStemMix) return null
        }
        if (shouldCancel()) return null

        var refinedInStartMs = plan.incomingStartMs
        var refineDeltaMs = 0.0
        var refineCorr = 0f

        val outPeriodMs = plan.outPeriodMs.takeIf { it in 200.0..1500.0 }
            ?: plan.outBpm?.takeIf { it in 40f..240f }?.let { 60_000.0 / it }
            ?: 500.0

        val refined = if (wantBeatRefine && outPcm != null && inPcm != null) {
            SeamBeatRefiner.refine(
                outSamples = outPcm.samples,
                outSampleRate = outPcm.sampleRate,
                outChannels = outPcm.channels,
                outActualStartMs = normalizeActualStartMs(outPcm.actualStartUs),
                outWindowStartMs = plan.triggerTimeMs.toDouble(),
                inSamples = inPcm.samples,
                inSampleRate = inPcm.sampleRate,
                inChannels = inPcm.channels,
                inActualStartMs = normalizeActualStartMs(inPcm.actualStartUs),
                inWindowStartMs = plan.incomingStartMs.toDouble(),
                overlapMs = plan.overlapMs.toDouble(),
                tempoRatio = ratio,
                beatPeriodMs = outPeriodMs,
            )
        } else null

        if (refined != null && abs(refined.deltaInMs) >= 3.0) {
            refinedInStartMs = (plan.incomingStartMs + refined.deltaInMs.roundToLong()).coerceAtLeast(0L)
            refineDeltaMs = refined.deltaInMs
            refineCorr = refined.correlation
            val msg = "SEAM_BEAT_REFINE pair=$pairLabel deltaMs=${"%.1f".format(refineDeltaMs)} " +
                "corr=${"%.2f".format(refineCorr)} sharp=${"%.2f".format(refined.sharpness)} " +
                "inStart=${plan.incomingStartMs}->${refinedInStartMs}ms"
            Log.i("AutomixDiag", msg)
            AppLogManager.recordAutomixDiag('I', msg)
        }

        var preparedSeam: PreparedSeam? = null
        if (wantRender && inPcm != null && !shouldCancel()) {
            preparedSeam = renderIncomingSeam(
                pairLabel = pairLabel,
                inPcm = inPcm,
                plan = plan,
                refinedInStartMs = refinedInStartMs,
                refineDeltaMs = refineDeltaMs,
                refineCorr = refineCorr,
                ratio = ratio,
                pitch = pitch,
                tStart = tStart,
            )
        }

        val stage1Outcome = PrepareOutcome(
            refinedInStartMs = refinedInStartMs,
            beatRefineDeltaMs = refineDeltaMs,
            beatRefineCorr = refineCorr,
            preparedSeam = preparedSeam,
            preparedOutgoingStem = null,
        )

        if (stage1Outcome.preparedSeam != null || stage1Outcome.refinedInStartMs != plan.incomingStartMs) {
            onStage1Ready?.invoke(stage1Outcome)
        }

        if (!wantStemMix || outPcm == null || shouldCancel()) {
            return stage1Outcome
        }

        val outStem = buildOutgoingStemMix(
            pairLabel = pairLabel,
            outPcm = outPcm,
            plan = plan,
            refinedInStartMs = refinedInStartMs,
            ratio = ratio,
            outPeriodMs = outPeriodMs,
            shouldCancel = shouldCancel,
        )

        return stage1Outcome.copy(preparedOutgoingStem = outStem)
    }

    private fun renderIncomingSeam(
        pairLabel: String,
        inPcm: ExoBeatDecoder.DecodedMonoPcm,
        plan: AutomixPlan,
        refinedInStartMs: Long,
        refineDeltaMs: Double,
        refineCorr: Float,
        ratio: Double,
        pitch: Float,
        tStart: Long,
    ): PreparedSeam? {
        if (inPcm.channels != 2 || inPcm.sampleRate < 8000) {
            logSkip(pairLabel, "bad_pcm_fmt:ch=${inPcm.channels},sr=${inPcm.sampleRate}")
            return null
        }

        val sr = inPcm.sampleRate
        val inTotalFrames = inPcm.samples.size / 2
        val inActualStartMs = normalizeActualStartMs(inPcm.actualStartUs)
        val rawStartFrame = ((refinedInStartMs - inActualStartMs) * sr / 1000.0).roundToInt()
        val startFrameInBuf = if (rawStartFrame in -(sr * 80 / 1000)..-1) 0 else rawStartFrame
        if (startFrameInBuf < 0 || startFrameInBuf >= inTotalFrames - sr / 4) {
            logSkip(
                pairLabel,
                "start_out_of_buf:start=$rawStartFrame,inStart=$refinedInStartMs,actual=${inActualStartMs.roundToLong()},tot=$inTotalFrames",
            )
            return null
        }

        val effectiveGlideMs = effectiveGlideMsForTransition(ratio, pitch)
        val overlapOutFrames = (plan.overlapMs * sr / 1000L).toInt().coerceAtLeast(sr)
        val glideOutFrames = (effectiveGlideMs * sr / 1000L).toInt()
        val tailRawFrames = (RAW_TAIL_MS * sr / 1000L).toInt()

        val estConsumedSrcFrames = ((overlapOutFrames * ratio) + (glideOutFrames * (0.5 * (ratio + 1.0))) +
            (sr * 0.12) + tailRawFrames + sr * 0.15).roundToInt()
        if (startFrameInBuf + estConsumedSrcFrames >= inTotalFrames) {
            logSkip(
                pairLabel,
                "buf_short:need=${startFrameInBuf + estConsumedSrcFrames},got=$inTotalFrames,start=$startFrameInBuf,actual=${inActualStartMs.roundToLong()}",
            )
            return null
        }

        val inHealth = checkStereoHealth(inPcm.samples, startFrameInBuf, min(sr * 2, inTotalFrames - startFrameInBuf))
        if (!inHealth.isCleanMusic) {
            logSkip(
                pairLabel,
                "corrupt_in_pcm:rms=${"%.3f".format(inHealth.rms)},r1=${"%.2f".format(inHealth.lag1Corr)},clip=${"%.2f".format(inHealth.clipRatio)}",
            )
            return null
        }

        val consumedHolder = IntArray(1)
        val rendered = nativeRenderStretchSeam(
            inInterleaved = inPcm.samples,
            inTotalFrames = inTotalFrames,
            sampleRate = sr,
            startFrameInBuf = startFrameInBuf,
            overlapOutFrames = overlapOutFrames,
            glideOutFrames = glideOutFrames,
            tailRawFrames = tailRawFrames,
            tempoRatio = ratio,
            pitchRatio = pitch,
            outConsumedSrcFrames = consumedHolder,
        )
        if (rendered == null) {
            logSkip(pairLabel, "native_render_null")
            return null
        }

        val seamTotalFrames = rendered.size / 2
        val endFrameInBuf = consumedHolder[0]
        if (seamTotalFrames <= overlapOutFrames || endFrameInBuf <= startFrameInBuf) {
            logSkip(pairLabel, "bad_render_frames:seam=$seamTotalFrames,end=$endFrameInBuf")
            return null
        }

        val outHealth = checkStereoHealth(rendered, 0, min(sr * 2, seamTotalFrames))
        if (!outHealth.isCleanMusic) {
            logSkip(
                pairLabel,
                "corrupt_out_pcm:inR1=${"%.2f".format(inHealth.lag1Corr)},outR1=${"%.2f".format(outHealth.lag1Corr)},outClip=${"%.2f".format(outHealth.clipRatio)},outRms=${"%.3f".format(outHealth.rms)}",
            )
            return null
        }

        val seamTotalMs = (seamTotalFrames * 1000L) / sr
        val handoffSrcMs = (inActualStartMs + (endFrameInBuf * 1000.0 / sr)).roundToLong()
        val consumedSrcMs = (handoffSrcMs - refinedInStartMs).coerceAtLeast(0L)

        val driftMs = consumedSrcMs - seamTotalMs
        if (abs(driftMs) > MAX_RING_DRIFT_MS) {
            logSkip(pairLabel, "drift_too_large:${driftMs}ms")
            return null
        }
        val extraLeadMs = max(0L, driftMs) + EXTRA_HANDOFF_LEAD_MS
        val parkPosMs = (refinedInStartMs + extraLeadMs).coerceAtLeast(0L)
        val expectedLagMs = (parkPosMs + seamTotalMs - handoffSrcMs).coerceAtLeast(40L)
        val expectedLagFrames = ((expectedLagMs * sr) / 1000L).toInt()
        if (expectedLagFrames >= PrerenderedSeamAudioProcessor.maxHandoffLagFrames(sr)) {
            logSkip(pairLabel, "lag_exceeds_ring:lagMs=$expectedLagMs")
            return null
        }

        val elapsedMs = SystemClock.elapsedRealtime() - tStart
        val extraDiag = buildString {
            if (abs(pitch - 1f) >= 0.001f) append(" pitch=${"%.4f".format(pitch)}")
            if (abs(ratio - 1.0) >= 0.080) append(" tempoRamp=true")
            if (effectiveGlideMs != GLIDE_MS) append(" glideMs=$effectiveGlideMs")
        }
        val okMsg = "SEAM_PRERENDER_OK pair=$pairLabel ms=$elapsedMs ratio=${"%.4f".format(ratio)}$extraDiag " +
            "seamMs=$seamTotalMs handoffMs=$handoffSrcMs parkMs=$parkPosMs lagMs=$expectedLagMs " +
            "inR1=${"%.2f".format(inHealth.lag1Corr)} outR1=${"%.2f".format(outHealth.lag1Corr)}"
        Log.i("AutomixDiag", okMsg)
        AppLogManager.recordAutomixDiag('I', okMsg)

        return PreparedSeam(
            pcm = rendered,
            sampleRate = sr,
            channels = 2,
            seamTotalFrames = seamTotalFrames,
            overlapMs = plan.overlapMs,
            glideMs = effectiveGlideMs,
            tailRawMs = RAW_TAIL_MS,
            refinedInStartMs = refinedInStartMs,
            handoffSrcMs = handoffSrcMs,
            parkPosMs = parkPosMs,
            expectedLagFrames = expectedLagFrames,
            tempoRatio = ratio,
            pitchRatio = pitch,
            beatRefineDeltaMs = refineDeltaMs,
            beatRefineCorr = refineCorr,
        )
    }

    private val CLASH_BEATS_REGEX = Regex("clash\\s+([0-9]+[.,][0-9]+)b")

    private fun incomingVocalBusy(
        plan: AutomixPlan,
        refinedInStartMs: Long,
        ratio: Double,
    ): Pair<Boolean, String> = incomingVocalBusyWindow(
        nextId = plan.nextId,
        aiReason = plan.aiReason,
        inStartMs = refinedInStartMs,
        overlapMs = plan.overlapMs,
        ratio = ratio,
    )

    private fun incomingVocalBusyWindow(
        nextId: String,
        aiReason: String?,
        inStartMs: Long,
        overlapMs: Long,
        ratio: Double,
    ): Pair<Boolean, String> {
        var parsedClashBeats: Float? = null
        aiReason?.let { reason ->
            val m = CLASH_BEATS_REGEX.find(reason)
            val clashBeats = m?.groupValues?.getOrNull(1)?.replace(',', '.')?.toFloatOrNull()
            parsedClashBeats = clashBeats
            if (clashBeats != null && clashBeats > 1.8f) {
                return true to "plan_clash=${"%.1f".format(clashBeats)}b"
            }
        }
        val inSegs = AutomixManager.vocalSegmentsFor(nextId)
        val inSpans = nextId.toLongOrNull()?.let { LyricsVocalBridge.spansForTrack(it) } ?: emptyList()
        if (inSegs.isEmpty() && inSpans.isEmpty()) return false to "clear"
        val threshold = if (AutomixEngineConfig.useOnnxModels()) 0.48f else VocalActivityAnalyzer.ACTIVE_THRESHOLD
        val spanMs = (overlapMs * ratio).coerceAtLeast(1_000.0)
        val steps = 20
        var activeCount = 0
        for (i in 0 until steps) {
            val tMs = inStartMs + (spanMs * (i + 0.5) / steps)
            val lyricActive = inSpans.isNotEmpty() && inSpans.any { tMs >= it.first && tMs <= it.last }
            val curveVal = if (inSegs.isNotEmpty()) VocalActivityAnalyzer.valueAt(inSegs, tMs) else null
            if (lyricActive || (curveVal != null && curveVal >= threshold)) {
                activeCount++
            }
        }
        val frac = activeCount.toFloat() / steps.toFloat()
        val fracLimit = if (parsedClashBeats != null && parsedClashBeats!! <= 1.2f) 0.38f else 0.25f
        return if (frac >= fracLimit) (true to "in_voc_frac=${"%.2f".format(frac)}") else (false to "clear")
    }

    internal fun prepareOutgoingStemForPreview(
        context: Context,
        pairLabel: String,
        outUrl: String,
        outDrmToken: String?,
        nextTrackId: String,
        triggerTimeMs: Long,
        incomingStartMs: Long,
        overlapMs: Long,
        ratio: Double,
        outPeriodMs: Double,
        shouldCancel: () -> Boolean,
    ): PreparedOutgoingStem? {
        if (shouldCancel() || !AutomixEngineConfig.isStemMixReady()) return null
        if (outUrl.isBlank() || outUrl.startsWith("soundtune://")) return null
        if (overlapMs !in MIN_STEM_OVERLAP_MS..MAX_STEM_OVERLAP_MS) return null
        val outSeekMs = (triggerTimeMs - 300L).coerceAtLeast(0L)
        val outDurMs = overlapMs.coerceAtMost(MAX_STEM_SPAN_MS) + 750L
        val outPcm = ExoBeatDecoder.decodeMono(
            context = context,
            streamUrl = outUrl,
            licenseAuthToken = outDrmToken,
            seekToMs = outSeekMs,
            maxDurationMs = outDurMs,
            timeoutMs = 5_500L,
            shouldCancel = shouldCancel,
            stereo = true,
        ) ?: return null
        if (shouldCancel()) return null
        return buildOutgoingStemMixCore(
            pairLabel = "preview:$pairLabel",
            outPcm = outPcm,
            triggerTimeMs = triggerTimeMs,
            overlapMs = overlapMs,
            nextId = nextTrackId,
            aiReason = null,
            refinedInStartMs = incomingStartMs,
            ratio = ratio,
            outPeriodMs = outPeriodMs,
            shouldCancel = shouldCancel,
        )
    }

    private fun buildOutgoingStemMix(
        pairLabel: String,
        outPcm: ExoBeatDecoder.DecodedMonoPcm,
        plan: AutomixPlan,
        refinedInStartMs: Long,
        ratio: Double,
        outPeriodMs: Double,
        shouldCancel: () -> Boolean,
    ): PreparedOutgoingStem? = buildOutgoingStemMixCore(
        pairLabel = pairLabel,
        outPcm = outPcm,
        triggerTimeMs = plan.triggerTimeMs,
        overlapMs = plan.overlapMs,
        nextId = plan.nextId,
        aiReason = plan.aiReason,
        refinedInStartMs = refinedInStartMs,
        ratio = ratio,
        outPeriodMs = outPeriodMs,
        shouldCancel = shouldCancel,
    )

    private fun buildOutgoingStemMixCore(
        pairLabel: String,
        outPcm: ExoBeatDecoder.DecodedMonoPcm,
        triggerTimeMs: Long,
        overlapMs: Long,
        nextId: String,
        aiReason: String?,
        refinedInStartMs: Long,
        ratio: Double,
        outPeriodMs: Double,
        shouldCancel: () -> Boolean,
    ): PreparedOutgoingStem? {
        if (outPcm.channels != 2 || outPcm.sampleRate < 8000) {
            logStemSkip(pairLabel, "bad_out_fmt:ch=${outPcm.channels},sr=${outPcm.sampleRate}")
            return null
        }
        val sr = outPcm.sampleRate
        val outTotalFrames = outPcm.samples.size / 2
        val outActualStartMs = normalizeActualStartMs(outPcm.actualStartUs)
        val rawStartFrame = ((triggerTimeMs - outActualStartMs) * sr / 1000.0).roundToInt()
        val startFrame = if (rawStartFrame in -(sr * 80 / 1000)..-1) 0 else rawStartFrame
        val spanMs = overlapMs.coerceAtMost(MAX_STEM_SPAN_MS)
        val wantFrames = (spanMs * sr / 1000L).toInt()
        if (startFrame < 0 || startFrame + sr * 2 >= outTotalFrames) {
            logStemSkip(pairLabel, "start_out_of_buf:start=$rawStartFrame,tot=$outTotalFrames")
            return null
        }
        val sliceFrames = min(wantFrames, outTotalFrames - startFrame)
        if (sliceFrames < sr * 2) {
            logStemSkip(pairLabel, "slice_short:$sliceFrames")
            return null
        }

        val outHealth = checkStereoHealth(outPcm.samples, startFrame, min(sr * 2, sliceFrames))
        if (!outHealth.isCleanMusic) {
            logStemSkip(pairLabel, "corrupt_out_src:r1=${"%.2f".format(outHealth.lag1Corr)},rms=${"%.3f".format(outHealth.rms)}")
            return null
        }

        val origSlice = FloatArray(sliceFrames * 2)
        System.arraycopy(outPcm.samples, startFrame * 2, origSlice, 0, sliceFrames * 2)
        if (shouldCancel()) return null

        val (inHasVocals, clashInfo) = incomingVocalBusyWindow(nextId, aiReason, refinedInStartMs, overlapMs, ratio)
        val sep = OnnxStemSeparator.separateTransitionStemStereo(
            interleavedStereo = origSlice,
            sampleRate = sr,
            allowVocal = !inHasVocals,
            shouldCancel = shouldCancel,
        )
        if (sep == null) {
            if (!shouldCancel()) {
                val extra = if (inHasVocals) "($clashInfo)" else ""
                logStemSkip(pairLabel, "scnet_skip$extra:${OnnxStemSeparator.lastDiagnostic}")
            }
            return null
        }
        if (shouldCancel()) return null

        if (sep.stemShare < MIN_STEM_SHARE) {
            logStemSkip(pairLabel, "low_stem_share:${"%.2f".format(sep.stemShare)}")
            return null
        }

        val stemHealth = checkStereoHealth(sep.stemInterleaved, 0, min(sr * 2, sep.frames))
        if (!stemHealth.isCleanMusic) {
            logStemSkip(pairLabel, "corrupt_stem:r1=${"%.2f".format(stemHealth.lag1Corr)},rms=${"%.3f".format(stemHealth.rms)}")
            return null
        }

        val totalFrames = min(sliceFrames, sep.frames)
        val stemMix = FloatArray(totalFrames * 2)
        val iso = sep.stemInterleaved

        val halfBeatMs = (outPeriodMs * 0.5).coerceIn(160.0, 420.0)
        val delaySamples = ((halfBeatMs * sr) / 1000.0).roundToInt().coerceIn(sr / 8, sr / 2)
        val dBufL = FloatArray(delaySamples)
        val dBufR = FloatArray(delaySamples)
        var dIdx = 0

        val hpA = exp(-2.0 * PI * 320.0 / sr).toFloat()
        val lpA = (1.0 - exp(-2.0 * PI * 3400.0 / sr)).toFloat()
        val silkLpA = (1.0 - exp(-2.0 * PI * 9200.0 / sr)).toFloat()
        var hpPrevInL = 0f; var hpPrevOutL = 0f; var lpL = 0f
        var hpPrevInR = 0f; var hpPrevOutR = 0f; var lpR = 0f
        var silkL = 0f; var silkR = 0f
        val feedback = if (sep.mode == OnnxStemSeparator.StemMode.VOCAL) 0.42f else 0.35f
        val sendPeak = if (sep.mode == OnnxStemSeparator.StemMode.VOCAL) 0.40f else 0.32f

        for (f in 0 until totalFrames) {
            val p = f.toFloat() / totalFrames.toFloat()
            val instrGain = if (p < 0.74f) {
                1f - 0.96f * smoothstep(0.04f, 0.24f, p)
            } else {
                0.04f * (1f - smoothstep(0.74f, 0.88f, p))
            }
            val deEssBlend = smoothstep(0.05f, 0.24f, p)
            val stemGain = when {
                p < 0.24f -> 1f - 0.07f * smoothstep(0.04f, 0.24f, p)
                p < 0.74f -> 0.93f
                else -> {
                    val u = ((p - 0.74f) / 0.14f).coerceIn(0f, 1f)
                    0.93f * cos(u * (PI * 0.5)).toFloat()
                }
            }
            val send = smoothstep(0.62f, 0.74f, p) * (1f - smoothstep(0.79f, 0.87f, p)) * sendPeak

            val base = f * 2
            val oL = origSlice[base]
            val oR = origSlice[base + 1]
            val rawSL = iso[base]
            val rawSR = iso[base + 1]

            silkL += silkLpA * (rawSL - silkL)
            silkR += silkLpA * (rawSR - silkR)
            val sL = rawSL + (silkL - rawSL) * deEssBlend
            val sR = rawSR + (silkR - rawSR) * deEssBlend

            val dryL = sL * stemGain + (oL - rawSL) * instrGain
            val dryR = sR * stemGain + (oR - rawSR) * instrGain

            val tapL = dBufL[dIdx]
            val tapR = dBufR[dIdx]

            val hpOutL = hpA * (hpPrevOutL + tapL - hpPrevInL)
            hpPrevInL = tapL; hpPrevOutL = hpOutL
            lpL += lpA * (hpOutL - lpL)

            val hpOutR = hpA * (hpPrevOutR + tapR - hpPrevInR)
            hpPrevInR = tapR; hpPrevOutR = hpOutR
            lpR += lpA * (hpOutR - lpR)

            dBufL[dIdx] = sL * send + (lpR * 0.75f + lpL * 0.25f) * feedback
            dBufR[dIdx] = sR * send + (lpL * 0.75f + lpR * 0.25f) * feedback
            dIdx = (dIdx + 1) % delaySamples

            val endEnv = 1f - smoothstep(0.95f, 1.0f, p)
            val mL = softLimit((dryL + lpL * 0.58f) * endEnv)
            val mR = softLimit((dryR + lpR * 0.58f) * endEnv)
            stemMix[base] = mL
            stemMix[base + 1] = mR
        }

        val mixHealth = checkStereoHealth(stemMix, 0, min(sr * 2, totalFrames))
        if (!mixHealth.isCleanMusic) {
            logStemSkip(pairLabel, "corrupt_stem_mix:r1=${"%.2f".format(mixHealth.lag1Corr)}")
            return null
        }

        val echoMs = halfBeatMs.roundToInt()
        val okMsg = "SEAM_STEM_OK pair=$pairLabel mode=${sep.mode.name} ms=${sep.elapsedMs} " +
            "share=${"%.2f".format(sep.stemShare)} voc=${"%.2f".format(sep.vocalShare)} " +
            "mel=${"%.2f".format(sep.melodyShare)} rhy=${"%.2f".format(sep.rhythmShare)} " +
            "echoMs=$echoMs spanMs=${(totalFrames * 1000L) / sr} r1=${"%.2f".format(stemHealth.lag1Corr)}"
        Log.i("AutomixDiag", okMsg)
        AppLogManager.recordAutomixDiag('I', okMsg)

        return PreparedOutgoingStem(
            mode = sep.mode,
            pcm = stemMix,
            sampleRate = sr,
            channels = 2,
            totalFrames = totalFrames,
            startTimeMs = triggerTimeMs,
            overlapMs = overlapMs,
            stemShare = sep.stemShare,
            echoDelayMs = echoMs,
            elapsedMs = sep.elapsedMs,
        )
    }

    @JvmStatic
    private external fun nativeRenderStretchSeam(
        inInterleaved: FloatArray,
        inTotalFrames: Int,
        sampleRate: Int,
        startFrameInBuf: Int,
        overlapOutFrames: Int,
        glideOutFrames: Int,
        tailRawFrames: Int,
        tempoRatio: Double,
        pitchRatio: Float,
        outConsumedSrcFrames: IntArray,
    ): FloatArray?
}
