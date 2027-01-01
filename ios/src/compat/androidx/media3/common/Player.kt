package androidx.media3.common

import java.io.IOException

data class PlaybackParameters(val speed: Float, val pitch: Float = 1f) { fun withSpeed(value: Float) = copy(speed = value); companion object { val DEFAULT = PlaybackParameters(1f, 1f) } }
class AuxEffectInfo(val effectId: Int, val sendLevel: Float)
class AudioAttributes private constructor(val usage: Int, val contentType: Int) {
    class Builder { private var usage = 0; private var type = 0
        fun setUsage(v: Int) = apply { usage = v }
        fun setContentType(v: Int) = apply { type = v }
        fun build() = AudioAttributes(usage, type) }
    companion object { val DEFAULT = Builder().build() }
}

open class PlaybackException(message: String?, cause: Throwable?, val errorCode: Int) : Exception(message, cause) {
    val errorCodeName: String get() = "ERROR_CODE_$errorCode"
    companion object {
        const val ERROR_CODE_UNSPECIFIED = 1000; const val ERROR_CODE_TIMEOUT = 1003; const val ERROR_CODE_IO_UNSPECIFIED = 2000; const val ERROR_CODE_IO_NETWORK_CONNECTION_FAILED = 2001; const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT = 2002
        const val ERROR_CODE_IO_BAD_HTTP_STATUS = 2004; const val ERROR_CODE_IO_FILE_NOT_FOUND = 2005; const val ERROR_CODE_PARSING_CONTAINER_MALFORMED = 3001; const val ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED = 3003
        const val ERROR_CODE_DECODER_INIT_FAILED = 4001; const val ERROR_CODE_DECODING_FAILED = 4003; const val ERROR_CODE_AUDIO_TRACK_INIT_FAILED = 5001; const val ERROR_CODE_AUDIO_TRACK_WRITE_FAILED = 5002
        const val ERROR_CODE_DRM_UNSPECIFIED = 6000; const val ERROR_CODE_DRM_SCHEME_UNSUPPORTED = 6001; const val ERROR_CODE_DRM_PROVISIONING_FAILED = 6002; const val ERROR_CODE_DRM_CONTENT_ERROR = 6003; const val ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED = 6004
        const val ERROR_CODE_DRM_DISALLOWED_OPERATION = 6005; const val ERROR_CODE_DRM_SYSTEM_ERROR = 6006; const val ERROR_CODE_DRM_DEVICE_REVOKED = 6007; const val ERROR_CODE_DRM_LICENSE_EXPIRED = 6008
    }
}

/** One window per item, which is all a list of songs is. */
class Timeline internal constructor(private val items: List<MediaItem>, private val durationsUs: List<Long>) {
    class Window { var mediaItem = MediaItem.EMPTY; internal var durationUs = C.TIME_UNSET; val durationMs get() = if (durationUs == C.TIME_UNSET) C.TIME_UNSET else durationUs / 1000 }
    class Period { var windowIndex = 0; var uid: Any? = null }
    val isEmpty get() = items.isEmpty()
    val windowCount get() = items.size
    fun getWindow(index: Int, window: Window) = window.apply { mediaItem = items[index]; durationUs = durationsUs[index] }
    fun getPeriodByUid(uid: Any, period: Period) = period.apply { windowIndex = uid as Int; this.uid = uid }
    companion object { val EMPTY = Timeline(emptyList(), emptyList()) }
}

class Tracks internal constructor(private val format: Format?) {
    class Group internal constructor(private val format: Format) {
        val type = C.TRACK_TYPE_AUDIO; val length = 1; val isSelected = true
        fun getTrackFormat(index: Int) = format
        fun isTrackSelected(index: Int) = true
    }
    val groups: List<Group> = listOfNotNull(format?.let(::Group))
    val isEmpty get() = groups.isEmpty()
    companion object { val EMPTY = Tracks(null) }
}

interface Player {
    class PositionInfo(val mediaItemIndex: Int, val mediaItem: MediaItem?, val positionMs: Long)
    class Events internal constructor(private val flags: Set<Int>) {
        fun contains(event: Int) = event in flags
        fun containsAny(vararg events: Int) = events.any { it in flags }
        fun size() = flags.size
    }
    interface Listener {
        fun onEvents(player: Player, events: Events) = Unit
        fun onTimelineChanged(timeline: Timeline, reason: Int) = Unit
        fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = Unit
        fun onTracksChanged(tracks: Tracks) = Unit
        fun onIsLoadingChanged(isLoading: Boolean) = Unit
        fun onPlaybackStateChanged(playbackState: Int) = Unit
        fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = Unit
        fun onIsPlayingChanged(isPlaying: Boolean) = Unit
        fun onRepeatModeChanged(repeatMode: Int) = Unit
        fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = Unit
        fun onPlayerError(error: PlaybackException) = Unit
        fun onPositionDiscontinuity(oldPosition: PositionInfo, newPosition: PositionInfo, reason: Int) = Unit
        fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = Unit
        fun onVolumeChanged(volume: Float) = Unit
        fun onVideoSizeChanged(videoSize: VideoSize) = Unit
        fun onRenderedFirstFrame() = Unit
    }

    val applicationLooper: android.os.Looper
    val videoSize: VideoSize get() = VideoSize.UNKNOWN
    fun setPlaybackSpeed(speed: Float) { playbackParameters = playbackParameters.withSpeed(speed) }
    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)
    fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long = 0)
    fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean)
    fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int = 0, startPositionMs: Long = 0)
    fun addMediaItem(mediaItem: MediaItem)
    fun addMediaItem(index: Int, mediaItem: MediaItem)
    fun replaceMediaItem(index: Int, mediaItem: MediaItem)
    fun removeMediaItem(index: Int)
    fun clearMediaItems()
    fun getMediaItemAt(index: Int): MediaItem
    fun prepare()
    fun play()
    fun pause()
    fun stop()
    fun release()
    fun seekTo(positionMs: Long)
    fun seekTo(mediaItemIndex: Int, positionMs: Long)
    fun seekToNextMediaItem()
    fun seekToPreviousMediaItem()
    fun hasNextMediaItem(): Boolean
    fun hasPreviousMediaItem(): Boolean
    var playWhenReady: Boolean
    var repeatMode: Int
    var shuffleModeEnabled: Boolean
    var playbackParameters: PlaybackParameters
    var volume: Float
    val playbackState: Int
    val playerError: PlaybackException?
    val isPlaying: Boolean
    val isLoading: Boolean
    val currentPosition: Long
    val contentPosition: Long get() = currentPosition
    val bufferedPosition: Long
    val duration: Long
    val mediaItemCount: Int
    val currentMediaItem: MediaItem?
    val currentMediaItemIndex: Int
    val currentTimeline: Timeline
    val currentTracks: Tracks

    companion object {
        const val STATE_IDLE = 1; const val STATE_BUFFERING = 2; const val STATE_READY = 3; const val STATE_ENDED = 4
        const val REPEAT_MODE_OFF = 0; const val REPEAT_MODE_ONE = 1; const val REPEAT_MODE_ALL = 2
        const val PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST = 1; const val PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS = 2; const val PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY = 3
        const val MEDIA_ITEM_TRANSITION_REASON_REPEAT = 0; const val MEDIA_ITEM_TRANSITION_REASON_AUTO = 1; const val MEDIA_ITEM_TRANSITION_REASON_SEEK = 2; const val MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED = 3
        const val TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED = 0; const val TIMELINE_CHANGE_REASON_SOURCE_UPDATE = 1
        const val DISCONTINUITY_REASON_AUTO_TRANSITION = 0; const val DISCONTINUITY_REASON_SEEK = 1; const val DISCONTINUITY_REASON_SEEK_ADJUSTMENT = 2
        const val EVENT_TIMELINE_CHANGED = 0; const val EVENT_MEDIA_ITEM_TRANSITION = 1; const val EVENT_TRACKS_CHANGED = 2; const val EVENT_IS_LOADING_CHANGED = 3; const val EVENT_PLAYBACK_STATE_CHANGED = 4; const val EVENT_PLAY_WHEN_READY_CHANGED = 5
        const val EVENT_IS_PLAYING_CHANGED = 7; const val EVENT_REPEAT_MODE_CHANGED = 8; const val EVENT_SHUFFLE_MODE_ENABLED_CHANGED = 9; const val EVENT_PLAYER_ERROR = 10; const val EVENT_POSITION_DISCONTINUITY = 11; const val EVENT_PLAYBACK_PARAMETERS_CHANGED = 12
    }
}

class VideoSize(val width: Int, val height: Int, val pixelWidthHeightRatio: Float = 1f) { companion object { val UNKNOWN = VideoSize(0, 0) } }
