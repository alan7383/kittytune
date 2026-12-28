package com.alananasss.kittytune.data.network

import android.app.ActivityManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.utils.Config
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Reports listening to SoundCloud the way the official Android app does, so plays, minutes and
 * top artists land in the user's SoundCloud history, stats and year-end Wrapped.
 *
 * Mirrors the official app's analytics pipeline (com.soundcloud.android 2026.12.04-beta-384071):
 * TrackSessionAnalyticsDispatcher → EventLoggerAnalyticsProvider → BatchTrackingApi, backend
 * "boogaloo", schema v1.27.45, POST https://telemetry.soundcloud.com/v1/events.
 *
 * What the server needs to count a listen, and what the previous tracker got wrong:
 * - `action` is one of play_start, play, pause, checkpoint. (play_stop, play_resume and
 *   play_checkpoint do not exist: everything after the first event was unreadable.)
 * - The play_start event's client_event_id IS the play id, and play_start carries no play_id.
 *   Every later event carries that play_id and a fresh client_event_id. This is the join key
 *   between a start and its checkpoints and pauses, so the minutes listened hang on it.
 * - play_start is sent when audio actually starts, not when the track is queued.
 * - A checkpoint goes out every 30 s of playhead progress (first one at 30 s).
 * - The reason a play stops is `pause_reason`: pause, buffer_underrun, skip, track_finished,
 *   end_of_content, playback_error.
 * - Events are queued on disk and sent in batches of 50, so listening offline or with a flaky
 *   connection still counts once the network is back; 5xx and network errors are retried.
 *
 * Everything beyond the play itself is optional and set in the Telemetry settings page.
 */
object SoundCloudTelemetryTracker {
    private const val TAG = "SCTelemetryTracker"
    private const val KEY_PLAY = "play"
    private const val TELEMETRY_URL = "https://telemetry.soundcloud.com/v1/events"

    // Identity of the official build the schema was taken from. app_id, app_version (the
    // version code) and the User-Agent go together: they all come from the same APK.
    private const val BOOGALOO_VERSION = "v1.27.45"
    private const val APP_ID = 3152
    private const val APP_VERSION_CODE = "384071"
    private const val APP_VERSION_NAME = "2026.12.04-beta"

    private const val CHECKPOINT_INTERVAL_MS = 30_000L
    private const val BATCH_SIZE = 50
    private const val MAX_QUEUE = 5_000
    private const val FLUSH_DELAY_MS = 5_000L
    private const val MAX_BACKOFF_MS = 15 * 60_000L

    object StopReason {
        const val PAUSE = "pause"
        const val BUFFERING = "buffer_underrun"
        const val SKIP = "skip"
        const val TRACK_FINISHED = "track_finished"
        const val END_OF_QUEUE = "end_of_content"
        const val ERROR = "playback_error"
    }

    /** One line of the "what was sent" log shown in the Telemetry settings page. */
    data class LogEntry(
        val timestamp: Long,
        val action: String,
        val trackTitle: String,
        val artist: String,
        val positionMs: Long,
        val detail: String? = null
    )

    private data class StreamMeta(val preset: String?, val protocol: String?, val quality: String?)

    private class Session(
        val track: Track,
        val context: PlaybackContext?,
        val playId: String,
        val manual: Boolean,
        val positionInContext: Int?,
        val isPreview: Boolean,
    ) {
        var startSent = false
        var playing = false
        var lastPositionMs = 0L
        var lastCheckpointMs: Long? = null
    }

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val gson = Gson()
    private val lock = Any()

    private var appContext: Context? = null
    private var tokenManager: TokenManager? = null
    private var playerPrefs: PlayerPreferences? = null
    private var httpClient: OkHttpClient? = null

    private val sessionId: String = UUID.randomUUID().toString()
    @Volatile private var currentUserId: Long = 0L
    @Volatile private var queueId: String = UUID.randomUUID().toString()
    // When the player (not the user) last asked for the next track. Expires, so a stale flag
    // cannot mark a later tap as automatic.
    @Volatile private var autoAdvanceAt: Long = 0L
    private var session: Session? = null
    private val streamMeta = ConcurrentHashMap<Long, StreamMeta>()
    // Where each track's audio actually came from: "soundcloud", "local" (download), "youtube"…
    private val streamSource = ConcurrentHashMap<Long, String>()

    private val _privateSession = MutableStateFlow(false)
    /** Like a private session: nothing is reported until it is turned off or the app restarts. */
    val privateSession: StateFlow<Boolean> = _privateSession.asStateFlow()

    // Disk-backed outgoing queue: one JSON event per line.
    @Volatile private var journal: TelemetryJournal? = null
    private val flushMutex = kotlinx.coroutines.sync.Mutex()
    private var flushJob: Job? = null
    private var backoffMs = 0L

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()
    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()
    private val _sentCount = MutableStateFlow(0L)
    /** Events SoundCloud accepted since install. */
    val sentCount: StateFlow<Long> = _sentCount.asStateFlow()
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        tokenManager = TokenManager(app)
        playerPrefs = PlayerPreferences(app)
        httpClient = ProxyManager.configureOkHttpClient(
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS),
            app
        ).build()
        playerPrefs?.getCachedUserId()?.takeIf { it > 0L }?.let { currentUserId = it }
        _sentCount.value = app.getSharedPreferences("sc_telemetry_stats", Context.MODE_PRIVATE)
            .getLong("sent", 0L)
        val restored = TelemetryJournal(
            scope, File(app.filesDir, "sc_telemetry_queue.jsonl"), MAX_QUEUE,
            changed = { _pendingCount.value = it },
            failed = { Log.w(TAG, "Could not update telemetry queue", it) },
        )
        journal = restored
        scope.launch {
            if (restored.batch(1).isNotEmpty()) flushSoon(FLUSH_DELAY_MS)
        }
    }

    private fun prefs(): PlayerPreferences? = playerPrefs

    private fun isEnabled(): Boolean = !_privateSession.value && prefs()?.getSoundCloudHistorySyncEnabled() ?: false

    fun setPrivateSession(enabled: Boolean) {
        _privateSession.value = enabled
        if (enabled) synchronized(lock) { session = null }
    }

    /** The service the resolver got this track's audio from. */
    fun onStreamSource(trackId: Long, source: String?) {
        if (source.isNullOrBlank()) return
        streamSource[trackId] = source
        if (streamSource.size > 64) streamSource.keys.take(streamSource.size - 64).forEach { streamSource.remove(it) }
    }

    fun updateCurrentUserId(userId: Long) {
        if (userId > 0L) currentUserId = userId
    }

    fun onQueueReset() {
        queueId = UUID.randomUUID().toString()
    }

    /** Whether the next track change comes from the user (next button, tap) or the player (track ended). */
    fun setNextTrigger(manual: Boolean) {
        autoAdvanceAt = if (manual) 0L else System.currentTimeMillis()
    }

    /** The transcoding the resolver picked, reported in the play events like the official app does. */
    fun onStreamResolved(trackId: Long, preset: String?, protocol: String?, quality: String?) {
        streamMeta[trackId] = StreamMeta(preset, protocol, quality)
        if (streamMeta.size > 64) streamMeta.keys.take(streamMeta.size - 64).forEach { streamMeta.remove(it) }
    }

    /**
     * A new track is now the current one. Nothing is sent yet: play_start goes out when audio
     * actually starts ([onPlaying]). A track still playing is stopped first.
     */
    fun onTrackStarted(
        track: Track,
        context: PlaybackContext?,
        isManual: Boolean = true,
        startPositionMs: Long = 0L,
        positionInContext: Int? = null,
        isPreview: Boolean = false,
    ) {
        val manual = isManual && System.currentTimeMillis() - autoAdvanceAt > 20_000L
        autoAdvanceAt = 0L
        synchronized(lock) {
            val previous = session
            if (previous != null && previous.track.id == track.id) {
                // Same track again (repeat one, replay): the official app keeps the play id
                // for as long as the item does not change.
                previous.lastPositionMs = startPositionMs
                previous.lastCheckpointMs = null
                return
            }
            if (previous != null && previous.playing) {
                emit(previous, "pause", previous.lastPositionMs, if (manual) StopReason.SKIP else StopReason.TRACK_FINISHED)
                previous.playing = false
            }
            session = null
            if (!isEnabled() || !isTrackable(track)) return
            if (isPreview && !prefs()!!.getScTelemetryPreviewsEnabled()) return
            session = Session(track, context, UUID.randomUUID().toString(), manual, positionInContext, isPreview).also {
                it.lastPositionMs = startPositionMs
            }
        }
        if (isEnabled() && prefs()?.getScTelemetryContextsEnabled() == true) {
            syncContextRecentlyPlayed(context)
        }
    }

    /**
     * The track of the last run is back in the player, not playing yet. It goes on under the play id it had, as in the
     * official app, which keeps that id until another track plays: without this, pressing play reported nothing at all.
     */
    fun onTrackRestored(track: Track, context: PlaybackContext?, positionMs: Long, positionInContext: Int? = null) {
        synchronized(lock) {
            if (session != null || !isEnabled() || !isTrackable(track)) return
            val playId = restoredPlayId(stats()?.getString(KEY_PLAY, null), track.id)
            session = Session(track, context, playId ?: UUID.randomUUID().toString(), true, positionInContext, false).also {
                it.startSent = playId != null
                it.lastPositionMs = positionMs
                // What was played before the app closed has been counted.
                it.lastCheckpointMs = positionMs.takeIf { playId != null && positionMs >= CHECKPOINT_INTERVAL_MS }
            }
        }
    }

    private fun stats() = appContext?.getSharedPreferences("sc_telemetry_stats", Context.MODE_PRIVATE)

    /** Audio is coming out: play_start the first time for this track, play after a pause. */
    fun onPlaying(positionMs: Long) {
        synchronized(lock) {
            val s = session ?: return
            if (s.playing) return
            s.playing = true
            autoAdvanceAt = 0L
            s.lastPositionMs = positionMs.coerceAtLeast(0L)
            if (!s.startSent) {
                if (!sourceAllowed(s)) {
                    session = null
                    return
                }
                s.startSent = true
                stats()?.edit()?.putString(KEY_PLAY, "${s.track.id}:${s.playId}")?.apply()
                emit(s, "play_start", s.lastPositionMs)
            } else {
                emit(s, "play", s.lastPositionMs)
            }
        }
    }

    /** Playback stopped for [reason] (one of [StopReason]). */
    fun onPaused(positionMs: Long, reason: String = StopReason.PAUSE) {
        synchronized(lock) {
            val s = session ?: return
            if (!s.playing) return
            s.playing = false
            s.lastPositionMs = positionMs.coerceAtLeast(0L)
            emit(s, "pause", s.lastPositionMs, reason)
        }
        flushSoon(0L)
    }

    /** Called from the playback ticker while audio plays. Sends a checkpoint every 30 s of playhead. */
    fun onProgressUpdate(currentPositionMs: Long) {
        synchronized(lock) {
            val s = session ?: return
            if (!s.playing) {
                // A crossfade or a gapless hand-over can start the next track without the
                // player ever leaving the playing state.
                if (!s.startSent) onPlaying(currentPositionMs)
                return
            }
            val pos = currentPositionMs.coerceAtLeast(0L)
            val last = s.lastCheckpointMs
            if (last != null && pos + 1_000L < last) {
                // Went back (seek, replay): count from here instead of waiting to pass the old mark.
                s.lastCheckpointMs = (pos - CHECKPOINT_INTERVAL_MS).coerceAtLeast(0L).takeIf { pos >= CHECKPOINT_INTERVAL_MS }
            }
            val threshold = (s.lastCheckpointMs ?: 0L) + CHECKPOINT_INTERVAL_MS
            s.lastPositionMs = pos
            if (pos >= threshold) {
                s.lastCheckpointMs = pos
                emit(s, "checkpoint", pos)
            }
        }
    }

    fun onTrackSeeked(newPositionMs: Long) {
        synchronized(lock) { session?.lastPositionMs = newPositionMs.coerceAtLeast(0L) }
    }

    // Older call sites.
    fun onTrackResumed(currentPositionMs: Long) = onPlaying(currentPositionMs)
    fun onTrackPaused(currentPositionMs: Long) = onPaused(currentPositionMs, StopReason.PAUSE)

    /** The track played to its end. [hasNext] tells a finished track from the end of the queue. */
    fun onTrackCompleted(hasNext: Boolean = true) {
        synchronized(lock) {
            val s = session ?: return
            if (!s.playing) return
            val end = (s.track.fullDuration ?: s.track.durationMs ?: s.lastPositionMs).coerceAtLeast(s.lastPositionMs)
            s.playing = false
            s.lastPositionMs = end
            emit(s, "pause", end, if (hasNext) StopReason.TRACK_FINISHED else StopReason.END_OF_QUEUE)
        }
        autoAdvanceAt = System.currentTimeMillis()
        flushSoon(0L)
    }

    fun onPlaybackError(positionMs: Long) = onPaused(positionMs, StopReason.ERROR)

    fun onTrackStopped(currentPositionMs: Long, reason: String = StopReason.SKIP) {
        onPaused(currentPositionMs, reason)
        synchronized(lock) { session = null }
    }

    private fun isLocalPlayback(s: Session): Boolean =
        streamSource[s.track.id] == "local" || s.context?.navigationId == "downloads"

    /** Downloads and SoundCloud tracks played from another service can be left out. */
    private fun sourceAllowed(s: Session): Boolean {
        val p = prefs()!!
        if (isLocalPlayback(s)) return p.getScTelemetryDownloadsEnabled()
        val source = streamSource[s.track.id]
        val alternative = source != null && source != "soundcloud" && source != "cache"
        return !alternative || p.getScTelemetryAltSourcesEnabled()
    }

    private fun isTrackable(track: Track): Boolean {
        if (track.source != null && track.source != "soundcloud") return false
        // Guests follow the same switch as everyone; their plays simply go out without an account.
        return track.id > 0L
    }

    // ---------------------------------------------------------------- event building

    private fun emit(s: Session, action: String, positionMs: Long, pauseReason: String? = null) {
        val ctx = appContext ?: return
        if (!isEnabled()) return
        val p = prefs() ?: return
        val withSource = p.getScTelemetrySourceEnabled()
        val withDevice = p.getScTelemetryDeviceEnabled()
        val guest = tokenManager?.isGuestMode() ?: true
        val userId = if (currentUserId > 0L) currentUserId else p.getCachedUserId()
        val track = s.track
        val meta = streamMeta[track.id]
        val now = System.currentTimeMillis()

        val payload = LinkedHashMap<String, Any>()
        payload["client_id"] = APP_ID
        payload["session_id"] = sessionId
        payload["anonymous_id"] = Config.getOrCreateSoundCloudDeviceId(ctx)
        payload["ts"] = now
        payload["connection_type"] = if (withDevice) connectionType(ctx) else "unknown"
        payload["app_version"] = APP_VERSION_CODE
        if (!guest && userId > 0L && p.getScTelemetryLinkAccountEnabled()) payload["user"] = "soundcloud:users:$userId"

        payload["action"] = action
        payload["page_name"] = if (withSource) pageName(s.context) else "tracks:main"
        payload["playhead_position"] = positionMs.coerceAtLeast(0L)
        payload["track_length"] = (track.fullDuration ?: track.durationMs ?: 0L).coerceAtLeast(0L)
        payload["track"] = "soundcloud:tracks:${track.id}"
        payload["track_owner"] = "soundcloud:users:${track.user?.id ?: 0L}"
        // play_start: the play id itself. Later events: their own id, with play_id to join them.
        payload["client_event_id"] = if (action == "play_start") s.playId else UUID.randomUUID().toString()
        payload["local_storage_playback"] = isLocalPlayback(s)
        payload["consumer_subs_plan"] = "none"
        payload["trigger"] = if (s.manual) "manual" else "auto"
        payload["player_type"] = "ExoPlayer"
        track.monetizationModel?.takeIf { it.isNotBlank() }?.let { payload["monetization_model"] = it }
        track.policy?.takeIf { it.isNotBlank() }?.let { payload["policy"] = it }
        if (pauseReason != null) payload["pause_reason"] = pauseReason
        if (action == "play_start" || action == "play") {
            payload["audio_port"] = if (withDevice) audioPort(ctx) else "TYPE_BUILTIN_SPEAKER"
        }
        if (action != "play_start") payload["play_id"] = s.playId
        meta?.protocol?.let { payload["protocol"] = it }
        payload["app_state"] = appState(ctx)
        meta?.preset?.let { payload["preset"] = it }
        meta?.quality?.let { payload["quality"] = it }
        payload["queue_id"] = queueId

        if (withSource) {
            val contextUrn = contextUrn(s.context, userId)
            if (contextUrn != null) {
                payload["queue_source_id"] = contextUrn
                payload["page_urn"] = contextUrn
            }
            contentSource(s.context)?.let { payload["source"] = it }
            val nav = s.context?.navigationId
            if (contextUrn != null && (contextUrn.startsWith("soundcloud:system-playlists:") ||
                    nav?.startsWith("station") == true)) {
                payload["source_urn"] = contextUrn
            }
            if (contextUrn != null && contextUrn.startsWith("soundcloud:playlists:") && s.positionInContext != null) {
                payload["playlist_position"] = s.positionInContext
                payload["in_playlist"] = contextUrn
            }
        }

        val event = linkedMapOf(
            "event" to "audio",
            "version" to BOOGALOO_VERSION,
            "event-id" to UUID.randomUUID().toString(),
            "payload" to payload
        )
        enqueue(gson.toJson(event))
        appendLog(
            LogEntry(
                timestamp = now,
                action = action,
                trackTitle = track.title ?: "",
                artist = track.user?.username ?: "",
                positionMs = positionMs,
                detail = pauseReason
            )
        )
    }

    private fun appendLog(entry: LogEntry) {
        _log.value = (listOf(entry) + _log.value).take(100)
    }

    private fun pageName(context: PlaybackContext?): String {
        val nav = context?.navigationId ?: return "tracks:main"
        return when {
            nav.startsWith("search") -> "search:everything"
            nav == "likes" -> "collection:likes"
            nav == "history" -> "collection:history"
            nav == "downloads" -> "collection:downloads"
            nav.startsWith("station") -> "playlists:main"
            nav.startsWith("system_playlist:") -> "playlists:main"
            nav.startsWith("profile:") -> "users:main"
            nav == "stream" -> "stream:main"
            nav == "discovery" || nav == "home" || nav == "charts" -> "discovery:main"
            nav.toLongOrNull() != null || nav.startsWith("playlist_detail:") -> "playlists:main"
            else -> "tracks:main"
        }
    }

    private fun contentSource(context: PlaybackContext?): String? {
        val nav = context?.navigationId ?: return null
        return when {
            nav == "stream" -> "stream"
            nav == "history" -> "history"
            nav.startsWith("station") -> "stations"
            nav == "home" || nav == "discovery" -> "home"
            nav.startsWith("system_playlist:") -> "personal-recommended"
            else -> null
        }
    }

    private fun contextUrn(context: PlaybackContext?, userId: Long): String? {
        val nav = context?.navigationId ?: return null
        return when {
            nav == "likes" -> if (userId > 0L) "soundcloud:liked-tracks:$userId" else null
            nav.startsWith("station_artist:") ->
                nav.removePrefix("station_artist:").toLongOrNull()?.let { "soundcloud:system-playlists:artist-stations:$it" }
            nav.startsWith("station:") ->
                nav.removePrefix("station:").toLongOrNull()?.let { "soundcloud:system-playlists:track-stations:$it" }
            nav.startsWith("system_playlist:") -> {
                val raw = nav.removePrefix("system_playlist:")
                when {
                    raw.startsWith("soundcloud:") -> raw
                    raw.isNotBlank() -> "soundcloud:system-playlists:$raw"
                    else -> null
                }
            }
            nav.startsWith("profile:") -> nav.removePrefix("profile:").toLongOrNull()?.let { "soundcloud:users:$it" }
            nav.startsWith("playlist_detail:") ->
                nav.removePrefix("playlist_detail:").toLongOrNull()?.takeIf { it > 0L }?.let { "soundcloud:playlists:$it" }
            else -> nav.toLongOrNull()?.takeIf { it > 0L }?.let { "soundcloud:playlists:$it" }
        }
    }

    private fun connectionType(context: Context): String = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "wifi"
            else -> "unknown"
        }
    } catch (_: Exception) {
        "unknown"
    }

    /** Same format as the official AudioPortTracker: every output sink, joined with '|'. */
    private fun audioPort(context: Context): String = try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink }
            .mapNotNull { deviceTypeName(it.type) }
            .distinct()
            .joinToString("|")
            .ifEmpty { "TYPE_BUILTIN_SPEAKER" }
    } catch (_: Exception) {
        "TYPE_BUILTIN_SPEAKER"
    }

    private fun deviceTypeName(type: Int): String? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "TYPE_BUILTIN_EARPIECE"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "TYPE_BUILTIN_SPEAKER"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "TYPE_WIRED_HEADSET"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "TYPE_WIRED_HEADPHONES"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "TYPE_LINE_ANALOG"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "TYPE_LINE_DIGITAL"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "TYPE_BLUETOOTH_SCO"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "TYPE_BLUETOOTH_A2DP"
        AudioDeviceInfo.TYPE_HDMI -> "TYPE_HDMI"
        AudioDeviceInfo.TYPE_HDMI_ARC -> "TYPE_HDMI_ARC"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "TYPE_USB_DEVICE"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "TYPE_USB_ACCESSORY"
        AudioDeviceInfo.TYPE_DOCK -> "TYPE_DOCK"
        AudioDeviceInfo.TYPE_TELEPHONY -> "TYPE_TELEPHONY"
        AudioDeviceInfo.TYPE_AUX_LINE -> "TYPE_AUX_LINE"
        AudioDeviceInfo.TYPE_UNKNOWN -> "TYPE_UNKNOWN"
        else -> null
    }

    private fun appState(context: Context): String = try {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        if (info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) "foreground" else "background"
    } catch (_: Exception) {
        "foreground"
    }

    /**
     * Tells SoundCloud that the signed-in user shared [entityUrn] under [sharingId], so the link
     * names them when it is opened (`sharer-id/identify-sharer`). This is the official app's
     * `share` click (UIEvent.fromSocialShare: click_category engagement, click_attributes
     * sharing_id), sent straight away rather than queued: the user just asked for their name on
     * the link they are about to send. It goes out whatever the listening-history settings say,
     * because it only happens when the user turns on "show it's me" for this one link.
     */
    suspend fun reportShare(context: Context, entityUrn: String, sharingId: String, clickTarget: String = "clipboard"): Boolean {
        val app = context.applicationContext
        val tm = tokenManager ?: TokenManager(app)
        if (tm.isGuestMode()) return false
        val token = (runCatching { SessionManager.harvestStoredSession(app) }.getOrNull() ?: tm.getAccessToken())
            ?.takeIf { it.isNotBlank() && it != "null" } ?: return false
        val userId = currentUserId.takeIf { it > 0L } ?: PlayerPreferences(app).getCachedUserId()
        if (userId <= 0L) return false
        val now = System.currentTimeMillis()
        val payload = linkedMapOf<String, Any>(
            "client_id" to APP_ID,
            "session_id" to sessionId,
            "anonymous_id" to Config.getOrCreateSoundCloudDeviceId(app),
            "ts" to now,
            "connection_type" to connectionType(app),
            "app_version" to APP_VERSION_CODE,
            "user" to "soundcloud:users:$userId",
            "click_category" to "engagement",
            "page_name" to when {
                entityUrn.startsWith("soundcloud:playlists:") -> "playlists:main"
                entityUrn.startsWith("soundcloud:users:") -> "users:main"
                else -> "tracks:main"
            },
            "click_object" to entityUrn,
            "click_name" to "share",
            "click_target" to clickTarget,
            "click_attributes" to linkedMapOf("overflow_menu" to true, "sharing_id" to sharingId),
        )
        val event = linkedMapOf(
            "event" to "click",
            "version" to BOOGALOO_VERSION,
            "event-id" to UUID.randomUUID().toString(),
            "payload" to payload,
        )
        val sentAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(now))
        val body = com.google.gson.JsonObject().apply {
            add("events", com.google.gson.JsonArray().apply { add(gson.toJsonTree(event)) })
            addProperty("sent_at", sentAt)
        }.toString()
        val request = Request.Builder()
            .url(TELEMETRY_URL)
            .header("User-Agent", userAgent())
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Authorization", "OAuth $token")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val client = httpClient ?: ProxyManager.getOkHttpClient(app)
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching { client.newCall(request).execute().use { it.isSuccessful } }
                .getOrElse {
                    Log.w(TAG, "Share report failed", it)
                    false
                }
        }
    }

    private fun userAgent(): String {
        val withDevice = prefs()?.getScTelemetryDeviceEnabled() == true
        val release = (Build.VERSION.RELEASE ?: "14").split(".").take(3)
            .map { part -> part.filter { it.isDigit() }.ifEmpty { "0" } }
            .let { it + List(3 - it.size) { "0" } }
            .joinToString(".")
        val device = if (withDevice) {
            val manufacturer = Build.MANUFACTURER.orEmpty()
            val model = Build.MODEL.orEmpty()
            when {
                model.isBlank() -> manufacturer.ifBlank { "unknown device" }
                manufacturer.isBlank() || model.startsWith(manufacturer, ignoreCase = true) -> model
                else -> "$manufacturer $model"
            }.replace(Regex("[^\\x00-\\x7F]"), "")
        } else {
            "Google Pixel 8"
        }
        return "SoundCloud/$APP_VERSION_NAME (Android $release; $device)"
    }

    // ---------------------------------------------------------------- queue and delivery

    private fun enqueue(json: String) {
        journal?.enqueue(json)
        flushSoon(FLUSH_DELAY_MS)
    }

    private fun flushSoon(delayMs: Long) {
        if (backoffMs > 0L && delayMs < backoffMs) return
        scheduleFlush(delayMs)
    }

    private fun scheduleFlush(delayMs: Long) {
        synchronized(lock) {
            flushJob?.cancel()
            flushJob = scope.launch {
                if (delayMs > 0L) delay(delayMs)
                flushMutex.withLock { flush() }
            }
        }
    }

    /** Sends everything queued now, ignoring any back-off. */
    fun flushNow() {
        backoffMs = 0L
        scheduleFlush(0L)
    }

    /** Drops the events not sent yet. */
    fun clearPending() {
        journal?.clear()
    }

    private suspend fun flush() {
        val storage = journal ?: return
        val ctx = appContext ?: return
        val client = httpClient ?: return
        while (true) {
            val batch = storage.batch(BATCH_SIZE)
            if (batch.isEmpty()) {
                backoffMs = 0L
                return
            }
            if (prefs()?.getScTelemetryWifiOnly() == true && connectionType(ctx) != "wifi") {
                // Waits for Wi-Fi without counting it as a failure.
                scheduleFlush(60_000L)
                return
            }
            val tm = tokenManager ?: TokenManager(ctx)
            val token = if (!tm.isGuestMode() && prefs()?.getScTelemetryLinkAccountEnabled() != false) {
                runCatching { SessionManager.harvestStoredSession(ctx) }.getOrNull() ?: tm.getAccessToken()
            } else null

            val sentAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date())
            val events = com.google.gson.JsonArray()
            batch.forEach { line -> runCatching { JsonParser.parseString(line.json) }.getOrNull()?.let(events::add) }
            val body = com.google.gson.JsonObject().apply {
                add("events", events)
                addProperty("sent_at", sentAt)
            }.toString()

            val request = Request.Builder()
                .url(TELEMETRY_URL)
                .header("User-Agent", userAgent())
                .header("Content-Type", "application/json; charset=utf-8")
                .apply { if (!token.isNullOrEmpty() && token != "null") header("Authorization", "OAuth $token") }
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val code = try {
                client.newCall(request).execute().use { response ->
                    if (response.code !in 200..299) {
                        Log.w(TAG, "Telemetry batch returned ${response.code}: ${response.body.string().take(300)}")
                    }
                    response.code
                }
            } catch (e: IOException) {
                Log.w(TAG, "Telemetry batch failed, will retry", e)
                -1
            }

            if (code in 200..499 && code != 401 && code != 408 && code != 429) {
                // As in the official BatchTrackingApi, a client error is final so a rejected
                // event cannot block the queue. Unlike it, an expired token (401), a timeout and
                // rate limiting are retried: those listens are still good once they get through.
                storage.acknowledge(batch)
                if (code in 200..299) {
                    _sentCount.value += batch.size
                    ctx.getSharedPreferences("sc_telemetry_stats", Context.MODE_PRIVATE)
                        .edit().putLong("sent", _sentCount.value).apply()
                    _lastError.value = null
                } else {
                    _lastError.value = "HTTP $code"
                }
                backoffMs = 0L
            } else {
                _lastError.value = if (code == -1) "network" else "HTTP $code"
                backoffMs = if (backoffMs == 0L) 30_000L else (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                scheduleFlush(backoffMs)
                return
            }
        }
    }

    // ---------------------------------------------------------------- recently played contexts

    /** Syncs the container (playlist, station, profile, likes) to /recently-played/contexts/v2. */
    private fun syncContextRecentlyPlayed(context: PlaybackContext?) {
        val ctx = appContext ?: return
        val tm = tokenManager ?: TokenManager(ctx)
        if (tm.isGuestMode()) return
        val userId = if (currentUserId > 0L) currentUserId else (prefs()?.getCachedUserId() ?: 0L)
        val urn = contextUrn(context, userId) ?: return
        scope.launch {
            try {
                val api = RetrofitClient.create(ctx)
                val entry = ApiRecentlyPlayed(playedAt = System.currentTimeMillis(), urn = urn)
                val response = api.pushRecentlyPlayed(ApiCollection(collection = listOf(entry)))
                if (!response.isSuccessful) Log.w(TAG, "Recently played context sync returned ${response.code()}")
            } catch (e: Exception) {
                Log.w(TAG, "Recently played context sync failed for $urn", e)
            }
        }
    }
}

/** The play id kept in [saved] ("track:play"), when it is [trackId]'s. */
internal fun restoredPlayId(saved: String?, trackId: Long): String? =
    saved?.takeIf { it.substringBefore(':') == trackId.toString() }?.substringAfter(':', "")?.takeIf { it.isNotBlank() }
