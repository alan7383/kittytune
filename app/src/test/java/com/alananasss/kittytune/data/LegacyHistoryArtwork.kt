package com.alananasss.kittytune.data
import com.alananasss.kittytune.data.local.HistoryItem
import com.alananasss.kittytune.data.local.HistoryPlaylistArtwork
internal suspend fun legacyHistoryArtwork(items: List<HistoryItem>, lookup: suspend (Long) -> HistoryPlaylistArtwork?): List<HistoryItem> {
    return items.filterNot { item ->
            item.originalUrl == "your_mix" ||
            item.originalUrl?.contains("your_mix") == true ||
            item.id == "your_mix" ||
            item.id.contains("your_mix") ||
            item.title.equals("your mix", ignoreCase = true) ||
            item.title.equals("ton mix", ignoreCase = true) ||
            item.title.equals("dein mix", ignoreCase = true) ||
            item.title.equals("твой микс", ignoreCase = true) ||
            item.originalUrl == "my_wave" ||
            item.originalUrl?.contains("my_wave") == true ||
            item.originalUrl?.contains("wave") == true ||
            item.id == "my_wave" ||
            item.id.contains("my_wave") ||
            item.id.contains("wave") ||
            item.title.equals("mywave", ignoreCase = true) ||
            item.title.contains("mywave", ignoreCase = true) ||
            item.title.equals("my wave", ignoreCase = true)
        }.map { item ->
            if (item.type == "PLAYLIST" && item.numericId < 0) {
                val local = lookup(item.numericId)
                if (local?.localCoverPath?.isNotEmpty() == true) {
                    item.copy(imageUrl = local.localCoverPath)
                } else if (item.imageUrl.contains("picsum.photos")) {
                    item.copy(imageUrl = local?.artworkUrl?.takeIf { !it.contains("picsum.photos") } ?: "")
                } else {
                    item
                }
            } else if (item.imageUrl.contains("picsum.photos")) {
                item.copy(imageUrl = "")
            } else {
                item
            }
        }
}
