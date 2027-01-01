package com.alananasss.kittytune.wear

import android.content.Context
import androidx.media3.common.Player
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.sync.ConnectManager
import com.alananasss.kittytune.data.sync.ConnectWire
import com.alananasss.kittytune.data.sync.PlaybackSnapshot
import com.alananasss.kittytune.data.sync.SyncLog
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearLikeRequest
import com.alananasss.kittytune.wear.common.WearPlayRequest
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.common.WearReply
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Answers what the watch asks about the library and its own playback. None of it touches the player here. */
internal object WearRequests {
    /** A Data Layer message is refused past 100 KB. */
    private const val MAX_REPLY_BYTES = 90 * 1024

    /** Around the playing song, how much of the queue the watch takes with it. */
    private const val QUEUE_BEFORE = 20
    private const val QUEUE_AFTER = 130
    private const val SEEK_SETTLE_MS = 700L

    val json = Json { ignoreUnknownKeys = true }

    private val PATHS = setOf(
        WearConstants.REQUEST_LIBRARY, WearConstants.REQUEST_TRACKS, WearConstants.REQUEST_ARTWORK,
        WearConstants.REQUEST_LIKE, WearConstants.REQUEST_QUEUE, WearConstants.REQUEST_STREAM,
        WearConstants.REQUEST_STREAM_READ, WearConstants.REQUEST_STREAM_LICENSE,
    )

    fun handles(path: String): Boolean = path in PATHS

    /** Never throws but for cancellation: a failure is an answer too, and says why. */
    suspend fun answer(context: Context, path: String, data: ByteArray): ByteArray = try {
        reply(context, path, data)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("WearRequests", "Request failed: $path", e)
        WearReply.error(e.message ?: e.javaClass.simpleName)
    }

    private suspend fun reply(context: Context, path: String, data: ByteArray): ByteArray {
        val text = data.toString(Charsets.UTF_8)
        return when (path) {
            WearConstants.REQUEST_LIBRARY -> WearReply.document(json.encodeToString(WearLibrarySource.library(context)))
            WearConstants.REQUEST_TRACKS ->
                WearReply.document(json.encodeToString(WearLibrarySource.page(context, json.decodeFromString(text))))
            WearConstants.REQUEST_ARTWORK -> WearReply.bytes(WearLibrarySource.artwork(context, text))
            WearConstants.REQUEST_LIKE -> {
                val request = json.decodeFromString<WearLikeRequest>(text)
                val track = ConnectWire.track(request.ref)
                LikeRepository.awaitTracks(context)
                if (LikeRepository.isTrackLiked(track.id) != request.liked) {
                    if (request.liked) LikeRepository.addLike(track) else LikeRepository.removeLike(track.id)
                }
                WearReply.document("{}")
            }
            WearConstants.REQUEST_QUEUE -> queueReply(queue(context))
            WearConstants.REQUEST_STREAM ->
                WearReply.document(json.encodeToString(WearStreamRelay.resolve(context, ConnectWire.track(text))))
            WearConstants.REQUEST_STREAM_READ -> WearReply.bytes(WearStreamRelay.read(context, json.decodeFromString(text)))
            WearConstants.REQUEST_STREAM_LICENSE -> WearReply.bytes(WearStreamRelay.license(json.decodeFromString(text)))
            else -> error("Unknown request")
        }
    }

    private suspend fun queue(context: Context): PlaybackSnapshot? {
        val desktop = WearableStatePublisher.desktopTargetId
        if (desktop != null) return ConnectManager.session(desktop)
        ConnectManager.session(null)?.let { return it }
        // Nothing has been played since the app started: the queue it would restore is the one to carry on with.
        val prefs = PlayerPreferences(context)
        val saved = withContext(Dispatchers.IO) { prefs.getLastQueue() }
        val index = prefs.getLastQueueIndex()
        if (index !in saved.indices) return null
        return PlaybackSnapshot(SyncLog.deviceId, 0L, saved, index, prefs.getLastPosition(), false, false, "NONE")
    }

    internal fun window(size: Int, index: Int, before: Int = QUEUE_BEFORE, after: Int = QUEUE_AFTER): IntRange =
        (index - before).coerceAtLeast(0)..(index + after).coerceAtMost(size - 1)

    private fun queueReply(state: PlaybackSnapshot?): ByteArray {
        if (state == null || state.currentIndex !in state.queue.indices) {
            return WearReply.document(json.encodeToString(WearQueue()))
        }
        var after = QUEUE_AFTER
        while (true) {
            val window = window(state.queue.size, state.currentIndex, after = after)
            val tracks = state.queue.subList(window.first, window.last + 1).map(WearLibrarySource::toWear)
            val queue = WearQueue(tracks, state.currentIndex - window.first, state.positionMs)
            val reply = WearReply.document(json.encodeToString(queue))
            if (reply.size <= MAX_REPLY_BYTES || after == 0) return reply
            after /= 2
        }
    }

    /** Plays a playlist where the watch's remote points: here, or on the computer it drives. */
    suspend fun play(context: Context, request: WearPlayRequest) {
        val tracks = WearLibrarySource.tracks(context, request.playlistId, reload = false)
        check(tracks.isNotEmpty()) { "Nothing to play" }
        val asked = tracks.indexOfFirst { it.id == request.trackId && request.trackId != 0L }
            .takeIf { it >= 0 } ?: request.index.coerceIn(tracks.indices)
        val desktop = WearableStatePublisher.desktopTargetId
        if (desktop != null) {
            val portable = tracks.filter { it.source != "local" }
            check(portable.isNotEmpty()) { "Local files are unavailable on another device" }
            val index = if (request.shuffle) portable.indices.random()
            else portable.indexOfFirst { it.id == tracks[asked].id }.coerceAtLeast(0)
            val repeat = ConnectManager.peers.value[desktop]?.snapshot?.repeatMode ?: "NONE"
            ConnectManager.playOn(desktop, PlaybackSnapshot(
                SyncLog.deviceId, System.currentTimeMillis(), portable, index, 0L, true, request.shuffle, repeat,
            ))
            return
        }
        withContext(Dispatchers.IO) { KittyTuneApp.instance.ensurePlayerDependencies() }
        withContext(Dispatchers.Main) {
            // The watch asked for the phone, whatever computer the phone itself was driving.
            ConnectManager.selectDevice(null)
            val player = KittyTuneApp.instance.playerViewModel
            val source = WearLibrarySource.playbackContext(context, request.playlistId)
            if (request.shuffle) player.playPlaylistShuffled(tracks, source) else player.playPlaylist(tracks, asked, source)
        }
    }

    suspend fun seek(positionMs: Long) = withContext(Dispatchers.Main) {
        if (ConnectManager.selectedDevice.value != null) {
            // The phone's own controls drive a computer; the watch asked for the phone's player.
            MusicManager.player.seekTo(positionMs)
            MusicManager.notifySeek(positionMs)
        } else {
            KittyTuneApp.instance.playerViewModel.seekTo(positionMs)
        }
        // The answer to the watch says whether music plays: not in the instant where the player refills.
        withTimeoutOrNull(SEEK_SETTLE_MS) {
            while (MusicManager.player.playbackState == Player.STATE_BUFFERING) delay(20)
        }
        Unit
    }
}
