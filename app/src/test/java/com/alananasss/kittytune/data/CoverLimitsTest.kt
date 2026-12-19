package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.search.CoverFailures
import com.alananasss.kittytune.data.search.fingerprintSampleSize
import org.junit.Assert.*
import org.junit.Test

class CoverLimitsTest {
    @Test fun thumbnailLimitsLeaveNormalImagesAlone() {
        assertEquals(1, fingerprintSampleSize(300, 300))
        assertEquals(1, fingerprintSampleSize(1024, 1024))
        assertEquals(4, fingerprintSampleSize(4000, 3000))
        assertEquals(8, fingerprintSampleSize(500, 8192))
        assertEquals(0, fingerprintSampleSize(-1, 200))
    }

    @Test fun failuresExpireAndAreBounded() {
        val failures = CoverFailures(2, 15_000)
        failures.record("a", 0)
        assertTrue(failures.recent("a", 14_999))
        assertFalse(failures.recent("a", 15_000))
        for (key in listOf("b", "c", "d")) failures.record(key, 17_000)
        assertFalse(failures.recent("b", 17_001))
        assertTrue(failures.recent("c", 17_001))
    }
}
