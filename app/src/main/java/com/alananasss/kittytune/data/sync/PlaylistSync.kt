package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.data.PlaylistTrackEdits
import com.google.gson.Gson
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A song of a synced playlist, with enough to show and play it on a device that never met it. */
data class SyncedSong(
    val id: Long = 0,
    val present: Boolean = true,
    /** Its place in the playlist: songs are read in this order. */
    val addedAt: Long = 0,
    /** When this was decided. The newest decision about a song wins. */
    val atMs: Long = 0,
    /** Read from SoundCloud's own list, rather than done by hand on a device. */
    val online: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0,
    val source: String? = null,
    val permalinkUrl: String? = null,
    val ownerId: Long = 0,
) {
    val isSoundCloud: Boolean get() = PlaylistTrackEdits.isSoundCloudTrack(id, source)
}

/** What changed in a playlist the user made. A field left out did not change. */
data class PlaylistPayload(
    /** SoundCloud's id for a playlist of the account, a negative one for a playlist that only lives on devices. */
    val playlistId: Long = 0,
    val atMs: Long = 0,
    /** The SoundCloud account the playlist belongs to, 0 for none. */
    val account: Long = 0,
    val title: String? = null,
    val createdAt: Long = 0,
    val deleted: Boolean = false,
    /** The SoundCloud playlist it was turned into at sign-in. */
    val movedTo: Long = 0,
    val songs: List<SyncedSong>? = null,
)

/** Which account a device is signed in to, 0 for a guest: a playlist of the account must be sent to the others. */
data class AccountPayload(val account: Long = 0)

data class ShelfPlaylist(val id: Long, val title: String, val addedAt: Long, val songCount: Int = 0)

data class OnlinePlaylist(val title: String, val songs: List<SyncedSong>)

/** The library, as [PlaylistSync] needs it. */
interface PlaylistShelf {
    /** The SoundCloud account signed in here, 0 for a guest, null while it is not known yet. */
    fun account(): Long?
    /** The playlists the user made, without the parts of longer ones. */
    suspend fun playlists(): List<ShelfPlaylist>
    /** The songs of a playlist in order, without the user's own files: another device does not have them. */
    suspend fun songs(id: Long): List<SyncedSong>
    suspend fun create(playlist: ShelfPlaylist)
    suspend fun rename(id: Long, title: String)
    suspend fun delete(id: Long)
    suspend fun putSongs(id: Long, songs: List<SyncedSong>)
    suspend fun takeSongs(id: Long, songIds: List<Long>)
    fun changed()
    /** SoundCloud's complete list, or null when it cannot be read or belongs to someone else. */
    suspend fun online(id: Long): OnlinePlaylist?
    suspend fun addOnline(id: Long, songs: List<SyncedSong>)
    suspend fun removeOnline(id: Long, songIds: List<Long>)
    fun readIds(name: String): Set<Long>
    fun writeIds(name: String, ids: Set<Long>)
}

/** The shared log, as [PlaylistSync] needs it. */
interface PlaylistJournal {
    val device: String
    fun peers(): Set<String>
    /** The playlist and account events whose id is not in [known]. */
    fun unread(known: Set<String>): List<SyncEvent>
    /** Adds one event of this device per payload, a [PlaylistPayload] or an [AccountPayload]. */
    fun append(kind: String, payloads: List<Any>)
}

/**
 * Keeps the playlists the user made the same on every paired device (issue #223).
 *
 * Each title, deletion and song is its own last-writer-wins register, as likes are, and the library is brought to
 * what the log says. A song missing from the library is never read as removed: only [removed] and [deleted], called
 * by the user's own edits, take anything away, so a sign-out or a restored backup cannot empty another device.
 *
 * A playlist of the SoundCloud account already follows it to every device signed in to that account. There, only the
 * songs of other services are synced, since SoundCloud does not hold them. A device on another account, or on none,
 * gets a copy under the opposite id; the songs changed in that copy are then changed on SoundCloud by a device that
 * is signed in to the account. Its title and order stay SoundCloud's.
 */
class PlaylistSync(
    private val shelf: PlaylistShelf,
    private val journal: PlaylistJournal,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val gson = Gson()
    private val lock = Mutex()

    private data class Stamp(val at: Long, val device: String, val seq: Long) {
        fun beats(other: Stamp?) = other == null || syncEditBeats(at, device, seq, other.at, other.device, other.seq)
    }

    private class Known {
        var account = 0L
        var createdAt = 0L
        var title: String? = null
        var titleStamp: Stamp? = null
        var deleted = false
        var movedTo = 0L
        val songs = HashMap<Long, SyncedSong>()
        val songStamps = HashMap<Long, Stamp>()
    }

    private val state = HashMap<Long, Known>()
    private val accounts = HashMap<String, Pair<Stamp, Long>>()
    private val read = HashSet<String>()
    private var readAs = ""

    /** When each playlist of the account was last read from SoundCloud, and what the library said of it then. */
    private val published = HashMap<Long, Pair<Long, ShelfPlaylist>>()

    private val tried = HashMap<Pair<Long, Long>, Pair<Long, Long>>()

    private fun catchUp() {
        // Signing out starts a new log under a new device id.
        if (readAs != journal.device) {
            state.clear(); accounts.clear(); read.clear(); published.clear(); tried.clear()
            readAs = journal.device
        }
        for (event in journal.unread(read)) {
            read += event.id
            runCatching { fold(event) }
        }
    }

    private fun fold(event: SyncEvent) {
        if (event.kind == SyncKinds.ACCOUNT) {
            val payload = gson.fromJson(event.payload, AccountPayload::class.java) ?: return
            val stamp = Stamp(event.timestampMs, event.deviceId, event.seq)
            val before = accounts[event.deviceId]
            // One device's own events: its counter says which is newer, whatever its clock did.
            if (before == null || stamp.seq > before.first.seq) accounts[event.deviceId] = stamp to payload.account
            return
        }
        val payload = gson.fromJson(event.payload, PlaylistPayload::class.java) ?: return
        if (payload.playlistId == 0L) return
        val known = state.getOrPut(payload.playlistId) { Known() }
        if (payload.account != 0L) known.account = payload.account
        if (payload.createdAt > 0 && (known.createdAt == 0L || payload.createdAt < known.createdAt)) known.createdAt = payload.createdAt
        if (payload.deleted) known.deleted = true
        if (payload.movedTo != 0L) known.movedTo = maxOf(known.movedTo, payload.movedTo)
        val stamp = Stamp(payload.atMs, event.deviceId, event.seq)
        if (!payload.title.isNullOrBlank() && stamp.beats(known.titleStamp)) {
            known.title = payload.title
            known.titleStamp = stamp
        }
        for (song in payload.songs.orEmpty()) {
            if (song.id == 0L) continue
            val songStamp = stamp.copy(at = song.atMs)
            if (!songStamp.beats(known.songStamps[song.id])) continue
            known.songs[song.id] = song
            known.songStamps[song.id] = songStamp
        }
    }

    private fun write(id: Long, account: Long, songs: List<SyncedSong> = emptyList(), change: PlaylistPayload? = null) {
        val base = (change ?: PlaylistPayload()).copy(playlistId = id, account = account, atMs = change?.atMs ?: now())
        val payloads = ArrayList<Any>()
        if (change != null) payloads += base
        // One exchange carries hundreds of events, and is refused above 16 MB.
        songs.chunked(SONGS_PER_EVENT).mapTo(payloads) {
            PlaylistPayload(playlistId = id, account = account, atMs = base.atMs, songs = it)
        }
        if (payloads.isEmpty()) return
        journal.append(SyncKinds.PLAYLIST, payloads)
        catchUp()
    }

    private fun copies() = shelf.readIds(COPIES)
    private fun left() = shelf.readIds(LEFT)
    private fun note(name: String, id: Long, on: Boolean) {
        val ids = shelf.readIds(name)
        if ((id in ids) != on) shelf.writeIds(name, if (on) ids + id else ids - id)
    }

    /** Whether [id] is this device's copy of a playlist of an account it is not signed in to. */
    fun isCopy(id: Long): Boolean = id < 0 && id in copies()

    /** The name every device knows the playlist [id] of this library by. */
    private fun shared(id: Long) = if (isCopy(id)) -id else id

    // --- What the library holds and the log does not ---------------------------------------------

    /** Logs what this device has that the others were never told: the playlists made before pairing, new songs. */
    suspend fun capture() = lock.withLock {
        if (journal.peers().isEmpty()) return@withLock
        val account = shelf.account() ?: return@withLock
        catchUp()
        if (accounts[journal.device]?.second != account) {
            journal.append(SyncKinds.ACCOUNT, listOf(AccountPayload(account)))
            catchUp()
        }
        val left = left()
        for (playlist in shelf.playlists()) {
            if (playlist.id in left) continue
            if (playlist.id > 0 && account == 0L) continue
            val id = shared(playlist.id)
            val known = state[id]
            // A copy outlives the pairing it came from. Until its playlist is heard of again, it is nobody's news.
            if (id != playlist.id && known == null) continue
            if (known != null && (known.deleted || known.movedTo != 0L)) continue
            val owner = if (playlist.id > 0) account else known?.account ?: 0L
            if (id < 0 && known?.title == null) {
                write(id, 0L, change = PlaylistPayload(atMs = playlist.addedAt, title = playlist.title, createdAt = playlist.addedAt))
            }
            val new = shelf.songs(playlist.id).filter { song ->
                if (playlist.id > 0 && song.isSoundCloud) return@filter false
                val logged = known?.songs?.get(song.id) ?: return@filter true
                !logged.present && song.addedAt > logged.atMs
            }
            write(id, owner, new.map { it.copy(present = true, online = false, atMs = it.addedAt) })
        }
    }

    // --- The user's own edits --------------------------------------------------------------------

    private suspend fun edit(playlistId: Long, block: suspend (id: Long, known: Known?) -> Unit) = lock.withLock {
        catchUp()
        published.remove(playlistId)
        val id = shared(playlistId)
        val known = state[id]
        if (known == null && journal.peers().isEmpty()) return@withLock
        block(id, known)
    }

    private fun ownerOf(playlistId: Long, known: Known?) = known?.account?.takeIf { it != 0L } ?: if (playlistId > 0) shelf.account() ?: 0L else 0L

    /** An edit made here comes after everything heard about the song, even from a device whose clock runs ahead. */
    private fun after(known: Known?, song: Long) = maxOf(now(), (known?.songs?.get(song)?.atMs ?: 0L) + 1)

    suspend fun added(playlistId: Long, songIds: Collection<Long>) = edit(playlistId) { id, known ->
        val ids = songIds.toHashSet()
        val songs = shelf.songs(playlistId).filter { it.id in ids && (playlistId < 0 || !it.isSoundCloud) }
        // The playlist's title goes with the next capture when it was never sent.
        write(id, ownerOf(playlistId, known), songs.map { it.copy(present = true, online = false, atMs = after(known, it.id)) })
    }

    suspend fun removed(playlistId: Long, songId: Long) = edit(playlistId) { id, known ->
        val logged = known?.songs?.get(songId)
        // SoundCloud's own songs leave its own list: the next reading of it says so.
        if (logged == null || (playlistId > 0 && logged.isSoundCloud)) return@edit
        write(id, ownerOf(playlistId, known), listOf(SyncedSong(id = songId, present = false, atMs = after(known, songId), source = logged.source)))
    }

    suspend fun reordered(playlistId: Long) = edit(playlistId) { id, known ->
        // SoundCloud keeps the order of its own playlists.
        if (id > 0 || known == null) return@edit
        val moved = shelf.songs(playlistId).filter { known.songs[it.id]?.let { logged -> logged.present && logged.addedAt != it.addedAt } == true }
        write(id, 0L, moved.map { it.copy(present = true, atMs = after(known, it.id)) })
    }

    suspend fun renamed(playlistId: Long, title: String) = edit(playlistId) { id, known ->
        if (id > 0) return@edit
        write(id, 0L, change = PlaylistPayload(atMs = maxOf(now(), (known?.titleStamp?.at ?: 0L) + 1), title = title))
    }

    /** The user deleted the playlist. A copy only leaves this device: it is not this device's to delete. */
    suspend fun deleted(playlistId: Long) = edit(playlistId) { id, known ->
        if (id != playlistId) note(LEFT, playlistId, true)
        else if (known != null) write(id, ownerOf(playlistId, known), change = PlaylistPayload(atMs = now(), deleted = true))
    }

    /** The guest's playlist [playlistId] became [onlineId] on the account just signed in to. */
    suspend fun moved(playlistId: Long, onlineId: Long) = edit(playlistId) { id, known ->
        note(LEFT, playlistId, true)
        if (known != null && id < 0) write(id, shelf.account() ?: 0L, change = PlaylistPayload(atMs = now(), movedTo = onlineId))
    }

    /** The playlist leaves this device only, and must not come back to it. */
    suspend fun leftHere(playlistId: Long) = lock.withLock { note(LEFT, playlistId, true) }

    // --- What the log holds and the library does not ----------------------------------------------

    /** Brings the library to what the log says. Returns how many playlists changed. */
    suspend fun project(): Int = lock.withLock {
        val account = shelf.account() ?: return@withLock 0
        catchUp()
        if (state.isEmpty()) return@withLock 0
        val here = shelf.playlists().associateBy { it.id }
        val left = left()
        var changed = 0
        for ((id, known) in state.toMap()) {
            val done = when {
                id < 0 -> projectOwn(id, known, account, here, left)
                account != 0L && known.account == account -> projectOnline(id, known, here)
                else -> projectCopy(id, known, here, left)
            }
            if (done) changed++
        }
        if (changed > 0) shelf.changed()
        changed
    }

    private suspend fun projectOwn(id: Long, known: Known, account: Long, here: Map<Long, ShelfPlaylist>, left: Set<Long>): Boolean {
        val replaced = known.movedTo != 0L &&
            ((account != 0L && known.account == account) || state[known.movedTo]?.title != null)
        if (known.deleted || replaced) {
            if (id !in here) return false
            shelf.delete(id)
            return true
        }
        if (id in left || known.title == null) return false
        return fill(id, known, here[id])
    }

    /** Signed in to the playlist's account: only the songs SoundCloud does not hold are missing here. */
    private suspend fun projectOnline(id: Long, known: Known, here: Map<Long, ShelfPlaylist>): Boolean {
        var changed = false
        if (isCopy(-id)) {
            if (-id in here) { shelf.delete(-id); changed = true }
            note(COPIES, -id, false)
        }
        if (known.deleted || id !in here) return changed
        val mine = shelf.songs(id).filterNot { it.isSoundCloud }.mapTo(HashSet()) { it.id }
        val others = known.songs.values.filterNot { it.isSoundCloud }
        val add = others.filter { it.present && it.id !in mine }
        val drop = others.filter { !it.present && it.id in mine }.map { it.id }
        if (add.isNotEmpty()) shelf.putSongs(id, add)
        if (drop.isNotEmpty()) shelf.takeSongs(id, drop)
        return changed || add.isNotEmpty() || drop.isNotEmpty()
    }

    private suspend fun projectCopy(id: Long, known: Known, here: Map<Long, ShelfPlaylist>, left: Set<Long>): Boolean {
        val copy = -id
        if (known.deleted) {
            if (!isCopy(copy) || copy !in here) return false
            shelf.delete(copy)
            return true
        }
        // Only read from SoundCloud once a device needs it: before that, the log holds a few of its songs at most.
        if (known.title == null || copy in left) return false
        note(COPIES, copy, true)
        return fill(copy, known, here[copy])
    }

    private suspend fun fill(id: Long, known: Known, row: ShelfPlaylist?): Boolean {
        var changed = false
        val title = known.title.orEmpty()
        if (row == null) {
            shelf.create(ShelfPlaylist(id, title, known.createdAt.takeIf { it > 0 } ?: now()))
            changed = true
        } else if (row.title != title) {
            shelf.rename(id, title)
            changed = true
        }
        val mine = shelf.songs(id).associateBy { it.id }
        val put = known.songs.values.filter { it.present && mine[it.id]?.addedAt != it.addedAt }.sortedBy { it.addedAt }
        val take = known.songs.values.filter { !it.present && it.id in mine }.map { it.id }
        if (put.isNotEmpty()) shelf.putSongs(id, put)
        if (take.isNotEmpty()) shelf.takeSongs(id, take)
        return changed || put.isNotEmpty() || take.isNotEmpty()
    }

    // --- The playlists of the account, for the devices that are not signed in to it ----------------

    /**
     * Reads the account's playlists for the devices that cannot, and does on SoundCloud what was done in their copies.
     * Slow, since it waits on SoundCloud: never inside an exchange. Returns whether there is something new to send.
     */
    suspend fun publish(): Boolean {
        val account = shelf.account()?.takeIf { it != 0L } ?: return false
        val due = lock.withLock { due(account) }.take(READS_PER_PASS)
        var news = false
        for (row in due) {
            val online = shelf.online(row.id) ?: continue
            val held = online.songs.mapTo(HashSet()) { it.id }
            var add = emptyList<SyncedSong>()
            var remove = emptyList<Long>()
            lock.withLock {
                val known = state[row.id]
                val songs = known?.songs?.values.orEmpty().filter { it.isSoundCloud && !it.online && it.present != (it.id in held) && toTry(row.id, it) }
                songs.forEach { tried[row.id to it.id] = it.atMs to now() }
                add = songs.filter { it.present }.sortedBy { it.addedAt }
                remove = songs.filter { !it.present }.map { it.id }
                if (logOnline(row, online, account, known)) news = true
                published[row.id] = now() to row
            }
            // Outside the lock: these are edits of their own, and come back through [added] and [removed].
            if (add.isNotEmpty()) shelf.addOnline(row.id, add)
            if (remove.isNotEmpty()) shelf.removeOnline(row.id, remove)
        }
        return news
    }

    /** Whether [publish] left something to do: a playlist edited a moment ago cannot be read yet, and it reads only so many. */
    suspend fun hasMoreToPublish(): Boolean {
        val account = shelf.account()?.takeIf { it != 0L } ?: return false
        return lock.withLock { due(account).isNotEmpty() }
    }

    /** The account's playlists to read again, if a device needs them read for it. */
    private suspend fun due(account: Long): List<ShelfPlaylist> {
        catchUp()
        if (journal.peers().none { peer -> accounts[peer]?.let { it.second != account } == true }) return emptyList()
        return shelf.playlists().filter { row ->
            if (row.id <= 0) return@filter false
            val (at, before) = published[row.id] ?: return@filter true
            before != row || now() - at > REREAD_MS || hasUndone(row.id)
        }
    }

    /** Songs changed in a copy that SoundCloud is not known to have taken yet. */
    private fun hasUndone(id: Long) = state[id]?.songs?.values.orEmpty().any { it.isSoundCloud && !it.online && toTry(id, it) }

    /** A full playlist refuses a song every time: the same edit is only tried again much later. */
    private fun toTry(id: Long, song: SyncedSong) = tried[id to song.id]?.let { (edit, at) -> edit != song.atMs || now() - at > RETRY_MS } ?: true

    private fun logOnline(row: ShelfPlaylist, online: OnlinePlaylist, account: Long, known: Known?): Boolean {
        val at = now()
        val changes = ArrayList<SyncedSong>()
        // Taken out of a copy and still online: about to be removed there, so not to be put back.
        val leaving = known?.songs?.values.orEmpty().filter { it.isSoundCloud && !it.online && !it.present }.mapTo(HashSet()) { it.id }
        val held = online.songs.mapTo(HashSet()) { it.id }
        var last = 0L
        val start = row.addedAt.coerceAtMost(at)
        for (song in online.songs) {
            if (song.id in leaving && song.isSoundCloud) continue
            val logged = known?.songs?.get(song.id)
            if (!song.isSoundCloud && logged?.present == false) continue
            val place = logged?.takeIf { it.present && it.addedAt > last }?.addedAt ?: maxOf(last + 1, if (last == 0L) start else 0L)
            last = place
            if (logged != null && logged.present && logged.addedAt == place && logged.online == song.isSoundCloud) continue
            changes += song.copy(present = true, online = song.isSoundCloud, addedAt = place, atMs = after(known, song.id))
        }
        for (logged in known?.songs?.values.orEmpty()) {
            if (!logged.isSoundCloud || logged.id in held) continue
            // Gone from SoundCloud: removed there, or removed in a copy and now done.
            if (logged.present == logged.online) {
                changes += SyncedSong(id = logged.id, present = false, online = true, atMs = after(known, logged.id), source = logged.source)
            }
        }
        val title = online.title.takeIf { it.isNotBlank() && it != known?.title }
        val change = title?.let { PlaylistPayload(atMs = maxOf(at, (known?.titleStamp?.at ?: 0L) + 1), title = it, createdAt = row.addedAt) }
        if (change == null && changes.isEmpty()) return false
        write(row.id, account, changes, change)
        return true
    }

    companion object {
        private const val SONGS_PER_EVENT = 50
        private const val READS_PER_PASS = 40
        private const val REREAD_MS = 30 * 60_000L
        private const val RETRY_MS = 6 * 60 * 60_000L

        private const val COPIES = "playlist_copies"
        private const val LEFT = "playlists_left"
    }
}
