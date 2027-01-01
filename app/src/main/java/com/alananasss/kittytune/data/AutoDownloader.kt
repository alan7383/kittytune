package com.alananasss.kittytune.data

import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A playlist kept downloaded. [trackIds] is what it held when it was last read whole. */
internal data class AutoPlaylist(
    @SerializedName("id") val id: Long,
    @SerializedName("title") val title: String = "",
    @SerializedName("cover") val cover: String? = null,
    @SerializedName("trackIds") val trackIds: List<Long>? = null,
)

/** A song that could not be fetched, left alone until [retryAt]. */
internal data class AutoFailure(
    @SerializedName("times") val times: Int,
    @SerializedName("retryAt") val retryAt: Long,
)

/** What is downloaded without being asked for, and what that has brought in so far. */
internal data class AutoDownloadState(
    /** The accounts whose likes download by themselves; 0 is guest mode. */
    val likesOf: Set<Long> = emptySet(),
    val playlists: Map<Long, AutoPlaylist> = emptyMap(),
    /**
     * The songs downloaded this way, with when they stopped being wanted (0: still wanted). Only these are ever
     * removed again: a song downloaded by hand is the user's and stays.
     */
    val owned: Map<Long, Long> = emptyMap(),
    /** Wanted songs whose download the user deleted. They are not fetched again until they leave the lists. */
    val declined: Set<Long> = emptySet(),
    val failures: Map<Long, AutoFailure> = emptyMap(),
    /** Who [owned] was downloaded for. */
    val account: Long? = null,
) {
    val isOn get() = likesOf.isNotEmpty() || playlists.isNotEmpty()

    fun disown(ids: Collection<Long>): AutoDownloadState = if (ids.isEmpty()) this else copy(owned = owned - ids.toSet())
}

/** The state as text. The names are spelled out: a release build renames the classes' own. */
internal object AutoDownloadStateJson {
    private class Stored(
        @SerializedName("likesOf") val likesOf: Set<Long>? = null,
        @SerializedName("playlists") val playlists: List<AutoPlaylist>? = null,
        @SerializedName("owned") val owned: Map<Long, Long>? = null,
        @SerializedName("declined") val declined: Set<Long>? = null,
        @SerializedName("failures") val failures: Map<Long, AutoFailure>? = null,
        @SerializedName("account") val account: Long? = null,
    )

    private val gson = Gson()

    fun write(state: AutoDownloadState): String = gson.toJson(
        Stored(state.likesOf, state.playlists.values.toList(), state.owned, state.declined, state.failures, state.account),
    )

    /** An unreadable text is a state with everything off, which removes nothing. */
    fun read(text: String?): AutoDownloadState {
        if (text.isNullOrBlank()) return AutoDownloadState()
        return runCatching {
            val stored = gson.fromJson(text, Stored::class.java)
            AutoDownloadState(
                likesOf = stored.likesOf.orEmpty(),
                playlists = stored.playlists.orEmpty().associateBy { it.id },
                owned = stored.owned.orEmpty(),
                declined = stored.declined.orEmpty(),
                failures = stored.failures.orEmpty(),
                account = stored.account,
            )
        }.getOrDefault(AutoDownloadState())
    }
}

internal class AutoDownloadStore(private val read: () -> String?, private val write: (String) -> Unit) {
    private val lock = Any()
    private val _state by lazy { MutableStateFlow(AutoDownloadStateJson.read(read())) }
    val state get() = _state.asStateFlow()
    val value get() = _state.value

    fun update(change: (AutoDownloadState) -> AutoDownloadState): AutoDownloadState = synchronized(lock) {
        val next = change(_state.value)
        if (next != _state.value) {
            _state.value = next
            write(AutoDownloadStateJson.write(next))
        }
        next
    }
}

/** A song to have, and the folder of its playlist if it comes from one. */
internal data class AutoTrack(val track: Track, val folder: String? = null)

/** A list's songs. One that is not [complete] can add songs but never take any away. */
internal data class AutoList(val tracks: List<Track>, val complete: Boolean)

internal sealed interface AutoPlaylistContent {
    data class Loaded(val list: AutoList, val folder: String) : AutoPlaylistContent
    /** SoundCloud says it does not exist any more. */
    data object Gone : AutoPlaylistContent
    data object Unknown : AutoPlaylistContent
}

internal enum class AutoNetwork { READY, WAITING_FOR_WIFI, OFFLINE }

enum class AutoDownloadStatus { OFF, CHECKING, UP_TO_DATE, DOWNLOADING, WAITING_FOR_WIFI, OFFLINE, STORAGE_FULL, STOPPED, RETRYING, CHANGED }

/** How the last round ended, or how the one going on is doing. [left] songs are still to come. */
data class AutoDownloadReport(val status: AutoDownloadStatus, val left: Int = 0, val nextCheckAt: Long? = null)

internal class AutoDownloadPlan(val state: AutoDownloadState, val download: List<AutoTrack>, val remove: List<Long>, val nextCheckAt: Long?)

/** A song that is no longer wanted keeps its file this long, for a like taken back by mistake. */
internal const val AUTO_REMOVE_DELAY_MS = 5 * 60_000L

private val RETRY_AFTER_MS = longArrayOf(6 * 3_600_000L, 24 * 3_600_000L, 7 * 24 * 3_600_000L)

/**
 * Compares the songs the lists hold with the ones [saved].
 *
 * [complete] is false as soon as one list could not be read whole. Nothing is then taken as no longer wanted: an
 * answer cut short must never cost anyone their music.
 */
internal fun planAutoDownloads(
    state: AutoDownloadState,
    wanted: List<AutoTrack>,
    complete: Boolean,
    saved: Set<Long>,
    now: Long,
): AutoDownloadPlan {
    val wantedIds = wanted.mapTo(HashSet()) { it.track.id }
    val owned = HashMap<Long, Long>()
    val remove = mutableListOf<Long>()
    for ((id, since) in state.owned) {
        when {
            id !in saved -> Unit
            id in wantedIds -> owned[id] = 0L
            !complete -> owned[id] = since
            // A clock set back must not keep the mark in the future.
            since == 0L || since > now -> owned[id] = now
            else -> {
                owned[id] = since
                if (now - since >= AUTO_REMOVE_DELAY_MS) remove += id
            }
        }
    }
    val declined = if (complete) state.declined.intersect(wantedIds) else state.declined
    val failures = state.failures.filterKeys { (it in wantedIds || !complete) && it !in saved }
    val download = wanted.distinctBy { it.track.id }.filter {
        val id = it.track.id
        id != 0L && id !in saved && id !in declined && (failures[id]?.retryAt ?: 0L) <= now
    }
    val removing = remove.toSet()
    return AutoDownloadPlan(
        state = state.copy(owned = owned, declined = declined, failures = failures),
        download = download,
        remove = remove,
        nextCheckAt = owned.filter { (id, since) -> since > 0L && id !in removing }.values.minOrNull()?.plus(AUTO_REMOVE_DELAY_MS),
    )
}

/** What [AutoDownloader] needs from the app around it. */
internal interface AutoDownloadPort {
    fun accountId(): Long?
    suspend fun likes(): AutoList
    suspend fun playlist(playlist: AutoPlaylist): AutoPlaylistContent
    suspend fun savedIds(): Set<Long>
    /** Answers which ones are gone: the song being played waits for the next round. */
    suspend fun remove(ids: List<Long>): List<Long>
    /** [fresh] asks the network now instead of trusting what was last seen. */
    suspend fun network(fresh: Boolean): AutoNetwork
    suspend fun hasRoom(track: Track): Boolean
    /** Goes through [tracks] in order; [mayStart] is asked before each one, and [onDone] told whether it was saved. */
    suspend fun download(tracks: List<AutoTrack>, mayStart: suspend (Track) -> Boolean, onDone: suspend (Track, Boolean) -> Unit)
}

/** Brings the downloads in line with the chosen lists, one round at a time. */
internal class AutoDownloader(
    private val port: AutoDownloadPort,
    private val store: AutoDownloadStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val report: (AutoDownloadReport) -> Unit = {},
) {
    /** One round. [isChanged] tells that the lists or settings changed meanwhile: the round stops, for the next to start over. */
    suspend fun round(isChanged: () -> Boolean = { false }, isStopped: () -> Boolean = { false }): AutoDownloadReport {
        if (!store.value.isOn) return AutoDownloadReport(AutoDownloadStatus.OFF)
        if (isStopped()) return AutoDownloadReport(AutoDownloadStatus.STOPPED)
        report(AutoDownloadReport(AutoDownloadStatus.CHECKING))

        val wanted = mutableListOf<AutoTrack>()
        var complete = true
        val account = port.accountId()
        // Someone else signed in: what was downloaded for the last account is no longer in any list, but stays.
        val chosen = store.update { state ->
            if (account == null || account == state.account) state
            else state.copy(account = account, owned = if (state.account == null) state.owned else emptyMap(), declined = emptySet(), failures = emptyMap())
        }
        if (account == null) complete = false
        else if (account in chosen.likesOf) {
            val likes = port.likes()
            likes.tracks.mapTo(wanted) { AutoTrack(it) }
            complete = likes.complete
        }
        for (playlist in chosen.playlists.values) {
            when (val content = port.playlist(playlist)) {
                is AutoPlaylistContent.Loaded -> {
                    content.list.tracks.mapTo(wanted) { AutoTrack(it, content.folder) }
                    if (content.list.complete) {
                        val ids = content.list.tracks.map { it.id }
                        store.update { state ->
                            val kept = state.playlists[playlist.id] ?: return@update state
                            state.copy(playlists = state.playlists + (playlist.id to kept.copy(trackIds = ids)))
                        }
                    } else complete = false
                }
                AutoPlaylistContent.Gone -> drop(playlist.id)
                AutoPlaylistContent.Unknown -> complete = false
            }
        }
        if (isChanged()) return AutoDownloadReport(AutoDownloadStatus.CHANGED)

        val saved = port.savedIds()
        lateinit var plan: AutoDownloadPlan
        store.update { state -> planAutoDownloads(state, wanted, complete, saved, now()).also { plan = it }.state }
        if (plan.remove.isNotEmpty() && !isChanged()) {
            val removed = port.remove(plan.remove)
            store.update { it.disown(removed) }
        }
        val status = if (plan.download.isEmpty()) AutoDownloadStatus.UP_TO_DATE else fetch(plan, isChanged, isStopped)
        return AutoDownloadReport(status, left = if (status == AutoDownloadStatus.UP_TO_DATE) 0 else left, nextCheckAt = plan.nextCheckAt)
    }

    @Volatile
    private var left = 0

    private suspend fun fetch(plan: AutoDownloadPlan, isChanged: () -> Boolean, isStopped: () -> Boolean): AutoDownloadStatus {
        left = plan.download.size
        val ended = java.util.concurrent.atomic.AtomicReference<AutoDownloadStatus?>(null)
        val failuresInARow = java.util.concurrent.atomic.AtomicInteger()
        when (port.network(fresh = true)) {
            AutoNetwork.OFFLINE -> return AutoDownloadStatus.OFFLINE
            AutoNetwork.WAITING_FOR_WIFI -> return AutoDownloadStatus.WAITING_FOR_WIFI
            AutoNetwork.READY -> Unit
        }
        if (!port.hasRoom(plan.download.first().track)) return AutoDownloadStatus.STORAGE_FULL
        report(AutoDownloadReport(AutoDownloadStatus.DOWNLOADING, left))

        suspend fun reasonToEnd(track: Track): AutoDownloadStatus? {
            if (isStopped()) return AutoDownloadStatus.STOPPED
            if (isChanged()) return AutoDownloadStatus.CHANGED
            if (failuresInARow.get() >= FAILURES_IN_A_ROW) return AutoDownloadStatus.RETRYING
            return when (port.network(fresh = false)) {
                AutoNetwork.OFFLINE -> AutoDownloadStatus.OFFLINE
                AutoNetwork.WAITING_FOR_WIFI -> AutoDownloadStatus.WAITING_FOR_WIFI
                AutoNetwork.READY -> if (port.hasRoom(track)) null else AutoDownloadStatus.STORAGE_FULL
            }
        }

        port.download(
            plan.download,
            mayStart = { track ->
                if (ended.get() == null) reasonToEnd(track)?.let { ended.compareAndSet(null, it) }
                ended.get() == null
            },
            onDone = { track, saved ->
                if (saved) {
                    failuresInARow.set(0)
                    left = (left - 1).coerceAtLeast(0)
                    store.update { it.copy(owned = it.owned + (track.id to 0L), failures = it.failures - track.id) }
                    report(AutoDownloadReport(AutoDownloadStatus.DOWNLOADING, left))
                } else when (port.network(fresh = true)) {
                    // Not the song's fault.
                    AutoNetwork.OFFLINE -> ended.compareAndSet(null, AutoDownloadStatus.OFFLINE)
                    AutoNetwork.WAITING_FOR_WIFI -> ended.compareAndSet(null, AutoDownloadStatus.WAITING_FOR_WIFI)
                    AutoNetwork.READY -> {
                        failuresInARow.incrementAndGet()
                        store.update { state ->
                            val times = (state.failures[track.id]?.times ?: 0) + 1
                            val retryAt = now() + RETRY_AFTER_MS[(times - 1).coerceAtMost(RETRY_AFTER_MS.lastIndex)]
                            state.copy(failures = state.failures + (track.id to AutoFailure(times, retryAt)))
                        }
                    }
                }
            },
        )
        ended.get()?.let { return it }
        // Cut short from outside: by the user, or because the network is not one to use any more.
        if (isStopped()) return AutoDownloadStatus.STOPPED
        if (isChanged()) return AutoDownloadStatus.CHANGED
        return when (port.network(fresh = true)) {
            AutoNetwork.OFFLINE -> if (left > 0) AutoDownloadStatus.OFFLINE else AutoDownloadStatus.UP_TO_DATE
            AutoNetwork.WAITING_FOR_WIFI -> if (left > 0) AutoDownloadStatus.WAITING_FOR_WIFI else AutoDownloadStatus.UP_TO_DATE
            // What is left could not be downloaded, and has its own time to be tried again.
            AutoNetwork.READY -> AutoDownloadStatus.UP_TO_DATE
        }
    }

    /** Stops keeping a playlist downloaded. The files stay, as the user's own from now on. */
    fun drop(playlistId: Long) {
        store.update { state ->
            val playlist = state.playlists[playlistId] ?: return@update state
            state.copy(playlists = state.playlists - playlistId).disown(playlist.trackIds.orEmpty())
        }
    }

    private companion object {
        /** So many refusals one after the other are the service's trouble, not the songs'. */
        const val FAILURES_IN_A_ROW = 5
    }
}
