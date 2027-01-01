package com.alananasss.kittytune.wear

import org.junit.Assert.assertEquals
import org.junit.Test

class WearVolumeTest {
    @Test fun `the phone goes to its nearest step`() {
        assertEquals(144, WearVolume.target(0.9f, 150, 0, 160))
        assertEquals(8, WearVolume.target(0.55f, 3, 0, 15))
        assertEquals(1, WearVolume.target(0f, 5, 1, 15))
        assertEquals(15, WearVolume.target(2f, 5, 0, 15))
        assertEquals(0, WearVolume.target(Float.NaN, 5, 0, 15))
    }

    @Test fun `a small turn moves a phone with few steps, and the same volume does not`() {
        assertEquals(13, WearVolume.target(0.9f, 14, 0, 15))
        assertEquals(5, WearVolume.target(0.41f, 4, 0, 10))
        for (high in listOf(5, 7, 15, 25, 30, 100, 150, 160)) for (level in 0..high) {
            assertEquals(level, WearVolume.target(WearVolume.ratio(level, 0, high), level, 0, high))
        }
    }
}
