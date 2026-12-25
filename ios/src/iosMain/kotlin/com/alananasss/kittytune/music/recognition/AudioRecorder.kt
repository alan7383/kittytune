@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.alananasss.kittytune.music.recognition

import android.media.projection.MediaProjection
import java.io.ByteArrayOutputStream
import java.nio.copyInto
import kotlin.coroutines.coroutineContext
import kotlinx.cinterop.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import platform.AVFAudio.*

class RecordControl { @kotlin.concurrent.Volatile var shouldStop: Boolean = false }

/** The microphone as 16-bit mono at 16 kHz, what Shazam's signatures are made from. */
class AudioRecorder {
    suspend fun recordAudio(durationMs: Long, mediaProjection: MediaProjection? = null, control: RecordControl? = null, onProgress: ((ByteArray) -> Unit)? = null): ByteArray = withContext(Dispatchers.Default) {
        val session = AVAudioSession.sharedInstance()
        // Playback goes on through the speaker while listening, and gets its own mode back afterwards.
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetoothA2DP or AVAudioSessionCategoryOptionMixWithOthers, null)
        session.setActive(true, null)
        val engine = AVAudioEngine(); val input = engine.inputNode; val from = input.outputFormatForBus(0u)
        if (from.sampleRate <= 0.0 || from.channelCount == 0u) { restore(session); throw IllegalStateException("AudioRecord failed to initialize") }
        val out = ByteArrayOutputStream(); val lock = Any(); val step = from.sampleRate / RATE
        var place = 0.0; var sum = 0f; var count = 0
        input.installTapOnBus(0u, 4096u, from) { buffer, _ ->
            val data = buffer?.floatChannelData?.get(0) ?: return@installTapOnBus
            val heard = FloatArray(buffer.frameLength.toInt()).also { data.copyInto(it, it.size) }
            val made = ByteArray(((buffer.frameLength.toInt() / step).toInt() + 2) * 2); var n = 0
            // Each sample out is the mean of those it stands for, which also keeps higher sounds from folding down.
            for (i in heard.indices) {
                sum += heard[i]; count++; place += 1.0
                if (place >= step) { place -= step; val v = (sum / count * 32767).toInt().coerceIn(-32768, 32767); made[n++] = v.toByte(); made[n++] = (v shr 8).toByte(); sum = 0f; count = 0 }
            }
            synchronized(lock) { out.write(made, 0, n) }
        }
        try {
            engine.prepare()
            if (!engine.startAndReturnError(null)) throw IllegalStateException("AudioRecord failed to initialize")
            val start = System.currentTimeMillis(); var checked = start
            while (coroutineContext.isActive && System.currentTimeMillis() - start < durationMs && control?.shouldStop != true) {
                delay(50)
                if (onProgress != null && System.currentTimeMillis() - checked >= 3000) { checked = System.currentTimeMillis(); onProgress(synchronized(lock) { out.toByteArray() }) }
            }
        } finally { input.removeTapOnBus(0u); engine.stop(); restore(session) }
        synchronized(lock) { out.toByteArray() }
    }
    private fun restore(session: AVAudioSession) { session.setCategory(AVAudioSessionCategoryPlayback, null) }
    private companion object { const val RATE = 16000.0 }
}
