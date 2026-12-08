package com.alananasss.kittytune.ui.home

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchArtistsGridLayoutTest {

    @Test
    fun artistGridColumnsScaleFromPhonesToTablets() {
        assertEquals(2, searchArtistGridColumns(360.dp))
        assertEquals(2, searchArtistGridColumns(412.dp))
        assertTrue(searchArtistGridColumns(680.dp) >= 3)
        assertEquals(5, searchArtistGridColumns(1100.dp))
    }
}
