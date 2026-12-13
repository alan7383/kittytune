package com.alananasss.kittytune.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class OwnLikesCountTest {

    @Test
    fun theLibraryCountWinsOverSoundCloudsCounter() {
        // The real account: likes_count 5 152, of which 376 are deleted tracks track_likes no longer returns.
        assertEquals(4776, ownLikesCount(libraryCount = 4776, apiCount = 5152))
    }

    @Test
    fun theCounterIsTheFallbackWhileTheLibraryIsEmpty() {
        assertEquals(5152, ownLikesCount(libraryCount = 0, apiCount = 5152))
        assertEquals(0, ownLikesCount(libraryCount = 0, apiCount = 0))
    }
}
