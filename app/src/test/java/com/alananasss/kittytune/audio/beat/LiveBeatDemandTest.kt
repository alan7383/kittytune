package com.alananasss.kittytune.audio.beat

import org.junit.Assert.*
import org.junit.Test

class LiveBeatDemandTest {
    @Test
    fun overlappingConsumersKeepAnalysisAliveAndRestartWithAFreshEpoch() {
        val demand = LiveBeatDemand()
        assertEquals(0L, demand.epoch)
        val sprite = demand.acquire()
        val widget = demand.acquire()
        val activeEpoch = demand.epoch
        assertTrue(activeEpoch > 0)

        sprite.close()
        sprite.close()
        assertEquals(activeEpoch, demand.epoch)
        widget.close()
        assertEquals(0L, demand.epoch)

        demand.acquire().use { assertTrue(demand.epoch > activeEpoch) }
        assertEquals(0L, demand.epoch)
    }

    @Test
    fun incomingPcmWithoutConsumersNeverEntersAnalysis() {
        val demand = LiveBeatDemand()
        val tracker = LiveBeatTracker()
        tracker.configure(48_000)
        tracker.onFlush(10_000.0)
        repeat(1_000) {
            assertFalse(tracker.beginPcmBuffer(480, demand.epoch))
        }
        demand.acquire().use {
            assertTrue(tracker.beginPcmBuffer(480, demand.epoch))
        }
        assertFalse(tracker.beginPcmBuffer(480, demand.epoch))
        assertNull(tracker.snapshot)
    }
}
