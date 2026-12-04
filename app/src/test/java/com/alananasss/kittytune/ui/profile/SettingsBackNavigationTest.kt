package com.alananasss.kittytune.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackNavigationTest {
    @Test
    fun returnsToTheScreenThatOpenedTheSettingsSession() {
        assertEquals("profile/{userId}", settingsBackDestination(listOf(
            "home", "profile/{userId}", "settings", "settings_search", "appearance_settings", "color_palette",
        )))
        assertEquals("home", settingsBackDestination(listOf("home", "settings", "lyrics_settings", "settings")))
    }

    @Test
    fun aSingleSettingsPageOrAnOrdinaryAppDestinationUsesNormalBack() {
        assertNull(settingsBackDestination(listOf("home", "settings")))
        assertNull(settingsBackDestination(listOf("home", "settings", "accounts_settings", "login")))
        assertNull(settingsBackDestination(listOf("home", "feed")))
    }
}
