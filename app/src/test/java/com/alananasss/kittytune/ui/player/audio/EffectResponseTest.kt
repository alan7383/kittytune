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
}
