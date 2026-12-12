package com.alananasss.kittytune.data.wave

import com.alananasss.kittytune.domain.Track
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Same cases as desktop's WaveTasteTest: the parser and the live reshaping are shared logic. */
class WaveTasteTest {

    private fun track(id: Long, title: String, genre: String? = null) =
        Track(id = id, title = title, artworkUrl = null, durationMs = 180_000L, user = null, genre = genre)

    @Test
    fun `versions are read from the title`() {
        assertEquals(setOf(WaveTraits.Variant.SLOWED, WaveTraits.Variant.REVERB), WaveTraits.variants("Song (Slowed + Reverb)"))
        assertEquals(setOf(WaveTraits.Variant.SPED_UP), WaveTraits.variants("Song - sped up"))
        assertEquals(setOf(WaveTraits.Variant.NIGHTCORE), WaveTraits.variants("Nightcore - Song"))
        assertEquals(setOf(WaveTraits.Variant.REMIX), WaveTraits.variants("Song (Someone Remix)"))
        assertTrue(WaveTraits.variants("Song").isEmpty())
        // A word that only contains a marker is not one.
        assertTrue(WaveTraits.variants("Liveliness").isEmpty())
    }

    @Test
    fun `every version of a song has the same base title`() {
        val base = WaveTraits.baseTitle("Song Name")
        assertEquals("song name", base)
        assertEquals(base, WaveTraits.baseTitle("Song Name (Slowed + Reverb)"))
        assertEquals(base, WaveTraits.baseTitle("Artist - Song Name [sped up]"))
        assertEquals(base, WaveTraits.baseTitle("Song Name feat. Someone"))
        assertEquals(base, WaveTraits.baseTitle("Song Name - slowed"))
    }

    @Test
    fun `one version of a song per wave, the original first`() {
        WaveTaste.startSession()
        val original = track(1, "Song Name")
        val slowed = track(2, "Song Name (Slowed + Reverb)")
        val other = track(3, "Other Song")
        val kept = WaveTaste.distinctVersions(listOf(slowed, original, other))
        assertEquals(listOf(original, other), kept)
        // Later batches do not bring the song back under another version.
        assertTrue(WaveTaste.distinctVersions(listOf(track(4, "Song Name (sped up)"))).isEmpty())
    }

    @Test
    fun `a skip moves the mood away from that kind of song right away`() {
        WaveTaste.startSession()
        val skipped = track(10, "Fast One", genre = "zz-test-phonk")
        val upcoming = listOf(
            track(11, "Fast Two", genre = "zz-test-phonk"),
            track(12, "Calm One", genre = "zz-test-ambient"),
        )
        WaveTaste.record(skipped, bpm = null, event = WaveTaste.Event.SKIPPED_EARLY)
        WaveTaste.record(skipped, bpm = null, event = WaveTaste.Event.SKIPPED_EARLY)
        val (ordered, _) = WaveTaste.reshape(upcoming) { null }
        assertEquals(12L, ordered.first().id)
    }
}
