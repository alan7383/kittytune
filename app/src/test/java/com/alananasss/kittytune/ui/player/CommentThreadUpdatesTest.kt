package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.mutableStateOf
import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.domain.User
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class CommentThreadUpdatesTest {
    private fun row(id: Long, time: Long = id, text: String = "", username: String? = null) =
        Comment(id, text, "", time, username?.let { User(id = id + 1000L, username = it, avatarUrl = null) })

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

    @Test fun topLevelPostIgnoresOpenReplyAndReplyKeepsParent() {
        val child = row(2, 400, username = "bob")
        val root = row(1, 200, username = "alice").copy(replies = listOf(child))
        val composer = SheetCommentComposer()
        composer.text = "top"
        composer.start(child)
        assertEquals("@bob ", composer.text)
        composer.text = "answer"
        fun request(reply: Comment?) = composerRequest(7, null, "text", null, 7, 900, reply, listOf(root))
        assertNull(request(null).parentId)
        assertEquals(900L, request(null).timestamp)
        assertEquals(1L, request(composer.reply).parentId)
        assertEquals(400L, request(composer.reply).timestamp)
        composer.sent(null)
        assertEquals("answer", composer.text)
        assertEquals(2L, composer.reply?.id)
    }

    @Test fun likesPreserveReplyDraftsAndCancellingRestoresTopLevel() {
        val original = row(3, username = "carol")
        val topLevelState = mutableStateOf("")
        val composer = SheetCommentComposer(topLevelState)
        composer.text = "unrelated draft"
        composer.start(original)
        composer.text = "  reply in progress  "
        composer.start(original.copy(isLiked = true, likesCount = 1))
        assertEquals("  reply in progress  ", composer.text)
        composer.cancel()
        assertNull(composer.reply)
        assertEquals("unrelated draft", composer.text)

        val reopened = SheetCommentComposer(topLevelState)
        assertEquals("unrelated draft", reopened.text)
    }

    @Test fun successfulReplyDoesNotEraseTopLevelDraft() {
        val composer = SheetCommentComposer()
        composer.text = "keep"
        composer.start(row(1, username = "alice"))
        composer.text = "sent"
        composer.sent(composer.reply)
        assertNull(composer.reply)
        assertEquals("keep", composer.text)
    }

    @Test fun replyRequiresMatchingTrackAndUsableUsername() {
        assertTrue(isReplyAllowed(commentPageTrackId = 7L, targetTrackId = 10L, reply = null))
        assertFalse(isReplyAllowed(commentPageTrackId = 7L, targetTrackId = 10L, reply = row(1, username = "alice")))
        assertFalse(isReplyAllowed(commentPageTrackId = 7L, targetTrackId = 7L, reply = row(1, username = null)))
        assertFalse(isReplyAllowed(commentPageTrackId = 7L, targetTrackId = 7L, reply = row(1, username = "   ")))
        assertTrue(isReplyAllowed(commentPageTrackId = 7L, targetTrackId = 7L, reply = row(1, username = "alice")))
    }
}
