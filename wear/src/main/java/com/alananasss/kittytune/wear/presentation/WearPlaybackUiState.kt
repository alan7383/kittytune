package com.alananasss.kittytune.wear.presentation

import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.WearConstants

enum class ConnectionStatus {
    CONNECTED,
    CONNECTING,
    DISCONNECTED,
    ERROR
}

/** What went wrong with the last command; the screen words it in the watch's language. */
enum class PlaybackError {
    UNREACHABLE,
    COMMAND_FAILED,
    VOLUME_FAILED,
    TARGET_FAILED,
    SEEK_FAILED,
    STREAM_FAILED,
    NO_HEADPHONES
}

/** The order the repeat button goes through, the same as on the phone. */
fun nextRepeatMode(mode: String): String = when (mode) {
    WearConstants.REPEAT_MODE_NONE -> WearConstants.REPEAT_MODE_ALL
    WearConstants.REPEAT_MODE_ALL -> WearConstants.REPEAT_MODE_ONE
    else -> WearConstants.REPEAT_MODE_NONE
}

data class WearPlaybackUiState(
    val trackId: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.5f,
    val volumeRevision: Long = 0L,
    val isLiked: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: String = WearConstants.REPEAT_MODE_NONE,
    val selectedTarget: TargetDeviceInfo = TargetDeviceInfo(
        id = WearConstants.TARGET_PHONE_ID,
        name = WearConstants.TARGET_PHONE_LABEL,
        type = WearConstants.TARGET_TYPE_PHONE,
        isConnected = true,
        isSelected = true
    ),
    val availableTargets: List<TargetDeviceInfo> = emptyList(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.CONNECTED,
    val error: PlaybackError? = null,
    val isTargetPickerVisible: Boolean = false,
    val timestamp: Long = 0L,
) {
    val targetDevice: String get() = selectedTarget.name
    val targetType: String get() = selectedTarget.type
    val isConnected: Boolean get() = connectionStatus == ConnectionStatus.CONNECTED
    val isOffline: Boolean
        get() = connectionStatus == ConnectionStatus.DISCONNECTED || connectionStatus == ConnectionStatus.ERROR
    val isPhone: Boolean get() = selectedTarget.isPhone
    val isDesktop: Boolean get() = selectedTarget.isDesktop
    val isWatch: Boolean get() = selectedTarget.isWatch
    val hasTrack: Boolean get() = trackId != 0L || title.isNotBlank()

    /** Where the song is now: the phone only says so when something changes, so the clock fills the gap. */
    fun currentPositionMs(nowMs: Long = System.currentTimeMillis()): Long {
        val elapsed = if (isPlaying && timestamp > 0L) (nowMs - timestamp).coerceAtLeast(0L) else 0L
        return (positionMs + elapsed).coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    fun progressFraction(nowMs: Long = System.currentTimeMillis()): Float {
        if (durationMs <= 0L) return 0.0f
        return (currentPositionMs(nowMs).toFloat() / durationMs.toFloat()).coerceIn(0.0f, 1.0f)
    }

    val progressFraction: Float get() = progressFraction()

    constructor(
        trackId: Long = 0L,
        title: String = "",
        artist: String = "",
        album: String = "",
        artworkUrl: String? = null,
        isPlaying: Boolean = false,
        isLoading: Boolean = false,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
        volume: Float = 0.5f,
        targetDevice: String,
        targetType: String = if (targetDevice == WearConstants.TARGET_PHONE_LABEL) WearConstants.TARGET_TYPE_PHONE else WearConstants.TARGET_TYPE_DESKTOP,
        isConnected: Boolean = true
    ) : this(
        trackId = trackId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        isPlaying = isPlaying,
        isLoading = isLoading,
        positionMs = positionMs,
        durationMs = durationMs,
        volume = volume,
        volumeRevision = 0L,
        selectedTarget = TargetDeviceInfo(
            id = if (targetType == WearConstants.TARGET_TYPE_PHONE) WearConstants.TARGET_PHONE_ID else "desktop",
            name = targetDevice,
            type = targetType,
            isConnected = isConnected,
            isSelected = true
        ),
        availableTargets = emptyList(),
        connectionStatus = if (isConnected) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED,
        error = null,
        isTargetPickerVisible = false,
        timestamp = 0L
    )

    companion object {
        val INITIAL = WearPlaybackUiState()
    }
}

typealias PlaybackUiState = WearPlaybackUiState
