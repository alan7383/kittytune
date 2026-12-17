package com.alananasss.kittytune.data.sync

data class SyncPlaylistInfo(
    val title: String, val artist: String, val artworkUrl: String,
    val permalinkUrl: String, val trackCount: Int, val isAlbum: Boolean,
) {
    fun usable(): Boolean = !title.isNullOrBlank() && !permalinkUrl.isNullOrBlank() &&
        (permalinkUrl.startsWith("https://") || permalinkUrl.startsWith("spotify:"))
}
