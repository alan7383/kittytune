package compat

import kotlinx.cinterop.get
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The player reading real files, on a thread of its own as the tests hold the main one. */
class PlayerTest {
    private val thread = HandlerThread("player").apply { start() }
    private val handler = Handler(thread.looper)
    private fun <T> on(work: () -> T): T { val out = kotlinx.coroutines.CompletableDeferred<T>(); handler.post { try { out.complete(work()) } catch (e: Throwable) { out.completeExceptionally(e) } }; return kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(10_000) { out.await() } } }
    private fun until(what: String, seconds: Int = 15, test: () -> Boolean) { repeat(seconds * 20) { if (on(test)) return; Thread.sleep(50) }; error("Waited for: $what\n${android.util.Log.recentLines().takeLast(20).joinToString("\n")}") }

    private fun wav(name: String, seconds: Int, hz: Double): Uri {
        val rate = 44100; val n = rate * seconds
        val b = java.nio.ByteBuffer.allocate(44 + n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".encodeToByteArray()).putInt(36 + n * 4); b.put("WAVEfmt ".encodeToByteArray()).putInt(16); b.putShort(1); b.putShort(2); b.putInt(rate); b.putInt(rate * 4); b.putShort(4); b.putShort(16)
        b.put("data".encodeToByteArray()).putInt(n * 4)
        for (i in 0 until n) { val v = (sin(2 * PI * hz * i / rate) * 3000).toInt().toShort(); b.putShort(v); b.putShort(v) }
        val out = ByteArray(44 + n * 4); b.flip(); b.get(out)
        return Uri.fromFile(File(Context.app.cacheDir, name).apply { writeBytes(out) })
    }

    @Test fun playsSeeksAndMovesOn() {
        var error: PlaybackException? = null; var moved = 0
        val player = on { ExoPlayer.Builder(Context.app).setLooper(thread.looper).build().also { it.addListener(object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) { error = e }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) moved++ }
        }) } }
        try {
            on { player.setMediaItems(listOf(MediaItem.fromUri(wav("one.wav", 3, 440.0)), MediaItem.fromUri(wav("two.wav", 2, 660.0)))); player.prepare(); player.playWhenReady = true }
            until("ready") { error != null || player.playbackState == Player.STATE_READY }
            assertNull(error)
            assertEquals(3000L, on { player.duration })
            until("the position to move") { player.currentPosition > 400 }
            on { player.seekTo(2500) }
            assertTrue(on { player.currentPosition } >= 2500)
            until("the next song") { player.currentMediaItemIndex == 1 }
            until("the end") { player.playbackState == Player.STATE_ENDED }
            assertEquals(1, moved); assertNull(error)
        } finally { on { player.release() } }
    }

    /** A song left in the middle is not heard again when the next one starts. */
    @Test fun forgetsTheSongThatWasSkipped() {
        val sink = androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(Context.app).build()
        val format = androidx.media3.common.Format.Builder().setSampleMimeType("audio/raw").setSampleRate(44100).setChannelCount(2).setPcmEncoding(androidx.media3.common.C.ENCODING_PCM_16BIT).build()
        fun feed(level: Double) { for (block in 0 until 10) {
            val b = java.nio.ByteBuffer.allocate(1024 * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until 1024) { val v = (sin(2 * PI * 440 * (block * 1024 + i) / 44100) * level).toInt().toShort(); b.putShort(v); b.putShort(v) }
            b.flip(); while (!sink.handleBuffer(b, block * 23_220L, 1)) Thread.sleep(5)
        } }
        try {
            // Faster than normal, so that the stretcher is at work and holds sound of its own.
            sink.setPlaybackParameters(androidx.media3.common.PlaybackParameters(1.25f, 1f))
            sink.configure(format, 0, null); feed(20_000.0); sink.play(); Thread.sleep(120); sink.pause(); sink.flush()
            val loudest = kotlin.concurrent.AtomicInt(0); val heard = kotlin.concurrent.AtomicInt(0)
            sink.engine!!.mainMixerNode.installTapOnBus(0u, 1024u, null) { buffer, _ ->
                val n = buffer!!.frameLength.toInt(); val samples = buffer.floatChannelData!![0]!!; heard.addAndGet(n)
                for (i in 0 until n) { val v = (kotlin.math.abs(samples[i]) * 32768).toInt(); if (v > loudest.value) loudest.value = v }
            }
            feed(0.0); sink.play(); Thread.sleep(600)
            assertTrue(heard.value > 4_000, "only ${heard.value} frames were heard")
            assertTrue(loudest.value < 30, "the skipped song came back at ${loudest.value} of 32768")
        } finally { sink.release() }
    }

    @Test fun readsSamplesForAnalysis() {
        val extractor = android.media.MediaExtractor().apply { setDataSource(wav("read.wav", 1, 440.0).path!!) }
        val format = extractor.getTrackFormat(0); val codec = android.media.MediaCodec.createDecoderByType("audio/raw")
        // Asked for decimals, the decoder says that it gives whole numbers and does.
        format.setInteger(android.media.MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_FLOAT)
        codec.configure(format, null, null, 0)
        assertEquals(android.media.AudioFormat.ENCODING_PCM_16BIT, codec.outputFormat.getInteger(android.media.MediaFormat.KEY_PCM_ENCODING))
        val buffer = codec.getInputBuffer(0)!!; var at = 0
        while (true) {
            val size = extractor.readSampleData(buffer, 0); if (size < 0) break
            buffer.position(0); buffer.limit(size); val shorts = buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            for (n in 0 until size / 4) { val want = (sin(2 * PI * 440.0 * at / 44100) * 3000).toInt()
                for (c in 0..1) assertTrue(kotlin.math.abs(shorts.get(n * 2 + c) - want) <= 1, "sample $at of channel $c: ${shorts.get(n * 2 + c)}, not $want"); at++ }
            buffer.clear(); extractor.advance()
        }
        assertEquals(44100, at); extractor.release()
    }

    @Test fun reportsAMissingFile() {
        var error: PlaybackException? = null
        val player = on { ExoPlayer.Builder(Context.app).setLooper(thread.looper).build().also { it.addListener(object : Player.Listener { override fun onPlayerError(e: PlaybackException) { error = e } }) } }
        try { on { player.setMediaItem(MediaItem.fromUri("file:///nowhere.mp3")); player.prepare() }; until("the error") { error != null } } finally { on { player.release() } }
    }
}
