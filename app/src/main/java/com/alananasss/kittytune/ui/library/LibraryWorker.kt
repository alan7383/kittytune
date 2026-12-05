package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LibraryItemMeta
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** Install the finally before switching contexts: cancellation may occur immediately after acquire. */
internal suspend fun runLibraryHydration(
    acquire: () -> Boolean,
    release: () -> Unit,
    work: suspend () -> Unit,
    main: CoroutineDispatcher = Dispatchers.Main,
) {
    var acquired = false
    try {
        withContext(main) { acquired = acquire() }
        if (acquired) work()
    } finally {
        if (acquired) withContext(NonCancellable + main) { release() }
    }
}

/** Capture inputs on Main, compute off Main, publish on the collector's context.
 * The final identity check also covers changes whose snapshot notification is still queued.
 */
internal suspend fun <I, O> collectLibraryResults(
    inputs: Flow<I>,
    isCurrent: (I) -> Boolean,
    compute: suspend (I) -> O,
    publish: (O) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    inputs.collectLatest { input ->
        val result = withContext(dispatcher) { compute(input) }
        if (isCurrent(input)) publish(result)
    }
}

/** Bound cancellation latency without a Job lookup on every sorting comparison. */
private suspend fun cancellationCheckpoint(): () -> Unit {
    val context = currentCoroutineContext()
    context.ensureActive()
    var steps = 0
    return { if (++steps and 255 == 0) context.ensureActive() }
}

internal class LibraryBuildRequest(
    private val online: List<LibraryItem>, private val local: List<LibraryItem>,
    private val artists: List<LibraryItem>, private val folders: List<LibraryFolder>,
    private val metas: Map<String, LibraryItemMeta>, private val deletedIds: Set<Long>,
) {
    suspend fun build(): List<LibraryItem> {
        return buildLibraryItems(online, local, artists, folders, metas, deletedIds, cancellationCheckpoint())
    }
}

// Collection identity is intentional: comparing data classes here could traverse thousands of
// embedded tracks on Main. All inputs are snapshots whose owners replace, rather than mutate, them.
internal class LibraryDisplayRequest(
    private val items: List<LibraryItem>, private val metas: Map<String, LibraryItemMeta>,
    private val likedIds: Set<Long>, private val manualOrder: List<String>, private val query: LibraryQuery,
) {
    val folderId get() = query.currentFolderId

    fun sameInputs(other: LibraryDisplayRequest) = items === other.items && metas === other.metas &&
        likedIds === other.likedIds && manualOrder === other.manualOrder && query == other.query

    suspend fun select(): List<LibraryItem> {
        return selectLibraryItems(items, metas, likedIds, manualOrder, query, cancellationCheckpoint())
    }
}

internal class LibraryUploadsRequest(
    private val tracks: List<Track>, private val query: String,
    private val privacy: UploadsPrivacyFilter, private val sort: UploadsSortOption,
) {
    fun sameInputs(other: LibraryUploadsRequest) = tracks === other.tracks && query == other.query &&
        privacy == other.privacy && sort == other.sort

    suspend fun select(): List<Track> {
        return selectLibraryUploads(tracks, query, privacy, sort, cancellationCheckpoint())
    }
}

internal fun selectLibraryUploads(
    tracks: List<Track>, query: String, privacy: UploadsPrivacyFilter, sort: UploadsSortOption,
    checkpoint: () -> Unit = {},
): List<Track> {
    val blank = query.isBlank()
    val filtered = tracks.filter {
        checkpoint()
        val matchesSearch = blank || it.title?.contains(query, ignoreCase = true) == true ||
            it.user?.username?.contains(query, ignoreCase = true) == true
        val isPrivate = it.sharing?.equals("private", ignoreCase = true) == true
        matchesSearch && when (privacy) {
            UploadsPrivacyFilter.ALL -> true
            UploadsPrivacyFilter.PUBLIC -> !isPrivate
            UploadsPrivacyFilter.PRIVATE -> isPrivate
        }
    }
    return when (sort) {
        UploadsSortOption.RECENTLY_ADDED -> filtered
        UploadsSortOption.FIRST_ADDED -> filtered.asReversed()
        UploadsSortOption.TITLE -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
            checkpoint(); it.title.orEmpty()
        })
        UploadsSortOption.ARTIST -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
            checkpoint(); it.user?.username.orEmpty()
        })
    }
}

/** Main-confined state: a delayed disk read must not undo newer network data, edits or deletions. */
internal class LibraryUploadsState {
    var tracks: List<Track> = emptyList()
        private set
    private var restored = false
    private val pendingEdits = LinkedHashMap<Long, Track?>()
    var editedDuringRestore = false
        private set

    fun restore(cached: List<Track>): Boolean {
        if (restored) return false
        restored = true
        editedDuringRestore = pendingEdits.isNotEmpty()
        tracks = if (pendingEdits.isEmpty()) cached else cached.mapNotNull {
            if (pendingEdits.containsKey(it.id)) pendingEdits[it.id] else it
        }
        pendingEdits.clear()
        return true
    }

    fun replace(next: List<Track>) {
        restored = true
        pendingEdits.clear()
        tracks = next
    }

    fun update(track: Track): Boolean {
        if (!restored) pendingEdits[track.id] = track
        val index = tracks.indexOfFirst { it.id == track.id }
        if (index < 0) return false
        tracks = tracks.toMutableList().apply { set(index, track) }
        return true
    }

    fun delete(id: Long): Boolean {
        if (!restored) pendingEdits[id] = null
        val index = tracks.indexOfFirst { it.id == id }
        if (index < 0) return false
        tracks = tracks.toMutableList().apply { removeAt(index) }
        return true
    }
}
