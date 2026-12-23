package com.alananasss.kittytune.wear.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearFrameOrderTest {
    @Test
    fun wallClockRollbackDoesNotFreezeFramesOrReadmitEarlierFrames() {
        val first = WearPlaybackState(timestamp = 10_000, frameOrder = 20)
        val afterRollback = WearPlaybackState(timestamp = 1_000, frameOrder = 21)
        assertTrue(afterRollback.isAtLeastAsRecentAs(first, samePublisher = true))
        assertFalse(first.isAtLeastAsRecentAs(afterRollback, samePublisher = true))
    }

    @Test
    fun oldPublishersAndDifferentPhonesStillUseWallTime() {
        val first = WearPlaybackState(timestamp = 10_000, frameOrder = 20)
        assertFalse(WearPlaybackState(timestamp = 9_000, frameOrder = 25)
            .isAtLeastAsRecentAs(first, samePublisher = false))
        val legacy = WearPlaybackState(timestamp = 12_000)
        assertTrue(first.isAtLeastAsRecentAs(legacy, samePublisher = true))
        assertFalse(legacy.isAtLeastAsRecentAs(first, samePublisher = true))
        assertFalse(WearPlaybackState(timestamp = 11_000)
            .isAtLeastAsRecentAs(legacy, samePublisher = true))
    }

    @Test
    fun rebootContinuesOrderEvenWhenElapsedTimeResets() {
        assertTrue(wearFrameOrder(41, 5) > wearFrameOrder(40, 100_000))
    }
}
