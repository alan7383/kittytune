package com.alananasss.kittytune.data

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class PlaybackVisibilityTest {
    @Test fun overlappingActivitiesKeepPhoneVisible() {
        PlaybackVisibility.started()
        PlaybackVisibility.started()
        PlaybackVisibility.stopped()
        assertTrue(PlaybackVisibility.phone.value)
        PlaybackVisibility.stopped()
        assertFalse(PlaybackVisibility.phone.value)
    }

    @Test fun carOrForegroundCanResumeLyrics() = runBlocking {
        for (car in listOf(false, true)) {
            val lookup = async { PlaybackVisibility.awaitLyricsConsumer() }
            yield()
            assertFalse(lookup.isCompleted)
            if (car) PlaybackVisibility.carLyrics.value = true else PlaybackVisibility.started()
            try {
                withTimeout(2000L) { lookup.await() }
            } finally {
                if (car) PlaybackVisibility.carLyrics.value = false else PlaybackVisibility.stopped()
            }
        }
    }

    @Test fun onlyOrdinaryBackgroundPlaybackSlowsDown() {
        assertEquals(500L, progressTickMs(false, false, 10000L, false, false))
        assertEquals(200L, progressTickMs(true, false, 10000L, false, false))
        assertEquals(200L, progressTickMs(false, true, 10000L, false, false))
        assertEquals(200L, progressTickMs(false, false, 100L, false, false))
        assertEquals(250L, progressTickMs(false, true, 10000L, true, false))
        assertEquals(40L, progressTickMs(true, true, 10000L, true, true))
    }

    @Test fun onlyOnlinePrefetchMissesHaveAnExtendedWindow() {
        assertTrue(reuseLyricsMiss(60_000L, false))
        assertFalse(reuseLyricsMiss(60_001L, false))
        assertTrue(reuseLyricsMiss(180_000L, true))
        assertFalse(reuseLyricsMiss(300_001L, true))
        assertFalse(reuseLyricsMiss(-1L, true))
    }
}
