package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Whether SoundCloud can sort comments by popularity. Its own app has the query since 2026.12, behind a switch, but on
 * 28 December 2026 the server still answered `Cannot query field "popularTrackComments"`. So it is asked once per run,
 * and the sort is offered from the day it answers.
 */
class PopularComments(
    private val scope: CoroutineScope,
    private val ask: suspend (GraphQlRequest) -> JsonObject,
) {
    var available by mutableStateOf(false)
        private set

    /** SoundCloud's app does not ask for the replies here, so the server may turn them down. */
    var withReplies = true
        private set

    private var refused = false
    private var check: Job? = null

    val sorts: List<CommentSort>
        get() = CommentSort.entries.filter { it != CommentSort.POPULAR || available }

    /** Asks about a track known to have comments: an empty answer then proves nothing, and the next track is tried. */
    fun check(trackUrn: String, token: String?) {
        if (available || refused || check?.isActive == true) return
        check = scope.launch {
            for (replies in listOf(true, false)) {
                val options = listOfNotNull("first" to 1, token?.let { "token" to it }).toMap()
                val answer = try {
                    ask(commentsRequest(CommentSort.POPULAR, mapOf("trackUrn" to trackUrn, "options" to options), replies))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@launch
                }
                when (answer.popularAnswer()) {
                    PopularAnswer.WORKS -> {
                        withReplies = replies
                        available = true
                        return@launch
                    }
                    PopularAnswer.UNSURE -> return@launch
                    PopularAnswer.MISSING -> break
                    PopularAnswer.REFUSED -> Unit
                }
            }
            refused = true
        }
    }
}

internal enum class PopularAnswer { WORKS, UNSURE, REFUSED, MISSING }

internal fun JsonObject.popularAnswer(): PopularAnswer {
    val errors = get("errors")?.takeIf { it.isJsonArray && it.asJsonArray.size() > 0 }?.toString()
    if (errors != null) return when {
        "popularTrackComments" in errors && "Cannot query field" in errors -> PopularAnswer.MISSING
        "Unauthorized" in errors || "UNAUTHENTICATED" in errors || "LOGIN_REQUIRED" in errors -> PopularAnswer.UNSURE
        else -> PopularAnswer.REFUSED
    }
    val comments = get("data")?.takeIf { it.isJsonObject }?.asJsonObject
        ?.get("trackComments")?.takeIf { it.isJsonObject }?.asJsonObject
        ?.get("comments")?.takeIf { it.isJsonArray }?.asJsonArray
    return when {
        comments == null -> PopularAnswer.REFUSED
        comments.size() == 0 -> PopularAnswer.UNSURE
        else -> PopularAnswer.WORKS
    }
}

/** One page of a track's comments. Popular ones have a query of their own, answered in the same shape. */
internal fun commentsRequest(sort: CommentSort, variables: Any, replies: Boolean = true): GraphQlRequest {
    val popular = sort == CommentSort.POPULAR
    val name = if (popular) "PopularComments" else "CommentsWithReactions"
    val field = if (popular) "trackComments: popularTrackComments" else "trackComments"
    val replyFields = if (replies) "replies { comments { $COMMENT } total pageInfo { endCursor hasNextPage } }" else ""
    return GraphQlRequest(
        name,
        "query $name(\$trackUrn: ID!, \$creatorUrn: String, \$options: TrackCommentsOptionsInput) { " +
            "$field(trackUrn: \$trackUrn, options: \$options) { " +
            "comments { $COMMENT $replyFields } pageInfo { endCursor hasNextPage } } }",
        variables,
    )
}

private const val COMMENT =
    "body trackTime createdAtTimestamp urn user { urn username permalink userAvatarUrlTemplate verified } " +
        "reactions { creatorReaction(creatorUrn: \$creatorUrn) reactionCounts { reactionTypeValueUrn count } userReaction }"
