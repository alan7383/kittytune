package com.alananasss.kittytune.audio.automix

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.alananasss.kittytune.audio.AudioRoutingMatrix
import com.alananasss.kittytune.utils.AppLogManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@UnstableApi
class PrerenderedSeamAudioProcessor : BaseAudioProcessor() {

    @Volatile private var armedForFlushSeam: SeamPrerenderer.PreparedSeam? = null
    @Volatile private var armedLeadSilenceMs: Long = 0L
    @Volatile private var armedExtraLagMs: Long = 0L
    @Volatile private var pendingSeam: SeamPrerenderer.PreparedSeam? = null
    @Volatile private var pendingLeadSilenceMs: Long = 0L
    @Volatile private var pendingExtraLagMs: Long = 0L
    @Volatile private var pendingLeadAdjustMs: Double = 0.0
    @Volatile private var hasPendingLeadAdjust: Boolean = false
    @Volatile private var appliedSeamLeadShiftMs: Double = 0.0
    @Volatile private var prerollRingRecording: Boolean = false
    @Volatile private var pendingPrerollDelayMs: Double = -1.0
    @Volatile private var armedForFlushOutStem: SeamPrerenderer.PreparedOutgoingStem? = null
    @Volatile private var pendingOutStem: SeamPrerenderer.PreparedOutgoingStem? = null
    @Volatile private var clearOutStemRequested: Boolean = false
    @Volatile private var clearRequested: Boolean = false

    @Volatile private var pendingAnchorUs: Long = C.TIME_UNSET
    private var lastReportedUs: Long = C.TIME_UNSET
    private var anchorUs: Long = 0L
    private var framesSinceAnchor: Long = 0L
    private var hasAnchor: Boolean = false

    @Volatile private var activeOutStem: SeamPrerenderer.PreparedOutgoingStem? = null
    private var outStemCursorFrames: Int = 0
    private var outStemEntryFadeFrames: Int = 0
    private var outStemEntryFadePos: Int = 0
    private var outStemFinished: Boolean = false

    private var activeSeam: SeamPrerenderer.PreparedSeam? = null
    private var seamLeadSilenceFrames: Int = 0
    private var seamExtraHandoffLagFrames: Int = 0
    private var seamCursorFrames: Int = 0
    @Volatile private var seamAudioStarted: Boolean = false
    private var entryFadeFrames: Int = 0
    private var entryFadePos: Int = 0

    private var liveRing = FloatArray(0)
    private var liveRingCapFrames: Int = 0
    private var liveRingWriteFrame: Int = 0
    private var liveRingFilledFrames: Int = 0
    @Volatile private var preallocatedRing: FloatArray? = null
    @Volatile private var preallocatedRingCap: Int = 0
    @Volatile private var preallocatedRingCh: Int = 0

    private var handoffActive: Boolean = false
    private var handoffLagFrames: Int = 0
    private var handoffFadeTotal: Int = 0
    private var handoffFadePos: Int = 0
    private var handoffSeamTail = FloatArray(0)
    private val handoffFpScratch = FloatArray(FINGERPRINT_FRAMES)

    private var inScratch = FloatArray(0)
    private var outScratch = FloatArray(0)

    fun armForNextFlush(
        seam: SeamPrerenderer.PreparedSeam,
        leadSilenceMs: Long = 0L,
        extraHandoffLagMs: Long = 0L,
    ) {
        clearRequested = false
        pendingSeam = null
        pendingLeadSilenceMs = 0L
        pendingExtraLagMs = 0L
        hasPendingLeadAdjust = false
        pendingLeadAdjustMs = 0.0
        appliedSeamLeadShiftMs = 0.0
        armedLeadSilenceMs = leadSilenceMs.coerceAtLeast(0L)
        preallocateRingFor(seam.sampleRate, seam.channels)
        armedExtraLagMs = extraHandoffLagMs
        seamAudioStarted = false
        armedForFlushSeam = seam
    }

    private fun preallocateRingFor(sampleRate: Int, channels: Int) {
        if (sampleRate <= 0 || channels !in 1..2) return
        val targetCap = ringFramesFor(sampleRate)
        if (liveRingCapFrames == targetCap && liveRing.size == targetCap * channels) return
        if (preallocatedRingCap == targetCap && preallocatedRingCh == channels && preallocatedRing != null) return
        preallocatedRing = FloatArray(targetCap * channels)
        preallocatedRingCap = targetCap
        preallocatedRingCh = channels
    }

    fun canDelaySeamLead(): Boolean = !seamAudioStarted

    fun canApplyTotalLeadShift(totalShiftMs: Double): Boolean {
        val incremental = totalShiftMs - appliedSeamLeadShiftMs
        return incremental <= 0.0 || !seamAudioStarted
    }

    fun adjustSeamLeadMs(totalShiftMs: Double): Boolean {
        val clampedTotal = totalShiftMs.coerceIn(-900.0, 900.0)
        val incremental = clampedTotal - appliedSeamLeadShiftMs
        if (kotlin.math.abs(incremental) < 0.5) return true
        if (incremental > 0.0 && seamAudioStarted) return false
        appliedSeamLeadShiftMs = clampedTotal
        pendingLeadAdjustMs = (if (hasPendingLeadAdjust) pendingLeadAdjustMs else 0.0) + incremental
        hasPendingLeadAdjust = true
        return true
    }

    fun activateSeam(seam: SeamPrerenderer.PreparedSeam) {
        clearRequested = false
        armedForFlushSeam = null
        armedLeadSilenceMs = 0L
        armedExtraLagMs = 0L
        pendingLeadSilenceMs = 0L
        pendingExtraLagMs = 0L
        hasPendingLeadAdjust = false
        pendingLeadAdjustMs = 0.0
        appliedSeamLeadShiftMs = 0.0
        preallocateRingFor(seam.sampleRate, seam.channels)
        seamAudioStarted = false
        pendingSeam = seam
    }

    fun preparePrerollRing() {
        clearRequested = false
        armedForFlushSeam = null
        pendingSeam = null
        pendingPrerollDelayMs = -1.0
        prerollRingRecording = true
    }

    fun setPrerollDelayMs(delayMs: Double) {
        if (delayMs < 0.0) return
        clearRequested = false
        prerollRingRecording = true
        pendingPrerollDelayMs = if (delayMs <= 0.5) 0.0 else delayMs.coerceIn(0.0, 1_500.0)
    }

    fun onBufferTime(songTimeUs: Long) {
        if (songTimeUs == lastReportedUs) return
        lastReportedUs = songTimeUs
        pendingAnchorUs = songTimeUs
    }

    fun armOutgoingStem(stem: SeamPrerenderer.PreparedOutgoingStem) {
        clearOutStemRequested = false
        clearRequested = false
        armedForFlushOutStem = null
        pendingOutStem = stem
    }

    fun armOutgoingStemForNextFlush(stem: SeamPrerenderer.PreparedOutgoingStem) {
        clearOutStemRequested = false
        clearRequested = false
        armedForFlushOutStem = stem
        pendingOutStem = stem
    }

    fun clearOutgoingStem() {
        armedForFlushOutStem = null
        pendingOutStem = null
        clearOutStemRequested = true
    }

    fun isOutgoingStemActive(): Boolean =
        armedForFlushOutStem != null || pendingOutStem != null || activeOutStem != null || outStemFinished

    fun clearSeam() {
        armedForFlushSeam = null
        armedLeadSilenceMs = 0L
        armedExtraLagMs = 0L
        pendingSeam = null
        pendingLeadSilenceMs = 0L
        pendingExtraLagMs = 0L
        hasPendingLeadAdjust = false
        pendingLeadAdjustMs = 0.0
        appliedSeamLeadShiftMs = 0.0
        prerollRingRecording = false
        pendingPrerollDelayMs = -1.0
        armedForFlushOutStem = null
        pendingOutStem = null
        seamAudioStarted = false
        clearOutStemRequested = true
        clearRequested = true
    }

    fun isSeamPlaying(): Boolean = activeSeam != null || pendingSeam != null || armedForFlushSeam != null

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (AudioRoutingMatrix.isBitPerfectActive()) return inputAudioFormat
        val supported = (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount == 2 &&
            inputAudioFormat.sampleRate > 0
        if (supported) {
            val maxTailFrames = ((inputAudioFormat.sampleRate * HANDOFF_XFADE_MS) / 1000).coerceIn(128, 4096)
            if (handoffSeamTail.size < maxTailFrames * 2) {
                handoffSeamTail = FloatArray(maxTailFrames * 2)
            }
            return inputAudioFormat
        }
        return AudioFormat.NOT_SET
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        activeSeam = null
        seamLeadSilenceFrames = 0
        seamExtraHandoffLagFrames = 0
        seamCursorFrames = 0
        seamAudioStarted = false
        handoffActive = false
        handoffLagFrames = 0
        handoffFadePos = 0
        liveRingWriteFrame = 0
        liveRingFilledFrames = 0
        pendingPrerollDelayMs = -1.0
        hasPendingLeadAdjust = false
        pendingLeadAdjustMs = 0.0
        appliedSeamLeadShiftMs = 0.0
        pendingOutStem = null
        activeOutStem = null
        outStemCursorFrames = 0
        outStemEntryFadePos = 0
        outStemFinished = false
        clearOutStemRequested = false
        framesSinceAnchor = 0L
        lastReportedUs = C.TIME_UNSET
        pendingAnchorUs = C.TIME_UNSET
        anchorUs = 0L
        hasAnchor = false
        clearRequested = false
        val armedOut = armedForFlushOutStem
        if (armedOut != null) {
            armedForFlushOutStem = null
            pendingOutStem = armedOut
        }
        val armed = armedForFlushSeam
        if (armed != null) {
            pendingLeadSilenceMs = armedLeadSilenceMs
            pendingExtraLagMs = armedExtraLagMs
            armedForFlushSeam = null
            armedLeadSilenceMs = 0L
            armedExtraLagMs = 0L
            pendingSeam = armed
        }
    }

    override fun onReset() {
        armedForFlushSeam = null
        armedLeadSilenceMs = 0L
        armedExtraLagMs = 0L
        pendingSeam = null
        pendingLeadSilenceMs = 0L
        pendingExtraLagMs = 0L
        hasPendingLeadAdjust = false
        pendingLeadAdjustMs = 0.0
        appliedSeamLeadShiftMs = 0.0
        prerollRingRecording = false
        pendingPrerollDelayMs = -1.0
        armedForFlushOutStem = null
        pendingOutStem = null
        activeOutStem = null
        outStemCursorFrames = 0
        outStemEntryFadePos = 0
        outStemFinished = false
        clearOutStemRequested = false
        framesSinceAnchor = 0L
        lastReportedUs = C.TIME_UNSET
        pendingAnchorUs = C.TIME_UNSET
        anchorUs = 0L
        hasAnchor = false
        activeSeam = null
        seamLeadSilenceFrames = 0
        seamExtraHandoffLagFrames = 0
        seamCursorFrames = 0
        seamAudioStarted = false
        handoffActive = false
        handoffLagFrames = 0
        handoffFadePos = 0
        liveRingWriteFrame = 0
        liveRingFilledFrames = 0
        liveRingCapFrames = 0
        liveRing = FloatArray(0)
        preallocatedRing = null
        preallocatedRingCap = 0
        preallocatedRingCh = 0
        handoffSeamTail = FloatArray(0)
        inScratch = FloatArray(0)
        outScratch = FloatArray(0)
        clearRequested = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val fmt = inputAudioFormat
        if (AudioRoutingMatrix.isBitPerfectActive() ||
            (fmt.encoding != C.ENCODING_PCM_16BIT && fmt.encoding != C.ENCODING_PCM_FLOAT) ||
            fmt.channelCount != 2 || fmt.sampleRate <= 0
        ) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val channelsForClock = fmt.channelCount
        val bytesPerFrameForClock = channelsForClock * (if (fmt.encoding == C.ENCODING_PCM_FLOAT) 4 else 2)
        val inFramesForClock = if (bytesPerFrameForClock > 0) remaining / bytesPerFrameForClock else 0
        val anchor = pendingAnchorUs
        if (anchor != C.TIME_UNSET) {
            pendingAnchorUs = C.TIME_UNSET
            anchorUs = anchor
            framesSinceAnchor = 0L
            hasAnchor = true
        }
        val bufStartUs = anchorUs + framesSinceAnchor * 1_000_000L / fmt.sampleRate
        val bufEndUs = bufStartUs + inFramesForClock.toLong() * 1_000_000L / fmt.sampleRate
        framesSinceAnchor += inFramesForClock

        if (clearRequested) {
            clearRequested = false
            activeSeam = null
            handoffActive = false
            handoffLagFrames = 0
            handoffFadePos = 0
        }
        if (clearOutStemRequested) {
            clearOutStemRequested = false
            activeOutStem = null
            outStemCursorFrames = 0
            outStemEntryFadePos = 0
            outStemFinished = false
        }

        var outStemStartOffset = 0
        val pOut = pendingOutStem
        if (pOut != null && activeSeam == null && hasAnchor && inFramesForClock > 0) {
            val trigUs = pOut.startTimeMs * 1_000L
            if (bufEndUs >= trigUs) {
                pendingOutStem = null
                if (pOut.sampleRate == fmt.sampleRate && pOut.channels == fmt.channelCount) {
                    val deltaFrames = ((trigUs - bufStartUs) * fmt.sampleRate / 1_000_000L).toInt()
                    if (deltaFrames >= -(fmt.sampleRate / 4)) {
                        activeOutStem = pOut
                        outStemFinished = false
                        if (deltaFrames >= 0) {
                            outStemStartOffset = deltaFrames.coerceIn(0, inFramesForClock - 1)
                            outStemCursorFrames = 0
                        } else {
                            outStemStartOffset = 0
                            outStemCursorFrames = (-deltaFrames).coerceIn(0, pOut.totalFrames / 4)
                        }
                        outStemEntryFadeFrames = (fmt.sampleRate * 16 / 1000).coerceIn(128, 1024)
                        outStemEntryFadePos = 0
                    }
                } else {
                    val mmMsg = "SEAM_STEM_DROP reason=fmt_mismatch stem=${pOut.sampleRate}Hz/${pOut.channels}ch live=${fmt.sampleRate}Hz/${fmt.channelCount}ch"
                    Log.w("AutomixDiag", mmMsg)
                    AppLogManager.recordAutomixDiag('W', mmMsg)
                }
            }
        }

        val pending = pendingSeam
        if (pending != null) {
            val leadMs = pendingLeadSilenceMs
            val extraLagMs = pendingExtraLagMs
            pendingSeam = null
            pendingLeadSilenceMs = 0L
            pendingExtraLagMs = 0L
            if (pending.sampleRate == fmt.sampleRate && pending.channels == fmt.channelCount) {
                prerollRingRecording = false
                activeSeam = pending
                seamLeadSilenceFrames = ((leadMs * fmt.sampleRate) / 1000L).toInt().coerceAtLeast(0)
                seamExtraHandoffLagFrames = ((extraLagMs * fmt.sampleRate) / 1000L).toInt()
                seamCursorFrames = 0
                seamAudioStarted = false
                entryFadeFrames = (fmt.sampleRate * 12 / 1000).coerceIn(128, 1024)
                entryFadePos = 0
                handoffActive = false
                handoffLagFrames = 0
                handoffFadeTotal = (fmt.sampleRate * HANDOFF_XFADE_MS / 1000).coerceIn(256, 2048)
                handoffFadePos = 0
                ensureLiveRing(fmt.sampleRate, fmt.channelCount)
            }
        }

        if (hasPendingLeadAdjust && activeSeam != null) {
            hasPendingLeadAdjust = false
            val curSeam = activeSeam!!
            val deltaFrames = ((pendingLeadAdjustMs * fmt.sampleRate) / 1000.0).toInt()
            if (deltaFrames >= 0) {
                if (seamCursorFrames == 0) {
                    seamLeadSilenceFrames += deltaFrames
                    seamExtraHandoffLagFrames += deltaFrames
                }
            } else {
                val wantTrim = -deltaFrames
                val trimFromSilence = min(seamLeadSilenceFrames, wantTrim)
                seamLeadSilenceFrames -= trimFromSilence
                val remTrim = wantTrim - trimFromSilence
                var skipFromSeam = 0
                if (remTrim > 0) {
                    val maxSkip = (curSeam.seamTotalFrames / 8 - seamCursorFrames).coerceAtLeast(0)
                    skipFromSeam = min(remTrim, maxSkip)
                    seamCursorFrames += skipFromSeam
                    if (seamCursorFrames > 0) seamAudioStarted = true
                }
                seamExtraHandoffLagFrames -= (trimFromSilence + skipFromSeam)
            }
        }

        val reqDelayMs = pendingPrerollDelayMs
        if (reqDelayMs >= 0.0 && activeSeam == null) {
            pendingPrerollDelayMs = -1.0
            ensureLiveRing(fmt.sampleRate, fmt.channelCount)
            val delayFrames = ((reqDelayMs * fmt.sampleRate) / 1000.0).toInt()
                .coerceIn(0, maxHandoffLagFrames(fmt.sampleRate))
            if (delayFrames > 0) {
                handoffLagFrames = delayFrames
                handoffFadeTotal = 0
                handoffFadePos = 0
                handoffActive = true
            } else {
                handoffLagFrames = 0
                handoffFadeTotal = 0
                handoffFadePos = 0
                handoffActive = false
            }
        }

        val seam = activeSeam
        val outStem = activeOutStem
        if (seam == null && !handoffActive && outStem == null && !outStemFinished) {
            if (prerollRingRecording) {
                val ch = fmt.channelCount
                val isF = fmt.encoding == C.ENCODING_PCM_FLOAT
                val bpf = ch * (if (isF) 4 else 2)
                val fr = remaining / bpf
                if (fr > 0) {
                    val samps = fr * ch
                    if (inScratch.size < samps) inScratch = FloatArray(samps)
                    val peek = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
                    if (isF) {
                        peek.asFloatBuffer().get(inScratch, 0, samps)
                    } else {
                        val shorts = peek.asShortBuffer()
                        for (i in 0 until samps) inScratch[i] = shorts.get(i) / 32768f
                    }
                    ensureLiveRing(fmt.sampleRate, ch)
                    val cap = liveRingCapFrames
                    val ring = liveRing
                    for (f in 0 until fr) {
                        val wPos = liveRingWriteFrame
                        ring[wPos * 2] = inScratch[f * 2]
                        ring[wPos * 2 + 1] = inScratch[f * 2 + 1]
                        liveRingWriteFrame = (wPos + 1) % cap
                        if (liveRingFilledFrames < cap) liveRingFilledFrames++
                    }
                }
            }
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val channels = fmt.channelCount
        val isFloat = fmt.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val bytesPerFrame = channels * bytesPerSample
        val inFrames = remaining / bytesPerFrame
        if (inFrames <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val inSamples = inFrames * channels
        if (inScratch.size < inSamples) inScratch = FloatArray(inSamples)
        if (outScratch.size < inSamples) outScratch = FloatArray(inSamples)

        val inp = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        if (isFloat) {
            inp.asFloatBuffer().get(inScratch, 0, inSamples)
        } else {
            val shorts = inp.asShortBuffer()
            for (i in 0 until inSamples) inScratch[i] = shorts.get(i) / 32768f
        }
        inputBuffer.position(inputBuffer.position() + inFrames * bytesPerFrame)

        if (outStem != null || outStemFinished) {
            val stemObj = activeOutStem
            val stemPcm = stemObj?.pcm
            val totalStemFrames = stemObj?.totalFrames ?: 0
            for (f in 0 until inFrames) {
                val base = f * 2
                if (f < outStemStartOffset) {
                    outScratch[base] = inScratch[base]
                    outScratch[base + 1] = inScratch[base + 1]
                } else if (stemPcm != null && outStemCursorFrames < totalStemFrames) {
                    val sBase = outStemCursorFrames * 2
                    var l = stemPcm[sBase]
                    var r = stemPcm[sBase + 1]
                    if (outStemEntryFadePos < outStemEntryFadeFrames) {
                        val t = (outStemEntryFadePos + 1).toDouble() / outStemEntryFadeFrames.toDouble()
                        val stemG = sin(t * (PI * 0.5)).toFloat()
                        val liveG = cos(t * (PI * 0.5)).toFloat()
                        l = inScratch[base] * liveG + l * stemG
                        r = inScratch[base + 1] * liveG + r * stemG
                        outStemEntryFadePos++
                    }
                    outScratch[base] = l
                    outScratch[base + 1] = r
                    outStemCursorFrames++
                    if (outStemCursorFrames >= totalStemFrames) {
                        activeOutStem = null
                        outStemFinished = true
                    }
                } else {
                    outScratch[base] = 0f
                    outScratch[base + 1] = 0f
                }
            }
            writeOutputBuffer(outScratch, inFrames, isFloat, bytesPerFrame)
            return
        }

        ensureLiveRing(fmt.sampleRate, channels)

        if (seam == null && handoffActive) {
            val cap = liveRingCapFrames
            val ring = liveRing
            for (f in 0 until inFrames) {
                val base = f * 2
                val wPos = liveRingWriteFrame
                ring[wPos * 2] = inScratch[base]
                ring[wPos * 2 + 1] = inScratch[base + 1]
                liveRingWriteFrame = (wPos + 1) % cap
                if (liveRingFilledFrames < cap) liveRingFilledFrames++

                var l: Float
                var r: Float
                if (liveRingFilledFrames > handoffLagFrames) {
                    val readIdx = (liveRingWriteFrame - 1 - handoffLagFrames + cap * 2) % cap
                    l = ring[readIdx * 2]
                    r = ring[readIdx * 2 + 1]
                } else {
                    l = 0f
                    r = 0f
                }

                if (handoffFadePos < handoffFadeTotal) {
                    val t = (handoffFadePos + 1).toDouble() / handoffFadeTotal.toDouble()
                    val dryGain = sin(t * (PI * 0.5)).toFloat()
                    val wetGain = cos(t * (PI * 0.5)).toFloat()
                    val tBase = min(handoffFadePos, (handoffSeamTail.size / 2) - 1).coerceAtLeast(0) * 2
                    l = handoffSeamTail[tBase] * wetGain + l * dryGain
                    r = handoffSeamTail[tBase + 1] * wetGain + r * dryGain
                    handoffFadePos++
                }
                outScratch[base] = l
                outScratch[base + 1] = r
            }
            writeOutputBuffer(outScratch, inFrames, isFloat, bytesPerFrame)
            return
        }

        val active = seam!!
        val seamPcm = active.pcm
        val fadeReserve = handoffFadeTotal.coerceAtMost(active.seamTotalFrames / 4)
        val seamPlayableFrames = (active.seamTotalFrames - fadeReserve).coerceAtLeast(1)
        val cap = liveRingCapFrames
        val ring = liveRing

        var f = 0
        while (f < inFrames) {
            val base = f * 2
            val wPos = liveRingWriteFrame
            ring[wPos * 2] = inScratch[base]
            ring[wPos * 2 + 1] = inScratch[base + 1]
            liveRingWriteFrame = (wPos + 1) % cap
            if (liveRingFilledFrames < cap) liveRingFilledFrames++

            if (activeSeam != null && seamLeadSilenceFrames > 0) {
                outScratch[base] = 0f
                outScratch[base + 1] = 0f
                seamLeadSilenceFrames--
            } else if (activeSeam != null && seamCursorFrames < seamPlayableFrames) {
                val sBase = seamCursorFrames * 2
                var l = seamPcm[sBase]
                var r = seamPcm[sBase + 1]
                if (entryFadePos < entryFadeFrames) {
                    val g = (entryFadePos + 1).toFloat() / entryFadeFrames.toFloat()
                    l *= g
                    r *= g
                    entryFadePos++
                }
                outScratch[base] = l
                outScratch[base + 1] = r
                if (seamCursorFrames == 0) seamAudioStarted = true
                seamCursorFrames++

                if (seamCursorFrames >= seamPlayableFrames) {
                    lockHandoff(active, seamPlayableFrames, fadeReserve)
                }
            } else {
                val readIdx = (liveRingWriteFrame - 1 - handoffLagFrames + cap * 2) % cap
                var l = ring[readIdx * 2]
                var r = ring[readIdx * 2 + 1]
                if (handoffFadePos < handoffFadeTotal) {
                    val t = (handoffFadePos + 1).toDouble() / handoffFadeTotal.toDouble()
                    val dryGain = sin(t * (PI * 0.5)).toFloat()
                    val wetGain = cos(t * (PI * 0.5)).toFloat()
                    val tBase = min(handoffFadePos, (handoffSeamTail.size / 2) - 1).coerceAtLeast(0) * 2
                    l = handoffSeamTail[tBase] * wetGain + l * dryGain
                    r = handoffSeamTail[tBase + 1] * wetGain + r * dryGain
                    handoffFadePos++
                }
                outScratch[base] = l
                outScratch[base + 1] = r
            }
            f++
        }

        writeOutputBuffer(outScratch, inFrames, isFloat, bytesPerFrame)
    }

    private fun lockHandoff(
        seam: SeamPrerenderer.PreparedSeam,
        seamPlayableFrames: Int,
        fadeReserve: Int,
    ) {
        val tailCount = fadeReserve.coerceAtLeast(1)
        if (handoffSeamTail.size < tailCount * 2) {
            handoffSeamTail = FloatArray(tailCount * 2)
        }
        val availTail = (seam.seamTotalFrames - seamPlayableFrames).coerceIn(0, tailCount)
        if (availTail > 0) {
            System.arraycopy(seam.pcm, seamPlayableFrames * 2, handoffSeamTail, 0, availTail * 2)
        }
        handoffFadeTotal = availTail.coerceAtLeast(1)
        handoffFadePos = 0

        val maxAvailLag = (liveRingFilledFrames - FINGERPRINT_FRAMES - 4).coerceAtLeast(0)
        val expectedLag = (seam.expectedLagFrames + seamExtraHandoffLagFrames).coerceIn(0, maxAvailLag)

        var bestLag = expectedLag
        var bestCorr = 0f

        if (seamPlayableFrames >= FINGERPRINT_FRAMES && maxAvailLag >= 32) {
            val fpStart = seamPlayableFrames - FINGERPRINT_FRAMES
            val fp = handoffFpScratch
            var fpEnergy = 0.0
            for (i in 0 until FINGERPRINT_FRAMES) {
                val base = (fpStart + i) * 2
                val m = 0.5f * (seam.pcm[base] + seam.pcm[base + 1])
                fp[i] = m
                fpEnergy += m * m
            }
            if (fpEnergy > 1e-5) {
                val cap = liveRingCapFrames
                val ring = liveRing
                val head = liveRingWriteFrame - 1

                fun refineAround(centerLag: Int, loBound: Int, hiBound: Int, halfSpan: Int): Pair<Int, Double> {
                    val midMin = max(loBound, centerLag - halfSpan)
                    val midMax = min(hiBound, centerLag + halfSpan)
                    var midBestLag = centerLag
                    var midBestScore = -2.0
                    for (ml in midMin..midMax) {
                        val corr = correlateRing(ring, cap, head, ml, fp, fpEnergy, stride = 4)
                        if (corr > midBestScore) {
                            midBestScore = corr
                            midBestLag = ml
                        }
                    }
                    val fineMin = max(loBound, midBestLag - 2)
                    val fineMax = min(hiBound, midBestLag + 2)
                    var fineBestLag = midBestLag
                    var fineBestScore = -2.0
                    for (fl in fineMin..fineMax) {
                        val corr = correlateRing(ring, cap, head, fl, fp, fpEnergy, stride = 1)
                        if (corr > fineBestScore) {
                            fineBestScore = corr
                            fineBestLag = fl
                        }
                    }
                    return fineBestLag to fineBestScore
                }

                val searchRadius = (seam.sampleRate * 600 / 1000).coerceIn(4096, 57_600)
                val minLag = max(0, expectedLag - searchRadius)
                val maxLag = min(maxAvailLag, expectedLag + searchRadius)
                var coarseBestLag = expectedLag
                var coarseBestScore = -2.0
                var lag = minLag
                while (lag <= maxLag) {
                    val corr = correlateRing(ring, cap, head, lag, fp, fpEnergy, stride = 16)
                    if (corr > coarseBestScore) {
                        coarseBestScore = corr
                        coarseBestLag = lag
                    }
                    lag += 4
                }
                var (candLag, candScore) = refineAround(coarseBestLag, minLag, maxLag, halfSpan = 8)

                if (candScore < 0.85 && (minLag > 0 || maxLag < maxAvailLag)) {
                    var fullBestLag = candLag
                    var fullBestScore = -2.0
                    val rescueStep = max(8, maxAvailLag / 12_000)
                    var fl = 0
                    while (fl <= maxAvailLag) {
                        val corr = correlateRing(ring, cap, head, fl, fp, fpEnergy, stride = 32)
                        if (corr > fullBestScore) {
                            fullBestScore = corr
                            fullBestLag = fl
                        }
                        fl += rescueStep
                    }
                    val (rescueLag, rescueScore) = refineAround(fullBestLag, 0, maxAvailLag, halfSpan = max(12, rescueStep))
                    if (rescueScore > candScore) {
                        candLag = rescueLag
                        candScore = rescueScore
                    }
                }

                val localLockOk = candScore >= 0.68 && kotlin.math.abs(candLag - expectedLag) <= seam.sampleRate / 4
                if (candScore >= 0.85 || localLockOk) {
                    bestLag = candLag
                    bestCorr = candScore.toFloat()
                } else {
                    bestCorr = candScore.coerceAtLeast(0.0).toFloat()
                }
            }
        }

        handoffLagFrames = bestLag
        handoffActive = true
        activeSeam = null

        val errFrames = bestLag - expectedLag
        val msg = "SEAM_HANDOFF lagFrames=$bestLag expected=$expectedLag errFrames=$errFrames corr=${"%.2f".format(bestCorr)} ringMs=${(liveRingFilledFrames * 1000L) / seam.sampleRate.coerceAtLeast(1)}"
        Log.i("AutomixDiag", msg)
        AppLogManager.recordAutomixDiag('I', msg)
    }

    private fun correlateRing(
        ring: FloatArray,
        cap: Int,
        head: Int,
        lag: Int,
        fp: FloatArray,
        fpEnergy: Double,
        stride: Int,
    ): Double {
        val len = fp.size
        var dot = 0.0
        var ringEnergy = 0.0
        val startOffset = head - lag - (len - 1)
        var i = 0
        while (i < len) {
            val idx = ((startOffset + i) % cap + cap) % cap
            val m = 0.5f * (ring[idx * 2] + ring[idx * 2 + 1])
            dot += fp[i] * m
            ringEnergy += m * m
            i += stride
        }
        val fpE = if (stride == 1) fpEnergy else fpEnergy / stride
        val denom = sqrt(fpE * ringEnergy)
        if (denom < 1e-6) return 0.0
        return dot / denom
    }

    private fun ensureLiveRing(sampleRate: Int, channels: Int) {
        val targetCap = ringFramesFor(sampleRate)
        if (liveRingCapFrames != targetCap || liveRing.size != targetCap * channels) {
            val pre = preallocatedRing
            val adopted = if (pre != null && preallocatedRingCap == targetCap &&
                preallocatedRingCh == channels && pre.size == targetCap * channels
            ) {
                preallocatedRing = null
                preallocatedRingCap = 0
                preallocatedRingCh = 0
                pre
            } else {
                FloatArray(targetCap * channels)
            }
            liveRingCapFrames = targetCap
            liveRing = adopted
            liveRingWriteFrame = 0
            liveRingFilledFrames = 0
        }
    }

    private fun writeOutputBuffer(
        samples: FloatArray,
        outFrames: Int,
        isFloat: Boolean,
        bytesPerFrame: Int,
    ) {
        val outSamples = outFrames * 2
        val out = replaceOutputBuffer(outFrames * bytesPerFrame).order(ByteOrder.nativeOrder())
        if (isFloat) {
            for (i in 0 until outSamples) {
                out.putFloat(samples[i].coerceIn(-1f, 1f))
            }
        } else {
            for (i in 0 until outSamples) {
                val s = samples[i]
                val scaled = if (s.isFinite()) (s * 32768f).coerceIn(-32768f, 32767f) else 0f
                out.putShort(scaled.roundToInt().toShort())
            }
        }
        out.flip()
    }

    companion object {
        private const val MIN_LIVE_RING_FRAMES = 65_536
        private const val FINGERPRINT_FRAMES = 2048
        private const val HANDOFF_XFADE_MS = 18

        fun ringFramesFor(sampleRate: Int): Int =
            max(MIN_LIVE_RING_FRAMES, (sampleRate.coerceIn(8_000, 192_000) * 5))

        fun maxHandoffLagFrames(sampleRate: Int): Int {
            val ring = ringFramesFor(sampleRate)
            val margin = (sampleRate / 4).coerceAtLeast(8_192)
            return (ring - margin).coerceAtLeast(8_192)
        }
    }
}
