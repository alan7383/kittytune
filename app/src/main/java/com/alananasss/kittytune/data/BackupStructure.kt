package com.alananasss.kittytune.data

import com.google.gson.JsonObject

/** The fields of [FullBackupData] as they were declared, for the files whose names were lost. */
private val RENAMED_FIELDS = listOf(
    "localTracks", "localPlaylists", "playlistRefs", "savedArtists", "history", "likedTracks", "achievements", "playerPrefs",
    "listeningStats", "preferenceTypes", "folders", "itemMetas", "trims", "lyricsOffsets", "likedPlaylistIds",
)

/**
 * Up to 3.3.3, Android release builds wrote these fields as "a", "b", "c"... and then refused their own files.
 * The letters follow the order of declaration, so the names can be given back; any other file is returned as it is.
 */
internal fun withFieldNames(root: JsonObject): JsonObject {
    if (root.has("version") || root.has("localTracks")) return root
    val first = ('a'..'c').firstOrNull { root.get(it.toString())?.isJsonArray == true } ?: return root
    return JsonObject().apply {
        addProperty("version", if (root.has((first + 9).toString())) 2 else 1)
        root.get((first - 1).toString())?.let { add("timestamp", it) }
        RENAMED_FIELDS.forEachIndexed { index, name -> root.get((first + index).toString())?.let { add(name, it) } }
    }
}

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
