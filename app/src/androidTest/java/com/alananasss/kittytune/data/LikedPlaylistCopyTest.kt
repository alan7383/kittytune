package com.alananasss.kittytune.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlaylistTrackCrossRef
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LikedPlaylistCopyTest {
    @Test
    fun onlyTheCopyOfALikeIsDropped() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        try {
            val dao = db.downloadDao()
            fun row(id: Long, own: Boolean = false, downloaded: Boolean = false, cover: String? = null) =
                LocalPlaylist(id, "P$id", "A", "", 0, isUserCreated = own, localCoverPath = cover, isDownloaded = downloaded)
            listOf(row(1), row(2, own = true), row(3, downloaded = true), row(4, cover = "c.jpg"), row(5), row(-6))
                .forEach { dao.insertPlaylist(it) }
            dao.insertTrack(LocalTrack(50, "T", "A", "", 1L, "file.mp3", ""))
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(5, 50))

            listOf(1L, 2L, 3L, 4L, 5L, -6L).forEach { dao.deleteLikedPlaylistCopy(it) }
            assertEquals(setOf(2L, 3L, 4L, 5L, -6L), dao.getAllPlaylistsList().map { it.id }.toSet())
        } finally {
            db.close()
        }
    }
}
