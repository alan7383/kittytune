package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopularCommentsTest {
    private val missing = """{"errors":[{"message":"Cannot query field \"popularTrackComments\" on type \"Query\"."}]}"""
    private val works = """{"data":{"trackComments":{"comments":[{"urn":"soundcloud:comments:1"}]}}}"""
    private val empty = """{"data":{"trackComments":{"comments":[]}}}"""
    private val noReplies = """{"errors":[{"message":"Cannot query field \"replies\" on type \"PopularComment\"."}]}"""

    private val asked = mutableListOf<GraphQlRequest>()

    private fun server(answer: (GraphQlRequest) -> String) =
        PopularComments(CoroutineScope(Dispatchers.Unconfined)) { asked += it; json(answer(it)) }

    private fun json(text: String): JsonObject = JsonParser.parseString(text).asJsonObject

    @Test fun hiddenAndAskedOnlyOnceWhileTheServerLacksIt() {
        val popular = server { missing }
        repeat(3) { popular.check("soundcloud:tracks:$it", null) }
        assertFalse(popular.available)
        assertFalse(CommentSort.POPULAR in popular.sorts)
        assertEquals(1, asked.size)
    }

    @Test fun offeredAsSoonAsTheServerAnswers() {
        val popular = server { works }
        popular.check("soundcloud:tracks:1", null)
        assertTrue(popular.available && popular.withReplies)
        assertEquals(CommentSort.entries.toList(), popular.sorts)
    }

    @Test fun offeredWithoutRepliesWhenOnlyThoseAreRefused() {
        val popular = server { if ("replies" in it.query) noReplies else works }
        popular.check("soundcloud:tracks:1", null)
        assertTrue(popular.available)
        assertFalse(popular.withReplies)
    }

    @Test fun anEmptyAnswerOrALostConnectionIsAskedAgain() {
        var turn = 0
        val popular = server { when (turn++) { 0 -> empty; 1 -> error("offline"); else -> works } }
        popular.check("soundcloud:tracks:1", null)
        popular.check("soundcloud:tracks:2", null)
        assertFalse(popular.available)
        popular.check("soundcloud:tracks:3", null)
        assertTrue(popular.available)
    }

    @Test fun onlyThePopularSortUsesTheNewField() {
        assertTrue("trackComments: popularTrackComments(" in commentsRequest(CommentSort.POPULAR, emptyMap<String, Any>()).query)
        assertFalse("popular" in commentsRequest(CommentSort.NEWEST, emptyMap<String, Any>()).query)
    }
}
