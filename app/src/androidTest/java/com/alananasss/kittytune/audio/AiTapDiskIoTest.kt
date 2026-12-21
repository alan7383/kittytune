package com.alananasss.kittytune.audio

import android.os.StrictMode
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.audio.ai.AiDetectionAudioProcessor
import com.alananasss.kittytune.audio.ai.AiDetectionManager
import java.nio.ByteBuffer
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 28)
class AiTapDiskIoTest {
    @Test
    fun playbackWithoutDownloadedModelNeverTouchesStorage() {
        assumeFalse(AiDetectionManager.isModelReady(KittyTuneApp.instance))
        assumeFalse(AiDetectionManager.isModelLoaded() || AiDetectionManager.isVerdictFinal() ||
            AiDetectionManager.isAiConfirmed() || AiDetectionManager.isAnalyzingUpfront())
        assumeTrue(AudioRoutingMatrix.isRouted(AudioStage.AI_DETECTION))

        // StrictMode reports immediately on a non-Looper thread with an inline executor.
        val violations = AtomicInteger()
        val check = FutureTask<Unit> {
            val tap = AiDetectionAudioProcessor()
            tap.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
            tap.flush()
            val original = ByteArray(480 * 4) { it.toByte() }
            val buffer = ByteBuffer.allocateDirect(original.size).apply { put(original); flip() }
            val actual = ByteArray(buffer.remaining())
            // Warm up classes/output storage before monitoring the actual steady-state callback.
            tap.queueInput(buffer)
            tap.output.get(actual)
            val previous = StrictMode.getThreadPolicy()
            try {
                StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads().detectDiskWrites()
                    .penaltyListener({ it.run() }) { violations.incrementAndGet() }
                    .build())
                repeat(100) {
                    buffer.rewind()
                    tap.queueInput(buffer)
                    tap.output.get(actual)
                }
            } finally {
                StrictMode.setThreadPolicy(previous)
                tap.reset()
            }
            assertArrayEquals(original, actual)
            assertEquals(0, violations.get())
        }
        Thread(check, "audio-io-regression").start()
        check.get(10, TimeUnit.SECONDS)
    }
}
