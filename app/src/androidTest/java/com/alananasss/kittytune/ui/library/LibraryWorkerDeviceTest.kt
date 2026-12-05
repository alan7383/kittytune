package com.alananasss.kittytune.ui.library

import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class LibraryWorkerDeviceTest {
    @Test fun rapidSearchCancelsOldWorkAndPublishesOnMain() = runBlocking {
        withTimeout(15_000) {
            val search = mutableStateOf("old")
            val started = CompletableDeferred<Unit>()
            val published = CompletableDeferred<String>()
            val publications = AtomicInteger()
            val job = launch(Dispatchers.Main) {
                collectLibraryResults(snapshotFlow { search.value }, { it == search.value }, {
                    assertNotEquals(Looper.getMainLooper(), Looper.myLooper())
                    if (it == "old") {
                        started.complete(Unit)
                        awaitCancellation()
                    }
                    it
                }, {
                    assertEquals(Looper.getMainLooper(), Looper.myLooper())
                    publications.incrementAndGet()
                    published.complete(it)
                })
            }
            try {
                started.await()
                withContext(Dispatchers.Main) {
                    search.value = "new"
                    Snapshot.sendApplyNotifications()
                }
                assertEquals("new", published.await())
                assertEquals(1, publications.get())
            } finally { job.cancelAndJoin() }
        }
    }

    @Test fun realLibrarySelectionRunsOffMainWithStableOrder() = runBlocking {
        withTimeout(15_000) {
            val items = List(2000) { i -> LibraryItem.PlaylistItem(
                Playlist(i.toLong(), "Playlist $i", null, null, 0, User(1, "Artist", null)), i.toLong()) }
            val query = mutableStateOf(LibraryQuery(searchQuery = "Playlist 19"))
            val published = CompletableDeferred<List<LibraryItem>>()
            val job = launch(Dispatchers.Main) {
                collectLibraryResults(snapshotFlow { query.value }, { it == query.value }, {
                    assertNotEquals(Looper.getMainLooper(), Looper.myLooper())
                    LibraryDisplayRequest(items, emptyMap(), emptySet(), emptyList(), it).select()
                }, {
                    assertEquals(Looper.getMainLooper(), Looper.myLooper())
                    published.complete(it)
                })
            }
            try {
                val actual = published.await()
                val expected = items.filter { it.playlist.title!!.contains("Playlist 19") }.sortedByDescending { it.timestamp }
                assertEquals(expected, actual)
            } finally { job.cancelAndJoin() }
        }
    }
}
