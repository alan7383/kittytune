package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentSupportTest {
    private val song = Track(1, "A", null, 90000, null)

    @Test fun soundCloudSongsHaveComments() {
        assertTrue(song.hasSoundCloudComments())
        assertTrue(song.copy(source = "soundcloud").hasSoundCloudComments())
    }

    @Test fun otherServicesAndLocalFilesDoNot() {
        for (source in listOf("local", "youtube", "youtube_music", "spotify", "tidal", "deezer", "qobuz")) {
            assertFalse(source, song.copy(source = source).hasSoundCloudComments())
        }
        assertFalse(song.copy(id = -4).hasSoundCloudComments())
        assertFalse(song.copy(permalinkUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ").hasSoundCloudComments())
    }
}
