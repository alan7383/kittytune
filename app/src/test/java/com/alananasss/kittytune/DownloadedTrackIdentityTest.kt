package com.alananasss.kittytune

import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.toTrack
import com.alananasss.kittytune.data.matchesPlayback
import com.alananasss.kittytune.data.playbackKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadedTrackIdentityTest {
    private fun row(id: Long, path: String, source: String = "soundcloud", link: String? = "https://soundcloud.com/a/b") =
        LocalTrack(
            id = id, title = "Babydoll", artist = "Dominic Fike", artworkUrl = "", duration = 98_000L,
            localAudioPath = path, localArtworkPath = "", source = source, permalinkUrl = link,
        )

    /** Since 3.3.0 downloads are files of Music/KittyTune, which Android names by a content:// address. */
    @Test
    fun aDownloadInPublicMusicIsStillTheSongOfItsService() {
        for (path in listOf(
            "content://media/external/audio/media/42",
            "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fa.mp3",
        )) {
            val saved = row(302940454L, path)
            val track = saved.toTrack()
            assertEquals("soundcloud", track.playbackKey().source)
            assertTrue(saved.matchesPlayback(track))
        }
    }

    @Test
    fun aFileOfTheUsersOwnStaysLocal() {
        val current = row(-7L, "content://media/external/audio/media/7", source = "local", link = null)
        assertEquals("local", current.toTrack().source)
        assertTrue(current.matchesPlayback(current.toTrack()))
        val legacy = row(-8L, "content://media/external/audio/media/8", link = null)
        assertEquals("local", legacy.toTrack().source)
    }

    /** Queues saved by 3.3.0 to 3.3.2 still hold downloads labelled as local files. */
    @Test
    fun aQueueSavedWithTheWrongLabelFindsItsDownload() {
        val saved = row(302940454L, "content://media/external/audio/media/42")
        val queued = saved.toTrack().copy(source = "local")
        assertTrue(saved.matchesPlayback(queued))
        assertFalse(saved.matchesPlayback(queued.copy(id = 5L)))
    }
}
