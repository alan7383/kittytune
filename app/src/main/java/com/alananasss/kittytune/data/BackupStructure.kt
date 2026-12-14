package com.alananasss.kittytune.data
import com.google.gson.JsonObject

internal fun validateBackupStructure(root: JsonObject) {
    val version = root.get("version")?.takeIf { it.isJsonPrimitive }?.asInt
    require(version in 1..2) { "Unsupported backup version" }
    for (name in listOf("localTracks", "localPlaylists", "playlistRefs", "savedArtists", "history", "likedTracks")) {
        val rows = root.get(name)
        require(rows?.isJsonArray == true && rows.asJsonArray.all { it.isJsonObject }) { "Invalid backup collection: $name" }
    }
    for (name in listOf("achievements", "playerPrefs")) {
        require(root.get(name)?.isJsonObject == true) { "Invalid backup preferences: $name" }
    }
}
