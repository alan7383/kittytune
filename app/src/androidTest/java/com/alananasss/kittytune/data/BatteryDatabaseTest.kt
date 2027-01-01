package com.alananasss.kittytune.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alananasss.kittytune.data.local.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BatteryDatabaseTest {
    @Test fun revisionsHistoryAndDownloadMembership() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        try {
            val dao = db.downloadDao()
            val track = LocalTrack(1, "title", "artist", "", 100, "file", "", importRevision = "10:1")
            dao.insertTrack(track)
            assertEquals(1, dao.saveScanResult(1, "file", "10:1", -14f, -1f))
            suspend fun refresh(revision: String?) {
                dao.refreshImportedMetadata(1, "file", "new", "artist", 100, "", "", revision)
            }
            refresh("10:1")
            assertEquals(-14f, dao.getTrack(1)?.lufs)
            refresh("10:2")
            assertNull(dao.getTrack(1)?.lufs)
            assertEquals(0, dao.saveScanResult(1, "file", "10:1", -15f, -2f))
            assertEquals(1, dao.saveScanResult(1, "file", "10:2", -70f, -120f))
            assertTrue(dao.getTracksWithNullLufs().isEmpty())
            assertTrue(dao.scannedLevels().isEmpty())
            refresh(null)
            assertEquals(1, dao.getTracksWithNullLufs().size)

            val list = LocalPlaylist(2, "p", "a", "", 1, addedAt = 1)
            dao.insertPlaylist(list)
            dao.insertPlaylist(list.copy(id = 3, isDownloaded = true, addedAt = 2))
            dao.insertPlaylist(list.copy(id = 4))
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(2, 1))
            assertEquals(listOf(3L, 2L), dao.getDownloadedPlaylists().first().map { it.id })

            val row = HistoryItem("track:1", 1, "t", "a", "", "TRACK", timestamp = 10)
            dao.insertHistoryList(listOf(row, row.copy(timestamp = 1)))
            dao.insertHistoryList(listOf(row.copy(timestamp = 9)))
            assertEquals(10L, dao.getHistory().first().single().timestamp)
        } finally {
            db.close()
        }
    }
}
