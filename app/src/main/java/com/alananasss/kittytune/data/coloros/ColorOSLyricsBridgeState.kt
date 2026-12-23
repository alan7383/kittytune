package com.alananasss.kittytune.data.coloros

import com.alananasss.kittytune.data.LyricsSync
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of the currently published ColorOS Live Lyrics Bridge state for the active track.
 */
data class ColorOSLyricsSnapshot(
    val trackId: Long? = null,
    val sessionGeneration: Long = 0L,
    val revision: Long = 0L,
    val payload: ColorOSLyricsSerializer.ColorOSLyricPayload? = null,
) {
    val hasTimedLyrics: Boolean get() = payload != null
    val hasTranslations: Boolean get() = payload?.hasTranslations == true
}

/**
 * Coordinates track identity, monotonic `sessionGeneration`, and debounced `lyricInfo` payloads
 * for [com.alananasss.kittytune.data.PlaybackService].
 *
 * `sessionGeneration` increments ONLY when the active track changes — never on artwork loads,
 * metadata hydration, translation arrival, duet voice refinement, or LyricsSync adjustments.
 */
class ColorOSLyricsBridgeState {

    private val lock = Any()
    private var currentTrack: Track? = null
    private var currentTrackId: Long? = null
    private var currentDurationMs: Long = 0L
    private var currentLines: List<LyricLine> = emptyList()
    private var currentSync: LyricsSync = LyricsSync.NONE
    private var sessionGeneration: Long = 0L
    private var revision: Long = 0L

    private val _snapshot = MutableStateFlow(ColorOSLyricsSnapshot())
    val snapshot: StateFlow<ColorOSLyricsSnapshot> = _snapshot.asStateFlow()

    val current: ColorOSLyricsSnapshot get() = _snapshot.value

    /**
     * Called when the active track changes or receives hydrated metadata (title/artist/album/duration).
     * Returns true if the published snapshot changed and MediaSession metadata should be refreshed.
     */
    fun onTrackUpdated(track: Track?, durationMs: Long? = null): Boolean = synchronized(lock) {
        if (track == null) {
            if (currentTrackId == null && _snapshot.value.payload == null) return false
            currentTrack = null
            currentTrackId = null
            currentDurationMs = 0L
            currentLines = emptyList()
            currentSync = LyricsSync.NONE
            revision++
            _snapshot.value = ColorOSLyricsSnapshot(
                trackId = null,
                sessionGeneration = sessionGeneration,
                revision = revision,
                payload = null,
            )
            return true
        }

        val resolvedDuration = durationMs?.takeIf { it > 0L } ?: track.actualDurationMs.coerceAtLeast(0L)
        if (track.id != currentTrackId) {
            currentTrack = track
            currentTrackId = track.id
            currentDurationMs = resolvedDuration
            currentLines = emptyList()
            currentSync = LyricsSync.NONE
            sessionGeneration++
            revision++
            _snapshot.value = ColorOSLyricsSnapshot(
                trackId = track.id,
                sessionGeneration = sessionGeneration,
                revision = revision,
                payload = null,
            )
            return true
        }

        // Same track: keep sessionGeneration stable, re-encode if identity/duration changed while lyrics exist.
        currentTrack = track
        if (resolvedDuration > 0L) {
            currentDurationMs = resolvedDuration
        }
        return rebuildLocked()
    }

    /**
     * Called when lyrics lines or [LyricsSync] change for the currently playing track.
     * Ignores stale updates belonging to a different track ID.
     * Returns true if the serialized payload changed and MediaSession metadata should be refreshed.
     */
    fun onLyricsUpdated(
        track: Track?,
        lines: List<LyricLine>,
        sync: LyricsSync,
        durationMs: Long? = null,
    ): Boolean = synchronized(lock) {
        if (track == null) return false
        val resolvedDuration = durationMs?.takeIf { it > 0L }
            ?: track.actualDurationMs.coerceAtLeast(0L)

        if (track.id != currentTrackId) {
            currentTrack = track
            currentTrackId = track.id
            currentDurationMs = resolvedDuration
            sessionGeneration++
        } else {
            currentTrack = track
            if (resolvedDuration > 0L) {
                currentDurationMs = resolvedDuration
            }
        }
        currentLines = lines
        currentSync = sync
        return rebuildLocked()
    }

    fun clear(): Boolean = onTrackUpdated(null)

    private fun rebuildLocked(): Boolean {
        val track = currentTrack ?: return false
        val newPayload = if (currentLines.isNotEmpty()) {
            ColorOSLyricsSerializer.encode(
                track = track,
                lines = currentLines,
                sync = currentSync,
                sessionGeneration = sessionGeneration,
                durationMsOverride = currentDurationMs.takeIf { it > 0L },
            )
        } else {
            null
        }
        val prev = _snapshot.value
        if (prev.trackId == track.id &&
            prev.sessionGeneration == sessionGeneration &&
            prev.payload?.json == newPayload?.json
        ) {
            return false
        }
        revision++
        _snapshot.value = ColorOSLyricsSnapshot(
            trackId = track.id,
            sessionGeneration = sessionGeneration,
            revision = revision,
            payload = newPayload,
        )
        return true
    }
}
