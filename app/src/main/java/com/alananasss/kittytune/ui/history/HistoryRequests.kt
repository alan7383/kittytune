package com.alananasss.kittytune.ui.history

internal fun historyPlaylistUrns(urns: List<String>): List<String> =
    urns.filter { urn ->
        (urn.startsWith("soundcloud:system-playlists:") &&
            !urn.startsWith("soundcloud:system-playlists:artist-stations:") &&
            !urn.startsWith("soundcloud:system-playlists:track-stations:")) ||
            (urn.startsWith("soundcloud:playlists:") && urn.substringAfterLast(':').toLongOrNull() != null)
    }
        .distinct()

// Bound duplicate-only walks even if a server continually emits fresh cursors.
internal class HistoryPageCursors {
    private val visited = hashSetOf<String>()
    fun enter(url: String): Boolean = visited.size < 8 && visited.add(url)
}
