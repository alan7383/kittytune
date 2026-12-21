package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.local.HistoryItem
import com.alananasss.kittytune.data.local.HistoryPlaylistArtwork
import com.alananasss.kittytune.domain.HistoryRoute

/** Match exactly the same non-track internal IDs as the startup DAO cleanup. */
internal fun HistoryItem.isGeneratedMixHistory(): Boolean = type != "TRACK" &&
    (HistoryRoute.isGeneratedMixId(id) || HistoryRoute.isGeneratedMixId(originalUrl))

/** Keep history order and filtering, resolving local covers once per bounded batch. */
internal suspend fun prepareHistoryArtwork(
    items: List<HistoryItem>,
    lookup: suspend (List<Long>) -> List<HistoryPlaylistArtwork>,
): List<HistoryItem> {
    val visible = items.filterNot(HistoryItem::isGeneratedMixHistory)
    val ids = visible.asSequence().filter { it.type == "PLAYLIST" && it.numericId < 0 }
        .map { it.numericId }.distinct().toList()
    val covers = HashMap<Long, HistoryPlaylistArtwork>(ids.size)
    // History is capped at 1000 rows. Stay below older SQLite's 999 bind limit.
    for (batch in ids.chunked(900)) for (cover in lookup(batch)) covers[cover.id] = cover
    return visible.map { item ->
        if (item.type == "PLAYLIST" && item.numericId < 0) {
            val local = covers[item.numericId]
            if (local?.localCoverPath?.isNotEmpty() == true) {
                item.copy(imageUrl = local.localCoverPath)
            } else if (item.imageUrl.contains("picsum.photos")) {
                item.copy(imageUrl = local?.artworkUrl?.takeIf { !it.contains("picsum.photos") } ?: "")
            } else item
        } else if (item.imageUrl.contains("picsum.photos")) item.copy(imageUrl = "")
        else item
    }
}
