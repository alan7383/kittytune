package com.alananasss.kittytune.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.audio.beat.LiveBeatDemand
import com.alananasss.kittytune.audio.beat.LiveBeatTracker
import com.alananasss.kittytune.audio.haptics.HapticAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedPcmTest {
    @Test fun preservesOffsetPcmAcrossDemandAndFormatChanges() {
        val processor = HapticAudioProcessor(KittyTuneApp.instance, LiveBeatTracker())
        try {
            for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
                processor.configure(AudioProcessor.AudioFormat(48000, 2, encoding))
                processor.flush()
                for (active in listOf(false, true, false)) {
                    val demand = if (active) LiveBeatDemand.shared.acquire() else null
                    try {
                        val input = ByteBuffer.allocateDirect(4104).order(ByteOrder.nativeOrder())
                        repeat(1026) { input.putFloat(it / 2048f) }
                        input.flip()
                        input.position(8)
                        val expected = ByteArray(4096)
                        input.duplicate().get(expected)
                        processor.queueInput(input)
                        val output = processor.output
                        val actual = ByteArray(output.remaining())
                        output.get(actual)
                        assertArrayEquals(expected, actual)
                    } finally {
                        demand?.close()
                    }
                }
            }
        } finally {
            processor.reset()
        }
    }
}
