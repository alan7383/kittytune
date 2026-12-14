package com.alananasss.kittytune.ui.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.alananasss.kittytune.ui.player.AudioEffectsState
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow
import kotlin.random.Random

class FxDeckUpdateTest {
    private val format = AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT)

    @Test fun cachedCurveMatchesOriginalFormulaExactly() {
        val random = Random(7834)
        for (rate in listOf(1000f, 44100f, 48000f, 96000f)) repeat(60) { case ->
            val gains = List(if (case % 4 == 0) 3 else 16) {
                if (case % 3 == 0) 0f else random.nextDouble(-12.0, 12.0).toFloat()
            }
            val preamp = random.nextDouble(-12.0, 12.0).toFloat()
            val curve = EqualizerCurveData(gains, preamp, rate)
            for (s in 0..128) {
                val t = s.toFloat() / 128f
                val frequency = (25.0 * (20000.0 / 25.0).pow(t.toDouble())).toFloat()
                val expected = EqualizerAudioProcessor.computeResponseDbAt(frequency, gains, preamp, rate)
                assertEquals("curve rate=$rate case=$case sample=$s", expected.toRawBits(), curve.samples[s].toRawBits())
            }
            for (i in 0 until 16) {
                val expected = EqualizerAudioProcessor.computeResponseDbAt(EqualizerAudioProcessor.BAND_FREQUENCIES[i], gains, preamp, rate)
                assertEquals("node rate=$rate case=$case band=$i", expected.toRawBits(), curve.nodes[i].toRawBits())
            }
        }
    }

    private fun render(chain: List<AudioProcessor>, seed: Int): ByteArray {
        var buffer = pcm(193, seed = seed)
        for (processor in chain) {
            processor.queueInput(buffer)
            check(!buffer.hasRemaining())
            buffer = processor.output
        }
        return bytes(buffer)
    }

    @Test fun everyEffectKeepsItsSamplesAcrossRepeatedSnapshots() {
        val old = LegacyFxDeck(); val fresh = FxDeck()
        val a = old.processors(); val b = fresh.processors()
        a.forEach { it.configure(format); it.flush() }
        b.forEach { it.configure(format); it.flush() }
        val presets = listOf(
            AudioEffectsState(is8DEnabled = true),
            AudioEffectsState(isReverbEnabled = true),
            AudioEffectsState(isEarrapeEnabled = true),
            AudioEffectsState(isMonoEnabled = true),
            AudioEffectsState(isVintageMp3Enabled = true),
            AudioEffectsState(isVocalRemoverEnabled = true),
            AudioEffectsState(isVocalBoostEnabled = true),
            AudioEffectsState(isFlangerEnabled = true),
            AudioEffectsState(isPartyNextDoorEnabled = true),
            AudioEffectsState(isSuperWideEnabled = true),
            AudioEffectsState(isVinylLoFiEnabled = true),
            AudioEffectsState(isPhaserEnabled = true),
            AudioEffectsState(isMegaphoneEnabled = true),
            AudioEffectsState(isRobotVocoderEnabled = true),
            AudioEffectsState(isChorusEnabled = true),
            AudioEffectsState(isUnderwaterEnabled = true),
            AudioEffectsState(isTranceGateEnabled = true),
            AudioEffectsState(isPingPongDelayEnabled = true),
            AudioEffectsState(isChiptuneEnabled = true),
            AudioEffectsState(isShimmerReverbEnabled = true),
            AudioEffectsState(isRotarySpeakerEnabled = true),
            AudioEffectsState(isTapeSaturationEnabled = true),
            AudioEffectsState(isSubOctaverEnabled = true),
            AudioEffectsState(isEmptyMallEnabled = true),
            AudioEffectsState(isGramophoneEnabled = true),
            AudioEffectsState(isReverseEchoEnabled = true),
            AudioEffectsState(isStadiumEnabled = true),
            AudioEffectsState(isWalkmanEnabled = true),
            AudioEffectsState(isAsmrVocalEnabled = true),
            AudioEffectsState(isNightDriveEnabled = true),
            AudioEffectsState(isMuffledEnabled = true),
            AudioEffectsState(isBassBoostEnabled = true)
        )
        for ((index, state) in presets.withIndex()) {
            old.applyEffects(AudioEffectsState()); fresh.applyEffects(AudioEffectsState())
            old.applyEffects(state); fresh.applyEffects(state)
            repeat(5) { block ->
                var left = pcm(4096, seed = block + index)
                var right = pcm(4096, seed = block + index)
                for (p in a) { p.queueInput(left); left = p.output }
                for (p in b) { p.queueInput(right); right = p.output }
                assertArrayEquals("effect $index block $block", bytes(left), bytes(right))
                old.applyEffects(state); fresh.applyEffects(state.copy())
            }
        }
    }

    @Test fun changingParametersAndUnrelatedControlsPreservesSamples() {
        val old = LegacyFxDeck()
        val fresh = FxDeck()
        val a = old.processors()
        val b = fresh.processors()
        a.forEach { it.configure(format); it.flush() }
        b.forEach { it.configure(format); it.flush() }
        var state = AudioEffectsState()
        val edits: List<(AudioEffectsState) -> AudioEffectsState> = listOf(
            { it.copy(is8DEnabled = true) }, { it.copy(eightDSpeed = .83f) },
            { it.copy(isBassBoostEnabled = true, bassBoostIntensity = .2f) },
            { it.copy(isPartyNextDoorEnabled = true) }, { it.copy(partyNextDoorReverb = .8f) },
            { it.copy(isChorusEnabled = true, chorusDepth = .3f) },
            { it.copy(isReverbEnabled = true, reverbIntensity = .9f) },
            { it.copy(isFlangerEnabled = true, flangerSpeed = .1f) },
            { it.copy(isVinylLoFiEnabled = true) }, { it.copy(vinylCrackles = .7f) },
            { it.copy(isRainEnabled = true, rainVolume = .4f) }, { it.copy(speed = 1.2f) },
            { it.copy(isPartyNextDoorEnabled = false, isFlangerEnabled = false) },
            { it.copy(isChorusEnabled = false, isReverbEnabled = false) },
            { it.copy(is8DEnabled = false, isVinylLoFiEnabled = false) },
            { it.copy(isPartyNextDoorEnabled = true, isFlangerEnabled = true) },
            { it.copy(is8DEnabled = true, isVinylLoFiEnabled = true) },
            { AudioEffectsState() }
        )
        for ((i, edit) in edits.withIndex()) {
            state = edit(state)
            old.applyEffects(state); fresh.applyEffects(state)
            repeat(3) { block ->
                assertArrayEquals("edit $i block $block", render(a, i + block), render(b, i + block))
                // Repeated snapshots must not disturb ongoing oscillator/delay/filter state.
                old.applyEffects(state); fresh.applyEffects(state.copy())
            }
        }
    }

    @Test fun retainedSettingsSurviveFlushAndFormatChanges() {
        val a = LegacyFxDeck(); val b = FxDeck()
        val state = AudioEffectsState(isReverbEnabled = true, isFlangerEnabled = true, isBassBoostEnabled = true)
        a.applyEffects(state); b.applyEffects(state)
        for (rate in listOf(44100, 48000, 96000, 44100)) {
            for (p in a.processors() + b.processors()) {
                p.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)); p.flush()
            }
            a.applyEffects(state); b.applyEffects(state)
            assertArrayEquals("rate $rate", render(a.processors(), rate), render(b.processors(), rate))
        }
    }
}
