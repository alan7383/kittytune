package com.alananasss.kittytune.wear.playback

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator
import com.alananasss.kittytune.wear.common.WearReadRequest
import com.alananasss.kittytune.wear.common.WearStream
import com.alananasss.kittytune.wear.data.PhoneRequests
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** Where songs are read from. An address is kept a while, so that a song played again is not asked for again. */
internal class StreamDirectory(private val phone: PhoneRequests) {
    private class Known(val stream: WearStream, val at: Long)

    private val known = ConcurrentHashMap<String, Known>()

    suspend fun find(ref: String): WearStream {
        known[ref]?.takeIf { System.currentTimeMillis() - it.at < FRESH_MS }?.let { return it.stream }
        return phone.stream(ref).also {
            if (known.size > MAX_KNOWN) known.clear()
            known[ref] = Known(it, System.currentTimeMillis())
        }
    }

    /** Its address stopped working. */
    fun forget(ref: String) {
        known.remove(ref)
    }

    private companion object {
        /** Links are signed for a limited time, and the phone only remembers the last few. */
        const val FRESH_MS = 8 * 60_000L
        const val MAX_KNOWN = 8
    }
}

/** A song whose address is only asked for once the player gets to it, then played by the source that suits it. */
@OptIn(UnstableApi::class)
internal class PhoneMediaSource(
    private val item: MediaItem,
    private val streams: StreamDirectory,
    private val scope: CoroutineScope,
    private val createSource: (MediaItem, WearStream) -> MediaSource,
) : CompositeMediaSource<Unit>() {
    private var resolving: Job? = null
    private var source: MediaSource? = null

    @Volatile
    private var failure: IOException? = null

    override fun getMediaItem(): MediaItem = item

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        failure = null
        val handler = Handler(requireNotNull(Looper.myLooper()))
        resolving = scope.launch(Dispatchers.IO) {
            val stream = try {
                streams.find(item.toWearTrack().ref)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = IOException("The phone gave no stream", e)
                return@launch
            }
            handler.post {
                if (resolving != null) prepareChildSource(Unit, createSource(item, stream).also { source = it })
            }
        }
    }

    override fun maybeThrowSourceInfoRefreshError() {
        failure?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun onChildSourceInfoRefreshed(childSourceId: Unit?, mediaSource: MediaSource, newTimeline: Timeline) =
        refreshSourceInfo(newTimeline)

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        requireNotNull(source).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        source?.releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        super.releaseSourceInternal()
        resolving?.cancel()
        resolving = null
        source = null
    }
}

/** Reads a song through the phone, a piece at a time. */
@OptIn(UnstableApi::class)
internal class PhoneDataSource(private val phone: PhoneRequests) : BaseDataSource(/* isNetwork = */ true) {
    private var uri: Uri? = null
    private var piece = ByteArray(0)
    private var offset = 0
    private var position = 0L
    private var total = C.LENGTH_UNSET.toLong()
    private var remaining = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        position = dataSpec.position
        total = C.LENGTH_UNSET.toLong()
        load()
        remaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            total >= 0 -> total - position
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    private fun load() {
        val id = requireNotNull(uri).host.orEmpty()
        val next = try {
            // Called on the player's loading thread, which is meant to wait.
            runBlocking { phone.read(id, position, WearReadRequest.MAX_LENGTH) }
        } catch (e: InterruptedException) {
            throw java.io.InterruptedIOException()
        } catch (e: Exception) {
            throw e as? IOException ?: IOException("The phone could not read the song", e)
        }
        if (next.total >= 0) total = next.total
        piece = next.bytes
        offset = 0
    }

    override fun read(buffer: ByteArray, bufferOffset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (offset == piece.size) {
            if (total in 0..position) return C.RESULT_END_OF_INPUT
            load()
            if (piece.isEmpty()) return C.RESULT_END_OF_INPUT
        }
        var count = minOf(length, piece.size - offset)
        if (remaining > 0) count = minOf(count.toLong(), remaining).toInt()
        piece.copyInto(buffer, bufferOffset, offset, offset + count)
        offset += count
        position += count
        if (remaining > 0) remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        piece = ByteArray(0)
        offset = 0
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    companion object {
        const val SCHEME = "kittytune-phone"
        fun address(relayId: String): Uri = Uri.parse("$SCHEME://$relayId")
    }
}

/** Reads from the web what it can, and through the phone what only the phone can open. */
@OptIn(UnstableApi::class)
internal class StreamDataSource(
    private val web: DataSource,
    private val phone: DataSource,
    /** Set for a song in one piece: a link that refuses the watch may still answer the phone. */
    private val secondChance: Uri?,
) : DataSource {
    private var active: DataSource? = null
    private var webRefused = false

    override fun addTransferListener(transferListener: TransferListener) {
        web.addTransferListener(transferListener)
        phone.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.uri.scheme == PhoneDataSource.SCHEME) return openWith(phone, dataSpec)
        if (secondChance == null) return openWith(web, dataSpec)
        if (!webRefused) {
            try {
                return openWith(web, dataSpec)
            } catch (_: HttpDataSource.HttpDataSourceException) {
                runCatching { web.close() }
                webRefused = true
            }
        }
        return openWith(phone, dataSpec.withUri(secondChance))
    }

    private fun openWith(source: DataSource, dataSpec: DataSpec): Long {
        active = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = requireNotNull(active).read(buffer, offset, length)
    override fun getUri(): Uri? = active?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()
    override fun close() {
        active?.close()
        active = null
    }
}

/** Widevine keys: the phone asks for them, with the account that only it has. */
@OptIn(UnstableApi::class)
internal class PhoneDrmCallback(
    private val phone: PhoneRequests, private val relayId: String, http: DataSource.Factory,
) : MediaDrmCallback {
    private val provisioning = HttpMediaDrmCallback(null, http)

    override fun executeProvisionRequest(uuid: UUID, request: ExoMediaDrm.ProvisionRequest): MediaDrmCallback.Response =
        provisioning.executeProvisionRequest(uuid, request)

    override fun executeKeyRequest(uuid: UUID, request: ExoMediaDrm.KeyRequest): MediaDrmCallback.Response =
        MediaDrmCallback.Response(runBlocking { phone.license(relayId, request.data) })
}
