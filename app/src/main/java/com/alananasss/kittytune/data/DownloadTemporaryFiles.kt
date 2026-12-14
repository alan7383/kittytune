package com.alananasss.kittytune.data

internal object DownloadTemporaryFiles {
    fun belongsTo(name: String, trackId: Long): Boolean =
        name.startsWith("temp_${trackId}.") || name == "temp_art_${trackId}.jpg" || name.startsWith("tagged_${trackId}.")
}
