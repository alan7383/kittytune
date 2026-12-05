package com.alananasss.kittytune.ui.library

import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalPlaylist
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime

@RunWith(AndroidJUnit4::class)
class LibraryCoverQueryDeviceTest {
    @Test fun oneSnapshotPreservesCoverOverridesWithoutPerPlaylistRoundTrips() = runBlocking {
        val selects = AtomicInteger()
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .setQueryCallback({ sql, _ ->
                if (sql.trimStart().startsWith("SELECT", true) && sql.contains("downloaded_playlists")) selects.incrementAndGet()
            }, Executor { it.run() }).build()
        try {
            val dao = db.downloadDao()
            repeat(300) { i -> dao.insertPlaylist(LocalPlaylist(i.toLong(), "Playlist $i", "Artist", "remote", 0,
                localCoverPath = when (i % 3) { 0 -> "/covers/$i.jpg"; 1 -> ""; else -> null })) }
            val ids = (0L..349L).toList() // Includes remote playlists without a local override.
            repeat(3) { round ->
                var legacy = emptyList<String?>()
                var batched = emptyList<String?>()
                var legacyNs = 0L
                var batchedNs = 0L
                suspend fun legacyRead() {
                    selects.set(0)
                    legacyNs = measureNanoTime { legacy = ids.map { dao.getPlaylist(it)?.localCoverPath } }
                    assertEquals(ids.size, selects.get())
                }
                suspend fun batchRead() {
                    selects.set(0)
                    batchedNs = measureNanoTime {
                        val localById = dao.getAllPlaylistsList().associateBy { it.id }
                        batched = ids.map { localById[it]?.localCoverPath }
                    }
                    assertEquals(1, selects.get())
                }
                if (round % 2 == 0) { legacyRead(); batchRead() } else { batchRead(); legacyRead() }
                assertEquals(legacy, batched)
                Log.i("LibraryWorkerBench", "cover_round=$round remote_cards=${ids.size} local_rows=300 legacy_ns=$legacyNs batch_ns=$batchedNs queries=350->1")
            }
        } finally { db.close() }
    }
}
