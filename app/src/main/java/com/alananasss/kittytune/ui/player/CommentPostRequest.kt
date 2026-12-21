package com.alananasss.kittytune.ui.player

/** Immutable composer submission, including the destination for any subsequent retry. */
internal data class CommentPostRequest(
    val trackId: Long,
    val body: String,
    val timestamp: Long,
    val parentId: Long?,
    val permalink: String?,
)

internal fun commentPostRequest(
    trackId: Long,
    permalink: String?,
    body: String,
    explicitTimestamp: Long?,
    playingTrackId: Long?,
    playingPosition: Long,
    parentId: Long?,
    parentTimestamp: Long?,
): CommentPostRequest {
    val timestamp = if (parentId != null) parentTimestamp ?: 0L
        else explicitTimestamp ?: if (trackId == playingTrackId) playingPosition else 0L
    return CommentPostRequest(trackId, body, timestamp.coerceAtLeast(0L), parentId, permalink)
}
