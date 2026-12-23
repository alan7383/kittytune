package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.domain.toComment
import org.junit.Assert.*
import org.junit.Test

class CommentRulesTest {
    private fun row(id: Long, replies: List<Comment>? = null, total: Int = 0, cursor: String? = null, deleted: Boolean = false) = Comment(
        id = id, body = "c$id", createdAt = "", trackTimestamp = null, user = null,
        replies = replies, isDeleted = deleted, repliesTotal = total, repliesCursor = cursor,
    )

    @Test
    fun `everyone deletes their own comments, and artists any on their tracks`() {
        assertEquals(CommentRights(delete = true, report = false, reportDeletes = false, block = false), commentRights(1, 1, 9))
        assertEquals(CommentRights(delete = false, report = true, reportDeletes = false, block = true), commentRights(1, 2, 9))
        assertEquals(CommentRights(delete = true, report = true, reportDeletes = true, block = true), commentRights(9, 2, 9))
        assertEquals(CommentRights(delete = true, report = false, reportDeletes = false, block = false), commentRights(9, 9, 9))
        assertEquals("a guest can do nothing", CommentRights(false, false, false, false), commentRights(0, 0, 0))
    }

    @Test
    fun `a deleted comment leaves, unless others answered it`() {
        val rows = mutableListOf(row(1), row(2, listOf(row(21), row(22)), total = 5, cursor = "next"), row(3, listOf(row(31))))
        rows.removeComment(1)
        assertEquals(listOf(2L, 3L), rows.map { it.id })
        rows.removeComment(21)
        assertEquals(listOf(22L), rows[0].replies!!.map { it.id })
        assertEquals(4, rows[0].repliesTotal)
        rows.removeComment(3)
        assertTrue(rows[1].isDeleted)
        rows.removeComment(31)
        assertEquals("the empty line goes with its last answer", listOf(2L), rows.map { it.id })
    }

    @Test
    fun `more replies follow the ones already shown`() {
        val thread = row(1, listOf(row(11), row(12)), total = 5, cursor = "a")
        assertEquals(3, thread.repliesLeft)
        val next = thread.withMoreReplies(listOf(row(12), row(13), row(14)), "b", deleted = setOf(14L))
        assertEquals(listOf(11L, 12L, 13L), next.replies!!.map { it.id })
        assertEquals("b", next.repliesCursor)
        assertNull("a cursor that does not move would ask forever", next.withMoreReplies(emptyList(), "b", emptySet()).repliesCursor)
    }

    @Test
    fun `a change reaches replies too`() {
        val rows = mutableListOf(row(1, listOf(row(11))), row(2))
        rows.updateComment(11) { it.copy(isLiked = true, likesCount = 4) }
        assertTrue(rows[0].replies!!.single().isLiked)
        assertEquals(4, rows[0].replies!!.single().likesCount)
        assertFalse(rows[1].isLiked)
    }

    @Test
    fun `requests carry what SoundCloud's app sends`() {
        val gson = com.google.gson.Gson()
        val replies = gson.toJsonTree(commentRepliesRequest("soundcloud:tracks:1", 7, null, "", null)).asJsonObject["variables"].asJsonObject
        assertEquals("soundcloud:comments:7", replies["commentUrn"].asString)
        assertEquals("""{"sort":"DESCENDING","first":10}""", replies["options"].toString())
        assertEquals(
            """{"comment_urn":"soundcloud:comments:7","should_delete":true}""",
            gson.toJson(com.alananasss.kittytune.data.network.ReportCommentRequest("soundcloud:comments:7", true)),
        )
    }

    @Test
    fun `replies tell how many are left and where they go on`() {
        val json = """{"data":{"trackComments":{"comments":[{"urn":"soundcloud:comments:1","replies":{"total":8,
            "comments":[{"urn":"soundcloud:comments:2"}],"pageInfo":{"endCursor":"abc","hasNextPage":true}}}]}}}"""
        val comment = com.google.gson.Gson().fromJson(json, com.alananasss.kittytune.domain.GraphQlCommentsResponse::class.java)
            .data!!.trackComments!!.comments!!.single().toComment(null, null)
        assertEquals("abc", comment.repliesCursor)
        assertEquals(7, comment.repliesLeft)
    }

    @Test
    fun `the report form names the comment and the track's secret only when there is one`() {
        assertEquals(
            "https://m.soundcloud.com/pages/report-content?reporter_urn=soundcloud:users:1&content_urn=soundcloud:comments:2",
            commentReportUrl(1, 2, null),
        )
        assertTrue(commentReportUrl(1, 2, "s-abc").endsWith("&content_secret_token=s-abc"))
    }
}
