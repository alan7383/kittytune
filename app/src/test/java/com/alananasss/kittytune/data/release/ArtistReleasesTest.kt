package com.alananasss.kittytune.data.release

import com.alananasss.kittytune.ui.release.countdownParts
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ArtistReleasesTest {
    private fun read(sections: String) = JsonParser.parseString(
        """{"sections":[$sections],"entities":{"soundcloud:playlists:7":{"type":"playlist","data":{"urn":"soundcloud:playlists:7","title":"Night","is_album":true,
        "release_time_for_countdown":1800000000,"_embedded":{"user":{"urn":"soundcloud:users:3","username":"Ann"}}}}}}""",
    ).asJsonObject.featuredReleases()

    private val banner = """{"type":"placeholder","urn":"soundcloud:sections:ads_banner","data":{"title":"","subtitle":""}}"""
    private fun release(id: Int) = """{"type":"single_new_release","urn":"soundcloud:sections:release","data":{"result":"soundcloud:playlists:$id"}}"""

    @Test
    fun theAnnouncedReleaseIsRead() {
        val release = read("$banner,${release(7)}").single()
        assertEquals(listOf(7L, "Night", "Ann", 1_800_000_000L), listOf(release.id, release.title, release.user?.username, release.releaseCountdown))
        assertEquals("given in seconds", 1_800_000_000_000L, release.dropsAt(1_799_999_999_999L))
        assertNull("out", release.dropsAt(1_800_000_000_000L))
        assertNull("no date", release.copy(releaseCountdown = null).dropsAt(0))
    }

    @Test
    fun otherSectionsAndUnknownPlaylistsAreLeftOut() {
        assertTrue(read(banner).isEmpty())
        assertTrue(read(release(8)).isEmpty())
        assertTrue(JsonParser.parseString("{}").asJsonObject.featuredReleases().isEmpty())
    }

    @Test
    fun theRequestIsTheirs() {
        val url = embeddedProfileUrl(3, Date(0))
        assertTrue(url, url.startsWith("https://api-mobile.soundcloud.com/search/query?q=soundcloud%3Ausers%3A3&layout=soundcloud%3Alayouts%3Auser_profile_embedded&version=v10&device_time="))
    }

    @Test
    fun theTimeLeftIsCut() {
        assertEquals(listOf("03", "04", "05", "06"), countdownParts(((3 * 24 + 4) * 3600 + 5 * 60 + 6) * 1000L))
        assertEquals(listOf("00", "00", "00", "01"), countdownParts(1))
        assertEquals(listOf("00", "00", "00", "00"), countdownParts(-5))
        assertEquals(listOf("120", "00", "00", "00"), countdownParts(120 * 86_400_000L))
    }
}
