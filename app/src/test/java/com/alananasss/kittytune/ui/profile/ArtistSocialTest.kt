package com.alananasss.kittytune.ui.profile

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.library.suggestionPage
import com.alananasss.kittytune.ui.player.reportUrl
import com.google.gson.Gson
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistSocialTest {
    private fun json(text: String) = Gson().fromJson(text, JsonObject::class.java)

    @Test
    fun `known followers are read, without the broken ones`() {
        val page = json(
            """{"data":{"user":{"knownFollowers":{"users":[{"urn":"soundcloud:users:7","avatarUrl":null,"username":"Ana"},{"urn":null,"username":"x"},{"urn":"soundcloud:users:8","username":" "}],"total":9,"cursor":"c"}}}}""",
        ).knownFollowers()!!
        assertEquals(listOf(7L), page.people.map { it.id })
        assertEquals(9, page.total)
        assertEquals("c", page.cursor)
        assertNull(json("""{"data":{"user":null},"errors":[{"message":"no"}]}""").knownFollowers())
    }

    @Test
    fun `the notification level is read, and a refusal is not taken for one`() {
        fun level(scopes: String) = json("""{"data":{"myNotificationSetting":{"scopes":$scopes}}}""").releaseNotices("myNotificationSetting")
        assertEquals(ReleaseNotices.PERSONALIZED, level("""["PERSONALIZED"]"""))
        assertEquals(ReleaseNotices.NEW_RELEASES, level("""["NEW_RELEASES"]"""))
        assertEquals(ReleaseNotices.NONE, level("""["NONE"]"""))
        assertEquals(ReleaseNotices.NONE, level("[]"))
        assertNull(level("""["SOMETHING_NEW"]"""))
        assertNull(json("""{"data":{"notifyForTarget":{"errorMessage":"no"}}}""").releaseNotices("notifyForTarget"))
    }

    @Test
    fun `suggestions stay five at a time when some are added`() {
        val all = (1L..12L).map { Track(id = it, title = "t$it", artworkUrl = null, durationMs = 1000, user = User(1, "u", null)) }
        assertEquals(listOf(1L, 2, 3, 4, 5), suggestionPage(all, 0).map { it.id })
        assertEquals(listOf(8L, 9, 10, 11, 12), suggestionPage(all, 10).map { it.id })
        assertEquals(3, suggestionPage(all.take(3), 5).size)
        assertTrue(suggestionPage(emptyList(), 5).isEmpty())
    }

    @Test
    fun `the report form names what is reported`() {
        assertEquals(
            "https://m.soundcloud.com/pages/report-content?reporter_urn=soundcloud:users:1&content_urn=soundcloud:playlists:2&content_secret_token=s-x",
            reportUrl(1, "soundcloud:playlists:2", "s-x"),
        )
    }
}
