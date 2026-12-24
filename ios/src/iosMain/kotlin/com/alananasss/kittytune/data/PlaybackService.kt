package com.alananasss.kittytune.data

import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.media3.common.C
import androidx.media3.common.Player
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.discord.DiscordPresencePublisher
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.sync.ConnectManager
import com.alananasss.kittytune.data.sync.ConnectPeerState
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.toNSData
import org.jetbrains.skia.Image
import platform.MediaPlayer.*
import platform.UIKit.UIImage

/**
 * Android's playback service holds the media session; here the system asks two objects of its own for what plays and
 * what the lock screen, Control Center, headphones and cars may do.
 */
class PlaybackService : Service() {
    companion object {
        const val ACTION_FORCE_UPDATE = "com.alananasss.kittytune.ACTION_FORCE_UPDATE"
        const val CUSTOM_ACTION_LIKE = "com.alananasss.kittytune.CUSTOM_ACTION_LIKE"
        private var running: PlaybackService? = null
        fun start(context: Context) { if (running == null) running = PlaybackService().also { Context.services[PlaybackService::class.java.name] = it; it.onCreate() } }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = PlayerPreferences(this)
    private val discord = DiscordPresencePublisher(this, prefs, scope)
    private val center = MPNowPlayingInfoCenter.defaultCenter()
    private var remote: ConnectPeerState? = null
    private var updating: Job? = null
    private var drawing: Job? = null
    private var artworkOf: String? = null
    private var artwork: MPMediaItemArtwork? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) = requestUpdate(delayed = true)
        override fun onIsPlayingChanged(isPlaying: Boolean) = requestUpdate()
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = requestUpdate()
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = requestUpdate()
        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) = requestUpdate()
        override fun onRepeatModeChanged(repeatMode: Int) = requestUpdate()
    }

    override fun onCreate() {
        MusicManager.init(this)
        LikeRepository.preload(this)
        BlockManager.init(this)
        com.alananasss.kittytune.data.together.Together.init(this)
        MusicManager.player.addListener(listener)
        commands()
        scope.launch { LikeRepository.likedTracks.collect { requestUpdate() } }
        scope.launch { MusicManager.isLoadingTrackFlow.collect { requestUpdate() } }
        scope.launch { MusicManager.playWhenReadyRequestedFlow.collect { requestUpdate() } }
        scope.launch {
            MusicManager.onPlayerSwappedFlow.collect { swapped ->
                if (swapped > 0) { MusicManager.lastPlayer?.removeListener(listener); MusicManager.player.addListener(listener); requestUpdate() }
            }
        }
        scope.launch {
            combine(ConnectManager.selectedDevice, ConnectManager.peers) { id, peers -> id?.let(peers::get) }.distinctUntilChanged().collect { remote = it; requestUpdate() }
        }
        scope.launch { com.alananasss.kittytune.data.together.Together.active.collect { requestUpdate() } }
        discord.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_FORCE_UPDATE) requestUpdate()
        return 1
    }

    private fun requestUpdate(delayed: Boolean = false) {
        updating?.cancel()
        updating = scope.launch { if (delayed) delay(50); show(); discord.refresh() }
    }

    private fun show() {
        val peer = remote; val snapshot = peer?.snapshot
        val track: Track = (if (peer != null) snapshot?.currentTrack else MusicManager.currentTrack) ?: run { center.nowPlayingInfo = null; return }
        val player = MusicManager.player
        val loading = peer == null && MusicManager.isLoadingTrack
        val playing = if (peer != null) peer.isPlaying else if (loading) MusicManager.playWhenReadyRequested else player.isPlaying
        val position = if (peer != null) peer.position() else if (loading) MusicManager.pendingSeekPositionMs ?: 0L else player.currentPosition
        val length = (if (peer != null) snapshot?.playbackDurationMs else player.duration.takeIf { !loading && it > 0 && it != C.TIME_UNSET }) ?: track.actualDurationMs
        val speed = if (peer != null) snapshot?.playbackSpeed ?: 1f else player.playbackParameters.speed
        val info = mutableMapOf<Any?, Any?>(
            MPMediaItemPropertyTitle to (track.title ?: getString(R.string.untitled_track)),
            MPMediaItemPropertyArtist to track.displayArtist.ifBlank { getString(R.string.unknown_artist) },
            MPMediaItemPropertyPlaybackDuration to length / 1000.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime to position / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate to if (playing && !loading) speed.toDouble() else 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate to 1.0,
            MPNowPlayingInfoPropertyMediaType to MPNowPlayingInfoMediaTypeAudio.toLong(),
        )
        track.publisherMetadata?.albumTitle?.let { info[MPMediaItemPropertyAlbumTitle] = it }
        val picture = track.fullResArtwork
        if (picture != artworkOf) { artworkOf = picture; artwork = null; draw(picture) }
        artwork?.let { info[MPMediaItemPropertyArtwork] = it }
        center.nowPlayingInfo = info
        center.playbackState = if (playing) MPNowPlayingPlaybackStatePlaying else MPNowPlayingPlaybackStatePaused
        val liked = LikeRepository.isTrackLiked(track.id)
        MPRemoteCommandCenter.sharedCommandCenter().apply {
            likeCommand.active = liked
            changeRepeatModeCommand.currentRepeatType = when (player.repeatMode) { Player.REPEAT_MODE_ONE -> MPRepeatType.MPRepeatTypeOne; Player.REPEAT_MODE_ALL -> MPRepeatType.MPRepeatTypeAll; else -> MPRepeatType.MPRepeatTypeOff }
        }
    }

    private fun draw(url: String) {
        drawing?.cancel()
        drawing = scope.launch {
            val request = ImageRequest.Builder(PlatformContext.INSTANCE).data(url).size(600, 600).build()
            val image = withContext(Dispatchers.Default) {
                val found = (SingletonImageLoader.get(PlatformContext.INSTANCE).execute(request) as? SuccessResult)?.image?.toBitmap()
                found?.let { Image.makeFromBitmap(it).encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 90) }?.bytes?.let { UIImage.imageWithData(it.toNSData()) }
            } ?: return@launch
            if (artworkOf == url) { artwork = MPMediaItemArtwork(boundsSize = image.size) { image }; show() }
        }
    }

    private fun send(action: String, positionMs: Long = 0): Boolean {
        val peer = remote ?: return false
        if (peer.connected) ConnectManager.command(peer.deviceId, action, positionMs)
        return true
    }
    private fun play() { if (send("play")) return; MusicManager.playWhenReadyRequested = true; if (!MusicManager.isLoadingTrack) MusicManager.player.play() else requestUpdate() }
    private fun pause() { if (send("pause")) return; MusicManager.playWhenReadyRequested = false; if (!MusicManager.isLoadingTrack) MusicManager.player.pause() else requestUpdate() }

    private fun commands() {
        fun MPRemoteCommand.on(act: (MPRemoteCommandEvent?) -> Unit) { enabled = true; addTargetWithHandler { event -> act(event); MPRemoteCommandHandlerStatusSuccess } }
        MPRemoteCommandCenter.sharedCommandCenter().apply {
            playCommand.on { play() }
            pauseCommand.on { pause() }
            stopCommand.on { pause() }
            togglePlayPauseCommand.on { if (remote?.isPlaying ?: MusicManager.player.playWhenReady) pause() else play() }
            nextTrackCommand.on { if (!send("next")) MusicManager.onNextClick?.invoke() }
            previousTrackCommand.on { if (!send("previous")) MusicManager.onPreviousClick?.invoke() }
            changePlaybackPositionCommand.on { event ->
                val to = (((event as? MPChangePlaybackPositionCommandEvent)?.positionTime ?: return@on) * 1000).toLong().coerceAtLeast(0)
                if (send("seek", to)) return@on
                if (MusicManager.isLoadingTrack) MusicManager.pendingSeekPositionMs = to else MusicManager.player.seekTo(to)
                requestUpdate()
            }
            likeCommand.on { MusicManager.currentTrack?.let { track -> scope.launch { LikeRepository.toggleFromService(this@PlaybackService, track) } } }
            changeRepeatModeCommand.on { event ->
                MusicManager.player.repeatMode = when ((event as? MPChangeRepeatModeCommandEvent)?.repeatType) { MPRepeatType.MPRepeatTypeOne -> Player.REPEAT_MODE_ONE; MPRepeatType.MPRepeatTypeAll -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF }
            }
            changeShuffleModeCommand.on { MusicManager.onShuffleClick?.invoke() }
        }
    }
}
