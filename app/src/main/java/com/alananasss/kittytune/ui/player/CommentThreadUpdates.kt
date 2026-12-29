package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Comment
import com.google.gson.JsonObject

// Only explicit server relationships define threads. A mention alone is not a reply.
internal fun commentRoots(rows: List<Comment>): List<Comment> {
    val nested = HashSet<Long>()
    val seen = HashSet<Long>()
    for (row in rows) row.replies?.forEach { nested.add(it.id) }
    return rows.filter { it.id !in nested && seen.add(it.id) }
}

internal fun MutableList<Comment>.acceptPost(
    posted: Comment, parentId: Long?, sort: CommentSort, morePages: Boolean,
): Boolean {
    if (any { row -> row.id == posted.id || row.replies.orEmpty().any { it.id == posted.id } }) return true
    if (parentId != null) {
        val i = indexOfFirst { row -> row.id == parentId || row.replies.orEmpty().any { it.id == parentId } }
        if (i < 0) return false
        val root = this[i]
        this[i] = root.copy(replies = root.replies.orEmpty() + posted)
        return true
    }
    when (sort) {
        CommentSort.NEWEST, CommentSort.POPULAR -> add(0, posted)
        CommentSort.OLDEST -> if (!morePages) add(posted)
        CommentSort.TIMESTAMP -> {
            val time = posted.trackTimestamp ?: 0L
            val i = indexOfFirst { (it.trackTimestamp ?: 0L) > time }
            if (i >= 0) add(i, posted) else if (!morePages) add(posted)
        }
    }
    return true
}

internal fun JsonObject.commentLikeAccepted(like: Boolean): Boolean {
    val errors = get("errors")
    if (errors != null && !errors.isJsonNull && (!errors.isJsonArray || errors.asJsonArray.size() > 0)) return false
    val payload = get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
    return if (like) {
        val result = payload.get("upsertInteraction")?.takeIf { it.isJsonObject }?.asJsonObject
        result?.get("interactionTypeUrn")?.takeIf { it.isJsonPrimitive }?.asString?.isNotBlank() == true
    } else payload.get("removeInteraction")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
}
