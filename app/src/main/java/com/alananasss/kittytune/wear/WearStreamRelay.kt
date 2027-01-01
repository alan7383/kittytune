package com.alananasss.kittytune.wear

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.drm.ExoMediaDrm
import com.alananasss.kittytune.audio.providers.deezer.DeezerAudioAwareDataSourceFactory
import com.alananasss.kittytune.audio.providers.tidal.TidalAudioProvider
import com.alananasss.kittytune.data.DrmAuthorization
import com.alananasss.kittytune.data.HlsDownload
import com.alananasss.kittytune.data.ResolvedStream
import com.alananasss.kittytune.data.SoundCloudDrmCallback
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.data.YoutubeAudioResolver
import com.alananasss.kittytune.data.network.ProxyManager
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.wear.common.WearLicenseRequest
import com.alananasss.kittytune.wear.common.WearReadRequest
import com.alananasss.kittytune.wear.common.WearStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Base64
import java.util.UUID

/**
 * Gives the watch the audio of a song. It gets a link when there is one it can read by itself; the rest (files kept
 * here, services this app decodes, links tied to this network) is read here piece by piece. The account never
 * leaves the phone: licenses are asked for from here too.
 */
@OptIn(UnstableApi::class)
internal object WearStreamRelay {
    /** The song playing, the ones preloaded around it, and a margin for skips. */
    private const val MAX_RELAYS = 12
    private const val IDLE_CLOSE_MS = 60_000L
    private const val USER_AGENT = "SoundCloud/2025.12.10-release (Android 10; Android)"

    private class Relay(val url: String, val authorization: DrmAuthorization?) {
        val lock = Mutex()
        var source: DataSource? = null
        var position = 0L
        var length = C.LENGTH_UNSET.toLong()
        var closing: Job? = null

        fun close() {
            runCatching { source?.close() }
            source = null
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val relays = LinkedHashMap<String, Relay>()

    suspend fun resolve(context: Context, track: Track): WearStream {
        val app = context.applicationContext
        var resolved = requireNotNull(StreamResolver.resolveStreamWithDrm(app, track)) { "No stream for this song" }
        // A protected download opens with a license tied to this phone: the watch streams the song instead.
        if (resolved.source == "local" && (resolved.url.startsWith("http") || resolved.url.startsWith(HlsDownload.SCHEME))) {
            resolved = requireNotNull(StreamResolver.resolveSoundCloudDirect(app, track)) { "No stream for this song" }
        }
        val id = UUID.randomUUID().toString()
        val relay = Relay(
            resolved.url, resolved.licenseAuthToken?.takeIf { resolved.isDrmProtected }
                ?.let { StreamResolver.drmAuthorization(app, it, resolved.transcodingUrl) },
        )
        synchronized(relays) {
            relays[id] = relay
            while (relays.size > MAX_RELAYS) {
                val oldest = relays.keys.first()
                relays.remove(oldest)?.let { scope.launch { it.lock.withLock { it.close() } } }
            }
        }
        val direct = resolved.url.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        return WearStream(
            relayId = id,
            url = direct,
            headers = direct?.let(::headersFor).orEmpty(),
            mimeType = mimeTypeOf(resolved),
            isDrm = relay.authorization != null,
        )
    }

    /** The total length of the song (or -1), then its bytes from the asked position. */
    suspend fun read(context: Context, request: WearReadRequest): ByteArray = withContext(Dispatchers.IO) {
        require(request.position >= 0 && request.length in 1..WearReadRequest.MAX_LENGTH) { "Invalid range" }
        val relay = relay(request.relayId)
        relay.lock.withLock {
            relay.closing?.cancel()
            try {
                if (relay.source == null || relay.position != request.position) {
                    relay.close()
                    val source = dataSource(context.applicationContext)
                    relay.source = source
                    val left = source.open(DataSpec(relay.url.toUri(), request.position, C.LENGTH_UNSET.toLong()))
                    if (left != C.LENGTH_UNSET.toLong()) relay.length = request.position + left
                    relay.position = request.position
                }
                val buffer = ByteArray(request.length)
                var filled = 0
                while (filled < buffer.size) {
                    val count = relay.source!!.read(buffer, filled, buffer.size - filled)
                    if (count == C.RESULT_END_OF_INPUT) break
                    filled += count
                }
                relay.position += filled
                if (filled < buffer.size) relay.length = relay.position
                ByteBuffer.allocate(Long.SIZE_BYTES + filled).putLong(relay.length).put(buffer, 0, filled).array()
            } catch (e: Exception) {
                relay.close()
                throw e
            } finally {
                // The watch reads ahead and then pauses: a file or connection is not held open for that.
                relay.closing = scope.launch {
                    delay(IDLE_CLOSE_MS)
                    relay.lock.withLock { relay.close() }
                }
            }
        }
    }

    suspend fun license(request: WearLicenseRequest): ByteArray = withContext(Dispatchers.IO) {
        val authorization = requireNotNull(relay(request.relayId).authorization) { "This song needs no license" }
        val challenge = ExoMediaDrm.KeyRequest(Base64.getDecoder().decode(request.challenge), "")
        SoundCloudDrmCallback { authorization }.executeKeyRequest(C.WIDEVINE_UUID, challenge).data
    }

    private fun relay(id: String): Relay = requireNotNull(synchronized(relays) { relays[id] }) { "Stream expired" }

    private fun headersFor(url: String): Map<String, String> =
        YoutubeAudioResolver.requestHeaders(url).ifEmpty { mapOf("User-Agent" to USER_AGENT) }

    /** Named the way the player names them here, from the same signs. */
    internal fun mimeTypeOf(stream: ResolvedStream): String? = when {
        stream.isDrmProtected || "m3u8" in stream.url -> MimeTypes.APPLICATION_M3U8
        ".mpd" in stream.url || TidalAudioProvider.isLiveManifestUri(stream.url) -> MimeTypes.APPLICATION_MPD
        else -> stream.mimeType
    }

    private fun String.toUri(): Uri = if (startsWith("/")) Uri.fromFile(java.io.File(this)) else Uri.parse(this)

    private fun dataSource(context: Context): DataSource {
        val http = ProxyManager.getOkHttpClient().newBuilder().addInterceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            headersFor(request.url.toString()).forEach { (name, value) -> builder.header(name, value) }
            chain.proceed(builder.build())
        }.build()
        return DeezerAudioAwareDataSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(http)))
            .createDataSource()
    }
}
