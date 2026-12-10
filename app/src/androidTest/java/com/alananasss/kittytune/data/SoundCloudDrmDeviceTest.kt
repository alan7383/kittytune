package com.alananasss.kittytune.data

import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.ExoCacheManager
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Talks to SoundCloud and to the device's Widevine module; needs a network. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class SoundCloudDrmDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    /** A full track offered to this account in protected form. */
    private fun protectedStream(): Track = runBlocking {
        val api = RetrofitClient.create(context)
        for (query in listOf("Dua Lipa", "The Weeknd", "Coldplay", "Drake")) {
            for (track in api.searchTracks(query, limit = 20).collection) {
                if (StreamResolver.isBlockedForAccount(track)) continue
                for (rendition in StreamResolver.renewalCandidates(track.media?.transcodings.orEmpty(), "")) {
                    StreamResolver.fetchLicenseToken(context, rendition.url) ?: continue
                    Log.i(TAG, "track=${track.id} preset=${rendition.preset}")
                    return@runBlocking track
                }
            }
        }
        assumeTrue("SoundCloud offers no protected stream to this account", false)
        error("unreachable")
    }

    private fun manifestOf(track: Track): ResolvedStream = runBlocking {
        val onlyProtected = track.copy(
            media = track.media!!.copy(
                transcodings = track.media!!.transcodings!!.filter { it.format?.protocol == "ctr-encrypted-hls" }
            )
        )
        StreamResolver.resolveSoundCloudDirect(context, onlyProtected)!!
    }

    /** Plays three seconds; returns the error, or null when the audio advanced. */
    private fun play(url: String, grant: DrmAuthorization?, keySetId: ByteArray? = null): PlaybackException? {
        val done = CountDownLatch(1)
        val failure = AtomicReference<PlaybackException?>()
        lateinit var player: ExoPlayer
        instrumentation.runOnMainSync {
            val drm = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .setMultiSession(keySetId == null)
                .build(SoundCloudDrmCallback { grant })
            if (keySetId != null) drm.setMode(DefaultDrmSessionManager.MODE_PLAYBACK, keySetId)
            player = ExoPlayer.Builder(context).build()
            player.volume = 0f
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "playback error", error)
                    failure.set(error)
                    done.countDown()
                }
            })
            val item = MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8)
                .setDrmConfiguration(MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID).build()).build()
            player.setMediaSource(
                HlsMediaSource.Factory(DefaultHttpDataSource.Factory()).setDrmSessionManagerProvider { drm }.createMediaSource(item)
            )
            player.prepare()
            player.play()
        }
        val deadline = System.currentTimeMillis() + 40_000
        var position = 0L
        while (position < 3_000 && System.currentTimeMillis() < deadline) {
            if (done.await(250, TimeUnit.MILLISECONDS)) break
            instrumentation.runOnMainSync { position = player.currentPosition }
        }
        instrumentation.runOnMainSync { player.release() }
        if (failure.get() == null) check(position >= 3_000) { "Playback stalled at $position ms" }
        return failure.get()
    }

    private fun refusalIn(error: Throwable?): LicenseRefusedException? =
        generateSequence(error) { it.cause }.filterIsInstance<LicenseRefusedException>().firstOrNull()

    /**
     * The license was granted; playing is then up to the Widevine module. Emulator images ship one that
     * cannot decrypt any stream, Google's own test content included, so there the test stops here.
     */
    private fun assertPlays(error: PlaybackException?) {
        assertNull("license refused", refusalIn(error))
        val cannotDecrypt = generateSequence<Throwable>(error) { it.cause }
            .any { it.message.orEmpty().contains("ERROR_DRM_CANNOT_HANDLE") || it is MediaCodecDecoderException }
        assumeFalse("This device's Widevine module cannot decrypt", cannotDecrypt)
        assertNull(error)
    }

    @Test
    fun protectedTrackPlays() {
        val stream = manifestOf(protectedStream())
        assertNotNull(stream.transcodingUrl)
        assertPlays(play(stream.url, StreamResolver.drmAuthorization(context, stream.licenseAuthToken!!, stream.transcodingUrl)))
    }

    @Test
    fun deadLicenseTokenIsReplaced() {
        val stream = manifestOf(protectedStream())
        fun license(grant: DrmAuthorization) = runCatching {
            OfflineDrmLicenses.acquire(context, stream.url, DefaultHttpDataSource.Factory(), grant)
        }
        assertEquals(401, refusalIn(license(DrmAuthorization(DEAD_TOKEN)).exceptionOrNull())?.httpCode)
        val renewable = StreamResolver.drmAuthorization(context, DEAD_TOKEN, stream.transcodingUrl)
        assertTrue(license(renewable).getOrThrow().isNotEmpty())
    }

    @Test
    fun downloadWithDeadLicenseIsRenewedAndOpens() = runBlocking {
        val track = protectedStream()
        val stream = manifestOf(track)
        val dao = AppDatabase.getDatabase(context).downloadDao()
        assumeTrue("Already downloaded on this device", dao.getTrack(track.id) == null)
        val cache = ExoCacheManager.getDownloadCache(context)
        val stored = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory())
        DataSourceInputStream(stored.createDataSource(), DataSpec(Uri.parse(stream.url))).use { it.readBytes() }

        // What older versions stored when the license server had refused: the streaming token.
        val broken = HlsDownload(track.id, stream.url, DEAD_TOKEN)
        dao.insertTrack(LocalTrack(track.id, "test", "test", "", 0L, broken.toPath(), ""))
        try {
            val renewed = OfflineDrmLicenses.resolve(context, broken.toPath())
            assertNotNull("not renewed", renewed)
            assertTrue(renewed!!.hasStoredLicense)
            assertEquals(renewed.toPath(), dao.getTrack(track.id)!!.localAudioPath)
            val expiresAt = context.getSharedPreferences("offline_drm_licenses", 0).getLong(renewed.license, -1L)
            Log.i(TAG, "license ends in ${(expiresAt - System.currentTimeMillis()) / 3_600_000} h")
            assertTrue(expiresAt > System.currentTimeMillis())
            assertEquals("a valid license is kept", renewed, OfflineDrmLicenses.resolve(context, renewed.toPath()))

            // The player failing on it brings a new one; failing again gives up on the download.
            OfflineDrmLicenses.onDownloaded(track.id)
            OfflineDrmLicenses.onPlaybackError(context, track.id, isDrmError = true)
            val second = OfflineDrmLicenses.resolve(context, renewed.toPath())
            assertNotNull(second)
            assertNotEquals(renewed.license, second!!.license)
            OfflineDrmLicenses.onPlaybackError(context, track.id, isDrmError = true)
            assertNull(OfflineDrmLicenses.resolve(context, second.toPath()))

            assertPlays(play(stream.url, null, Base64.decode(second.license, Base64.NO_WRAP)))
        } finally {
            dao.deleteTrack(track.id)
            cache.removeResource(stream.url)
        }
    }

    private companion object {
        const val TAG = "SoundCloudDrmDeviceTest"
        const val DEAD_TOKEN = "dead.token.value"
    }
}
