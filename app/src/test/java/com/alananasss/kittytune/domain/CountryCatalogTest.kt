package com.alananasss.kittytune.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CountryCatalogTest {
    @Test
    fun catalogHasAllOfficialSoundCloudApkCountryCodes() {
        assertEquals(249, CountryCatalog.supportedCodes.size)
        assertTrue("FR" in CountryCatalog.supportedCodes)
        assertTrue("MA" in CountryCatalog.supportedCodes)
        assertTrue("PG" in CountryCatalog.supportedCodes)
        assertTrue("US" in CountryCatalog.supportedCodes)
        assertTrue("JP" in CountryCatalog.supportedCodes)
    }

    @Test
    fun flagEmojiMapsIsoCodeToRegionalIndicators() {
        assertEquals("\uD83C\uDDEB\uD83C\uDDF7", CountryCatalog.flagEmoji("fr"))
        assertEquals("\uD83C\uDDFA\uD83C\uDDF8", CountryCatalog.flagEmoji("US"))
        assertEquals("", CountryCatalog.flagEmoji("INVALID"))
    }

    @Test
    fun lookupAndFilteringWorkAcrossCodesAndLocalizedNames() {
        val allFr = CountryCatalog.all(Locale.FRENCH)
        assertEquals(249, allFr.size)

        val france = CountryCatalog.findByCode("fr", Locale.FRENCH)
        assertNotNull(france)
        assertEquals("FR", france!!.code)
        assertEquals("France", france.displayName)

        val germany = CountryCatalog.findByNameOrCode(null, "Allemagne", Locale.FRENCH)
        assertEquals("DE", germany?.code)

        val matches = CountryCatalog.filter(allFr, "japon", Locale.FRENCH)
        assertTrue(matches.any { it.code == "JP" })

        val codeMatches = CountryCatalog.filter(allFr, "BR", Locale.FRENCH)
        assertTrue(codeMatches.any { it.code == "BR" })
    }

    @Test
    fun formatLocationResolvesCountryCodeToLocalizedName() {
        assertEquals("Paris, France", CountryCatalog.formatLocation("Paris", "FR", null, Locale.ENGLISH))
        assertEquals("Berlin, Allemagne", CountryCatalog.formatLocation("Berlin", "DE", null, Locale.FRENCH))
        assertEquals("Lyon", CountryCatalog.formatLocation("Lyon", null, null, Locale.FRENCH))
        assertEquals("Japan", CountryCatalog.formatLocation("", "JP", null, Locale.ENGLISH))
        assertNull(CountryCatalog.formatLocation("   ", "", null, Locale.ENGLISH))
    }
}
