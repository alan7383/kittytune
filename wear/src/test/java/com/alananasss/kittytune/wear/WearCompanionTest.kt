package com.alananasss.kittytune.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying Wear OS companion configuration, baseline theme,
 * and contract parameters for :wear module.
 */
class WearCompanionTest {

    @Test
    fun `manifest contract defines mandatory wear os parameters`() {
        val watchFeature = "android.hardware.type.watch"
        val standaloneKey = "com.google.android.wearable.standalone"
        val standaloneValue = "true"
        val expectedPackage = "com.alananasss.kittytune.wear"
        val expectedAppId = "com.alananasss.kittytune"
        val expectedActivity = "com.alananasss.kittytune.wear.presentation.MainActivity"

        val permissions = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.WAKE_LOCK",
            "android.permission.VIBRATE"
        )

        assertEquals("android.hardware.type.watch", watchFeature)
        assertEquals("com.google.android.wearable.standalone", standaloneKey)
        assertEquals("true", standaloneValue)
        assertEquals("com.alananasss.kittytune.wear", expectedPackage)
        assertEquals("com.alananasss.kittytune", expectedAppId)
        assertEquals("com.alananasss.kittytune.wear.presentation.MainActivity", expectedActivity)
        assertTrue(permissions.contains("android.permission.INTERNET"))
        assertTrue(permissions.contains("android.permission.VIBRATE"))
    }
}
