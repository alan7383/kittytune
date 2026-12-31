package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Comment

/** Immutable composer submission carrying the optional secret token for private tracks. */
internal data class CommentPostRequest(
    val trackId: Long,
    val body: String,
    val timestamp: Long,
    val parentId: Long?,
    val secretToken: String? = null,
)

internal fun commentPostRequest(
    trackId: Long,
    secretToken: String?,
    body: String,
    explicitTimestamp: Long?,
    playingTrackId: Long?,
    playingPosition: Long,
    parentId: Long?,
    parentTimestamp: Long?,
): CommentPostRequest {
    val timestamp = if (parentId != null) parentTimestamp ?: 0L
        else explicitTimestamp ?: if (trackId == playingTrackId) playingPosition else 0L
    return CommentPostRequest(trackId, body, timestamp.coerceAtLeast(0L), parentId, secretToken)
}

internal fun isReplyAllowed(
    commentPageTrackId: Long?,
    targetTrackId: Long,
    reply: Comment?,
): Boolean = reply == null || (commentPageTrackId == targetTrackId && !reply.user?.username.isNullOrBlank())

internal fun composerRequest(
    trackId: Long,
    secretToken: String?,
    body: String,
    timestamp: Long?,
    playingId: Long?,
    position: Long,
    reply: Comment?,
    roots: List<Comment>,
): CommentPostRequest {
    val parentId = reply?.let { child ->
        roots.firstOrNull { root -> root.replies.orEmpty().any { it.id == child.id } }?.id ?: child.id
    }
    return commentPostRequest(trackId, secretToken, body, timestamp, playingId, position, parentId, reply?.trackTimestamp)
}
