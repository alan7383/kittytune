package com.alananasss.kittytune.data.local

/** Only the three fields history artwork needs, instead of the full LocalPlaylist row. */
data class HistoryPlaylistArtwork(val id: Long, val artworkUrl: String, val localCoverPath: String?)
