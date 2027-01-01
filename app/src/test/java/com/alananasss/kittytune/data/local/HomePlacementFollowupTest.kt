package com.alananasss.kittytune.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class HomePlacementFollowupTest {
    private val feed = listOf("builtin:continue", "builtin:listening_stats", "sc:home-reposts", "sc:new")
    private val order = listOf("sc:home-reposts", "builtin:listening_stats")
    private fun resolve(placement: HomeNewSectionsPlacement) =
        HomeLayoutResolver.resolveOrder(feed, { it }, ::isSoundCloudDynamicKey, HomeLayoutConfig(order = order, newSectionsPlacement = placement))

    @Test
    fun bottomSettingDoesNotMoveRestoredContinueToBottom() {
        assertEquals(listOf("builtin:continue", "sc:home-reposts", "builtin:listening_stats", "sc:new"), resolve(HomeNewSectionsPlacement.BOTTOM))
    }

    @Test
    fun topSettingMovesTheNewSoundCloudShelfButNotTheRestoredLocalOne() {
        assertEquals(listOf("builtin:continue", "sc:new", "sc:home-reposts", "builtin:listening_stats"), resolve(HomeNewSectionsPlacement.TOP_OF_FEED))
    }
}
