package com.alananasss.kittytune.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alananasss.kittytune.data.local.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DownloadSummaryDeviceTest {
    @Test fun summariesCountDownloadedMembersButKeepFirstArtwork() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.downloadDao()
            for (id in 1L..3L) {
                dao.insertPlaylist(LocalPlaylist(id, "album", "artist", "", 0, addedAt = id, isDownloaded = id == 3L))
            }
            dao.insertTrack(LocalTrack(1, "one", "artist", "remote", 100, "", "local"))
            dao.insertTrack(LocalTrack(2, "two", "artist", "other", 100, "audio", ""))
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(1, 1, 1))
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(1, 2, 2))
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(2, 2, 1))
            val summaries = dao.downloadedPlaylistSummaries()
            assertEquals(listOf(2L, 1L), summaries.map { it.id })
            assertEquals(listOf(1, 1), summaries.map { it.downloadedCount })
            assertEquals(listOf("other", "local"), summaries.map { it.firstArt })
        } finally {
            db.close()
        }
    }
}
