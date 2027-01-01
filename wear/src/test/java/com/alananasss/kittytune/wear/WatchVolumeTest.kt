package com.alananasss.kittytune.wear

import com.alananasss.kittytune.wear.playback.SystemVolume
import com.alananasss.kittytune.wear.playback.WatchVolume
import com.alananasss.kittytune.wear.presentation.volume.VolumeSanitizer
import kotlin.math.log10
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class WatchVolumeTest {
    private class Fake(override val high: Int, override val low: Int = 0, val most: Int = high) : SystemVolume {
        override var level = low
            set(value) { field = value.coerceAtMost(most) }
        override fun decibels(level: Int) = if (level == 0) Float.NEGATIVE_INFINITY else (level - high) * 3f
    }

    private fun heard(system: Fake, volume: WatchVolume): Float =
        if (system.level == 0) Float.NEGATIVE_INFINITY else system.decibels(system.level) + 20 * log10(volume.gain)

    @Test fun `every turn is five percent, shown and heard, whatever steps the watch has`() {
        for (high in listOf(5, 11, 15, 16, 25)) {
            val system = Fake(high)
            val volume = WatchVolume(system)
            var before = Float.NEGATIVE_INFINITY
            for (percent in 5..100 step 5) {
                volume.set(VolumeSanitizer.turn(volume.volume, 1))
                assertEquals(percent, VolumeSanitizer.toPercentage(volume.volume))
                val now = heard(system, volume)
                assertTrue(now > before, "$percent% of $high steps: $now after $before")
                before = now
            }
            for (percent in 95 downTo 0 step 5) {
                volume.set(VolumeSanitizer.turn(volume.volume, -1))
                assertEquals(percent, VolumeSanitizer.toPercentage(volume.volume))
            }
            assertEquals(0, system.level)
        }
    }

    @Test fun `on a step of the watch the player is not turned down`() {
        val volume = WatchVolume(Fake(16))
        volume.set(0.5f)
        assertEquals(1f, volume.gain)
        volume.set(0.45f)
        assertTrue(volume.gain < 1f)
    }

    @Test fun `someone else moving the volume wins`() {
        val system = Fake(16)
        val volume = WatchVolume(system)
        volume.set(0.45f)
        system.level = 2
        assertEquals(0.125f, volume.volume)
        assertEquals(1f, volume.gain)
    }

    @Test fun `a watch that refuses to go louder says so`() {
        val volume = WatchVolume(Fake(16, most = 8))
        volume.set(0.9f)
        assertEquals(0.5f, volume.volume)
        assertEquals(1f, volume.gain)
    }

    @Test fun `a volume set elsewhere first goes to the next round number`() {
        assertEquals(90, VolumeSanitizer.toPercentage(VolumeSanitizer.turn(0.9375f, -1)))
        assertEquals(95, VolumeSanitizer.toPercentage(VolumeSanitizer.turn(0.9375f, 1)))
        assertEquals(85, VolumeSanitizer.toPercentage(VolumeSanitizer.turn(0.9375f, -2)))
        assertEquals(1f, VolumeSanitizer.turn(1f, 1))
        assertEquals(0f, VolumeSanitizer.turn(0.02f, -1))
    }
}
