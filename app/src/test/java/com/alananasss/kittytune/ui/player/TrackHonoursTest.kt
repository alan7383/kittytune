package com.alananasss.kittytune.ui.player

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackHonoursTest {
    private fun json(text: String) = JsonParser.parseString(text).asJsonObject

    private fun fan(id: Int, plays: Int, removable: Boolean = false) =
        """{"totalPlays":$plays,"fan":{"allowedInteractions":{"canRemove":$removable},"avatarUrlTemplate":"https://i1.sndcdn.com/a-{size}.jpg","username":"fan$id","verified":false,"urn":"soundcloud:users:$id"}}"""

    @Test
    fun `fans are read for both periods`() {
        val fans = json("""{"data":{"topFans":{"hasArtistOptedOut":false,"allTime":{"fans":[${fan(1, 40, true)},${fan(2, 9)}]},"firstPeriod":{"fans":[]}}}}""").topFans()
        assertEquals(listOf(TopFan(1, "fan1", "https://i1.sndcdn.com/a-t120x120.jpg", false, 40, true), TopFan(2, "fan2", "https://i1.sndcdn.com/a-t120x120.jpg", false, 9, false)), fans[FanPeriod.ALL_TIME])
        assertTrue(fans.getValue(FanPeriod.FIRST_WEEK).isEmpty())
    }

    @Test
    fun `an artist who opted out has no fans shown`() {
        assertTrue(json("""{"data":{"topFans":{"hasArtistOptedOut":true,"allTime":{"fans":[${fan(1, 4)}]}}}}""").topFans().isEmpty())
        assertTrue(json("""{"errors":[{}],"data":null}""").topFans().isEmpty())
    }

    @Test
    fun `earned badges come first and use their own picture`() {
        fun badge(name: String, earned: String) = """{"earnedAt":$earned,"template":{"icon":"https://x/$name-on.svg","lockedIcon":"https://x/$name-off.svg","templateName":"$name"}}"""
        val badges = json("""{"data":{"trackBadges":[${badge("CHARTED", "null")},${badge("FIRST_TEN_LISTENERS", "1593561600")},${badge("FIRST_FIVE_HUNDRED_COMMENTS", "1704844800")}]}}""").trackBadges()
        assertEquals(listOf("FIRST_FIVE_HUNDRED_COMMENTS", "FIRST_TEN_LISTENERS", "CHARTED"), badges.map { it.kind })
        assertEquals(listOf("https://x/FIRST_FIVE_HUNDRED_COMMENTS-on.svg", "https://x/FIRST_TEN_LISTENERS-on.svg", "https://x/CHARTED-off.svg"), badges.map { it.icon })
        assertEquals(listOf(BadgeTexts.TALKED_ABOUT to 500, BadgeTexts.FIRST_FANS to 10, BadgeTexts.CHARTED to null), badges.map { it.wording() })
    }

    @Test
    fun `a badge this app does not know has no wording`() = assertNull(TrackBadge("FIRST_MOON_LANDING", null, null).wording())
}
