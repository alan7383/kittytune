package com.alananasss.kittytune.data.sync

import androidx.room.withTransaction
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.PlaylistPartsStore
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.isUserLocalMedia
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.ExternalPlaylists
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.PlaylistTrackCrossRef
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.library.PlaylistDetailCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** [PlaylistSync] on this app's library, log and settings. */
object SyncPlaylists {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val app get() = KittyTuneApp.instance
    private val prefs by lazy { app.getSharedPreferences("sync_state", android.content.Context.MODE_PRIVATE) }
    private val database get() = AppDatabase.getDatabase(app)
    private val dao get() = database.downloadDao()

    private val shelf = object : PlaylistShelf {
        override fun account(): Long? {
            val tokens = TokenManager(app)
            return if (tokens.isGuestMode() || !tokens.hasAccessToken()) 0L else PlayerPreferences(app).getCachedUserId().takeIf { it != 0L }
        }

        private fun isMine(playlist: LocalPlaylist) = playlist.isUserCreated && PlaylistPartsStore.headOf(playlist.id) == null &&
            !(playlist.id > 0 && ExternalPlaylists.isExternalPermalink(playlist.permalinkUrl))

        override suspend fun playlists() = dao.getAllPlaylistsList().filter(::isMine)
            .map { ShelfPlaylist(it.id, it.title, it.addedAt, it.trackCount) }

        override suspend fun songs(id: Long): List<SyncedSong> {
            val addedAt = dao.playlistSongDates(id).associate { it.trackId to it.addedAt }
            return dao.getTracksForPlaylistSync(id).filterNot { it.isUserLocalMedia }.map { it.toSynced(addedAt[it.id] ?: 0L) }
        }

        override suspend fun create(playlist: ShelfPlaylist) {
            dao.insertPlaylist(LocalPlaylist(
                id = playlist.id, title = playlist.title, artist = app.getString(R.string.me_artist), artworkUrl = "",
                trackCount = 0, isUserCreated = true, addedAt = playlist.addedAt,
            ))
        }

        override suspend fun rename(id: Long, title: String) = dao.updatePlaylistTitle(id, title)

        override suspend fun delete(id: Long) {
            dao.deletePlaylist(id)
            dao.deletePlaylistRefs(id)
            dao.cleanUnreferencedEmptyTracks()
        }

        override suspend fun putSongs(id: Long, songs: List<SyncedSong>) {
            database.withTransaction {
                dao.insertMissingTracks(songs.map { it.toLocal() })
                val refs = songs.map { PlaylistTrackCrossRef(id, it.id, it.addedAt) }
                dao.insertMissingRefs(refs)
                refs.forEach { dao.updatePlaylistTrackRef(it) }
            }
            recount(id)
        }

        override suspend fun takeSongs(id: Long, songIds: List<Long>) {
            songIds.forEach { dao.removeTrackFromPlaylist(id, it) }
            dao.cleanUnreferencedEmptyTracks()
            recount(id)
        }

        private suspend fun recount(id: Long) {
            PlaylistDetailCache.songsChanged(id)
            // SoundCloud counts its own playlists.
            if (id > 0) return
            val row = dao.getPlaylist(id) ?: return
            val count = dao.getTracksForPlaylistSync(id).size
            if (row.trackCount != count) dao.updatePlaylist(row.copy(trackCount = count))
        }

        override fun changed() = DownloadManager.notifyLibraryUpdated()

        override suspend fun online(id: Long): OnlinePlaylist? {
            val account = account() ?: return null
            val playlist = DownloadManager.readOwnPlaylist(id) ?: return null
            if (playlist.user?.id != account) return null
            return OnlinePlaylist(playlist.title.orEmpty(), playlist.tracks.orEmpty().map { it.toSynced() })
        }

        override suspend fun addOnline(id: Long, songs: List<SyncedSong>) {
            DownloadManager.addTracksToPlaylistBulk(id, songs.map { it.toTrack() })
        }

        override suspend fun removeOnline(id: Long, songIds: List<Long>) =
            songIds.forEach { DownloadManager.removeTrackFromPlaylist(id, it).job.join() }

        override fun readIds(name: String) = prefs.getString(name, null).orEmpty().split(',').mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() }
        override fun writeIds(name: String, ids: Set<Long>) = prefs.edit().putString(name, ids.joinToString(",")).apply()
    }

    private val sync = PlaylistSync(shelf, object : PlaylistJournal {
        override val device get() = SyncLog.deviceId
        override fun peers() = SyncPeers.all().mapTo(HashSet()) { it.deviceId }
        override fun unread(known: Set<String>) =
            SyncLog.ofKindExcept(SyncKinds.PLAYLIST, known) + SyncLog.ofKindExcept(SyncKinds.ACCOUNT, known)
        override fun append(kind: String, payloads: List<Any>) {
            SyncLog.appendBatch(payloads.map { SyncLog.BatchItem(kind = kind, payload = it, timestampMs = System.currentTimeMillis()) })
        }
    })

    private fun LocalTrack.toSynced(addedAt: Long) = SyncedSong(
        id = id, addedAt = addedAt, title = title, artist = artist, artworkUrl = artworkUrl.takeIf { it.startsWith("http") },
        durationMs = duration, source = source, permalinkUrl = permalinkUrl, ownerId = ownerId,
    )

    private fun Track.toSynced() = SyncedSong(
        id = id, title = title, artist = displayArtist.ifBlank { user?.username.orEmpty() }, artworkUrl = fullResArtwork.takeIf { it.startsWith("http") },
        durationMs = actualDurationMs, source = source, permalinkUrl = permalinkUrl,
    )

    private fun SyncedSong.toLocal() = LocalTrack(
        id = id, title = title.orEmpty(), artist = artist.orEmpty(), artworkUrl = artworkUrl.orEmpty(), duration = durationMs,
        localAudioPath = "", localArtworkPath = "", source = source?.takeIf { it.isNotBlank() } ?: "soundcloud", permalinkUrl = permalinkUrl, ownerId = ownerId,
    )

    private fun SyncedSong.toTrack() = Track(
        id = id, title = title, artworkUrl = artworkUrl, durationMs = durationMs, user = User(0, artist, null),
        source = source?.takeIf { it.isNotBlank() } ?: "soundcloud", permalinkUrl = permalinkUrl,
    )

    val enabled: Boolean get() = PlayerPreferences(app).getSyncPlaylistsEnabled()

    @Volatile private var capturedAtMs = 0L
    @Volatile private var capturedAs = ""

    /** Before each exchange. A long one asks again for every batch, with nothing new to find in between. */
    suspend fun capture(force: Boolean = false) {
        if (!enabled || SyncLog.sessionPaused) return
        if (!force && capturedAs == SyncLog.deviceId && System.currentTimeMillis() - capturedAtMs < 3_000) return
        capturedAs = SyncLog.deviceId
        capturedAtMs = System.currentTimeMillis()
        safely("capture") { sync.capture() }
    }

    suspend fun project() {
        if (enabled && !SyncLog.sessionPaused) sync.project()
    }

    /** After an exchange, apart from it: this one waits on SoundCloud. Signing in since the last one changes what is shown, too. */
    fun publishSoon() = publishSoon(retries = 3)

    private fun publishSoon(retries: Int) {
        if (!enabled || SyncLog.sessionPaused || publishing?.isActive == true) return
        retry?.cancel()
        publishing = scope.launch {
            safely("replay") { SyncApply.replayPlaylists() }
            safely("publish") {
                if (sync.publish()) SyncScheduler.triggerImmediateSync("playlists of the account")
                // Otherwise it would wait for the next exchange, minutes away.
                if (retries > 0 && sync.hasMoreToPublish()) retry = scope.launch { delay(RETRY_MS); publishSoon(retries - 1) }
            }
        }
    }

    /** Just over the minute during which a playlist edited here is not read again. */
    private const val RETRY_MS = 65_000L
    @Volatile private var retry: Job? = null

    @Volatile private var publishing: Job? = null

    fun isCopy(playlistId: Long) = sync.isCopy(playlistId)

    // The user's own edits. Logged even with the setting off, so that turning it back on does not undo them.
    suspend fun added(playlistId: Long, songIds: Collection<Long>) = edited { sync.added(playlistId, songIds) }
    suspend fun removed(playlistId: Long, songId: Long) = edited { sync.removed(playlistId, songId) }
    suspend fun reordered(playlistId: Long) = edited { sync.reordered(playlistId) }
    suspend fun renamed(playlistId: Long, title: String) = edited { sync.renamed(playlistId, title) }
    suspend fun deleted(playlistId: Long) = edited { sync.deleted(playlistId) }
    suspend fun moved(playlistId: Long, onlineId: Long) = edited { sync.moved(playlistId, onlineId) }
    suspend fun leftHere(playlistId: Long) = safely("leave") { sync.leftHere(playlistId) }

    private suspend fun edited(block: suspend () -> Unit) {
        safely("edit", block)
        if (enabled) SyncScheduler.requestSync("playlist edited")
    }

    /** An edit of the library must go through whatever happens to the log. */
    private suspend fun safely(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            NetLog.w("sync", "Playlists: $what failed", failure)
        }
    }
}
