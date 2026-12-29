package com.alananasss.kittytune.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedInterleaveTest {

    private fun shelf(id: String, layout: HomeLayout = HomeLayout.CAROUSEL) = HomeSection(
        title = id,
        id = id,
        urn = id,
        content = listOf(id),
        type = SectionType.TRACKS_ROW,
        layout = layout,
    )

    @Test
    fun bigCardsNeverStackDirectlyNextToEachOtherWhenShelvesExist() {
        val entries = buildHomeFeedEntries(
            hasContinue = false,
            hasArtistReleases = true,
            hasHomeClips = false,
            showCharts = true,
            showWrapped = true,
            showListeningStats = false,
            showMix = false,
            shelves = listOf(
                shelf("discovery", HomeLayout.CONTENT_WALL),
                shelf("play_it_back", HomeLayout.PROMO),
                shelf("more_like", HomeLayout.CAROUSEL),
                shelf("stations", HomeLayout.CAROUSEL),
            ),
        )

        val chartsIdx = entries.indexOf(HomeFeedEntry.Charts)
        val wrappedIdx = entries.indexOf(HomeFeedEntry.Wrapped)
        val promoIdx = entries.indexOfFirst {
            it is HomeFeedEntry.Shelf && it.section.id == "play_it_back"
        }

        // At least one music shelf appears before Charts (after MyWave in the hero block).
        assertTrue(chartsIdx >= 1)
        assertTrue(wrappedIdx - chartsIdx >= 2)
        assertTrue(promoIdx - wrappedIdx >= 2)
    }

    @Test
    fun guestModePlacesShelfBeforeCharts() {
        val entries = buildHomeFeedEntries(
            hasContinue = false,
            hasArtistReleases = false,
            hasHomeClips = false,
            showCharts = true,
            showWrapped = false,
            showListeningStats = false,
            showMix = true,
            shelves = listOf(
                shelf("trending"),
                shelf("albums"),
                shelf("hiphop"),
            ),
        )

        val chartsIdx = entries.indexOf(HomeFeedEntry.Charts)
        val mixIdx = entries.indexOf(HomeFeedEntry.Mix)
        assertTrue(chartsIdx >= 1)
        assertTrue(entries[chartsIdx - 1] is HomeFeedEntry.Shelf)
        assertTrue(mixIdx - chartsIdx >= 2)
    }

    @Test
    fun theLatestUploadComesAfterWhatWasPlaying() {
        fun feed(upload: Boolean) = buildHomeFeedEntries(
            hasContinue = true, hasLatestUpload = upload, hasArtistReleases = true, hasHomeClips = false,
            showCharts = false, showWrapped = false, showListeningStats = false, showMix = false, shelves = emptyList(),
        )
        assertEquals(listOf(HomeFeedEntry.Continue, HomeFeedEntry.LatestUpload, HomeFeedEntry.FromArtists), feed(true))
        assertEquals(listOf(HomeFeedEntry.Continue, HomeFeedEntry.FromArtists), feed(false))
    }
}
