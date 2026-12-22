package com.alananasss.kittytune.ui.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.alananasss.kittytune.ui.player.AudioEffectsState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class EffectResponseTest {
    private fun AudioProcessor.prepare(rate: Int = 48000) {
        configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        flush()
    }

    private fun AudioProcessor.render(frames: Int, left: (Int) -> Int): ShortArray {
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        repeat(frames) { input.putShort(left(it).toShort()).putShort(0) }
        input.flip()
        queueInput(input)
        val out = output
        assertEquals(frames * 4, out.remaining())
        return ShortArray(frames * 2) { out.short }
    }

    @Test fun stereoIsolationAcrossRatesAndEdits() {
        for (rate in listOf(22050, 44100, 48000, 96000)) {
            for ((bass, low) in listOf(true to false, false to true, true to true)) {
                val fx = FxAudioProcessor()
                fx.setEffects(low, bass)
                fx.prepare(rate)
                repeat(6) { i ->
                    fx.setBassBoostGain(i * 0.1f)
                    fx.setMuffledCutoff(i / 5f)
                    val block = fx.render(512) { (3000 * sin(it * 0.04)).toInt() }
                    assertTrue(block.any { it.toInt() != 0 })
                    assertTrue(block.indices.none { it % 2 == 1 && block[it].toInt() != 0 })
                }
            }
        }
    }

    @Test fun driveMappingRoundTripsSavedValues() {
        for (exponent in 2..3) {
            var last = -1f
            for (step in 0..500) {
                val level = step / 100f
                val position = drivePosition(level, exponent)
                assertTrue(position > last)
                assertEquals(level, driveValue(position, exponent), 0.00001f)
                last = position
            }
        }
    }

    @Test fun eqThumbAndTouchUseTheSameTravel() {
        for (gain in -12..12) {
            val y = 11f + (12 - gain) / 24f * 118f
            assertEquals(gain.toFloat(), bandTouchGain(y, 140f, 22f), 0.001f)
        }
        assertEquals(0f, bandTouchGain(71f, 140f, 22f), 0f)
    }

    @Test fun minimumIntensityIsDry() {
        val effects = listOf(
            FxAudioProcessor().apply { setEffects(false, true); setBassBoostGain(0f) },
            EarrapeAudioProcessor().apply { setEnabled(true); setIntensity(0f) },
            FlangerAudioProcessor().apply { setEnabled(true); setIntensity(0f) },
            VocalBoostAudioProcessor().apply { setEnabled(true); setIntensity(0f) },
            ReverbAudioProcessor().apply { setEnabled(true); setDecay(0f) },
        )
        for (effect in effects) {
            effect.prepare()
            val out = effect.render(9000) { it - 4000 }
            repeat(9000) { assertEquals(effect.javaClass.simpleName, it - 4000, out[it * 2].toInt()) }
        }
    }

    @Test fun reverseGrainReadsTheRampBackwards() {
        val fx = ReverseEchoAudioProcessor()
        fx.setEnabled(true)
        fx.setTime(0f)
        fx.setFeedback(0f)
        fx.prepare()
        // 7200-frame grains. First head wraps at 7200 and replays frames 7199 downwards.
        val out = fx.render(10800) { if (it in 4100..4500) (it - 4100) * 25 else 0 }
        assertTrue(out[2 * 9950] > out[2 * 10100])
        assertTrue(out[2 * 10100] > out[2 * 10200])
        assertTrue(out[2 * 10200] > 0)
    }

    @Test fun playbackUpdatesAreConsumedByTheAudioChain() {
        val deck = FxDeck()
        val chain = PlayerEffectsAudioProcessor(arrayOf(deck.earrape), deck)
        chain.prepare()
        deck.publish(AudioEffectsState(isEarrapeEnabled = true, earrapeIntensity = 0f))
        assertEquals(1000, chain.render(128) { 1000 }[0].toInt())
        deck.publish(AudioEffectsState(isEarrapeEnabled = true, earrapeIntensity = 1f))
        assertNotEquals(1000, chain.render(2048) { 1000 }[0].toInt())
        deck.publish(AudioEffectsState())
        assertEquals(1000, chain.render(128) { 1000 }[0].toInt())
    }

    @Test fun eqFadesAndReturnsToDryAfterDisable() {
        val fx = EqualizerAudioProcessor()
        fx.prepare()
        fx.render(128) { 1000 }
        fx.setParameters(true, 6f, FloatArray(16))
        val up = fx.render(1024) { 1000 }
        assertEquals(1000, up.first().toInt())
        assertTrue(up[1900] in 1994..1996)
        fx.setParameters(false, 0f, FloatArray(16))
        val down = fx.render(1024) { 1000 }
        assertEquals(up[1900], down.first())
        assertEquals(1000, down[1900].toInt())
    }

    @Test fun everyEffectConsumesFloatFramesAndPreservesDuration() {
        for (effect in playerEffects()) {
            enable(effect, true)
            val format = AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)
            assertEquals(format, effect.configure(format))
            effect.flush()
            val block = ByteBuffer.allocateDirect(513 * 8).order(ByteOrder.nativeOrder())
            repeat(513) { block.putFloat(sin(it * 0.1f)).putFloat(-0.2f) }
            block.flip()
            effect.queueInput(block)
            val out = effect.output
            assertFalse(block.hasRemaining())
            assertEquals(effect.javaClass.name, 513 * 8, out.remaining())
            while (out.hasRemaining()) assertTrue(effect.javaClass.name, out.float in -1f..1f)
            effect.reset()
        }
    }

    @Test fun surroundPairsStayIndependentAndPreserveFractionalPcm() {
        for (count in listOf(4, 6, 8)) {
            val deck = FxDeck()
            val chain = deck.creativeChain()
            val format = AudioProcessor.AudioFormat(48000, count, C.ENCODING_PCM_FLOAT)
            chain.configure(format)
            chain.flush()
            val samples = FloatArray(count) { (it + 1) * 0.000001f }
            for (enabled in listOf(false, true, false)) {
                deck.publish(AudioEffectsState(isMonoEnabled = enabled))
                val block = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
                for (value in samples) block.putFloat(value)
                block.flip()
                chain.queueInput(block)
                val result = chain.output
                for (ch in samples.indices) {
                    val expected = if (!enabled || (count > 4 && ch in 2..3)) samples[ch]
                        else (samples[ch] + samples[ch xor 1]) / 2
                    assertEquals(expected, result.float, 0f)
                }
            }
            chain.reset()
        }
    }

    @Test fun stackedEqAvoidsHardClippingAndBassRecoversAfterFlush() {
        for (rate in listOf(44100, 48000, 96000)) {
            val eq = EqualizerAudioProcessor()
            eq.setParameters(true, 12f, FloatArray(16) { 12f })
            val bass = FxAudioProcessor()
            bass.setEffects(false, true)
            bass.setBassBoostGain(5f)
            eq.prepare(rate)
            bass.prepare(rate)
            val boosted = eq.render(rate / 2) { (24000 * sin(2 * PI * 60 * it / rate)).toInt() }
            bass.render(rate / 2) { boosted[it * 2].toInt() }
            assertTrue(boosted.none { it == Short.MAX_VALUE || it == Short.MIN_VALUE })
            assertTrue(boosted.any { abs(it.toInt()) > 10000 })
            bass.setBassBoostGain(0f)
            bass.flush()
            assertEquals(1234, bass.render(1) { 1234 }[0].toInt())
        }
    }

    /** The bass boost as it sounded up to 3.2.1: one filter run over interleaved stereo, hard clipped. */
    private fun classicBassBoost(input: ShortArray, intensity: Float, rate: Int): ShortArray {
        val a = 10.0.pow((4 + intensity * 12) / 40.0)
        val w = 2 * PI * 100 / rate
        val c = cos(w)
        val beta = 2 * sqrt(a) * (sin(w) / 2 * sqrt(2.0))
        val a0 = (a + 1) + (a - 1) * c + beta
        val b0 = a * ((a + 1) - (a - 1) * c + beta) / a0
        val b1 = 2 * a * ((a - 1) - (a + 1) * c) / a0
        val b2 = a * ((a + 1) - (a - 1) * c - beta) / a0
        val a1 = -2 * ((a - 1) + (a + 1) * c) / a0
        val a2 = ((a + 1) + (a - 1) * c - beta) / a0
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        return ShortArray(input.size) { i ->
            val x = input[i].toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            y.coerceIn(-32768.0, 32767.0).toInt().toShort()
        }
    }

    @Test fun bassBoostKeepsItsClassicSound() {
        fun level(pcm: ShortArray) = 20 * log10(sqrt(pcm.drop(pcm.size / 2).sumOf { it.toDouble() * it } / (pcm.size / 2)))
        for (rate in listOf(44100, 48000)) for (intensity in listOf(0.1f, 0.5f, 1f, 2f, 5f)) for (hz in listOf(40, 60, 100, 150, 200, 300, 1000)) {
            val input = ShortArray(rate) { i -> (6000 * sin(2 * PI * hz * (i / 2) / rate)).toInt().toShort() }
            val fx = FxAudioProcessor()
            fx.setEffects(false, true)
            fx.setBassBoostGain(intensity)
            fx.prepare(rate)
            val bytes = ByteBuffer.allocateDirect(input.size * 2).order(ByteOrder.nativeOrder())
            input.forEach { bytes.putShort(it) }
            bytes.flip()
            fx.queueInput(bytes)
            val pcm = fx.output
            val out = ShortArray(input.size) { pcm.short }
            assertEquals("$rate Hz, $intensity, $hz Hz", level(classicBassBoost(input, intensity, rate)), level(out), 0.3)
        }
    }

    @Test fun distortionDriveDoesNotDropAtTheOldBreakpoint() {
        val fx = EarrapeAudioProcessor()
        fx.setEnabled(true)
        fx.prepare()
        var last = 0
        for (i in 0..500) {
            fx.setIntensity(i / 100f)
            val sample = fx.render(1) { 3000 }[0].toInt()
            assertTrue(sample in last..16057)
            if (i == 100) assertTrue(sample in 8000..8192)
            if (i == 500) assertTrue(sample in 15900..16057)
            last = sample
        }
    }
}
