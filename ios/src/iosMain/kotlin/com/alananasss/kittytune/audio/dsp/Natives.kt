@file:OptIn(ExperimentalForeignApi::class)

package com.alananasss.kittytune.audio.dsp

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toLong

// KittyTuneAudioDSP.cpp in Kotlin, function for function. The source copy sends each `external fun` here.

private const val THRESHOLD = 0.8912509f // -1 dBFS

private fun db(linear: Float) = if (linear <= 0f) -120f else 20f * log10(linear)
private fun hold(state: Any): Long = StableRef.create(state).asCPointer().toLong()
private inline fun <reified T : Any> held(handle: Long): T? = handle.toCPointer<kotlinx.cinterop.COpaque>()?.asStableRef<T>()?.get()
private fun drop(handle: Long) { handle.toCPointer<kotlinx.cinterop.COpaque>()?.asStableRef<Any>()?.dispose() }

/** Delays the audio by 5 ms and lowers it before a peak comes out; one gain for every channel. */
internal class Limiter(private val channels: Int, sampleRate: Int) {
    private val lookahead = (sampleRate * 5f / 1000f).toInt().coerceAtLeast(1)
    private val delay = FloatArray(lookahead * channels)
    private var at = 0
    // The lowest gain wanted over the lookahead: a queue that only keeps values still able to be the minimum.
    private val room = lookahead + 2
    private val values = FloatArray(room)
    private val frames = LongArray(room)
    private var head = 0
    private var size = 0
    private var frame = 0L
    private var gain = 1f
    private val attack = 1f - exp(-5f / lookahead)
    private val release = 1f - exp(-1f / (sampleRate * 150f / 1000f))

    fun reset() { delay.fill(0f); at = 0; head = 0; size = 0; frame = 0; gain = 1f }

    fun process(f: FloatArray, offset: Int, active: Boolean) {
        var peak = 0f
        for (c in 0 until channels) { val v = abs(f[offset + c]); if (v > peak) peak = v }
        val required = if (active && peak > THRESHOLD) THRESHOLD / peak else 1f
        // Nothing to lower, now or in what is still to come out: nearly all there is to hear, so it costs a copy.
        if (required == 1f && gain == 1f && (size == 0 || values[head] >= 1f)) {
            values[head] = 1f; frames[head] = frame; size = 1
            val from = at * channels
            for (c in 0 until channels) {
                val delayed = delay[from + c]
                delay[from + c] = f[offset + c]
                f[offset + c] = if (active) delayed.coerceIn(-THRESHOLD, THRESHOLD) else delayed
            }
            if (++at == lookahead) at = 0
            frame++
            return
        }
        while (size > 0 && values[(head + size - 1) % room] >= required) size--
        val slot = (head + size) % room
        values[slot] = required; frames[slot] = frame; size++
        while (size > 0 && frames[head] <= frame - lookahead) { head = (head + 1) % room; size-- }
        val target = if (size > 0) values[head] else 1f
        gain += (target - gain) * if (target < gain) attack else release
        // It would come ever closer without getting there; a hundredth of a decibel is not heard.
        if (target == 1f && gain > 0.999f) gain = 1f
        val from = at * channels
        for (c in 0 until channels) {
            val delayed = delay[from + c]
            delay[from + c] = f[offset + c]
            val out = delayed * gain
            f[offset + c] = if (active) out.coerceIn(-THRESHOLD, THRESHOLD) else out
        }
        at = (at + 1) % lookahead
        frame++
    }
}

private class Scratch { var data = FloatArray(0); fun of(size: Int): FloatArray { if (data.size < size) data = FloatArray(size); return data } }

// PCM is read and written straight in the buffers' bytes: this runs for every sample played.
private fun read(from: ByteBuffer, offset: Int, into: FloatArray, count: Int) {
    val d = from.data; var i = from.offset + offset
    for (k in 0 until count) { into[k] = ((d[i].toInt() and 0xff) or (d[i + 1].toInt() shl 8)) / 32768f; i += 2 }
}
private fun write(v: FloatArray, into: ByteBuffer, count: Int) {
    val d = into.data; var i = into.offset
    for (k in 0 until count) { val s = v[k].let { if (it.isNaN()) 0 else (it.coerceIn(-1f, 1f) * 32767f).roundToInt() }; d[i] = s.toByte(); d[i + 1] = (s shr 8).toByte(); i += 2 }
}

internal object TrackNormalizerProcessorNatives {
    private class State(val channels: Int, val sampleRate: Int) {
        var meter = LoudnessMeter(channels, sampleRate)
        var measured = 0L
        var peak = 0f
        val limiter = Limiter(channels, sampleRate)
        val scratch = Scratch()
    }
    fun nativeCreate(channels: Int, sampleRate: Int): Long = hold(State(channels, sampleRate))
    fun nativeDestroy(handle: Long) = drop(handle)
    fun nativeResetMeter(handle: Long) { held<State>(handle)?.run { meter = LoudnessMeter(channels, sampleRate); measured = 0; peak = 0f } }
    fun nativeFlush(handle: Long) { held<State>(handle)?.limiter?.reset() }
    fun nativeProcess(handle: Long, input: ByteBuffer, output: ByteBuffer, numFrames: Int, inOffset: Int, measure: Boolean, startGain: Float, endGain: Float, limit: Boolean) {
        val s = held<State>(handle) ?: return
        if (numFrames <= 0) return
        val count = numFrames * s.channels
        val f = s.scratch.of(count)
        read(input, inOffset, f, count)
        if (measure) {
            s.meter.add(f, numFrames)
            s.measured += numFrames
            for (i in 0 until count) { val v = abs(f[i]); if (v > s.peak) s.peak = v }
        }
        val step = (endGain - startGain) / numFrames
        var gain = startGain
        for (frame in 0 until numFrames) {
            gain += step
            val at = frame * s.channels
            for (c in 0 until s.channels) f[at + c] *= gain
            s.limiter.process(f, at, limit)
        }
        write(f, output, count)
    }
    fun nativeGetStats(handle: Long, out: FloatArray) {
        val s = held<State>(handle)
        fun valid(v: Double) = if (v.isFinite() && v > -70) v.toFloat() else Float.NaN
        out[0] = s?.meter?.momentary?.let(::valid) ?: Float.NaN
        out[1] = s?.meter?.shortTerm?.let(::valid) ?: Float.NaN
        out[2] = s?.meter?.integrated?.let(::valid) ?: Float.NaN
        out[3] = s?.let { db(it.peak) } ?: -120f
        out[4] = s?.let { (it.measured.toDouble() / it.sampleRate).toFloat() } ?: 0f
    }
}

internal object SafetyLimiterProcessorNatives {
    private class State(val channels: Int, sampleRate: Int) { val limiter = Limiter(channels, sampleRate); val scratch = Scratch() }
    fun nativeCreate(channels: Int, sampleRate: Int): Long = hold(State(channels, sampleRate))
    fun nativeDestroy(handle: Long) = drop(handle)
    fun nativeFlush(handle: Long) { held<State>(handle)?.limiter?.reset() }
    fun nativeProcess(handle: Long, input: ByteBuffer, output: ByteBuffer, numFrames: Int, inOffset: Int, active: Boolean) {
        val s = held<State>(handle) ?: return
        if (numFrames <= 0) return
        val count = numFrames * s.channels
        val f = s.scratch.of(count)
        read(input, inOffset, f, count)
        for (frame in 0 until numFrames) s.limiter.process(f, frame * s.channels, active)
        write(f, output, count)
    }
}

internal object AudioScannerManagerNatives {
    fun nativeCreateAnalyzer(channels: Int, sampleRate: Int): Long = hold(LoudnessMeter(channels, sampleRate, truePeak = true))
    fun nativeDestroyAnalyzer(handle: Long) = drop(handle)
    fun nativeAddFramesFloat(handle: Long, samples: FloatArray, numFrames: Int) { held<LoudnessMeter>(handle)?.add(samples, numFrames) }
    fun nativeGetAnalyzedLoudness(handle: Long): Float = held<LoudnessMeter>(handle)?.integrated?.takeIf { it.isFinite() }?.toFloat() ?: -70f
    fun nativeGetAnalyzedTruePeakDb(handle: Long): Float = held<LoudnessMeter>(handle)?.let { db(it.truePeakLinear) } ?: -120f
}
