package com.alananasss.kittytune.audio.usb

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.round

class BitPerfectContainerAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val TAG = "BitPerfectContainerProc"
    }

    private var pendingBytes = ByteArray(0)
    private var pendingCount = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!UsbAudioManager.shouldBypassPcmEffects) return inputAudioFormat
        val target = UsbAudioManager.containerUpgradeTarget
        var outEncoding = inputAudioFormat.encoding
        if (target != 0) {
            val targetMedia3 = UsbAudioManager.mapAudioFormatToMedia3(target)
            val upgrade = when (inputAudioFormat.encoding) {
                C.ENCODING_PCM_16BIT ->
                    targetMedia3 == C.ENCODING_PCM_24BIT || targetMedia3 == C.ENCODING_PCM_32BIT
                C.ENCODING_PCM_16BIT_BIG_ENDIAN ->
                    targetMedia3 == C.ENCODING_PCM_16BIT ||
                        targetMedia3 == C.ENCODING_PCM_24BIT ||
                        targetMedia3 == C.ENCODING_PCM_32BIT
                C.ENCODING_PCM_24BIT -> targetMedia3 == C.ENCODING_PCM_32BIT
                C.ENCODING_PCM_24BIT_BIG_ENDIAN ->
                    targetMedia3 == C.ENCODING_PCM_24BIT || targetMedia3 == C.ENCODING_PCM_32BIT
                C.ENCODING_PCM_32BIT_BIG_ENDIAN -> targetMedia3 == C.ENCODING_PCM_32BIT
                C.ENCODING_PCM_FLOAT ->
                    targetMedia3 == C.ENCODING_PCM_24BIT || targetMedia3 == C.ENCODING_PCM_32BIT
                else -> false
            }
            if (upgrade) outEncoding = targetMedia3
        }
        val outChannels = if (UsbAudioManager.channelUpgradeToStereo && inputAudioFormat.channelCount == 1) {
            2
        } else {
            inputAudioFormat.channelCount
        }
        if (outEncoding != inputAudioFormat.encoding || outChannels != inputAudioFormat.channelCount) {
            return AudioProcessor.AudioFormat(
                inputAudioFormat.sampleRate,
                outChannels,
                outEncoding,
            )
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val inEnc = inputAudioFormat.encoding
        val outEnc = outputAudioFormat.encoding
        val inChannels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val outChannels = outputAudioFormat.channelCount.coerceAtLeast(1)
        val duplicateMono = inChannels == 1 && outChannels == 2

        if (inEnc == outEnc && !duplicateMono) {
            val buffer = replaceOutputBuffer(remaining)
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        val srcBps = bytesPerSampleMedia3(inEnc)
        val dstBps = bytesPerSampleMedia3(outEnc)
        val frameBytes = srcBps * inChannels

        val source: ByteBuffer = if (pendingCount > 0) {
            val combined = ByteBuffer.allocate(pendingCount + remaining).order(ByteOrder.LITTLE_ENDIAN)
            combined.put(pendingBytes, 0, pendingCount)
            combined.put(inputBuffer)
            combined.flip()
            pendingCount = 0
            combined
        } else {
            inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            inputBuffer
        }

        val totalAvail = source.remaining()
        val aligned = totalAvail - (totalAvail % frameBytes)
        if (aligned <= 0) {
            if (pendingBytes.size < frameBytes) pendingBytes = ByteArray(frameBytes)
            pendingCount = totalAvail
            source.get(pendingBytes, 0, totalAvail)
            return
        }

        val samples = aligned / srcBps
        val dupFactor = if (duplicateMono) 2 else 1
        val out = replaceOutputBuffer(samples * dupFactor * dstBps)
        out.order(ByteOrder.LITTLE_ENDIAN)

        if (inEnc == outEnc && duplicateMono) {
            val slice = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            slice.limit(slice.position() + aligned)
            PcmContainerConverter.duplicateMono(slice, out, srcBps)
            source.position(source.position() + aligned)
            val tail = source.remaining()
            if (tail > 0) {
                if (pendingBytes.size < frameBytes) pendingBytes = ByteArray(frameBytes)
                pendingCount = tail.coerceAtMost(pendingBytes.size)
                source.get(pendingBytes, 0, pendingCount)
            }
            out.flip()
            return
        }

        var i = 0
        while (i < samples) {
            when {
                inEnc == C.ENCODING_PCM_16BIT && outEnc == C.ENCODING_PCM_32BIT -> {
                    val v = source.short.toInt() shl 16
                    out.putInt(v)
                    if (duplicateMono) out.putInt(v)
                }
                inEnc == C.ENCODING_PCM_16BIT && outEnc == C.ENCODING_PCM_24BIT -> {
                    val v = source.short.toInt() shl 8
                    val b0 = (v and 0xFF).toByte()
                    val b1 = ((v shr 8) and 0xFF).toByte()
                    val b2 = ((v shr 16) and 0xFF).toByte()
                    out.put(b0); out.put(b1); out.put(b2)
                    if (duplicateMono) { out.put(b0); out.put(b1); out.put(b2) }
                }
                inEnc == C.ENCODING_PCM_16BIT_BIG_ENDIAN && outEnc == C.ENCODING_PCM_16BIT -> {
                    val b1 = source.get()
                    val b0 = source.get()
                    out.put(b0); out.put(b1)
                    if (duplicateMono) { out.put(b0); out.put(b1) }
                }
                inEnc == C.ENCODING_PCM_16BIT_BIG_ENDIAN && outEnc == C.ENCODING_PCM_24BIT -> {
                    val b1 = source.get().toInt()
                    val b0 = source.get().toInt() and 0xFF
                    val v = (b0 or (b1 shl 8)) shl 8
                    val o0 = (v and 0xFF).toByte()
                    val o1 = ((v shr 8) and 0xFF).toByte()
                    val o2 = ((v shr 16) and 0xFF).toByte()
                    out.put(o0); out.put(o1); out.put(o2)
                    if (duplicateMono) { out.put(o0); out.put(o1); out.put(o2) }
                }
                inEnc == C.ENCODING_PCM_16BIT_BIG_ENDIAN && outEnc == C.ENCODING_PCM_32BIT -> {
                    val b1 = source.get().toInt()
                    val b0 = source.get().toInt() and 0xFF
                    val v = (b0 or (b1 shl 8)) shl 16
                    out.putInt(v)
                    if (duplicateMono) out.putInt(v)
                }
                inEnc == C.ENCODING_PCM_24BIT && outEnc == C.ENCODING_PCM_32BIT -> {
                    val b0 = source.get().toInt() and 0xFF
                    val b1 = source.get().toInt() and 0xFF
                    val b2 = source.get().toInt()
                    val v = (b0 or (b1 shl 8) or (b2 shl 16)) shl 8
                    out.putInt(v)
                    if (duplicateMono) out.putInt(v)
                }
                inEnc == C.ENCODING_PCM_24BIT_BIG_ENDIAN && outEnc == C.ENCODING_PCM_32BIT -> {
                    val b2 = source.get().toInt()
                    val b1 = source.get().toInt() and 0xFF
                    val b0 = source.get().toInt() and 0xFF
                    val v = (b0 or (b1 shl 8) or (b2 shl 16)) shl 8
                    out.putInt(v)
                    if (duplicateMono) out.putInt(v)
                }
                inEnc == C.ENCODING_PCM_24BIT_BIG_ENDIAN && outEnc == C.ENCODING_PCM_24BIT -> {
                    val b2 = source.get()
                    val b1 = source.get()
                    val b0 = source.get()
                    out.put(b0); out.put(b1); out.put(b2)
                    if (duplicateMono) { out.put(b0); out.put(b1); out.put(b2) }
                }
                inEnc == C.ENCODING_PCM_32BIT_BIG_ENDIAN && outEnc == C.ENCODING_PCM_32BIT -> {
                    val b3 = source.get().toInt()
                    val b2 = source.get().toInt() and 0xFF
                    val b1 = source.get().toInt() and 0xFF
                    val b0 = source.get().toInt() and 0xFF
                    val v = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                    out.putInt(v)
                    if (duplicateMono) out.putInt(v)
                }
                inEnc == C.ENCODING_PCM_FLOAT && outEnc == C.ENCODING_PCM_32BIT -> {
                    val f = source.float
                    val v = when {
                        f.isNaN() -> 0
                        f <= -1.0f -> Int.MIN_VALUE
                        f >= 1.0f -> Int.MAX_VALUE
                        else -> round(f.toDouble() * 2147483648.0).toLong()
                            .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                            .toInt()
                    }
                    out.putInt(v)
                    if (duplicateMono) out.putInt(v)
                }
                inEnc == C.ENCODING_PCM_FLOAT && outEnc == C.ENCODING_PCM_24BIT -> {
                    val f = source.float
                    val v = when {
                        f.isNaN() -> 0
                        f <= -1.0f -> -8388608
                        f >= 1.0f -> 8388607
                        else -> round(f.toDouble() * 8388608.0).toInt()
                            .coerceIn(-8388608, 8388607)
                    }
                    val o0 = (v and 0xFF).toByte()
                    val o1 = ((v shr 8) and 0xFF).toByte()
                    val o2 = ((v shr 16) and 0xFF).toByte()
                    out.put(o0); out.put(o1); out.put(o2)
                    if (duplicateMono) { out.put(o0); out.put(o1); out.put(o2) }
                }
                else -> {
                    Log.e(TAG, "Unsupported bit-perfect container conversion: inEnc=$inEnc -> outEnc=$outEnc")
                    source.position(source.limit())
                    out.clear()
                    out.flip()
                    return
                }
            }
            i++
        }

        val tail = source.remaining()
        if (tail > 0) {
            if (pendingBytes.size < frameBytes) pendingBytes = ByteArray(frameBytes)
            pendingCount = tail.coerceAtMost(pendingBytes.size)
            source.get(pendingBytes, 0, pendingCount)
        }
        out.flip()
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        pendingCount = 0
    }

    override fun onReset() {
        pendingCount = 0
        pendingBytes = ByteArray(0)
    }

    private fun bytesPerSampleMedia3(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
        else -> 2
    }
}
