package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Comment
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class CommentThreadUpdatesTest {
    private fun row(id: Long, time: Long = id, text: String = "") = Comment(id, text, "", time, null)

    @Test fun pageAndAcknowledgementShareOneKey() {
        val rows = mutableListOf(row(1))
        rows.acceptPost(row(1), null, CommentSort.NEWEST, false)
        assertEquals(listOf(1L), rows.map { it.id })
        assertEquals(1, commentRoots(rows + rows).size)
    }

    @Test fun nestedReplyAndStandaloneMentionStayDistinct() {
        val root = row(1).copy(replies = listOf(row(2)))
        val rows = mutableListOf(root, row(4, 1, "@name: hello"))
        assertTrue(rows.acceptPost(row(3), 2, CommentSort.NEWEST, false))
        assertTrue(rows.acceptPost(row(3), 2, CommentSort.NEWEST, false))
        assertEquals(listOf(2L, 3L), rows.first().replies!!.map { it.id })
        assertEquals(listOf(1L, 4L), commentRoots(rows + row(2)).map { it.id })
        assertFalse(rows.acceptPost(row(5), 99, CommentSort.NEWEST, false))
    }

    @Test fun pagedOldestWaitsForTheEnd() {
        val rows = mutableListOf(row(1))
        rows.acceptPost(row(2), null, CommentSort.OLDEST, true)
        assertEquals(1, rows.size)
        rows.acceptPost(row(2), null, CommentSort.OLDEST, false)
        rows.acceptPost(row(3), null, CommentSort.NEWEST, true)
        assertEquals(listOf(3L, 1L, 2L), rows.map { it.id })
    }

    @Test fun timestampRespectsLoadedRange() {
        val rows = mutableListOf(row(1), row(3))
        rows.acceptPost(row(2), null, CommentSort.TIMESTAMP, true)
        rows.acceptPost(row(4), null, CommentSort.TIMESTAMP, true)
        assertEquals(listOf(1L, 2L, 3L), rows.map { it.id })
    }

    @Test fun requireConfirmedMutationEvenForHttpSuccess() {
        fun accepted(json: String, like: Boolean) = JsonParser.parseString(json).asJsonObject.commentLikeAccepted(like)
        assertFalse(accepted("""{"data":null}""", true))
        assertFalse(accepted("""{"errors":[{}],"data":{"removeInteraction":true}}""", false))
        assertFalse(accepted("""{"data":{"removeInteraction":false}}""", false))
        assertTrue(accepted("""{"data":{"removeInteraction":true}}""", false))
        assertTrue(accepted("""{"data":{"upsertInteraction":{"interactionTypeUrn":"like"}}}""", true))
    }
}
