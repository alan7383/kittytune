package com.alananasss.kittytune.data

import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.HistoryItem
import com.alananasss.kittytune.data.local.LocalPlaylist
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime

@RunWith(AndroidJUnit4::class)
class HistoryArtworkDeviceTest {
    @Test fun projectedBatchesMatchOriginalCoversAcrossBindLimitAndUpdates() = runBlocking {
        val queries = AtomicInteger()
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .setQueryCallback({ sql, _ ->
                if (sql.trimStart().startsWith("SELECT", true) && sql.contains("downloaded_playlists")) queries.incrementAndGet()
            }, Executor { it.run() }).build()
        try {
            val dao = db.downloadDao()
            repeat(990) { i -> dao.insertPlaylist(LocalPlaylist(-(i+1L), "Playlist $i", "Artist", "art/$i", 50,
                localCoverPath = when(i % 3) { 0 -> "/covers/$i"; 1 -> ""; else -> null })) }
            val items = (1L..1000).map { HistoryItem("playlist:$it", -it, "Title $it", "Artist",
                if (it % 2 == 0L) "https://picsum.photos/1" else "existing", "PLAYLIST", it) }
            repeat(3) { round ->
                var legacy = emptyList<HistoryItem>(); var next = emptyList<HistoryItem>()
                var legacyNs = 0L; var nextNs = 0L
                suspend fun old() {
                    queries.set(0)
                    legacyNs = measureNanoTime {
                        legacy = items.map { item ->
                            val local = dao.getPlaylist(item.numericId)
                            if (local?.localCoverPath?.isNotEmpty() == true) item.copy(imageUrl = local.localCoverPath)
                            else if (item.imageUrl.contains("picsum.photos")) item.copy(imageUrl = local?.artworkUrl?.takeIf { !it.contains("picsum.photos") } ?: "")
                            else item
                        }
                    }
                    assertEquals(1000, queries.get())
                }
                suspend fun batch() {
                    queries.set(0)
                    nextNs = measureNanoTime { next = prepareHistoryArtwork(items, dao::getHistoryPlaylistArtwork) }
                    assertEquals(2, queries.get())
                }
                if (round % 2 == 0) { old(); batch() } else { batch(); old() }
                assertEquals(legacy, next)
                Log.i("HistoryCoverBench", "round=$round rows=1000 queries=1000->2 before_ns=$legacyNs after_ns=$nextNs")
                val local = dao.getPlaylist(-1)!!
                dao.updatePlaylist(local.copy(localCoverPath = "/changed/$round"))
            }
        } finally { db.close() }
    }
}
