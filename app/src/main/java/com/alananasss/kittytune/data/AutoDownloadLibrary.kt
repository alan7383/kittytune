package com.alananasss.kittytune.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.getPlaylistMobile
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the likes and the chosen playlists downloaded: what is added to them is fetched, what leaves them is removed
 * again a little later. Off until someone turns it on.
 *
 * [AutoDownloader] decides what to do; this is where it meets the app: when to look again, the network, the settings.
 */
object AutoDownloadLibrary {
    /** Its place among [DownloadManager.batches]. */
    const val BATCH_ID = Long.MIN_VALUE

    /** Lets a burst of likes settle, as SoundCloud's app does. */
    private const val SETTLE_MS = 3_000L
    private const val LOOK_AGAIN_MS = 30 * 60_000L
    private const val RETRY_MS = 15 * 60_000L
    private const val LIKES_FRESH_MS = 15 * 60_000L
    private const val PLAYLIST_FRESH_MS = 10 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Asked for by screens and by [DownloadManager] too, whether or not [start] ran yet.
    private val app: Context get() = com.alananasss.kittytune.KittyTuneApp.instance
    private val store by lazy {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        AutoDownloadStore({ prefs.getString("state", null) }, { prefs.edit().putString("state", it).apply() })
    }
    private val api: SoundCloudApi by lazy { RetrofitClient.create(app) }
    internal const val PREFS = "auto_downloads"
    private val signals = Channel<Unit>(Channel.CONFLATED)
    private val started = AtomicBoolean()

    /** The lists or the settings changed: the round under way starts over. */
    @Volatile
    private var changed = false

    /** Stopped by the user; lasts until something is switched or the app starts again. */
    @Volatile
    private var held = false

    private val _report = MutableStateFlow(AutoDownloadReport(AutoDownloadStatus.OFF))
    val report = _report.asStateFlow()
    private val rounds = MutableStateFlow(0)

    /** The playlists kept downloaded, by id, with their titles. */
    val playlists: Flow<Map<Long, String>> get() = store.state.map { s -> s.playlists.mapValues { it.value.title } }.distinctUntilChanged()
    val likesOn: Flow<Boolean> get() = store.state.map { isLikesOn(it) }.distinctUntilChanged()
    val isOn: Boolean get() = store.value.isOn
    fun isLikesOn(): Boolean = isLikesOn(store.value)
    fun isPlaylistOn(id: Long): Boolean = id in store.value.playlists

    private fun isLikesOn(state: AutoDownloadState) = accountId()?.let { it in state.likesOf } == true

    /** 0 for a guest, null while nobody is known to be signed in. */
    private fun accountId(): Long? {
        val token = TokenManager(app)
        if (token.isGuestMode()) return 0L
        return PlayerPreferences(app).getCachedUserId().takeIf { it > 0L }
    }

    fun setLikes(on: Boolean) {
        val account = accountId() ?: return
        if (on == (account in store.value.likesOf) && !(on && held)) return
        store.update { state ->
            if (on) state.copy(likesOf = state.likesOf + account, declined = emptySet(), failures = emptyMap())
            // The files stay, as the user's own; the ones a playlist holds go on being looked after.
            else state.copy(
                likesOf = state.likesOf - account,
                owned = state.owned.filterKeys { id -> state.playlists.values.any { id in it.trackIds.orEmpty() } },
            )
        }
        settingChanged()
    }

    fun keepPlaylist(playlist: Playlist) {
        if (playlist.id == 0L) return
        store.update { state ->
            state.copy(
                playlists = state.playlists + (playlist.id to AutoPlaylist(playlist.id, playlist.title.orEmpty(), playlist.artworkUrl ?: playlist.calculatedArtworkUrl)),
                // Asked for as a whole, songs deleted earlier included.
                declined = emptySet(),
                failures = emptyMap(),
            )
        }
        settingChanged()
    }

    /** With [on] false the playlist is no longer kept up; its files stay unless they are removed as well. */
    fun setPlaylist(id: Long, on: Boolean) {
        if (on || id !in store.value.playlists) return
        downloader.drop(id)
        settingChanged()
    }

    fun turnOff() {
        if (!store.value.isOn) return
        store.update { AutoDownloadState(account = it.account) }
        settingChanged()
    }

    /** Whether one of the lists kept downloaded holds this song. */
    internal fun keeps(trackId: Long): Boolean {
        val state = store.value
        if (!state.isOn) return false
        return (isLikesOn(state) && LikeRepository.isTrackLiked(trackId)) || state.playlists.values.any { trackId in it.trackIds.orEmpty() }
    }

    /** Downloaded on purpose: never to be removed by itself, whatever happens to the lists. */
    internal fun takenByHand(ids: Collection<Long>) {
        store.update { state ->
            state.copy(owned = state.owned - ids.toSet(), declined = state.declined - ids.toSet(), failures = state.failures - ids.toSet())
        }
    }

    /** Deleted on purpose: not to be fetched right back. */
    internal fun deletedByHand(id: Long) {
        val declined = keeps(id)
        store.update { state -> state.copy(owned = state.owned - id, declined = if (declined) state.declined + id else state.declined) }
    }

    internal fun stoppedByHand() {
        held = true
    }

    internal fun playlistChanged(id: Long) {
        if (id !in store.value.playlists) return
        read.remove(id)
        lookAgain(changed = true)
    }

    /** The limit or the network to use changed. */
    fun settingChanged() {
        held = false
        watchNetwork()
        if (!store.value.isOn) {
            _report.value = AutoDownloadReport(AutoDownloadStatus.OFF)
            DownloadManager.endBatch(BATCH_ID)
        }
        lookAgain(changed = true)
        AutoDownloadJob.arrange(app, isOn, unfinished = isOn)
    }

    private fun lookAgain(changed: Boolean) {
        if (changed) this.changed = true
        signals.trySend(Unit)
    }

    /** Once, when the app starts. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        watchNetwork()
        scope.launch { rounds() }
        scope.launch {
            LikeRepository.likedTracks.map { tracks -> tracks.mapTo(HashSet()) { it.id } }.distinctUntilChanged().drop(1).collect {
                if (isLikesOn()) lookAgain(changed = true)
            }
        }
        scope.launch {
            // A playlist that lives on this device only has nobody else to say it changed.
            @OptIn(FlowPreview::class)
            DownloadManager.libraryUpdated.debounce(2_000).collect {
                val changed = store.value.playlists.values.any { kept ->
                    kept.id < 0 && kept.trackIds != null && AppDatabase.getDatabase(app).downloadDao().getTracksForPlaylistSync(kept.id).map { it.id }.toSet() != kept.trackIds.toSet()
                }
                if (changed) lookAgain(changed = true)
            }
        }
        if (store.value.isOn) lookAgain(changed = false)
    }

    private suspend fun rounds() {
        var wait: Long? = null
        while (true) {
            if (wait == null) signals.receive() else withTimeoutOrNull(wait) { signals.receive() }
            delay(SETTLE_MS)
            signals.tryReceive()
            changed = false
            val result = try {
                downloader.round(isChanged = { changed }, isStopped = { held })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("AutoDownload", "Round failed", e)
                AutoDownloadReport(AutoDownloadStatus.RETRYING)
            }
            _report.value = result
            rounds.value++
            AutoDownloadJob.arrange(app, isOn, unfinished = result.status in UNFINISHED)
            wait = when (result.status) {
                AutoDownloadStatus.CHANGED -> 0L
                AutoDownloadStatus.OFF, AutoDownloadStatus.STOPPED -> null
                else -> {
                    val usual = if (result.status == AutoDownloadStatus.RETRYING) RETRY_MS else LOOK_AGAIN_MS
                    val due = result.nextCheckAt?.minus(System.currentTimeMillis()) ?: usual
                    minOf(usual, due).coerceAtLeast(1_000L)
                }
            }
        }
    }

    /** The ends of a round after which Android should start the app again for the rest. */
    private val UNFINISHED = setOf(
        AutoDownloadStatus.CHANGED, AutoDownloadStatus.OFFLINE, AutoDownloadStatus.WAITING_FOR_WIFI, AutoDownloadStatus.RETRYING,
    )

    /** One round, for [AutoDownloadJob]. Whether there is something left that another try could bring. */
    internal suspend fun runOnce(): Boolean {
        val before = rounds.value
        lookAgain(changed = false)
        rounds.first { it > before && _report.value.status != AutoDownloadStatus.CHANGED }
        return _report.value.status in UNFINISHED
    }

    private fun networkNow(): AutoNetwork {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val network = manager?.getNetworkCapabilities(manager.activeNetwork)
        return autoNetwork(
            online = network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            metered = network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true,
            cellular = network?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            wifiOnly = DownloadWifiOnly.isOn,
        )
    }

    private val watching = AtomicBoolean()

    /** From the first time something is on: a phone that never uses this keeps nothing running for it. */
    @SuppressLint("MissingPermission")
    private fun watchNetwork() {
        if (!store.value.isOn || !watching.compareAndSet(false, true)) return
        runCatching {
            app.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                private var last: AutoNetwork? = null
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = look()
                override fun onLost(network: Network) = look()
                private fun look() {
                    val now = networkNow()
                    if (now == last) return
                    last = now
                    // Off the Wi-Fi: not one more byte, the song under way included.
                    if (now != AutoNetwork.READY) DownloadManager.endBatch(BATCH_ID) else if (store.value.isOn) lookAgain(changed = false)
                }
            })
        }.onFailure { watching.set(false) }
    }

    private class ReadPlaylist(val content: AutoPlaylistContent.Loaded, val at: Long)

    private val read = ConcurrentHashMap<Long, ReadPlaylist>()
    @Volatile
    private var likesReadAt = 0L

    private val port = object : AutoDownloadPort {
        override fun accountId(): Long? = this@AutoDownloadLibrary.accountId()

        override suspend fun likes(): AutoList {
            LikeRepository.awaitReady()
            val guest = accountId() == 0L
            val age = System.currentTimeMillis() - likesReadAt
            if (!guest && (age !in 0..LIKES_FRESH_MS || (!LikeRepository.isInStepWithSoundCloud && age > 60_000L))) {
                likesReadAt = System.currentTimeMillis()
                LikeRepository.refreshFromSoundCloud()
            }
            // Read after the list: an account signing out in between must not make an empty list look whole.
            val tracks = LikeRepository.likedTracks.value
            return AutoList(tracks, complete = LikeRepository.isReady && (guest || LikeRepository.isInStepWithSoundCloud))
        }

        override suspend fun playlist(playlist: AutoPlaylist): AutoPlaylistContent {
            read[playlist.id]?.takeIf { System.currentTimeMillis() - it.at in 0..PLAYLIST_FRESH_MS }?.let { return it.content }
            val content = if (playlist.id < 0) localPlaylist(playlist.id) else soundCloudPlaylist(playlist)
            if (content is AutoPlaylistContent.Loaded && playlist.id > 0) read[playlist.id] = ReadPlaylist(content, System.currentTimeMillis())
            return content
        }

        override suspend fun savedIds(): Set<Long> = AppDatabase.getDatabase(app).downloadDao().getAllTracksList().mapTo(HashSet()) { it.id }

        override suspend fun remove(ids: List<Long>): List<Long> {
            val gone = ids - setOfNotNull(MusicManager.currentTrackFlow.value?.id)
            if (gone.isNotEmpty()) DownloadManager.dropDownloads(gone)
            return gone
        }

        override suspend fun network(fresh: Boolean): AutoNetwork = networkNow()

        override suspend fun hasRoom(track: Track): Boolean = DownloadManager.hasEnoughFreeStorage() && DownloadStorageLimit.hasRoom(track)

        override suspend fun download(tracks: List<AutoTrack>, mayStart: suspend (Track) -> Boolean, onDone: suspend (Track, Boolean) -> Unit) =
            DownloadManager.downloadAutomatically(tracks, mayStart, onDone)
    }

    private suspend fun localPlaylist(id: Long): AutoPlaylistContent {
        val dao = AppDatabase.getDatabase(app).downloadDao()
        val saved = dao.getPlaylist(id) ?: return AutoPlaylistContent.Gone
        val tracks = dao.getTracksForPlaylistSync(id).map { local ->
            Track(
                id = local.id,
                title = local.title,
                artworkUrl = local.artworkUrl,
                durationMs = local.duration,
                user = User(0, local.artist, null),
                source = local.source,
                permalinkUrl = local.permalinkUrl,
            )
        }
        dao.setPlaylistDownloaded(id, true)
        return AutoPlaylistContent.Loaded(AutoList(tracks, complete = true), DownloadManager.folderOf(Playlist(id, saved.title, null, null, null, null, null)))
    }

    private suspend fun soundCloudPlaylist(kept: AutoPlaylist): AutoPlaylistContent {
        val head = try {
            api.getPlaylistMobile(kept.id, forceRefresh = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: retrofit2.HttpException) {
            return if (e.code() == 404) AutoPlaylistContent.Gone else AutoPlaylistContent.Unknown
        } catch (e: Exception) {
            return AutoPlaylistContent.Unknown
        }
        var complete = PlaylistTrackEdits.isComplete(head.trackCount, head.tracks)
        val tracks = head.tracks.orEmpty().toMutableList()
        for (partId in PlaylistPartsStore.partsOf(kept.id)) {
            val part = try {
                api.getPlaylistMobile(partId, forceRefresh = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (part == null || !PlaylistTrackEdits.isComplete(part.trackCount, part.tracks)) complete = false
            tracks += part?.tracks.orEmpty()
        }
        val all = tracks.distinctBy { it.id }
        val playlist = head.copy(tracks = null)
        // Written again only when something moved: every write makes the library draw itself anew.
        val dao = AppDatabase.getDatabase(app).downloadDao()
        if (dao.getPlaylist(kept.id)?.isDownloaded != true || all.map { it.id } != kept.trackIds) {
            DownloadManager.storeAutomaticPlaylist(playlist, all, complete)
        }
        return AutoPlaylistContent.Loaded(AutoList(all, complete), DownloadManager.folderOf(playlist))
    }

    private val downloader by lazy { AutoDownloader(port, store) { _report.value = it } }
}

/** How much of the disk the downloads may take, the ones asked for included. */
object DownloadStorageLimit {
    /** What the settings offer, in gigabytes as Android counts them; 0 is no limit. */
    val CHOICES = listOf(0, 1, 2, 5, 10, 20, 50, 100)

    private val sizes = ConcurrentHashMap<String, Long>()
    private val budget = StorageBudget(limit = { limitBytes }, used = ::usedBytes)

    private val app get() = com.alananasss.kittytune.KittyTuneApp.instance
    private val prefs get() = app.getSharedPreferences(AutoDownloadLibrary.PREFS, Context.MODE_PRIVATE)

    var gigabytes: Int
        get() = prefs.getInt("limit_gb", 0).coerceAtLeast(0)
        set(value) {
            prefs.edit().putInt("limit_gb", value).apply()
            AutoDownloadLibrary.settingChanged()
        }

    val limitBytes: Long get() = gigabytes * 1_000_000_000L

    internal suspend fun hasRoom(track: Track) = budget.hasRoom(track.id, StorageBudget.estimate(track.actualDurationMs))
    internal suspend fun reserve(track: Track) = budget.reserve(track.id, StorageBudget.estimate(track.actualDurationMs))
    internal fun release(id: Long) = budget.release(id)

    suspend fun usedBytes(): Long {
        val rows = AppDatabase.getDatabase(app).downloadDao().getAllTracksList().filterNot { it.isUserLocalMedia }.distinctBy { it.localAudioPath }
        val files = rows.filterNot { it.localAudioPath.startsWith(PROTECTED) }
            .sumOf { row -> sizes.getOrPut("${row.localAudioPath}|${row.downloadedAt}") { sizeOf(row.localAudioPath) } }
        // Protected songs have no file of their own: they share one folder.
        return if (rows.any { it.localAudioPath.startsWith(PROTECTED) }) files + protectedBytes() else files
    }

    private const val PROTECTED = "exo_cache://"

    private fun protectedBytes(): Long = listOf(app.cacheDir, app.filesDir)
        .sumOf { dir -> File(dir, "exo_offline_cache").walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    private fun sizeOf(path: String): Long = runCatching {
        if (path.startsWith("content://")) {
            app.contentResolver.openAssetFileDescriptor(Uri.parse(path), "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
        } else File(path).length()
    }.getOrDefault(0L)
}

/** Whether the automatic downloads wait for a Wi-Fi network. What is downloaded by hand starts at once either way. */
object DownloadWifiOnly {
    private val prefs get() = com.alananasss.kittytune.KittyTuneApp.instance.getSharedPreferences(AutoDownloadLibrary.PREFS, Context.MODE_PRIVATE)

    var isOn: Boolean
        get() = prefs.getBoolean("wifi_only", true)
        set(value) {
            prefs.edit().putBoolean("wifi_only", value).apply()
            AutoDownloadLibrary.settingChanged()
        }
}

/** A Wi-Fi shared from a phone counts as metered: that is mobile data all the same. */
internal fun autoNetwork(online: Boolean, metered: Boolean, cellular: Boolean, wifiOnly: Boolean): AutoNetwork = when {
    !online -> AutoNetwork.OFFLINE
    wifiOnly && (metered || cellular) -> AutoNetwork.WAITING_FOR_WIFI
    else -> AutoNetwork.READY
}
