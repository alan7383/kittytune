package com.alananasss.kittytune.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPartsTest {

    @Test
    fun `marker round trips and survives a description the user wrote`() {
        val desc = PlaylistParts.withMarker("Late night stuff\nvol. 2", headId = 123L, index = 2)
        assertEquals(PlaylistParts.PartRef(123L, 2), PlaylistParts.parse(desc))
        assertEquals("Late night stuff\nvol. 2", PlaylistParts.withoutMarker(desc))
        // Setting it again replaces the line instead of adding a second one.
        val moved = PlaylistParts.withMarker(desc, headId = 123L, index = 3)
        assertEquals(1, moved.lines().count { it.contains("KittyTune · part") })
        assertEquals(PlaylistParts.PartRef(123L, 3), PlaylistParts.parse(moved))
        assertEquals(PlaylistParts.marker(9L, 2), PlaylistParts.withMarker("", 9L, 2))
    }

    @Test
    fun `no marker, or a nonsense one, is not a part`() {
        assertNull(PlaylistParts.parse(null))
        assertNull(PlaylistParts.parse("part 2 of something"))
        assertNull(PlaylistParts.parse("↳ KittyTune · part 1 of soundcloud:playlists:5"))
    }

    @Test
    fun `numbered titles are matched on their base only`() {
        assertEquals(2, PlaylistParts.numberedAfter("Chill", "Chill (2)"))
        assertEquals(1, PlaylistParts.numberedAfter("Chill", "chill #1"))
        assertNull(PlaylistParts.numberedAfter("Chill", "Chill vibes (2)"))
        assertNull(PlaylistParts.numberedAfter("Chill", "Chill"))
    }

    @Test
    fun `append spills over at 500`() {
        val full = (1L..500L).toList()
        val plan = PlaylistParts.planChainAppend(listOf(full), listOf(501L, 502L, 3L))
        assertEquals(emptyList<Long>(), plan.added)
        assertEquals(listOf(501L, 502L), plan.overflow)
        assertTrue(plan.changed.isEmpty())

        val almost = (1L..499L).toList()
        val plan2 = PlaylistParts.planChainAppend(listOf(almost), listOf(600L, 601L))
        assertEquals(listOf(600L), plan2.added)
        assertEquals(listOf(601L), plan2.overflow)
        assertEquals(setOf(0), plan2.changed)
        assertEquals(500, plan2.lists[0].size)
    }

    @Test
    fun `append goes to the last part and skips tracks anywhere in the chain`() {
        val head = (1L..500L).toList()
        val part = (501L..734L).toList()
        val plan = PlaylistParts.planChainAppend(listOf(head, part), listOf(10L, 600L, 900L, 901L))
        assertEquals(listOf(900L, 901L), plan.added)
        assertEquals(setOf(1), plan.changed)
        assertEquals(236, plan.lists[1].size)
        assertEquals(head, plan.lists[0])
    }

    @Test
    fun `a big chain splits into parts of 500`() {
        val overflow = (1L..1234L).toList()
        val parts = overflow.chunked(PlaylistTrackEdits.MAX_TRACKS)
        assertEquals(listOf(500, 500, 234), parts.map { it.size })
    }

    @Test
    fun `repack keeps the number of lists and the new order`() {
        val lists = listOf(listOf(1L, 2L, 3L), listOf(4L, 5L))
        val out = PlaylistParts.repack(lists, listOf(5L, 4L, 3L, 2L, 1L), limit = 3)!!
        assertEquals(listOf(listOf(5L, 4L, 3L), listOf(2L, 1L)), out)
        assertNull(PlaylistParts.repack(listOf(listOf(1L, 2L, 3L, 4L)), listOf(1L), limit = 3))
    }

    @Test
    fun `store encoding round trips`() {
        val map = mapOf(10L to listOf(11L, 12L), 20L to listOf(21L))
        assertEquals(map, PlaylistPartsStore.decode(PlaylistPartsStore.encode(map)))
        assertEquals(emptyMap<Long, List<Long>>(), PlaylistPartsStore.decode("junk;5:"))
    }

    @Test
    fun `discovery keeps fresh parts, drops unlinked ones and chains of deleted heads`() {
        PlaylistPartsStore.replaceFromDiscovery(emptyMap(), emptySet())
        PlaylistPartsStore.addPart(1L, 11L)
        PlaylistPartsStore.addPart(1L, 12L)
        PlaylistPartsStore.addPart(2L, 21L)
        // 12 was just created (not listed yet), 11 is listed without its line, head 2 is gone.
        PlaylistPartsStore.replaceFromDiscovery(emptyMap(), listedIds = setOf(1L, 11L))
        assertEquals(mapOf(1L to listOf(12L)), PlaylistPartsStore.chains.value)
        PlaylistPartsStore.replaceFromDiscovery(emptyMap(), emptySet())
    }
}
