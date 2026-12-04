package com.alananasss.kittytune

import com.alananasss.kittytune.ui.profile.SearchSettingEntry
import com.alananasss.kittytune.ui.profile.rankSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSearchRankingTest {
    @Test fun exactAliasesRankAheadOfPartialTitles() {
        val dns = SearchSettingEntry("Private DNS", categoryName = "Network", keywords = listOf("DNS"))
        val dnsProfile = SearchSettingEntry("DNS profile", categoryName = "Network")
        val exactTitle = SearchSettingEntry("DNS", categoryName = "Network")
        assertEquals(listOf(exactTitle, dns, dnsProfile), rankSettings("DNS", listOf(dnsProfile, dns, exactTitle)))
    }

    @Test fun alternateEnglishTitleAndDiacriticsStillMatch() {
        val track = SearchSettingEntry("Égaliseur", categoryName = "Son", altTitles = listOf("Audio equalizer"))
        val other = SearchSettingEntry("Audio equalizer presets", categoryName = "Sound")
        assertEquals(listOf(track, other), rankSettings(" Audio   equalizer ", listOf(other, track)))
        assertEquals(listOf(track), rankSettings("egaliseur", listOf(track, other)))
    }
}
