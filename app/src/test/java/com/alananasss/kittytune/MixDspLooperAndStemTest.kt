package com.alananasss.kittytune

import com.alananasss.kittytune.audio.automix.MixDspAutomation
import com.alananasss.kittytune.audio.automix.MixDspCore
import com.alananasss.kittytune.audio.automix.AudioFft
import com.alananasss.kittytune.audio.automix.OnnxStemSeparator
import java.nio.FloatBuffer
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertTrue

class MixDspLooperAndStemTest {

    @Test
    fun `outgoing looper captures pre-roll and repeats loop with bypassBeforeStart true`() {
        val sr = 44_100
        val core = MixDspCore(sr, channels = 1)
        val startUs = 1_000_000L
        val loopUs = 500_000L
        val auto = MixDspAutomation(
            startUs = startUs,
            endUs = startUs + 4_000_000L,
            loopStartUs = startUs,
            loopLengthUs = loopUs,
            bypassBeforeStart = true,
        )
        core.prepareFor(auto)
        assertTrue(core.hasPreallocatedLooper(), "prepareFor() must pre-allocate Looper")

        val totalFrames = sr * 3
        val raw = FloatArray(totalFrames) { i ->
            val t = i.toDouble() / sr
            (0.45 * sin(2.0 * PI * (220.0 + 180.0 * t) * t)).toFloat()
        }
        val out = raw.copyOf()

        val startFrame = (startUs * sr / 1_000_000L).toInt()
        val loopFrames = (loopUs * sr / 1_000_000L).toInt()
        var pos = startFrame - (sr / 10)
        while (pos < startFrame + loopFrames * 2 + 2048) {
            val n = minOf(1024, totalFrames - pos)
            val chunk = out.copyOfRange(pos, pos + n)
            val posUs = pos.toLong() * 1_000_000L / sr
            core.process(chunk, n, posUs, auto)
            System.arraycopy(chunk, 0, out, pos, n)
            pos += n
        }
        assertTrue(core.hasPreallocatedLooper(), "Looper buffer must not be wiped when window opens")

        var maxCycleDiff = 0f
        var maxRawDiff = 0f
        for (k in 4000 until 12000) {
            val c1 = out[startFrame + k]
            val c2 = out[startFrame + loopFrames + k]
            val r2 = raw[startFrame + loopFrames + k]
            val d12 = abs(c1 - c2)
            val dr = abs(c2 - r2)
            if (d12 > maxCycleDiff) maxCycleDiff = d12
            if (dr > maxRawDiff) maxRawDiff = dr
        }
        assertTrue(maxRawDiff > 0.20f, "expected cycle 2 to repeat cycle 1 instead of raw track (maxRawDiff=$maxRawDiff)")
        assertTrue(maxCycleDiff < 0.05f, "expected cycle 2 to match cycle 1 closely (maxCycleDiff=$maxCycleDiff)")
    }

    @Test
    fun `outgoing looper still captures and loops on cold start without pre-roll`() {
        val sr = 44_100
        val core = MixDspCore(sr, channels = 1)
        val startUs = 1_000_000L
        val loopUs = 500_000L
        val auto = MixDspAutomation(
            startUs = startUs,
            endUs = startUs + 4_000_000L,
            loopStartUs = startUs,
            loopLengthUs = loopUs,
            bypassBeforeStart = true,
        )
        core.prepareFor(auto)

        val totalFrames = sr * 3
        val raw = FloatArray(totalFrames) { i ->
            val t = i.toDouble() / sr
            (0.45 * sin(2.0 * PI * (240.0 + 160.0 * t) * t)).toFloat()
        }
        val out = raw.copyOf()

        val startFrame = (startUs * sr / 1_000_000L).toInt()
        val loopFrames = (loopUs * sr / 1_000_000L).toInt()
        val seamFrames = (15L * sr / 1000L).toInt()
        var pos = startFrame
        while (pos < startFrame + seamFrames + loopFrames * 2 + 2048) {
            val n = minOf(1024, totalFrames - pos)
            val chunk = out.copyOfRange(pos, pos + n)
            val posUs = pos.toLong() * 1_000_000L / sr
            core.process(chunk, n, posUs, auto)
            System.arraycopy(chunk, 0, out, pos, n)
            pos += n
        }

        var maxCycleDiff = 0f
        var maxRawDiff = 0f
        for (k in 4000 until 12000) {
            val c1 = out[startFrame + seamFrames + k]
            val c2 = out[startFrame + seamFrames + loopFrames + k]
            val r2 = raw[startFrame + seamFrames + loopFrames + k]
            val d12 = abs(c1 - c2)
            val dr = abs(c2 - r2)
            if (d12 > maxCycleDiff) maxCycleDiff = d12
            if (dr > maxRawDiff) maxRawDiff = dr
        }
        assertTrue(maxRawDiff > 0.20f, "cold-start looper should repeat loop, not raw audio (maxRawDiff=$maxRawDiff)")
        assertTrue(maxCycleDiff < 0.05f, "cold-start cycle 2 should match cycle 1 (maxCycleDiff=$maxCycleDiff)")
    }

    @Test
    fun `scnet rectangular stft and istft round trip preserves waveform`() {
        val len = 24_000
        val input = FloatArray(len) { i ->
            val t = i.toDouble() / OnnxStemSeparator.TARGET_SR
            (0.5 * sin(2.0 * PI * 440.0 * t) + 0.25 * sin(2.0 * PI * 1320.0 * t)).toFloat()
        }
        val recon = roundTripScnetStft(input)
        assertTrue(recon.size == len)
        var maxErr = 0f
        for (i in 0 until len) {
            val e = abs(recon[i] - input[i])
            if (e > maxErr) maxErr = e
        }
        assertTrue(maxErr < 1e-3f, "STFT/iSTFT round-trip error too large: $maxErr")
    }

    @Test
    fun `scnet vocal refinement suppresses false positive synth triggers while preserving real vocals`() {
        val base = com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(
            startMs = 0L,
            values = floatArrayOf(0.85f, 0.85f, 0.90f, 0.90f),
        )
        val scnet = com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(
            startMs = 0L,
            values = floatArrayOf(0.05f, 0.08f, 0.88f, 0.92f),
        )
        val fused = OnnxStemSeparator.refineVocalSegment(base, scnet)
        assertTrue(fused.values[0] < 0.30f, "synth false positive should drop sharply, got ${fused.values[0]}")
        assertTrue(fused.values[1] < 0.32f, "synth false positive should drop sharply, got ${fused.values[1]}")
        assertTrue(fused.values[2] > 0.85f, "real vocal must stay high, got ${fused.values[2]}")
        assertTrue(fused.values[3] > 0.88f, "real vocal must stay high, got ${fused.values[3]}")
    }

    @Test
    fun `scnet bass refinement preserves rms calibration and tracks neural bass onset`() {
        val base = com.alananasss.kittytune.audio.automix.BassSwapAnalyzer.BassSegment(
            startMs = 10_000L,
            values = floatArrayOf(0.40f, 0.40f, 0.40f, 0.40f),
        )
        val scnet = com.alananasss.kittytune.audio.automix.BassSwapAnalyzer.BassSegment(
            startMs = 10_000L,
            values = floatArrayOf(0.05f, 0.05f, 0.95f, 0.95f),
        )
        val fused = OnnxStemSeparator.refineBassSegment(base, scnet)
        assertTrue(fused.values[2] > fused.values[0] * 2.5f, "neural bass drop-in should sharpen contrast")
    }

    private fun roundTripScnetStft(mono: FloatArray): FloatArray {
        val segLen = mono.size.coerceAtMost(OnnxStemSeparator.SEGMENT_SAMPLES)
        val padded = OnnxStemSeparator.reflectPad(mono.copyOf(segLen))
        val planeSize = OnnxStemSeparator.BINS * OnnxStemSeparator.FRAMES
        val spec = FloatArray(2 * planeSize)
        val re = FloatArray(OnnxStemSeparator.N_FFT)
        val im = FloatArray(OnnxStemSeparator.N_FFT)
        OnnxStemSeparator.computeComplexStft(padded, re, im, spec, 0, planeSize)
        val olaNorm = FloatArray(OnnxStemSeparator.PADDED_LEN)
        for (t in 0 until OnnxStemSeparator.FRAMES) {
            val off = t * OnnxStemSeparator.HOP
            for (i in 0 until OnnxStemSeparator.N_FFT) olaNorm[off + i] += 1f
        }
        return reconstructIstft(
            spec = FloatBuffer.wrap(spec),
            reOff = 0,
            imOff = planeSize,
            re = re,
            im = im,
            olaNorm = olaNorm,
            outLen = segLen,
        )
    }

    private fun reconstructIstft(
        spec: FloatBuffer,
        reOff: Int,
        imOff: Int,
        re: FloatArray,
        im: FloatArray,
        olaNorm: FloatArray,
        outLen: Int,
    ): FloatArray {
        val nFft = OnnxStemSeparator.N_FFT
        val hop = OnnxStemSeparator.HOP
        val pad = OnnxStemSeparator.PAD
        val bins = OnnxStemSeparator.BINS
        val frames = OnnxStemSeparator.FRAMES
        val invSqrtN = OnnxStemSeparator.INV_SQRT_N
        val acc = FloatArray(OnnxStemSeparator.PADDED_LEN)
        for (t in 0 until frames) {
            re[0] = spec.get(reOff + t)
            im[0] = -spec.get(imOff + t)
            val nyqIdx = (bins - 1) * frames + t
            re[nFft / 2] = spec.get(reOff + nyqIdx)
            im[nFft / 2] = -spec.get(imOff + nyqIdx)
            for (b in 1 until nFft / 2) {
                val idx = b * frames + t
                val r = spec.get(reOff + idx)
                val imVal = spec.get(imOff + idx)
                re[b] = r
                im[b] = -imVal
                re[nFft - b] = r
                im[nFft - b] = imVal
            }
            AudioFft.transform(re, im)
            val off = t * hop
            for (i in 0 until nFft) {
                acc[off + i] += re[i] * invSqrtN
            }
        }
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val norm = olaNorm[pad + i].coerceAtLeast(1f)
            out[i] = acc[pad + i] / norm
        }
        return out
    }

    @Test
    fun `v658 scnet vocal refinement aligns offset tail window on exact 100ms grid`() {
        val base = com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(
            startMs = 100_000L,
            values = FloatArray(10) { 0.85f },
        )
        val scnet = com.alananasss.kittytune.audio.automix.VocalActivityAnalyzer.VocalSegment(
            startMs = 100_500L,
            values = floatArrayOf(0.05f, 0.05f, 0.05f, 0.90f, 0.90f),
        )
        val fused = OnnxStemSeparator.refineVocalSegment(base, scnet)
        for (i in 0..4) {
            assertTrue(abs(fused.values[i] - 0.85f) < 1e-4f, "Pre-overlap idx=$i changed to ${fused.values[i]}")
        }
        for (i in 5..7) {
            assertTrue(fused.values[i] < 0.30f, "Expected dampened synth at idx=$i, got ${fused.values[i]}")
        }
        for (i in 8..9) {
            assertTrue(fused.values[i] > 0.85f, "Expected preserved vocal at idx=$i, got ${fused.values[i]}")
        }
    }
}
