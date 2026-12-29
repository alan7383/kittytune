package com.alananasss.kittytune.data.studio

import com.alananasss.kittytune.ui.studio.shown
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ArtistStudioTest {
    private fun json(text: String): JsonObject = JsonParser.parseString(text).asJsonObject

    @Test
    fun homeKeepsThePartsThatAnsweredAndSaysWhichDidNot() {
        val home = json(
            """{"data":{"me":{"urn":"soundcloud:users:7"},"activeCreatorSubscription":null,
            "myTracks":{"tracks":[{"urn":"soundcloud:tracks:1","title":"One","artworkUrlTemplate":"https://i/a-{size}.jpg","createdAt":"2026-12-20T10:00:00Z","share":{"access":"PRIVATE_FOLLOWS"},"counts":{"plays":12,"likes":3,"comments":1,"reposts":0}}]},
            "stats7Days":null,"statsAllTime":{"plays":900},
            "topListeners":[{"count":5,"fan":{"urn":"soundcloud:users:9","username":"Mo","followed":true}},{"count":4,"fan":null},{"count":3,"fan":{"urn":"soundcloud:users:10","username":"Al"}}]},
            "errors":[{"message":"stats"}]}""",
        ).studioHome()!!
        assertEquals(StudioPlan.FREE, home.plan)
        assertNull(home.week)
        assertEquals(900L, home.allTime!!.plays)
        val track = home.tracks!!.single()
        assertEquals(StudioAccess.PRIVATE_FOLLOWS, track.access)
        assertEquals("https://i/a-t500x500.jpg", track.artworkUrl)
        assertEquals(listOf("Mo", "Al"), home.fans!!.map { it.name })
        assertTrue(home.fans!!.first().followed)
    }

    @Test
    fun aListThatDidNotAnswerIsNotAnEmptyOne() {
        val home = json("""{"data":{"me":{"urn":"soundcloud:users:7"}}}""").studioHome()!!
        assertNull(home.tracks)
        assertNull(home.fans)
        assertNull(json("""{"errors":[{"message":"no"}]}""").studioHome())
    }

    @Test
    fun amplifyFollowsTheCountdownThenTheTwoWeeks() {
        fun state(status: String?, enabled: Boolean = false, left: Long = 0, enrolled: Boolean = false, recent: Boolean = true) = amplifyState(status, enabled, left, enrolled, recent)
        assertEquals(Amplify.ACTIVE, state("ELIGIBLE", enabled = true, left = 1))
        assertEquals(Amplify.COMPLETE, state("ELIGIBLE", enabled = true))
        assertEquals(Amplify.AVAILABLE, state("ELIGIBLE"))
        assertEquals(Amplify.NOT_ELIGIBLE, state("ELIGIBLE", recent = false))
        assertEquals(Amplify.NOT_ELIGIBLE, state("NOT_ELIGIBLE_DURATION_SHORT"))
        assertEquals(Amplify.PENDING, state("ELIGIBLE", enrolled = true))
        assertEquals(Amplify.NONE, state(null))
        assertEquals("a check under way starts nothing", Amplify.NONE, state("PROCESSING"))
        assertEquals(Amplify.PENDING, state("PROCESSING", enrolled = true))
    }

    @Test
    fun theLastPageEndsTheList() {
        assertNull(json("""{"data":{"myTracks":{"tracks":[],"pageInfo":{"endCursor":"abc"}}}}""").studioTracks()!!.cursor)
        assertEquals("abc", json("""{"data":{"myTracks":{"tracks":[{"urn":"soundcloud:tracks:1"}],"pageInfo":{"endCursor":"abc"}}}}""").studioTracks()!!.cursor)
    }

    @Test
    fun insightsSkipTheRowsWithoutAName() {
        val answer = json(
            """{"data":{"totals":{"plays":10},"points":[{"value":4,"timestamp":"2026-12-01T00:00:00Z"}],
            "countries":[{"count":6,"country":{"name":"France","countryCode":"FR"}},{"count":1,"country":null}],"sources":null}}""",
        ).insights(emptyList())!!
        assertEquals(10L, answer.totals!!.plays)
        assertEquals(Instant.parse("2026-12-01T00:00:00Z").toEpochMilli(), answer.points!!.single().timeMs)
        assertEquals(listOf("FR"), answer.countries.map { it.countryCode })
        assertTrue(answer.sources.isEmpty())
    }

    @Test
    fun creditsAndQuotaKnowNoLimit() {
        assertNull(json("""{"data":{"me":{"featureCredits":{"promotedTracksFeature":null}}}}""").amplifyCredits())
        assertNull(json("""{"data":{"me":{"featureCredits":{"promotedTracksFeature":{"availableTotalCredits":-1,"subscriptionCreditLimit":-1}}}}}""").amplifyCredits()!!.total)
        val quota = json("""{"data":{"me":{"uploadQuota":{"secondsUploaded":10700,"secondsLimit":10800}}}}""").uploadQuota()!!
        assertTrue(quota.exceededBy(101))
        assertFalse(quota.exceededBy(100))
        assertFalse(json("""{"data":{"me":{"uploadQuota":{"secondsUploaded":99999,"secondsLimit":null}}}}""").uploadQuota()!!.exceededBy(1000))
    }

    @Test
    fun genresLeaveTheChartsOut() {
        assertEquals(listOf("Pop") to listOf("Comedy"), json("""{"data":{"genres":{"music":["All Music","Pop"],"audio":["All Audio","Comedy"]}}}""").genreLists())
    }

    @Test
    fun aPrivateLinkCarriesItsKey() {
        val link = "https://soundcloud.com/me/song"
        fun of(url: String?, key: String?) = com.alananasss.kittytune.data.network.privateLink(url, key)
        assertEquals("$link/s-abc", of(link, "s-abc"))
        assertEquals("$link/s-abc", of("$link/s-abc", "s-abc"))
        assertEquals("$link/s-abc?si=1", of("$link?si=1", "s-abc"))
        assertEquals(link, of(link, null))
    }

    @Test
    fun uploadsSortByAgeAndTitle() {
        val totals = com.alananasss.kittytune.data.studio.StudioTotals()
        val tracks = listOf("b" to 2L, "A" to 3L, "c" to 1L).mapIndexed { i, (title, at) ->
            com.alananasss.kittytune.data.studio.StudioTrack(i.toLong(), title, null, at, com.alananasss.kittytune.data.studio.StudioAccess.PUBLIC, totals, com.alananasss.kittytune.data.studio.Amplify.NONE)
        }
        fun by(sort: com.alananasss.kittytune.ui.studio.StudioSort) = tracks.shown(null, "", sort).map { it.title }
        assertEquals(listOf("c", "b", "A"), by(com.alananasss.kittytune.ui.studio.StudioSort.OLDEST))
        assertEquals(listOf("A", "b", "c"), by(com.alananasss.kittytune.ui.studio.StudioSort.TITLE))
    }

    @Test
    fun datesAreReadTheWayTracksCarryThem() {
        val at = java.time.Instant.parse("2026-12-28T16:02:34Z").toEpochMilli()
        for (written in listOf("2026/12/28 16:02:34 +0000", "2026-12-28T16:02:34Z", "$at")) assertEquals(written, at, com.alananasss.kittytune.data.studio.parseStudioTime(written))
    }
}
