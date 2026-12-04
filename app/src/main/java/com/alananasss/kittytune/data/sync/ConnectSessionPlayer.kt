package com.alananasss.kittytune.data.sync

import android.os.Looper
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.alananasss.kittytune.data.playbackKey
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Presents the selected renderer to Android's media session without opening a local stream. */
@UnstableApi
internal class ConnectSessionPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
    private var peer: ConnectPeerState? = null

    fun update(peer: ConnectPeerState?) {
        this.peer = peer
        invalidateState()
    }

    override fun getState(): State {
        val peer = peer ?: return State.Builder().build()
        val snapshot = peer.snapshot ?: return State.Builder().build()
        val track = snapshot.currentTrack ?: return State.Builder().build()
        val duration = snapshot.playbackDurationMs
        val commands = Player.Commands.Builder().addAll(
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
        )
        if (peer.connected) {
            commands.addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            )
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.displayArtist)
            .setSubtitle(track.displayArtist)
            .setAlbumTitle(track.publisherMetadata?.albumTitle)
            .setArtworkUri(track.fullResArtwork.toUri())
            .setDurationMs(duration)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        val item = MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setMediaMetadata(metadata)
            .build()
        val timelineItem = MediaItemData.Builder(Triple(peer.deviceId, snapshot.currentIndex, track.playbackKey()))
            .setMediaItem(item)
            .setDurationUs(duration?.let(androidx.media3.common.util.Util::msToUs) ?: C.TIME_UNSET)
            .setIsSeekable(peer.connected)
            .build()
        return State.Builder()
            .setAvailableCommands(commands.build())
            .setPlaylist(listOf(timelineItem))
            .setPlaybackState(Player.STATE_READY)
            .setPlayWhenReady(peer.isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            .setPlaybackParameters(PlaybackParameters(snapshot.playbackSpeed))
            .setContentPositionMs(PositionSupplier { peer.position() })
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> =
        send(if (playWhenReady) "play" else "pause")

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> =
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT -> send("next")
            Player.COMMAND_SEEK_TO_PREVIOUS -> send("previous")
            else -> send("seek", positionMs.coerceAtLeast(0L))
        }

    private fun send(action: String, positionMs: Long = 0L): ListenableFuture<*> {
        peer?.takeIf { it.connected }?.let { ConnectManager.command(it.deviceId, action, positionMs) }
        return Futures.immediateVoidFuture()
    }
}
