package com.alananasss.kittytune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The full player's background glides to a halt on pause and back up on play, never jumping. */
class PlaybackMotionTest {

    private fun run(motion: PlaybackMotion, seconds: Float, playing: Boolean): List<Float> =
        List((seconds * 30).toInt()) { motion.step(1f / 30f, playing) }

    @Test
    fun slows_down_without_a_jump_and_comes_to_rest() {
        val motion = PlaybackMotion(playing = true)
        val rates = run(motion, 3f, playing = false)
        // No single tick removes more than a tenth of the speed: a glide, not a stop.
        var previous = 1f
        for (rate in rates) {
            assertTrue("jumped from $previous to $rate", previous - rate in 0f..0.1f)
            previous = rate
        }
        assertTrue(motion.stopped)
    }

    @Test
    fun settles_in_about_a_second_both_ways() {
        val motion = PlaybackMotion(playing = true)
        run(motion, 1f, playing = false)
        assertTrue(motion.rate < 0.06f)
        run(motion, 1f, playing = true)
        assertTrue(motion.rate > 0.94f)
    }

    @Test
    fun opened_while_paused_starts_still_and_playing_starts_at_full_speed() {
        assertEquals(0f, PlaybackMotion(playing = false).rate, 0f)
        assertEquals(1f, PlaybackMotion(playing = true).rate, 0f)
        assertTrue(PlaybackMotion(playing = false).stopped)
    }
}
