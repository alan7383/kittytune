package com.alananasss.kittytune

import com.alananasss.kittytune.data.notifications.reactionEmoji
import com.alananasss.kittytune.ui.player.*
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReactionsTest {
    private val fire = "\uD83D\uDD25"
    private val frog = "\uD83D\uDC38"

    @Test fun `there is no heart among the emoji sent, SoundCloud refuses it`() {
        assertEquals(listOf("1f525", "1f44f", "1f979").map { "sc:interactiontypevalue:$it" }, REACTION_EMOJIS.map { it.reactionUrn() })
        assertFalse(REACTION_EMOJIS.any { it.startsWith("\u2764") })
    }

    @Test fun `emoji are read back from their code points`() {
        assertEquals(fire, emojiOfReaction("sc:interactiontypevalue:1f525"))
        assertEquals("\u2764\uFE0F", emojiOfReaction("sc:interactiontypevalue:2764-fe0f"))
        for (other in listOf(null, "sc:interactiontypevalue:like", "1f525-", "100")) assertEquals(null, emojiOfReaction(other))
        assertEquals(fire, reactionEmoji("sc:interactiontypevalue:1f525"))
        assertEquals(fire, reactionEmoji("FIRE"))
    }

    @Test fun `any emoji the server counts is shown, support last`() {
        val counts = JsonParser.parseString("""{"data":{"interactionCountsByParent":{"interactionCounts":[
            {"count":2,"interactionTypeValueUrn":"sc:interactiontypevalue:1f4b8"},{"count":3,"interactionTypeValueUrn":"sc:interactiontypevalue:1f438"},
            {"count":0,"interactionTypeValueUrn":"sc:interactiontypevalue:1f525"}]}}}""").asJsonObject.reactionCounts()
        assertEquals(mapOf(SUPPORT_REACTION to 2, frog to 3), counts)
        assertEquals(REACTION_EMOJIS + frog + SUPPORT_REACTION, shownReactions(counts))
    }

    @Test fun `people come with their second, their emoji and the next page`() {
        val answer = JsonParser.parseString("""{"data":{"parentInteractions":{"pageInfo":{"hasNextPage":true,"endCursor":"c2"},"interactions":[
            {"targetUrn":"ts:73","interactionTypeValueUrn":"sc:interactiontypevalue:1f525","user":{"urn":"soundcloud:users:5","username":"a","userAvatarUrlTemplate":""}},
            {"targetUrn":"soundcloud:tracks:1#secondsTimestamp=12","user":{"urn":"soundcloud:users:6","username":"b"}}]}}}""").asJsonObject
        val people = answer.reactionPeople()
        assertEquals(listOf(73L, 12L), people.map { it.second })
        assertEquals(listOf(fire, null), people.map { it.emoji })
        assertEquals("c2", answer.nextReactionCursor("parentInteractions"))
    }

    @Test fun `the emoji of each second of a minute`() {
        val answer = JsonParser.parseString("""{"data":{"targetInteractions":[{"targetUrn":"ts:4","userInteraction":"sc:interactiontypevalue:1f525"},{"targetUrn":"ts:5","userInteraction":null}]}}""")
        assertEquals(mapOf(4L to fire), answer.asJsonObject.reactionMoments())
    }

    @Test fun `an emoji on a repost goes on, then off`() {
        val on = RepostEmoji(mapOf(fire to 2)).toggled(fire)
        assertEquals(RepostEmoji(mapOf(fire to 3), setOf(fire)), on)
        assertEquals(RepostEmoji(mapOf(fire to 2)), on.toggled(fire))
        assertEquals(RepostEmoji(), RepostEmoji(mapOf(fire to 1), setOf(fire)).toggled(fire))
    }
}
