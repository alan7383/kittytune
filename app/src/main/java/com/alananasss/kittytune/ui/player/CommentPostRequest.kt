package com.alananasss.kittytune.ui.player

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
