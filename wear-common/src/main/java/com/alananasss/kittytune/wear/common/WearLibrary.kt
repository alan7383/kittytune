package com.alananasss.kittytune.wear.common

import kotlinx.serialization.Serializable

/** A shelf of the phone's library: a playlist, an album, the liked songs or the downloads. */
@Serializable
data class WearPlaylist(
    val id: Long,
    val title: String = "",
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val isAlbum: Boolean = false,
) {
    val isLikes: Boolean get() = id == LIKES_ID
    val isDownloads: Boolean get() = id == DOWNLOADS_ID

    companion object {
        const val LIKES_ID = -1L
        const val DOWNLOADS_ID = -2L
    }
}

@Serializable
data class WearLibrary(val playlists: List<WearPlaylist> = emptyList())

/**
 * A song as the watch shows it. [ref] is the phone's own description of it, which the watch hands back
 * untouched: a numeric id alone does not say which service the song comes from.
 */
@Serializable
data class WearTrack(
    val id: Long,
    val title: String = "",
    val artist: String = "",
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val isLiked: Boolean = false,
    val ref: String = "",
)

/** [shuffleSeed] gives the same shuffled order for every page asked with it. */
@Serializable
data class WearTracksRequest(
    val playlistId: Long,
    val offset: Int = 0,
    val limit: Int = PAGE_SIZE,
    val shuffleSeed: Long? = null,
) {
    companion object {
        /** With their refs, this many songs stay well under the 100 KB a message may weigh. */
        const val PAGE_SIZE = 40
    }
}

@Serializable
data class WearTracksPage(val tracks: List<WearTrack> = emptyList(), val offset: Int = 0, val total: Int = 0)

/** Plays a playlist on the phone or the computer it drives. [trackId] wins over [index] if the list has moved. */
@Serializable
data class WearPlayRequest(
    val playlistId: Long,
    val index: Int = 0,
    val trackId: Long = 0L,
    val shuffle: Boolean = false,
)

/** What the phone is playing, for the watch to carry on with. */
@Serializable
data class WearQueue(val tracks: List<WearTrack> = emptyList(), val index: Int = 0, val positionMs: Long = 0L)

@Serializable
data class WearLikeRequest(val ref: String, val liked: Boolean)

/**
 * Where the watch finds the audio of a song. [url] is null when only the phone can read it (a file it keeps, a
 * service it decodes): the watch then reads [relayId] through the phone. [relayId] also works as a second
 * chance when a link only answers the phone's own network address.
 */
@Serializable
data class WearStream(
    val relayId: String,
    val url: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val isDrm: Boolean = false,
)

@Serializable
data class WearReadRequest(val relayId: String, val position: Long, val length: Int) {
    companion object {
        const val MAX_LENGTH = 64 * 1024
    }
}

@Serializable
data class WearLicenseRequest(val relayId: String, val challenge: String)
