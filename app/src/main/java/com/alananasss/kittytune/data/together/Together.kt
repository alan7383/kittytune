package com.alananasss.kittytune.data.together

import android.content.Context
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the shared playlist needs from the player, and what it asks of it. Implemented by the player's view model. */
interface TogetherPlayer {
    fun sharedCurrent(): SharedTrack?
    fun sharedPositionMs(): Long
    fun sharedIsPlaying(): Boolean
    fun sharedPlaybackForSync(): TogetherSyncPlayback? = null
    fun sharedUpcoming(): List<SharedTrack>
    fun sharedAutomix(): Boolean

    /** Play [track] at [positionMs] with [upcoming] after it, or follow along if it is already playing. */
    fun followHost(track: SharedTrack, positionMs: Long, isPlaying: Boolean, upcoming: List<SharedTrack>?, automix: Boolean)

    /** The host's side of a member's request. */
    fun hostControl(action: String, positionMs: Long)

    /** The host's side of "play this next": after the song playing, after earlier requests. */
    fun hostPlayNext(track: SharedTrack)
    fun hostPlayNext(tracks: List<SharedTrack>) = tracks.forEach(::hostPlayNext)

    /** The host plays [tracks] from [index], for starting the playlist or a suggestion. */
    fun hostPlay(tracks: List<SharedTrack>, index: Int)
}

/**
 * Shared playlists, "listen together" kept as a playlist rather than a room (issue #66, ported from desktop).
 *
 * A shared playlist has a code; whoever has it can open the playlist, see who is listening, and listen along. One
 * listener is the host, the first to press play while nobody hosts, and everyone else plays what the host plays,
 * at the same moment. Anyone can pause, seek, skip or put a track next; the host applies it and everyone follows.
 * Anyone can suggest a track for the playlist; the host accepts it, listens to it, or turns it down. Only the host
 * switches automix. Volume and effects stay each listener's own.
 *
 * Every saved shared playlist is followed while the app runs, so its card shows who is listening even when this
 * listener is not, and joining starts in step at once.
 */
object Together {

    /** A shared playlist this listener has, with its tracks as last seen, so it survives nobody being online. */
    data class Saved(val code: String, val name: String, val createdAt: Long, val tracks: List<SharedTrack> = emptyList())

    data class Member(
        val id: String,
        val name: String,
        val isListening: Boolean,
        val lastSeen: Long,
        val avatarUrl: String? = null,
    )

    data class Suggestion(val track: SharedTrack, val byName: String, val from: String, val forQueue: Boolean = false)

    /** Everything known about one shared playlist. */
    data class Room(
        val code: String,
        val name: String,
        val members: Map<String, Member> = emptyMap(),
        val hostId: String? = null,
        val hostSeenAt: Long = 0L,
        /** When the current host claimed: the latest claim wins, so two people starting at once agree on one. */
        val hostClaimedAt: Long = 0L,
        val playlist: List<SharedTrack> = emptyList(),
        val upcoming: List<SharedTrack> = emptyList(),
        val nowPlaying: SharedTrack? = null,
        val isPlaying: Boolean = false,
        val automix: Boolean = false,
        val suggestions: List<Suggestion> = emptyList(),
        val queueVersion: Int = 0,
        val hostLocked: Boolean = false,
        val positionMs: Long = 0L,
        val stateReceivedAt: Long = 0L,
        val lastStateSentAt: Long = 0L,
        internal val syncStateHostId: String? = null,
        internal val syncTravelMs: Long = 0L,
    ) {
        val listeners: List<Member> get() = members.values.filter { it.isListening && System.currentTimeMillis() - it.lastSeen < PRESENCE_TIMEOUT_MS }
        val hasLiveHost: Boolean get() = hostId != null && System.currentTimeMillis() - hostSeenAt < HOST_TIMEOUT_MS
        val hostDisplayName: String?
            get() = hostId?.let { id ->
                if (id == memberId) myName else members[id]?.name
            }?.takeIf { it.isNotBlank() }

        fun currentPositionMs(now: Long = System.currentTimeMillis()): Long {
            val dur = nowPlaying?.durationMs?.takeIf { it > 0L }
            val raw = if (isPlaying && stateReceivedAt > 0L) {
                positionMs + (now - stateReceivedAt).coerceAtLeast(0L)
            } else {
                positionMs
            }
            return if (dur != null) raw.coerceIn(0L, dur) else raw.coerceAtLeast(0L)
        }
    }

    private const val PREFS = "together_prefs"
    private const val KEY_SAVED = "together_saved"
    private const val KEY_MEMBER_ID = "together_member_id"
    private const val KEY_NAME = "together_name"
    private const val KEY_LIVE_CODE = "together_live_code"
    private const val KEY_HOST_LOCKED = "together_host_locked"
    private const val PRESENCE_TIMEOUT_MS = 25_000L
    private const val HOST_TIMEOUT_MS = 20_000L
    private const val HELLO_EVERY_MS = 8_000L
    private const val STATE_EVERY_MS = 4_000L
    private const val SETTLE_BEFORE_STATE_MS = 150L
    private const val STALE_SNAPSHOT_MS = 60_000L
    private const val FAST_SYNC_RETRY_MS = 400L

    /** What the quickest trip is taken to cost, as the floor itself holds only the clocks' difference. */
    private const val TYPICAL_TRIP_MS = 120L

    /** The longest a message in flight is allowed to add to the host's position. */
    private const val MAX_FLIGHT_MS = 3_000L
    private const val MAX_SHARED_UPCOMING = 30
    private const val PLAY_NEXT_BATCH_SIZE = 48

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var appContext: Context? = null

    private fun prefs(): android.content.SharedPreferences? =
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Lazy so the context is in (Together.init) before the id is read or minted; it must survive restarts.
    val memberId: String by lazy {
        synchronized(this) {
            prefs()?.getString(KEY_MEMBER_ID, null) ?: java.util.UUID.randomUUID().toString().also {
                prefs()?.edit()?.putString(KEY_MEMBER_ID, it)?.apply()
            }
        } ?: java.util.UUID.randomUUID().toString()
    }

    var myName: String
        get() = displayName("Listener")
        set(value) = prefs()?.edit()?.putString(KEY_NAME, value.trim())?.apply() ?: Unit

    /** Filled in by the app with the signed-in account's name. */
    @Volatile
    var defaultName: String? = null

    fun displayName(fallback: String): String =
        prefs()?.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
            ?: defaultName?.takeIf { it.isNotBlank() }
            ?: fallback

    private val _myAvatarUrlFlow = MutableStateFlow<String?>(null)
    val myAvatarUrlFlow: StateFlow<String?> = _myAvatarUrlFlow.asStateFlow()

    @Volatile
    private var _soundCloudAvatarUrl: String? = null
    var soundCloudAvatarUrl: String?
        get() = _soundCloudAvatarUrl
        set(value) {
            _soundCloudAvatarUrl = value
            _myAvatarUrlFlow.value = computeMyAvatarUrl()
        }

    @Volatile
    private var _discordAvatarUrl: String? = null
    var discordAvatarUrl: String?
        get() = _discordAvatarUrl
        set(value) {
            _discordAvatarUrl = value
            _myAvatarUrlFlow.value = computeMyAvatarUrl()
        }

    val myAvatarUrl: String?
        get() = computeMyAvatarUrl()

    private fun computeMyAvatarUrl(): String? {
        val sc = _soundCloudAvatarUrl?.trim()
        if (!sc.isNullOrBlank() && sc.startsWith("https://") && !sc.contains("default_avatar", ignoreCase = true)) {
            return sc.replace("-large", "-t200x200")
        }
        val dc = _discordAvatarUrl?.trim()
        if (!dc.isNullOrBlank() && dc.startsWith("https://") && !dc.contains("default_avatar", ignoreCase = true)) {
            return dc
        }
        return null
    }

    private fun sanitizeAvatarUrl(url: String?): String? =
        url?.trim()?.takeIf { it.isNotBlank() && it.startsWith("https://") && !it.contains("default_avatar", ignoreCase = true) }

    @Volatile
    private var lastDiscordTokenFetchedForAvatar: String? = null

    private val relay by lazy { TogetherRelay("kt-" + memberId.take(12) + "-" + System.nanoTime().toString(36).takeLast(4)) }

    // Loaded on the IO scope in start(): the saved playlists are prefs + Gson, and this object is
    // first touched from the UI thread at startup, where parsing them janked the app's first frames.
    private val _saved = MutableStateFlow<List<Saved>>(emptyList())
    val saved: StateFlow<List<Saved>> = _saved.asStateFlow()

    private val _rooms = MutableStateFlow<Map<String, Room>>(emptyMap())
    val rooms: StateFlow<Map<String, Room>> = _rooms.asStateFlow()

    /** The playlist this listener is listening along in, if any. */
    private val _active = MutableStateFlow<String?>(null)
    private val _reactions = MutableSharedFlow<TogetherReactionEvent>(
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    internal val reactions = _reactions.asSharedFlow()
    private val reactionLimiter = TogetherReactionLimiter()
    val active: StateFlow<String?> = _active.asStateFlow()

    /** When true, remote listeners can listen along and suggest tracks, but cannot pause, skip, or take over host. */
    private val _isHostLocked = MutableStateFlow(false)
    val isHostLocked: StateFlow<Boolean> = _isHostLocked.asStateFlow()

    @Volatile
    private var fallbackLiveCode: String? = null

    val personalLiveCode: String
        get() = synchronized(this) {
            prefs()?.getString(KEY_LIVE_CODE, null)?.takeIf { it.length == TogetherWire.CODE_LENGTH }
                ?: fallbackLiveCode
                ?: TogetherWire.newCode().also { minted ->
                    fallbackLiveCode = minted
                    prefs()?.edit()?.putString(KEY_LIVE_CODE, minted)?.apply()
                }
        }

    val isConnected: StateFlow<Boolean> get() = relay.isConnected

    private var player: TogetherPlayer? = null
    private var started = false
    private var savedLoaded = false
    private var tickJob: Job? = null

    // queueVersion, lastSentQueueVersion and lastUpcomingIds are touched from the tick job, the
    // relay's incoming-collect and publishStateSoon coroutines — three threads on the IO pool.
    // The unguarded read-modify-write in publishQueue could interleave: two publishes could ship
    // the same version for different queues, and a follower comparing them would miss a queue
    // change (the audit's "queueVersion Together non synchronisé").
    private val queueStateLock = Any()
    private var lastSentQueueVersion = -1
    private var queueVersion = 0
    private var lastUpcomingIds: List<Long> = emptyList()

    fun isHostOf(code: String): Boolean = _rooms.value[code]?.hostId == memberId

    // Called from the UI thread, where the local playback engine can be sampled directly.
    internal fun listenerSyncStatus(code: String): TogetherSyncStatus? {
        if (_active.value != code) return null
        val room = _rooms.value[code]
        if (room?.hostId == memberId) return null
        if (!isConnected.value) return TogetherSyncStatus.CONNECTING
        return room?.syncStatus(System.currentTimeMillis(), freshnessMs = 3 * STATE_EVERY_MS) {
            player?.sharedPlaybackForSync()
        } ?: TogetherSyncStatus.WAITING_FOR_HOST
    }

    val activeRoom: Room? get() = _active.value?.let { _rooms.value[it] }

    /** Stash the context; must be called once from the Application before anything else. */
    fun init(context: Context) {
        val app = context.applicationContext
        if (appContext == null) {
            appContext = app
            _isHostLocked.value = prefs()?.getBoolean(KEY_HOST_LOCKED, false) ?: false
            try {
                val playerPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(app)
                discordAvatarUrl = playerPrefs.getDiscordAvatarUrl()
                val tm = com.alananasss.kittytune.data.TokenManager(app)
                soundCloudAvatarUrl = if (!tm.isGuestMode() && tm.hasAccessToken()) {
                    playerPrefs.getCachedAvatarUrl()
                } else {
                    null
                }
            } catch (_: Throwable) {}
        }
        syncDiscordAvatarIfNeeded(app)
    }

    fun syncDiscordAvatarIfNeeded(context: Context) {
        val app = context.applicationContext
        try {
            val playerPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(app)
            val token = playerPrefs.getDiscordToken()?.trim()
            if (token.isNullOrEmpty()) {
                discordAvatarUrl = null
                lastDiscordTokenFetchedForAvatar = null
                return
            }
            val persisted = playerPrefs.getDiscordAvatarUrl()
            if (!persisted.isNullOrBlank()) {
                discordAvatarUrl = persisted
                return
            }
            if (lastDiscordTokenFetchedForAvatar == token) return
            lastDiscordTokenFetchedForAvatar = token
            scope.launch {
                val me = com.alananasss.kittytune.data.discord.DiscordRemoteAuthManager.fetchDiscordMe(token)
                if (me != null) {
                    if (!me.username.isNullOrBlank() && playerPrefs.getDiscordUsername().isNullOrBlank()) {
                        playerPrefs.setDiscordUsername(me.username)
                    }
                    if (!me.avatarUrl.isNullOrBlank()) {
                        playerPrefs.setDiscordAvatarUrl(me.avatarUrl)
                        discordAvatarUrl = me.avatarUrl
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    fun setHostLocked(locked: Boolean) {
        _isHostLocked.value = locked
        prefs()?.edit()?.putBoolean(KEY_HOST_LOCKED, locked)?.apply()
        val code = _active.value
        if (code != null && isHostOf(code)) {
            scope.launch { publishState(code) }
        }
    }

    fun regeneratePersonalLiveCode(): String {
        loadSavedOnce()
        val oldCode = personalLiveCode
        val wasHostingPersonal = _active.value == oldCode && isHostOf(oldCode)
        val oldName = _rooms.value[oldCode]?.name.orEmpty()
        val oldTracks = _rooms.value[oldCode]?.playlist.orEmpty()
        if (_saved.value.any { it.code == oldCode }) {
            forget(oldCode)
        } else if (_active.value == oldCode) {
            stopListening()
        }
        val fresh = TogetherWire.newCode()
        synchronized(this) {
            fallbackLiveCode = fresh
            prefs()?.edit()?.putString(KEY_LIVE_CODE, fresh)?.apply()
        }
        if (wasHostingPersonal) {
            startLiveBroadcast(sessionName = oldName, seedTracks = oldTracks)
        }
        return fresh
    }

    /** Connects and follows every saved playlist. Called once the player exists. */
    fun start(player: TogetherPlayer) {
        this.player = player
        if (started) return
        started = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            relay.incoming.collect { handle(it.code, it.message, it.isSnapshot) }
        }
        scope.launch {
            loadSavedOnce()
            _saved.value.forEach { follow(it) }
        }
        tickJob = scope.launch {
            var lastHello = 0L
            while (isActive) {
                val now = System.currentTimeMillis()
                if (now - lastHello >= HELLO_EVERY_MS) {
                    lastHello = now
                    _active.value?.let { sendHello(it, now, isJoining = false) }
                }
                _active.value?.let { code -> if (isHostOf(code)) publishState(code) }
                delay(STATE_EVERY_MS)
            }
        }
    }

    // ─── Saved playlists ──────────────────────────────────────────────────────────────────────

    fun create(name: String): Saved {
        val saved = Saved(TogetherWire.newCode(), name.trim().ifBlank { "Together" }, System.currentTimeMillis())
        addSaved(saved)
        updateRoom(saved.code) { it.copy(name = saved.name) }
        return saved
    }

    fun join(code: String): Saved? {
        loadSavedOnce()
        val normalized = TogetherWire.normalizeCode(code)
        if (normalized.length != TogetherWire.CODE_LENGTH) return null
        _saved.value.firstOrNull { it.code == normalized }?.let { existing ->
            scope.launch {
                relay.follow(normalized)
                send(normalized, TogetherMessage.SyncRequest(memberId, System.currentTimeMillis()))
            }
            return existing
        }
        val saved = Saved(normalized, "", System.currentTimeMillis())
        addSaved(saved)
        return saved
    }

    fun forget(code: String) {
        loadSavedOnce()
        val normalized = TogetherWire.normalizeCode(code)
        val wasHost = isHostOf(normalized)
        if (_active.value == normalized) {
            stopListening()
        } else if (wasHost) {
            relay.clearSnapshots(normalized)
        }
        synchronized(this) {
            _saved.value = _saved.value.filterNot { it.code == normalized }
            persistSaved()
            relay.unfollow(normalized)
            _rooms.value = _rooms.value - normalized
        }
    }

    private fun addSaved(saved: Saved) {
        synchronized(this) {
            loadSavedOnce()
            _saved.value = listOf(saved) + _saved.value.filterNot { it.code == saved.code }
            persistSaved()
            follow(saved)
        }
    }

    private fun follow(saved: Saved) {
        updateRoom(saved.code) { if (it.name.isBlank()) it.copy(name = saved.name) else it }
        relay.follow(saved.code)
        send(saved.code, TogetherMessage.SyncRequest(memberId, System.currentTimeMillis()))
    }

    // ─── Listening along ──────────────────────────────────────────────────────────────────────

    /**
     * Listen along in [code]: with a live host, in step with them; without one, this listener becomes the host and
     * the playlist starts from [startIndex].
     */
    fun startListening(code: String, startIndex: Int = 0) {
        val isJoining = switchRoom(code)
        val now = System.currentTimeMillis()
        relay.follow(code)
        sendHello(code, now, isJoining)
        val room = _rooms.value[code]
        if (room?.hasLiveHost == true && room.hostId != memberId) {
            send(code, TogetherMessage.SyncRequest(memberId, now))
        } else {
            claimHost(code)
            val tracks = room?.playlist.orEmpty()
            if (tracks.isNotEmpty()) scope.launch {
                withContext(Dispatchers.Main) {
                    if (_active.value == code && isHostOf(code)) {
                        player?.hostPlay(tracks, startIndex.coerceIn(0, tracks.lastIndex))
                    }
                }
            }
        }
    }

    /**
     * Broadcasts whatever is currently playing live without restarting or interrupting playback.
     * Reuses the active hosted room if one is already running, otherwise uses [personalLiveCode].
     */
    fun startLiveBroadcast(
        sessionName: String = "",
        seedTracks: List<SharedTrack> = emptyList(),
        lockControls: Boolean? = null,
    ): String {
        loadSavedOnce()
        if (lockControls != null) {
            _isHostLocked.value = lockControls
            prefs()?.edit()?.putBoolean(KEY_HOST_LOCKED, lockControls)?.apply()
        }
        val currentActive = _active.value
        val code = if (currentActive != null && isHostOf(currentActive)) currentActive else personalLiveCode
        switchRoom(code)
        val resolvedName = sessionName.trim().ifBlank { "$myName · Live" }
        val shareableSeeds = seedTracks.filterNot { it.isLocalOnly }
        val existingSaved = _saved.value.firstOrNull { it.code == code }
        if (existingSaved == null) {
            addSaved(Saved(code, resolvedName, System.currentTimeMillis(), shareableSeeds))
        } else {
            relay.follow(code)
        }
        val now = System.currentTimeMillis()
        updateRoom(code) { room ->
            room.copy(
                name = room.name.ifBlank { resolvedName },
                playlist = room.playlist.ifEmpty { shareableSeeds },
                hostId = memberId,
                hostSeenAt = now,
                hostClaimedAt = now,
                hostLocked = _isHostLocked.value,
            )
        }
        sendHello(code, now, isJoining = currentActive != code)
        claimHost(code)
        return code
    }

    /**
     * Joins an invite link or code and immediately begins listening along to the live host
     * without prematurely claiming host before the host's [TogetherMessage.State] arrives.
     */
    fun joinAndListen(codeOrLink: String, nickname: String? = null): Saved? {
        val extracted = TogetherLinks.extractCode(codeOrLink, allowRawCode = true) ?: return null
        val displayName = nickname?.trim()
        if (displayName != null && displayName.isEmpty()) return null
        val saved = join(extracted) ?: return null
        if (displayName != null) myName = displayName
        val code = saved.code
        val isJoining = switchRoom(code)
        val now = System.currentTimeMillis()
        relay.follow(code)
        sendHello(code, now, isJoining)
        send(code, TogetherMessage.SyncRequest(memberId, now))
        scope.launch {
            delay(FAST_SYNC_RETRY_MS)
            if (relay.isFollowing(code) && _rooms.value[code]?.hasLiveHost != true) {
                send(code, TogetherMessage.SyncRequest(memberId, System.currentTimeMillis()))
            }
        }
        return saved
    }

    /** Subscribes temporarily to preview who is hosting & what is playing before deciding to join. */
    fun previewRoom(codeOrLink: String): String? {
        val code = TogetherLinks.extractCode(codeOrLink, allowRawCode = true) ?: return null
        updateRoom(code) { it }
        relay.follow(code)
        send(code, TogetherMessage.SyncRequest(memberId, System.currentTimeMillis()))
        scope.launch {
            delay(FAST_SYNC_RETRY_MS)
            if (relay.isFollowing(code) && _rooms.value[code]?.hasLiveHost != true) {
                send(code, TogetherMessage.SyncRequest(memberId, System.currentTimeMillis()))
            }
        }
        return code
    }

    fun closePreview(code: String) {
        val normalized = TogetherWire.normalizeCode(code)
        if (_active.value != normalized && _saved.value.none { it.code == normalized }) {
            relay.unfollow(normalized)
        }
    }

    private fun switchRoom(code: String): Boolean {
        if (_active.value == code) return false
        stopListening()
        _active.value = code
        return true
    }

    fun stopListening() {
        val code = _active.value ?: return
        val wasHost = isHostOf(code)
        _active.value = null
        if (wasHost) {
            updateRoom(code) { it.copy(hostId = null) }
            relay.clearSnapshots(code)
        }
        send(code, TogetherMessage.Bye(memberId, System.currentTimeMillis()))
    }

    fun claimHost(code: String) {
        val now = System.currentTimeMillis()
        updateRoom(code) { it.copy(hostId = memberId, hostSeenAt = now, hostClaimedAt = now) }
        send(code, TogetherMessage.ClaimHost(memberId, now))
        publishQueue(code, force = true)
        publishPlaylist(code)
        publishState(code)
    }

    // ─── Asking the host ──────────────────────────────────────────────────────────────────────

    fun playNext(track: SharedTrack, code: String? = _active.value) {
        if (code == null || _active.value != code || track.isLocalOnly) return
        if (isHostOf(code)) player?.hostPlayNext(track)
        else send(code, TogetherMessage.PlayNext(memberId, System.currentTimeMillis(), track, myName))
    }

    internal fun proposePlaylist(code: String, tracks: List<Track>) {
        if (_active.value != code) return
        val shareable = tracks.map(SharedTrack::of).filterNot { it.isLocalOnly }
        if (shareable.isEmpty()) return
        if (isHostOf(code)) {
            player?.hostPlayNext(shareable)
        } else {
            val now = System.currentTimeMillis()
            val name = myName
            shareable.chunked(PLAY_NEXT_BATCH_SIZE).forEach { batch ->
                send(code, TogetherMessage.PlayNextBatch(memberId, now, batch, name))
            }
        }
    }

    fun suggest(code: String, track: SharedTrack) {
        if (track.isLocalOnly) return
        if (isHostOf(code) || _rooms.value[code]?.hasLiveHost != true) {
            addToPlaylist(code, track)
        } else {
            send(code, TogetherMessage.Suggest(memberId, System.currentTimeMillis(), track, myName))
            addPlaylistSuggestion(code, track, myName, memberId)
        }
    }

    fun acceptSuggestion(code: String, suggestion: Suggestion) {
        if (suggestion.forQueue) {
            if (_active.value != code || !isHostOf(code) || _rooms.value[code]?.suggestions?.contains(suggestion) != true) return
            resolveSuggestion(code, suggestion)
            playNext(suggestion.track, code)
            return
        }
        addToPlaylist(code, suggestion.track)
        resolveSuggestion(code, suggestion)
    }

    fun declineSuggestion(code: String, suggestion: Suggestion) = resolveSuggestion(code, suggestion)

    fun listenToSuggestion(code: String, suggestion: Suggestion) {
        if (isHostOf(code)) player?.hostPlay(listOf(suggestion.track), 0)
    }

    private fun resolveSuggestion(code: String, suggestion: Suggestion) {
        val message = TogetherMessage.SuggestionDone(memberId, System.currentTimeMillis(), suggestion.track.id, suggestion.forQueue)
        removeSuggestion(code, message)
        send(code, message)
    }

    private fun addToPlaylist(code: String, track: SharedTrack) {
        if (track.isLocalOnly) return
        updateRoom(code) { r -> if (r.playlist.any { it.id == track.id }) r else r.copy(playlist = r.playlist + track) }
        publishPlaylist(code)
        if (isHostOf(code)) publishQueue(code, force = true)
        else if (_rooms.value[code]?.hasLiveHost != true) sendSavedPlaylistForLegacyClients(code)
    }

    private fun publishPlaylist(code: String) {
        val room = _rooms.value[code] ?: return
        if (room.playlist.isEmpty()) return
        val message = TogetherMessage.Playlist(memberId, System.currentTimeMillis(), room.playlist, room.name)
        relay.sendSnapshot(TogetherWire.playlistSnapshotTopicFor(code), code, message)
    }

    private fun sendSavedPlaylistForLegacyClients(code: String) {
        val room = _rooms.value[code] ?: return
        send(code, TogetherMessage.Queue(memberId, System.currentTimeMillis(), room.queueVersion, emptyList(), room.playlist, room.name))
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var testControlDispatcher: ((action: String, positionMs: Long) -> Unit)? = null

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal fun setRoomForTesting(code: String, room: Room) {
        _rooms.value = mapOf(code to room)
        _active.value = code
    }

    @Volatile
    private var lastSnapshotState: Pair<String, TogetherMessage.State>? = null

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal fun resetForTesting() {
        _rooms.value = emptyMap()
        _active.value = null
        _isHostLocked.value = false
        player = null
        soundCloudAvatarUrl = null
        discordAvatarUrl = null
        lastDiscordTokenFetchedForAvatar = null
        lastSnapshotState = null
        synchronized(quickestTrip) { quickestTrip.clear() }
        testControlDispatcher = null
    }

    /** A pause, play, seek, skip from this listener: the host applies it, a member asks the host. */
    fun control(action: String, positionMs: Long) {
        val dispatcher = testControlDispatcher
        if (dispatcher != null) {
            dispatcher.invoke(action, positionMs)
            return
        }
        val code = _active.value ?: return
        if (isHostOf(code)) publishStateSoon(code)
        else send(code, TogetherMessage.Control(memberId, System.currentTimeMillis(), action, positionMs))
    }

    @Synchronized
    internal fun sendReaction(code: String, reaction: TogetherReaction) {
        if (_active.value != code || !isConnected.value) return
        if (!reactionLimiter.tryAcquire(System.nanoTime())) return
        val sender = reactionNickname(myName)
        _reactions.tryEmit(TogetherReactionEvent(code, reaction, sender))
        send(code, TogetherMessage.Reaction(memberId, System.currentTimeMillis(), reaction.wireId, sender))
    }

    /** Whether this listener may switch automix: only the host, while listening along. */
    fun mayChangeAutomix(): Boolean = _active.value?.let(::isHostOf) ?: true

    // ─── The host's broadcasts ────────────────────────────────────────────────────────────────

    /** Called by the player whenever what plays changes, so the others follow at once rather than at the next tick. */
    fun onHostPlaybackChanged() {
        val code = _active.value ?: return
        if (!isHostOf(code)) return
        scope.launch {
            if (_active.value == code && isHostOf(code)) {
                publishQueue(code, force = false)
                publishStateSoon(code)
            }
        }
    }

    /**
     * Publishes the state once the player has acted on what just happened. A pause or a seek calls in before the player
     * has done it, so a state sent at once still said "playing" at the old spot and the others kept playing until the
     * next tick, four seconds later.
     */
    private fun publishStateSoon(code: String) {
        scope.launch {
            delay(SETTLE_BEFORE_STATE_MS)
            if (_active.value == code && isHostOf(code)) publishState(code)
        }
    }

    private fun publishState(code: String) {
        val p = player ?: return
        val now = System.currentTimeMillis()
        val current = p.sharedCurrent()
        val pos = p.sharedPositionMs()
        val playing = p.sharedIsPlaying()
        val am = p.sharedAutomix()
        val version = synchronized(queueStateLock) { queueVersion }
        val locked = _isHostLocked.value
        val name = myName
        val avatar = myAvatarUrl
        val activeListeners = listOf(SharedListener(memberId, name, avatar)) +
            _rooms.value[code]?.listeners.orEmpty()
                .filterNot { it.id == memberId }
                .map { SharedListener(it.id, it.name, it.avatarUrl) }
        updateRoom(code) {
            it.copy(
                hostId = memberId,
                hostSeenAt = now,
                nowPlaying = current,
                isPlaying = playing,
                automix = am,
                hostLocked = locked,
                positionMs = pos,
                stateReceivedAt = now,
                lastStateSentAt = now,
            )
        }
        val stateMessage = TogetherMessage.State(
            from = memberId,
            sentAt = now,
            track = current,
            positionMs = pos,
            isPlaying = playing,
            automix = am,
            queueVersion = version,
            hostLocked = locked,
            hostName = name,
            hostAvatarUrl = avatar,
            listeners = activeListeners,
        )
        send(code, stateMessage)
        relay.sendSnapshot(TogetherWire.stateSnapshotTopicFor(code), code, stateMessage)
    }

    private fun publishQueue(code: String, force: Boolean) {
        val p = player ?: return
        val upcoming = p.sharedUpcoming().filterNot { it.isLocalOnly }.take(MAX_SHARED_UPCOMING)
        val ids = upcoming.map { it.id }
        val version = synchronized(queueStateLock) {
            if (!force && ids == lastUpcomingIds && lastSentQueueVersion == queueVersion) return
            if (ids != lastUpcomingIds) queueVersion++
            lastUpcomingIds = ids
            lastSentQueueVersion = queueVersion
            queueVersion
        }
        val room = _rooms.value[code] ?: Room(code, "")
        updateRoom(code) { it.copy(upcoming = upcoming, queueVersion = version) }
        val queueMessage = TogetherMessage.Queue(memberId, System.currentTimeMillis(), version, upcoming, room.playlist, room.name)
        send(code, queueMessage)
        relay.sendSnapshot(TogetherWire.queueSnapshotTopicFor(code), code, queueMessage)
    }

    // ─── Incoming ─────────────────────────────────────────────────────────────────────────────

    internal suspend fun handle(code: String, message: TogetherMessage, isSnapshot: Boolean = false) {
        if (message.from == memberId) return
        val now = System.currentTimeMillis()
        when (message) {
            is TogetherMessage.Hello -> {
                val member = Member(message.from, message.name, message.isListening, now, sanitizeAvatarUrl(message.avatarUrl))
                var joined = false
                updateRoom(code) { room ->
                    val previous = room.members[message.from]
                    // Older clients send the same Hello for joins and heartbeats. Let the host infer arrivals.
                    val joinedOnLegacyClient = room.hostId == memberId &&
                        (previous?.isListening != true || now - previous.lastSeen >= PRESENCE_TIMEOUT_MS)
                    joined = !isSnapshot && _active.value == code && message.isListening &&
                        (message.isJoining ?: joinedOnLegacyClient)
                    room.copy(members = room.members + (member.id to member))
                }
                val context = appContext
                if (joined && context != null && message.name.isNotBlank()) {
                    withContext(Dispatchers.Main) {
                        if (_active.value == code) {
                            val text = context.getString(R.string.together_listener_joined, message.name)
                            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            is TogetherMessage.Bye -> updateRoom(code) { r ->
                val leaving = r.members[message.from]
                r.copy(
                    members = if (leaving != null) r.members + (message.from to leaving.copy(isListening = false)) else r.members,
                    hostId = if (r.hostId == message.from) null else r.hostId,
                )
            }
            is TogetherMessage.ClaimHost -> {
                if (_active.value == code && isHostOf(code) && _isHostLocked.value) {
                    // Reject takeover attempts while hosting in listen-only mode and re-assert host authority.
                    claimHost(code)
                } else {
                    updateRoom(code) { r ->
                        // The latest claim wins; two at the same millisecond go to the larger id. Everyone applies the same
                        // rule to the same claims, so everyone agrees on the host.
                        val newer = message.sentAt > r.hostClaimedAt ||
                            (message.sentAt == r.hostClaimedAt && message.from > (r.hostId ?: ""))
                        if (newer) r.copy(hostId = message.from, hostSeenAt = now, hostClaimedAt = message.sentAt) else r
                    }
                }
            }
            is TogetherMessage.State -> {
                if (isSnapshot && kotlin.math.abs(now - message.sentAt) > STALE_SNAPSHOT_MS) return
                val existingRoom = _rooms.value[code]
                if (isSnapshot &&
                    existingRoom != null &&
                    existingRoom.hostId == message.from &&
                    existingRoom.lastStateSentAt > 0L &&
                    existingRoom.lastStateSentAt >= message.sentAt
                ) {
                    return
                }
                if (!isSnapshot && lastSnapshotState == (code to message)) {
                    lastSnapshotState = null
                    return
                }
                if (isSnapshot) {
                    lastSnapshotState = code to message
                }
                val followsRoom = _active.value == code
                val drift = if (followsRoom && message.track != null && message.isPlaying) {
                    flightTime(message.from, now - message.sentAt)
                } else 0L
                updateRoom(code) { r ->
                    val mergedMembers = r.members.toMutableMap()
                    val existingHost = mergedMembers[message.from]
                    val incomingHostAvatar = sanitizeAvatarUrl(message.hostAvatarUrl)
                    if (!message.hostName.isNullOrBlank() || incomingHostAvatar != null) {
                        mergedMembers[message.from] = Member(
                            id = message.from,
                            name = message.hostName?.takeIf { it.isNotBlank() } ?: existingHost?.name.orEmpty(),
                            isListening = existingHost?.isListening ?: true,
                            lastSeen = now,
                            avatarUrl = incomingHostAvatar ?: existingHost?.avatarUrl,
                        )
                    }
                    message.listeners?.forEach { listener ->
                        val id = listener.id.trim()
                        if (id.isNotEmpty() && id != memberId) {
                            val existing = mergedMembers[id]
                            val sanitizedAvatar = sanitizeAvatarUrl(listener.avatarUrl)
                            mergedMembers[id] = Member(
                                id = id,
                                name = listener.name.takeIf { it.isNotBlank() } ?: existing?.name.orEmpty(),
                                isListening = true,
                                lastSeen = now,
                                avatarUrl = sanitizedAvatar ?: existing?.avatarUrl,
                            )
                        }
                    }
                    r.copy(
                        members = mergedMembers,
                        hostId = message.from,
                        hostSeenAt = now,
                        nowPlaying = message.track,
                        isPlaying = message.isPlaying,
                        automix = message.automix,
                        hostLocked = message.hostLocked,
                        positionMs = message.positionMs,
                        stateReceivedAt = now,
                        lastStateSentAt = message.sentAt,
                        syncStateHostId = message.from.takeIf { followsRoom && !isSnapshot },
                        syncTravelMs = drift,
                    )
                }
                if (_active.value == code && !isHostOf(code)) {
                    val room = _rooms.value[code]
                    if (room != null && room.queueVersion != message.queueVersion) send(code, TogetherMessage.SyncRequest(memberId, now))
                    val track = message.track ?: return
                    // Never past the end of the song, whatever the host's report says.
                    val target = (message.positionMs + drift).coerceAtLeast(0L).let { p -> track.durationMs?.takeIf { it > 0 }?.let { p.coerceAtMost(it) } ?: p }
                    val p = player
                    if (p != null) {
                        withContext(Dispatchers.Main) {
                            p.followHost(track, target, message.isPlaying, room?.upcoming, message.automix)
                        }
                    }
                }
            }
            is TogetherMessage.Queue -> updateRoom(code) { r ->
                r.copy(
                    upcoming = if (!r.hasLiveHost || r.hostId == message.from) {
                        message.upcoming.filterNot { it.isLocalOnly }
                    } else r.upcoming,
                    playlist = mergePlaylist(r.playlist, message.playlist),
                    name = message.name.ifBlank { r.name },
                    queueVersion = if (!r.hasLiveHost || r.hostId == message.from) message.version else r.queueVersion,
                )
            }
            is TogetherMessage.Playlist -> updateRoom(code) { r ->
                r.copy(playlist = mergePlaylist(r.playlist, message.tracks), name = message.name.ifBlank { r.name })
            }
            is TogetherMessage.SyncRequest -> {
                val room = _rooms.value[code]
                if (isHostOf(code)) {
                    publishQueue(code, force = true)
                    publishState(code)
                } else if (room != null && !room.hasLiveHost && room.playlist.isNotEmpty() && _saved.value.any { it.code == code }) {
                    // Nobody hosts: whoever has the playlist shares it, so a newcomer sees the tracks at once.
                    sendSavedPlaylistForLegacyClients(code)
                }
            }
            is TogetherMessage.PlayNext -> handlePlayNext(code, listOf(message.track), message.byName, message.from)
            is TogetherMessage.PlayNextBatch -> if (!isSnapshot) {
                handlePlayNext(code, message.tracks.take(PLAY_NEXT_BATCH_SIZE), message.byName, message.from)
            }
            is TogetherMessage.Suggest -> if (!message.track.isLocalOnly) {
                addPlaylistSuggestion(code, message.track, message.byName, message.from)
            }
            is TogetherMessage.SuggestionDone -> removeSuggestion(code, message)
            is TogetherMessage.Reaction -> {
                if (isSnapshot || _active.value != code) return
                val reaction = TogetherReaction.entries.firstOrNull { it.wireId == message.reactionId } ?: return
                val sender = reactionNickname(_rooms.value[code]?.members?.get(message.from)?.name)
                    ?: reactionNickname(message.byName)
                _reactions.tryEmit(TogetherReactionEvent(code, reaction, sender))
            }
            is TogetherMessage.Control -> if (isHostOf(code) && !_isHostLocked.value) withContext(Dispatchers.Main) {
                player?.hostControl(message.action, message.positionMs)
            }
        }
    }

    private fun addPlaylistSuggestion(code: String, track: SharedTrack, byName: String, from: String) {
        updateRoom(code) { room ->
            if (room.suggestions.any { it.track.id == track.id && !it.forQueue }) room
            else room.copy(suggestions = room.suggestions + Suggestion(track, byName, from))
        }
    }

    private fun removeSuggestion(code: String, message: TogetherMessage.SuggestionDone) {
        updateRoom(code) { room ->
            room.copy(suggestions = room.suggestions.filterNot {
                it.track.id == message.trackId && (message.forQueue == null || message.forQueue == it.forQueue)
            })
        }
    }

    private suspend fun handlePlayNext(code: String, tracks: List<SharedTrack>, byName: String, from: String) {
        if (!isHostOf(code)) return
        val shareable = tracks.filterNot { it.isLocalOnly }
        if (shareable.isEmpty()) return
        if (_isHostLocked.value) {
            updateRoom(code) { room ->
                val suggestions = room.suggestions + shareable.map { Suggestion(it, byName, from, forQueue = true) }
                room.copy(suggestions = suggestions.distinctBy { it.track.id to it.forQueue })
            }
        } else {
            withContext(Dispatchers.Main) { player?.hostPlayNext(shareable) }
        }
    }

    /** Per host, the smallest "arrived minus sent" seen: the two clocks' difference plus the quickest trip. */
    private val quickestTrip = HashMap<String, Long>()

    /**
     * How long a message was on its way, given the gap between the host's clock at sending and this one on arrival.
     *
     * The two computers' clocks are not the same, and that gap used to be taken for travel time: a clock ten seconds ahead
     * of the host's made every follower play ten seconds ahead of them. Only the excess over the quickest message seen
     * is real delay, since the quickest is as close to zero travel as the connection ever gets.
     */
    internal fun flightTime(host: String, arrivedMinusSent: Long): Long {
        val floor = synchronized(quickestTrip) {
            val known = quickestTrip[host]
            if (known == null || arrivedMinusSent < known) { quickestTrip[host] = arrivedMinusSent; arrivedMinusSent } else known
        }
        return (arrivedMinusSent - floor + TYPICAL_TRIP_MS).coerceIn(0L, MAX_FLIGHT_MS)
    }

    private fun mergePlaylist(existing: List<SharedTrack>, incoming: List<SharedTrack>): List<SharedTrack> =
        (existing + incoming.filterNot { it.isLocalOnly }).distinctBy { it.id }

    private fun send(code: String, message: TogetherMessage) = relay.send(code, message)

    private fun sendHello(code: String, now: Long, isJoining: Boolean) {
        send(code, TogetherMessage.Hello(memberId, now, myName, isListening = true, avatarUrl = myAvatarUrl, isJoining = isJoining))
    }

    private fun updateRoom(code: String, change: (Room) -> Room) {
        synchronized(this) {
            val saved = _saved.value.firstOrNull { it.code == code }
            val current = _rooms.value[code] ?: Room(code, saved?.name.orEmpty(), playlist = saved?.tracks.orEmpty())
            val updated = change(current)
            _rooms.value = _rooms.value + (code to updated)
            if (saved != null && (updated.playlist != saved.tracks || updated.name != saved.name)) {
                _saved.value = _saved.value.map {
                    if (it.code == code) it.copy(name = updated.name, tracks = updated.playlist) else it
                }
                persistSaved()
            }
        }
    }

    private fun persistSaved() {
        prefs()?.edit()?.putString(KEY_SAVED, gson.toJson(_saved.value))?.apply()
    }

    @Synchronized
    private fun loadSavedOnce() {
        if (savedLoaded || appContext == null) return
        _saved.value = loadSaved()
        savedLoaded = true
    }

    private fun loadSaved(): List<Saved> = runCatching {
        val json = prefs()?.getString(KEY_SAVED, null) ?: return@runCatching emptyList()
        val parsed = gson.fromJson<List<Saved>>(json, object : TypeToken<List<Saved>>() {}.type)
            ?: return@runCatching emptyList()
        val cleaned = parsed.mapNotNull { saved ->
            runCatching {
                val code: String? = saved.code
                val name: String? = saved.name
                if (code == null || name == null || code.length != TogetherWire.CODE_LENGTH) {
                    return@runCatching null
                }
                saved.copy(
                    code = code,
                    name = name,
                    tracks = normalizeSharedTracks(saved.tracks),
                )
            }.getOrNull()
        }
        if (cleaned.size != parsed.size) {
            prefs()?.edit()?.putString(KEY_SAVED, gson.toJson(cleaned))?.apply()
        }
        cleaned
    }.getOrNull().orEmpty()
}
