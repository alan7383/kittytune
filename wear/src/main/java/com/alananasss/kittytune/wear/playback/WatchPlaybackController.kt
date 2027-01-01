package com.alananasss.kittytune.wear.playback

import android.content.ComponentName
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.alananasss.kittytune.wear.KittyTuneWearApp
import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.TargetSelectionPayload
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearPlaybackState
import com.alananasss.kittytune.wear.common.WearPlayRequest
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.common.WearTracksRequest
import com.alananasss.kittytune.wear.data.PhoneRequests
import com.alananasss.kittytune.wear.data.WearPlaybackController
import com.alananasss.kittytune.wear.presentation.ConnectionStatus
import com.alananasss.kittytune.wear.presentation.PlaybackError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The watch as a playback device of its own: the same remote control as the phone, over [WatchPlaybackService]. */
@OptIn(UnstableApi::class)
class WatchPlaybackController(private val context: Context, private val phone: PhoneRequests) : WatchTarget {

    // Outlives the screen: a long playlist keeps loading after it is closed.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val volume = KittyTuneWearApp.of(context).volume
    private val connecting = Mutex()
    private var player: MediaController? = null
    private var filling: Job? = null

    /** Likes given here, which the queue's own copy of the songs does not know about. */
    private val likes = HashMap<Long, Boolean>()

    private val _state = MutableStateFlow(state(null))
    override val playbackState: StateFlow<WearPlaybackState> = _state.asStateFlow()
    override val connectionStatus: StateFlow<ConnectionStatus> = MutableStateFlow(ConnectionStatus.CONNECTED)
    override val availableTargets: StateFlow<List<TargetDeviceInfo>> = MutableStateFlow(emptyList())

    private val _problem = MutableStateFlow<PlaybackError?>(null)
    override val problem: StateFlow<PlaybackError?> = _problem.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            _problem.value = when {
                player.playerError != null -> PlaybackError.STREAM_FAILED
                player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT ->
                    PlaybackError.NO_HEADPHONES
                else -> null
            }
            publish()
        }
    }

    private suspend fun player(): MediaController = connecting.withLock {
        player?.takeIf { it.isConnected } ?: run {
            val token = SessionToken(context, ComponentName(context, WatchPlaybackService::class.java))
            withContext(Dispatchers.Main) {
                MediaController.Builder(context, token).buildAsync().await().also {
                    it.addListener(listener)
                    player = it
                }
            }
        }
    }

    private suspend fun command(block: suspend (MediaController) -> Unit): Result<Unit> = try {
        withContext(Dispatchers.Main) {
            block(player())
            publish()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun publish() {
        _state.value = state(player)
    }

    private fun state(player: MediaController?): WearPlaybackState {
        val track = player?.currentMediaItem?.toWearTrack()
        val asked = player?.playWhenReady == true
        return WearPlaybackState(
            trackId = track?.id ?: 0L,
            title = track?.title.orEmpty(),
            artist = track?.artist.orEmpty(),
            artworkUrl = track?.artworkUrl,
            isPlaying = player?.isPlaying == true,
            isLoading = asked && player.playbackState == Player.STATE_BUFFERING,
            positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            durationMs = player?.duration?.takeIf { it > 0L } ?: track?.durationMs ?: 0L,
            volume = volume.volume,
            targetDevice = WearConstants.TARGET_WATCH_LABEL,
            targetType = WearConstants.TARGET_TYPE_WATCH,
            targetDeviceId = WearConstants.TARGET_WATCH_ID,
            isLiked = track != null && (likes[track.id] ?: track.isLiked),
            shuffleEnabled = player?.shuffleModeEnabled == true,
            repeatMode = when (player?.repeatMode) {
                Player.REPEAT_MODE_ALL -> WearConstants.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ONE -> WearConstants.REPEAT_MODE_ONE
                else -> WearConstants.REPEAT_MODE_NONE
            },
            timestamp = System.currentTimeMillis(),
        )
    }

    // =============================================================================================================
    // Commands
    // =============================================================================================================

    override suspend fun play() = command { it.start() }

    override suspend fun pause() = command { it.pause() }

    override suspend fun playPause() = command { if (it.isPlaying) it.pause() else it.start() }

    /** A queue brought back from the last time has not been prepared yet, nor has one that ended on an error. */
    private fun MediaController.start() {
        check(mediaItemCount > 0) { "Nothing to play" }
        if (playbackState == Player.STATE_IDLE) prepare()
        if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(0)
        play()
    }

    override suspend fun next() = command { it.seekToNextMediaItem() }

    override suspend fun previous() = command { it.seekToPrevious() }

    override suspend fun seekTo(positionMs: Long) = command { it.seekTo(positionMs) }

    override suspend fun toggleShuffle() = command { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    override suspend fun cycleRepeat() = command {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override suspend fun toggleLike() = command {
        val track = checkNotNull(it.currentMediaItem).toWearTrack()
        val liked = !(likes[track.id] ?: track.isLiked)
        phone.like(track.ref, liked)
        likes[track.id] = liked
    }

    override suspend fun setVolume(volume: Float): Result<Unit> = command {
        this.volume.set(volume)
        it.volume = this.volume.gain
    }

    override suspend fun adjustVolume(delta: Float): Result<Unit> =
        if (delta.isFinite() && delta != 0f) setVolume(volume.volume + delta) else Result.success(Unit)

    override suspend fun selectTarget(target: TargetSelectionPayload): Result<Unit> = command { }

    override suspend fun requestSync(): Result<Unit> = command { }

    // =============================================================================================================
    // Queue
    // =============================================================================================================

    override suspend fun playQueue(queue: WearQueue, play: Boolean) = command { player ->
        filling?.cancel()
        player.setMediaItems(queue.tracks.map { it.toMediaItem() }, queue.index, queue.positionMs)
        player.shuffleModeEnabled = false
        if (play) player.start()
    }

    /** Starts as soon as the asked song is known; the rest of the playlist follows, page by page. */
    override suspend fun playPlaylist(request: WearPlayRequest) = command { player ->
        filling?.cancel()
        val seed = if (request.shuffle) System.nanoTime() else null
        val size = WearTracksRequest.PAGE_SIZE
        val first = if (request.shuffle) 0 else request.index / size * size
        val page = phone.tracks(WearTracksRequest(request.playlistId, first, size, seed))
        check(page.tracks.isNotEmpty()) { "Nothing to play" }
        val index = if (request.shuffle) 0 else page.tracks.indexOfFirst { it.id == request.trackId && it.id != 0L }
            .takeIf { it >= 0 } ?: (request.index - first).coerceIn(page.tracks.indices)
        player.setMediaItems(page.tracks.map { it.toMediaItem() }, index, 0L)
        player.shuffleModeEnabled = request.shuffle
        player.start()
        filling = scope.launch {
            // What comes next matters more than what came before.
            var next = first + page.tracks.size
            while (next < page.total && player.mediaItemCount < MAX_QUEUE) {
                val more = items(request.playlistId, next, size, seed)
                if (more.isEmpty()) break
                player.addMediaItems(more)
                next += more.size
            }
            var before = first
            while (before > 0 && player.mediaItemCount < MAX_QUEUE) {
                val from = (before - size).coerceAtLeast(0)
                val more = items(request.playlistId, from, before - from, seed)
                if (more.size != before - from) break
                player.addMediaItems(0, more)
                before = from
            }
        }
    }

    private suspend fun items(playlistId: Long, offset: Int, limit: Int, seed: Long?): List<MediaItem> = try {
        phone.tracks(WearTracksRequest(playlistId, offset, limit, seed)).tracks.map { it.toMediaItem() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList() // The phone went away: what has been loaded still plays.
    }

    /** Lets the service go once nothing more has to be added to its queue. The music itself does not stop. */
    override fun release() {
        scope.launch {
            filling?.join()
            player?.release()
            player = null
        }
    }

    private companion object {
        const val MAX_QUEUE = 1_000
    }
}
