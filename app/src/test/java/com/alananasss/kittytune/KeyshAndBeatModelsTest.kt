package com.alananasss.kittytune

import com.alananasss.kittytune.audio.automix.AutomixModels
import com.alananasss.kittytune.audio.automix.CamelotKey
import com.alananasss.kittytune.audio.automix.KeyshCqtFrontend
import com.alananasss.kittytune.audio.automix.OnnxBeatTracker
import com.alananasss.kittytune.data.local.BeatInfoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.expm1
import kotlin.math.pow
import kotlin.math.sqrt

class KeyshAndBeatModelsTest {

    @Test
    fun `keysh spans match audio_py for short, medium and long tracks`() {
        assertEquals(listOf(0.0 to 45.0), KeyshCqtFrontend.spans(0.0, 45.0))
        val merged90 = KeyshCqtFrontend.spans(0.0, 90.0)
        assertEquals(1, merged90.size)
        assertEquals(0.0, merged90[0].first, 1e-6)
        assertEquals(90.0, merged90[0].second, 1e-6)
        val s240 = KeyshCqtFrontend.spans(0.0, 240.0)
        assertEquals(4, s240.size)
        assertEquals(0.0, s240[0].first, 1e-6); assertEquals(30.0, s240[0].second, 1e-6)
        assertEquals(75.0, s240[1].first, 1e-6); assertEquals(105.0, s240[1].second, 1e-6)
        assertEquals(135.0, s240[2].first, 1e-6); assertEquals(165.0, s240[2].second, 1e-6)
        assertEquals(210.0, s240[3].first, 1e-6); assertEquals(240.0, s240[3].second, 1e-6)
    }

    @Test
    fun `keysh silence trimming skips leading and trailing silence under -60 dBFS`() {
        val sr = 22050
        val total = FloatArray(sr * 15)
        for (i in (sr * 3) until (sr * 9)) {
            total[i] = (0.1 * cos(2.0 * PI * 440.0 * i / sr)).toFloat()
        }
        val ex = KeyshCqtFrontend.extractExcerpts(total, sr)
        assertEquals(1, ex.size)
        assertTrue("Expected ~6s trimmed excerpt, got ${ex[0].size}", abs(ex[0].size - sr * 6) <= sr / 10)
    }

    @Test
    fun `keysh CQT places pure tones in exact bins across all 6 octaves with librosa scaling`() {
        val sr = KeyshCqtFrontend.SR
        val alpha = 2.0.pow(1.0 / KeyshCqtFrontend.BPO) - 1.0
        val q = 1.0 / alpha
        val testBins = intArrayOf(0, 48, 72, 96, 120, 143)
        val n = sr * 8
        val pcm = FloatArray(n)
        for (b in testBins) {
            val fk = KeyshCqtFrontend.FMIN * 2.0.pow(b.toDouble() / KeyshCqtFrontend.BPO)
            for (i in 0 until n) {
                pcm[i] += (0.1 * cos(2.0 * PI * fk * i / sr)).toFloat()
            }
        }
        val (cqt, frames) = KeyshCqtFrontend.computeCqtLog1p(pcm)
        assertEquals(1 + n / KeyshCqtFrontend.HOP, frames)
        val mid = frames / 2
        for (b in testBins) {
            val fk = KeyshCqtFrontend.FMIN * 2.0.pow(b.toDouble() / KeyshCqtFrontend.BPO)
            val lOrig = q * sr / fk
            val expectedMag = 0.5 * 0.1 * sqrt(lOrig)
            val measuredMag = expm1(cqt[b * frames + mid].toDouble())
            val ratio = measuredMag / expectedMag
            assertTrue("Bin $b ratio=$ratio (expected ~1.0)", ratio in 0.95..1.05)
        }
    }

    @Test
    fun `keysh 24-class logits map accurately to pitchClass, mode and Camelot`() {
        val expectedCamelot = mapOf(
            0 to "8B",
            4 to "12B",
            11 to "1B",
            12 to "5A",
            18 to "11A",
            20 to "1A",
            21 to "8A",
        )
        for ((idx, expectedCode) in expectedCamelot) {
            val logits = FloatArray(24) { -4.0f }
            logits[idx] = 4.0f
            val pred = KeyshCqtFrontend.decodeKey24(logits)
            assertNotNull(pred)
            assertEquals(idx % 12, pred!!.pitchClass)
            assertEquals(idx >= 12, pred.isMinor)
            assertEquals(expectedCode, pred.camelot)
            assertEquals(expectedCode, CamelotKey.fromPitchClass(pred.pitchClass, pred.isMinor)?.code)
        }
    }

    @Test
    fun `beat this chunking covers every frame with 6-frame border padding`() {
        for (totalFrames in intArrayOf(400, 1488, 1500, 2250, 4500)) {
            val covered = BooleanArray(totalFrames)
            val starts = OnnxBeatTracker.computeChunkStarts(totalFrames, OnnxBeatTracker.CHUNK_FRAMES, OnnxBeatTracker.BORDER)
            for (start in starts) {
                val from = maxOf(start, 0)
                val to = minOf((start + OnnxBeatTracker.CHUNK_FRAMES).coerceAtLeast(0), totalFrames)
                val left = (-start).coerceAtLeast(0)
                val right = minOf((start + OnnxBeatTracker.CHUNK_FRAMES - totalFrames).coerceAtLeast(0), OnnxBeatTracker.BORDER)
                val valid = to - from + left + right
                for (i in OnnxBeatTracker.BORDER until (valid - OnnxBeatTracker.BORDER)) {
                    val target = start + i
                    if (target in 0 until totalFrames) covered[target] = true
                }
            }
            assertTrue("All $totalFrames frames must be covered", covered.all { it })
        }
    }

    @Test
    fun `untouched models remain identical and analysis version invalidates old cache`() {
        assertEquals("discogs-effnet-bsdynamic-1.onnx", AutomixModels.STYLE.fileName)
        assertEquals("scnet.int8.onnx", AutomixModels.STEMS.fileName)
        assertEquals("linkseg_7c.onnx", AutomixModels.SECTIONS.fileName)
        assertTrue(BeatInfoEntity.CURRENT_ANALYSIS_VERSION >= 12)
        assertTrue(BeatInfoEntity.ONNX_EVIDENCE_VERSION >= 3)
    }
}
