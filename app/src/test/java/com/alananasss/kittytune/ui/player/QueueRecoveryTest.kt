package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.data.local.RadioEligibility
import com.alananasss.kittytune.domain.Track
import org.junit.Assert.*
import org.junit.Test

class QueueRecoveryTest {
    private fun song(id:Long) = Track(id, "Track $id", null, 120_000L, null)

    @Test fun blockedHistoryTrackDoesNotDonateItsOffset() {
        val q = (1L..5L).map(::song)
        assertEquals(1 to 0L, historyPlaybackTarget(q,2,90000L){it.id > 1 && it.id != 3L})
        assertEquals(1 to 90000L, historyPlaybackTarget(q,2,90000L){it.id != 1L})
        assertNull(historyPlaybackTarget(q,2,90000L){false})
    }
    @Test fun localTracksCannotSeedSoundCloudAndAutoplayPreferenceAppliesToYouTube() {
        assertEquals(RadioEligibility.Kind.NONE,RadioEligibility.radioKind(song(-42).copy(source="local")))
        assertFalse(RadioEligibility.mayAutoplay(false,RadioEligibility.Kind.YOUTUBE))
        assertTrue(RadioEligibility.mayAutoplay(true,RadioEligibility.Kind.YOUTUBE))
        assertFalse(RadioEligibility.mayAutoplay(true,RadioEligibility.Kind.NONE))
    }
    @Test fun staleRadioCannotFinishOrReleaseTheNextRequestsOwnership() {
        val gate=QueueRadioOwner()
        val a=gate.begin()
        gate.invalidate()
        val b=gate.begin()
        assertFalse(gate.owns(a))
        gate.finish(a)
        assertTrue(gate.owns(b))
        gate.finish(b)
        assertFalse(gate.busy)
    }
}
