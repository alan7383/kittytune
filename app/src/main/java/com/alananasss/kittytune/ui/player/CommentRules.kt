package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.data.playbackKey
import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.domain.GraphQlCommentsVariables
import com.alananasss.kittytune.domain.GraphQlRepliesOptionsInput
import com.alananasss.kittytune.domain.GraphQlRepliesVariables
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.domain.Track

/** Only SoundCloud songs have comments. An id of another service or of a local file must never be sent there. */
internal fun Track.hasSoundCloudComments(): Boolean = id > 0L && playbackKey().source == "soundcloud"

/** What the signed-in person may do with a comment, by the same rules as SoundCloud's own app. */
internal data class CommentRights(
    val delete: Boolean,
    val report: Boolean,
    /** The artist's report also takes the comment off the track. */
    val reportDeletes: Boolean,
    val block: Boolean,
)

internal fun commentRights(myId: Long, authorId: Long?, artistId: Long?): CommentRights {
    val mine = myId != 0L && authorId == myId
    val onMyTrack = myId != 0L && artistId == myId
    val someoneElses = myId != 0L && !mine
    return CommentRights(
        delete = mine || onMyTrack,
        report = someoneElses,
        reportDeletes = someoneElses && onMyTrack,
        block = someoneElses && authorId != null && authorId != 0L,
    )
}

internal fun commentReportUrl(myId: Long, commentId: Long, secretToken: String?): String =
    reportUrl(myId, "soundcloud:comments:$commentId", secretToken)

/** SoundCloud's report form for a comment, a track, a playlist or a profile, the page its own app opens. */
internal fun reportUrl(myId: Long, contentUrn: String, secretToken: String? = null): String =
    "https://m.soundcloud.com/pages/report-content?reporter_urn=soundcloud:users:$myId&content_urn=$contentUrn" +
        (secretToken?.takeIf { it.isNotBlank() }?.let { "&content_secret_token=$it" } ?: "")

/**
 * SoundCloud's own form to ask for a track or an album an artist does not have there, as its app opens it from a
 * profile. The artist's name is filled in too, which its app leaves to type.
 */
internal fun missingMusicUrl(artistId: Long, artistName: String?, country: String?): String {
    fun filled(value: String?) = java.net.URLEncoder.encode(value.orEmpty(), "UTF-8")
    return "https://docs.google.com/forms/d/10hZkkX5zqywd0raUz170fmMZSqXcFd8ifx17f3ALwoY/viewform" +
        "?entry.1872738834=$artistId&entry.1740345600=${filled(country)}&entry.1837262906=${filled(artistName)}"
}

/** Changes one comment, wherever it is in the threads. */
internal fun MutableList<Comment>.updateComment(id: Long, change: (Comment) -> Comment) {
    for (i in indices) {
        val row = this[i]
        if (row.id == id) this[i] = change(row)
        else if (row.replies.orEmpty().any { it.id == id }) {
            this[i] = row.copy(replies = row.replies?.map { if (it.id == id) change(it) else it })
        }
    }
}

/** Takes a deleted comment out. One that has answers stays as an empty line, so the answers keep their place. */
internal fun MutableList<Comment>.removeComment(id: Long) {
    for (i in indices.reversed()) {
        val row = this[i]
        if (row.id == id) {
            if (row.replies.isNullOrEmpty() && row.repliesCursor.isNullOrEmpty()) removeAt(i) else this[i] = row.copy(isDeleted = true)
        } else if (row.replies.orEmpty().any { it.id == id }) {
            val left = row.replies.orEmpty().filterNot { it.id == id }
            if (left.isEmpty() && row.isDeleted && row.repliesCursor == null) removeAt(i)
            else this[i] = row.copy(replies = left, repliesTotal = (row.repliesTotal - 1).coerceAtLeast(0))
        }
    }
}

internal fun Comment.withMoreReplies(page: List<Comment>, nextCursor: String?, deleted: Set<Long>): Comment {
    val known = replies.orEmpty()
    val seen = known.mapTo(HashSet(deleted)) { it.id }
    return copy(
        replies = known + page.filter { seen.add(it.id) },
        repliesCursor = nextCursor?.takeIf { it != repliesCursor },
    )
}

/** Replies SoundCloud has that are not shown yet, or 0 when it did not say. */
internal val Comment.repliesLeft: Int get() = (repliesTotal - replies.orEmpty().size).coerceAtLeast(0)

/** Most liked first. SoundCloud leaves the replies out of this list, so they are asked for one thread at a time. */
internal fun commentRepliesRequest(trackUrn: String, commentId: Long, creatorUrn: String?, after: String?, token: String?) = GraphQlRequest(
    "TrackCommentReplies",
    """
query TrackCommentReplies(
  ${'$'}trackUrn: ID!
  ${'$'}commentUrn: ID!
  ${'$'}creatorUrn: String
  ${'$'}options: TrackCommentRepliesOptionsInput
) {
  trackCommentReplies(trackUrn: ${'$'}trackUrn, commentUrn: ${'$'}commentUrn, options: ${'$'}options) {
    comments {
      body
      trackTime
      createdAtTimestamp
      urn
      user {
        urn
        username
        permalink
        userAvatarUrlTemplate
        verified
      }
      reactions {
        creatorReaction(creatorUrn: ${'$'}creatorUrn)
        reactionCounts {
          reactionTypeValueUrn
          count
        }
        userReaction
      }
    }
    pageInfo {
      endCursor
      hasNextPage
    }
  }
}
    """.trimIndent(),
    GraphQlRepliesVariables(
        trackUrn, "soundcloud:comments:$commentId", creatorUrn,
        GraphQlRepliesOptionsInput(after = after?.takeIf { it.isNotEmpty() }, token = token),
    ),
)
