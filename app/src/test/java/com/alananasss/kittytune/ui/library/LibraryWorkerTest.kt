package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LibraryItemMeta
import com.alananasss.kittytune.data.local.LocalArtist
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors

internal fun upload(id: Long, title: String? = "Track $id", sharing: String? = null) =
    Track(id, title, null, 1000, User(7, "Author ${id % 3}", null), sharing = sharing)

internal fun libraryFixture(size: Int): List<LibraryItem> = List(size) { i ->
    when (i % 11) {
        0 -> LibraryItem.FolderItem(LibraryFolder(i.toLong(), "Folder ${i % 9}",
            if (i % 2 == 0) null else 11L, i % 3 == 0, i.toLong()), 0, 0)
        1 -> LibraryItem.ArtistItem(LocalArtist(i.toLong(), "Artist ${i % 7}", "", 5, i.toLong()), i.toLong())
        else -> LibraryItem.PlaylistItem(Playlist(i.toLong(), if (i % 5 == 0) null else "Playlist ${i % 20}",
            null, null, 1, if (i % 13 == 0) null else User((i % 3).toLong(), "Author ${i % 5}", null),
            tracks = listOf(upload(i.toLong())), isAlbum = i % 3 == 0,
            permalinkUrl = when (i % 7) { 0 -> "artist-stations:$i"; 1 -> "track-stations:$i"; else -> null }),
            (i % 17).toLong(), isPinned = i % 6 == 0)
    }
}

class LibraryWorkerTest {
    @Test fun `cancellation immediately after acquiring hydration still clears syncing`() = runBlocking {
        val owner = Job()
        var syncing = false
        var ran = false
        try {
            withContext(owner) {
                runLibraryHydration(acquire = { syncing = true; owner.cancel(); true },
                    release = { syncing = false }, work = { ran = true }, main = Dispatchers.Unconfined)
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        assertFalse(syncing)
        assertFalse(ran)
    }

    @Test fun `hydration only releases its own acquisition and releases on failure`() = runBlocking {
        var releases = 0
        runLibraryHydration({ false }, { releases++ }, { fail("Not acquired") }, Dispatchers.Unconfined)
        assertEquals(0, releases)
        try {
            runLibraryHydration({ true }, { releases++ }, { error("failed request") }, Dispatchers.Unconfined)
        } catch (_: IllegalStateException) { }
        assertEquals(1, releases)
    }

    @Test fun `selection matches original for every filter sort folder and ownership combination`() {
        val items = libraryFixture(83)
        val metas = items.filterIndexed { i, _ -> i % 4 == 0 }.associate { it.key to LibraryItemMeta(it.key, 11) }
        val likes = setOf(2L, 3L, 9L, 45L)
        val manual = items.take(20).map { it.key }.reversed()
        for (filter in listOf(null) + LibraryFilter.entries) for (sort in LibrarySortOption.entries - LibrarySortOption.UPDATED)
        for (ownership in OwnershipFilter.entries) for (station in StationFilter.entries)
        for (folder in listOf(null, 11L)) for (search in listOf("", "  ", "pLaY", "Artist", "missing"))
        for (descending in listOf(true, false)) {
            val query = LibraryQuery(folder, search, filter, ownership, station, sort, descending, 2, "Current user")
            assertEquals(query.toString(), legacySelectLibraryItems(items, metas, likes, manual, query),
                selectLibraryItems(items, metas, likes, manual, query))
        }
    }

    @Test fun `rebuild preserves duplicates system playlists counts pins and full track references`() {
        val fixture = libraryFixture(300)
        for (step in 0..15) {
            val online = fixture.filterIsInstance<LibraryItem.PlaylistItem>().mapIndexed { i, item ->
                if (i % 4 == 0) item.copy(playlist = item.playlist.copy(urn = "soundcloud:system-playlists:$i")) else item
            }
            val local = online.filterIndexed { i, _ -> i % 3 == 0 }
            val folders = fixture.filterIsInstance<LibraryItem.FolderItem>().map { it.folder }
            val artists = fixture.filterIsInstance<LibraryItem.ArtistItem>()
            val metas = fixture.associate { it.key to LibraryItemMeta(it.key, if (it.timestamp % 3 == 0L) 11 else null, step % 2 == 0) }
            val deleted = (step..step + 9).map { it.toLong() }.toSet()
            val expected = legacyBuildLibraryItems(online, local, artists, folders, metas, deleted)
            val actual = buildLibraryItems(online, local, artists, folders, metas, deleted)
            assertEquals(expected, actual)
            actual.filterIsInstance<LibraryItem.PlaylistItem>().forEach { item ->
                assertSame(online.first { it.key == item.key }.playlist.tracks, item.playlist.tracks)
            }
        }
    }

    @Test fun `uploads preserve privacy search order nulls and stable ties`() {
        val tracks = listOf(upload(1, "beta"), upload(2, null, "PRIVATE"), upload(3, "Alpha", "public"),
            upload(4, "alpha", "private"), upload(5, "  "))
        for (query in listOf("", " ", "ALPHA", "Author", "missing"))
        for (privacy in UploadsPrivacyFilter.entries) for (sort in UploadsSortOption.entries) {
            val searched = if (query.isBlank()) tracks else tracks.filter {
                it.title?.contains(query, true) == true || it.user?.username?.contains(query, true) == true
            }
            val filtered = when (privacy) {
                UploadsPrivacyFilter.ALL -> searched
                UploadsPrivacyFilter.PUBLIC -> searched.filter { it.sharing?.equals("private", true) != true }
                UploadsPrivacyFilter.PRIVATE -> searched.filter { it.sharing?.equals("private", true) == true }
            }
            val expected = when (sort) {
                UploadsSortOption.RECENTLY_ADDED -> filtered
                UploadsSortOption.FIRST_ADDED -> filtered.reversed()
                UploadsSortOption.TITLE -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.orEmpty() })
                UploadsSortOption.ARTIST -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.user?.username.orEmpty() })
            }
            assertEquals(expected, selectLibraryUploads(tracks, query, privacy, sort))
        }
    }

    @Test fun `late restore cannot resurrect deleted uploads or undo edits`() {
        val state = LibraryUploadsState()
        val original = listOf(upload(1), upload(2), upload(3))
        val updated = upload(1, "Edited")
        state.update(updated)
        state.delete(2)
        state.update(upload(999)) // An update for another user's track must not add an upload.
        assertTrue(state.restore(original))
        assertEquals(listOf(updated, original[2]), state.tracks)
        assertTrue(state.editedDuringRestore)
    }

    @Test fun `network or guest result wins over delayed disk snapshot`() {
        for (fresh in listOf(emptyList(), listOf(upload(7)))) {
            val state = LibraryUploadsState()
            state.delete(1)
            state.replace(fresh)
            assertFalse(state.restore(listOf(upload(1), upload(2))))
            assertSame(fresh, state.tracks)
        }
    }

    @Test fun `edits create detached snapshots and preserve positions`() {
        val state = LibraryUploadsState()
        state.restore(listOf(upload(1), upload(2), upload(3)))
        val old = state.tracks
        assertTrue(state.update(upload(2, "Updated")))
        val edited = state.tracks
        assertTrue(state.delete(1))
        assertEquals(listOf(1L, 2L, 3L), old.map { it.id })
        assertEquals("Track 2", old[1].title)
        assertEquals(listOf(1L, 2L, 3L), edited.map { it.id })
        assertEquals(listOf(2L, 3L), state.tracks.map { it.id })
        assertFalse(state.delete(999))
    }

    @Test fun `work runs off caller and obsolete work is cancelled before publishing`() = runBlocking {
        withTimeout(5000) {
            Executors.newSingleThreadExecutor { Thread(it, "library-test-ui") }.asCoroutineDispatcher().use { ui ->
                val uiThread = withContext(ui) { Thread.currentThread() }
                val input = Channel<Int>(Channel.UNLIMITED)
                val started = CompletableDeferred<Unit>()
                val finished = CompletableDeferred<Int>()
                val published = mutableListOf<Int>()
                val collector = launch(ui) {
                    collectLibraryResults(input.receiveAsFlow(), { true }, compute = {
                        assertNotSame(uiThread, Thread.currentThread())
                        if (it == 1) { started.complete(Unit); awaitCancellation() }
                        it
                    }, publish = {
                        assertSame(uiThread, Thread.currentThread())
                        published.add(it); finished.complete(it)
                    })
                }
                input.send(1); started.await()
                // Caller/UI stays usable while worker is suspended.
                withContext(ui) { input.trySend(2) }
                assertEquals(2, finished.await())
                collector.cancelAndJoin()
                assertEquals(listOf(2), published)
            }
        }
    }

    @Test fun `publication guard rejects input changed before flow delivers notification`() = runBlocking {
        val input = Channel<Int>(Channel.UNLIMITED)
        val computed = CompletableDeferred<Unit>()
        var current = 1
        val published = mutableListOf<Int>()
        val job = launch {
            collectLibraryResults(input.receiveAsFlow(), { it == current }, {
                withContext(coroutineContext) { current = 2 }
                computed.complete(Unit)
                it
            }, { published.add(it) })
        }
        input.send(1); computed.await(); input.close(); job.join()
        assertTrue(published.isEmpty())
    }

    @Test fun `selection supports cooperative CPU cancellation`() {
        var visited = 0
        try {
            selectLibraryItems(libraryFixture(1000), emptyMap(), emptySet(), emptyList(), LibraryQuery()) {
                if (++visited == 20) throw CancellationException("superseded")
            }
            fail("Old query should stop")
        } catch (_: CancellationException) { assertEquals(20, visited) }
    }

    @Test fun `request identity check detects every setting and reference change`() {
        val items = libraryFixture(4)
        val metas = emptyMap<String, LibraryItemMeta>()
        val likes = setOf(1L)
        val order = listOf("a")
        val query = LibraryQuery()
        val request = LibraryDisplayRequest(items, metas, likes, order, query)
        assertTrue(request.sameInputs(LibraryDisplayRequest(items, metas, likes, order, query.copy())))
        assertFalse(request.sameInputs(LibraryDisplayRequest(items.toMutableList(), metas, likes, order, query)))
        assertFalse(request.sameInputs(LibraryDisplayRequest(items, metas, likes, order, query.copy(searchQuery = "x"))))
        assertFalse(request.sameInputs(LibraryDisplayRequest(items, metas, likes, order.toMutableList(), query)))
    }
}
