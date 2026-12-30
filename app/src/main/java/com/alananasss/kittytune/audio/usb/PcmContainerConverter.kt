package com.alananasss.kittytune.audio.usb

import android.media.AudioFormat
import java.nio.ByteBuffer
import kotlin.math.round

object PcmContainerConverter {

    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 2
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> 2
    }

    fun bitDepth(encoding: Int): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT -> 32
        AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    fun isIntegerEncoding(encoding: Int): Boolean = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT,
        AudioFormat.ENCODING_PCM_24BIT_PACKED,
        AudioFormat.ENCODING_PCM_32BIT -> true
        else -> false
    }

    fun isLosslessUpgrade(srcEncoding: Int, dstEncoding: Int): Boolean {
        if (!isIntegerEncoding(srcEncoding) || !isIntegerEncoding(dstEncoding)) return false
        if (srcEncoding == dstEncoding) return false
        return bitDepth(dstEncoding) > bitDepth(srcEncoding)
    }

    fun alignToFrame(sizeBytes: Int, channelCount: Int, encoding: Int): Int {
        val frameBytes = bytesPerSample(encoding) * channelCount.coerceAtLeast(1)
        if (frameBytes <= 0) return sizeBytes
        return sizeBytes - (sizeBytes % frameBytes)
    }

    fun expandLossless(src: ByteBuffer, dst: ByteBuffer, srcEncoding: Int, dstEncoding: Int, channelCount: Int): Int {
        if (!isLosslessUpgrade(srcEncoding, dstEncoding)) return 0
        src.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        dst.order(java.nio.ByteOrder.LITTLE_ENDIAN)

        val srcBps = bytesPerSample(srcEncoding)
        val dstBps = bytesPerSample(dstEncoding)
        val frameBytes = srcBps * channelCount.coerceAtLeast(1)
        val srcRemaining = src.remaining()
        val wholeBytes = srcRemaining - (srcRemaining % frameBytes)
        if (wholeBytes <= 0) return 0

        val frames = wholeBytes / frameBytes
        var written = 0

        when (srcEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> when (dstEncoding) {
                AudioFormat.ENCODING_PCM_32BIT -> {
                    repeat(frames * channelCount) {
                        val s = src.short.toInt()
                        dst.putInt(s shl 16)
                        written += 4
                    }
                }
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                    repeat(frames * channelCount) {
                        val v = src.short.toInt() shl 8
                        dst.put((v and 0xFF).toByte())
                        dst.put(((v shr 8) and 0xFF).toByte())
                        dst.put(((v shr 16) and 0xFF).toByte())
                        written += 3
                    }
                }
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> if (dstEncoding == AudioFormat.ENCODING_PCM_32BIT) {
                repeat(frames * channelCount) {
                    val b0 = src.get().toInt() and 0xFF
                    val b1 = src.get().toInt() and 0xFF
                    val b2 = src.get().toInt()
                    val v = b0 or (b1 shl 8) or (b2 shl 16)
                    dst.putInt(v shl 8)
                    written += 4
                }
            }
        }
        return written
    }

    fun expandFloatTo32(src: ByteBuffer, dst: ByteBuffer, channelCount: Int): Int {
        src.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        dst.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val frameBytes = 4 * channelCount.coerceAtLeast(1)
        val srcRemaining = src.remaining()
        val wholeBytes = srcRemaining - (srcRemaining % frameBytes)
        if (wholeBytes <= 0) return 0

        val samples = wholeBytes / 4
        var written = 0
        repeat(samples) {
            val f = src.float
            val v = when {
                f.isNaN() -> 0
                f <= -1.0f -> Int.MIN_VALUE
                f >= 1.0f -> Int.MAX_VALUE
                else -> round(f.toDouble() * 2147483648.0).toLong()
                    .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                    .toInt()
            }
            dst.putInt(v)
            written += 4
        }
        return written
    }

    fun duplicateMono(src: ByteBuffer, dst: ByteBuffer, bytesPerSample: Int): Int {
        if (bytesPerSample <= 0) return 0
        val srcRemaining = src.remaining()
        val wholeBytes = srcRemaining - (srcRemaining % bytesPerSample)
        if (wholeBytes <= 0) return 0
        val samples = wholeBytes / bytesPerSample
        src.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        dst.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var written = 0
        when (bytesPerSample) {
            2 -> {
                repeat(samples) {
                    val s = src.short
                    dst.putShort(s)
                    dst.putShort(s)
                    written += 4
                }
            }
            3 -> {
                repeat(samples) {
                    val b0 = src.get()
                    val b1 = src.get()
                    val b2 = src.get()
                    dst.put(b0); dst.put(b1); dst.put(b2)
                    dst.put(b0); dst.put(b1); dst.put(b2)
                    written += 6
                }
            }
            4 -> {
                repeat(samples) {
                    val v = src.int
                    dst.putInt(v)
                    dst.putInt(v)
                    written += 8
                }
            }
            else -> {
                val tmp = ByteArray(bytesPerSample)
                repeat(samples) {
                    src.get(tmp)
                    dst.put(tmp)
                    dst.put(tmp)
                    written += bytesPerSample * 2
                }
            }
        }
        return written
    }
}
