package com.alananasss.kittytune.data.youtube

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.SongItem
import kotlin.math.abs

/** The id is the one search results and radios give the same video. */
internal fun SongItem.toTrack() = Track(
    id = abs(id.hashCode().toLong()),
    title = title,
    user = User(0L, artists.joinToString(", ") { it.name }.ifBlank { "YouTube" }, null),
    artworkUrl = thumbnail,
    durationMs = (duration ?: 0) * 1000L,
    permalinkUrl = "https://youtube.com/watch?v=$id",
    source = "youtube"
)

/** Every song of a YouTube playlist, however many pages it has. */
internal suspend fun allPlaylistSongs(playlistId: String): List<SongItem> {
    val first = YouTube.playlistSongs(playlistId).getOrThrow()
    val songs = first.songs.toMutableList()
    var next = first.continuation
    while (next != null) {
        val page = YouTube.playlistContinuation(next).getOrThrow()
        songs += page.songs
        next = page.continuation
    }
    return songs
}
