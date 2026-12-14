package com.alananasss.kittytune.ui.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class FxAudioProcessorFormatTest {
    private fun FxAudioProcessor.parameters() {
        setEffects(muffled = true, bassBoost = true)
        setMuffledCutoff(.25f)
        setBassBoostGain(.55f)
    }

    @Test fun restoredParametersAndFormatChangesMatchConfigurationAtCurrentRate() {
        val restored = FxAudioProcessor().apply { parameters() }
        for (rate in listOf(48000, 96000, 44100, 48000)) {
            val format = AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)
            restored.configure(format)
            restored.flush()
            val editedAfterConfigure = FxAudioProcessor().apply {
                configure(format)
                flush()
                parameters()
            }
            repeat(3) { block ->
                restored.queueInput(pcm(1024, seed = block))
                editedAfterConfigure.queueInput(pcm(1024, seed = block))
                assertArrayEquals("sample rate $rate, block $block", bytes(editedAfterConfigure.output), bytes(restored.output))
            }
        }
    }
}
