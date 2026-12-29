package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.vibesFromTags
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.Vibe
import com.alananasss.kittytune.domain.vibeKey
import org.junit.Assert.assertEquals
import org.junit.Test

class LikesVibeFilterTest {
    private fun song(id: Long, genre: String? = null, tags: String? = null) =
        com.google.gson.Gson().fromJson("""{"id":$id}""", Track::class.java).copy(genre = genre, tagList = tags)

    @Test
    fun `a vibe counts only the songs still on the page`() {
        val vibes = listOf(Vibe("Pop", "Pop", setOf(1, 2, 99)), Vibe("rage", "Rage", setOf(98)))
        assertEquals(listOf("Pop" to 2), vibeChoices(vibes, listOf(song(1), song(2), song(3))).map { it.vibe.id to it.count })
    }

    @Test
    fun `the ways SoundCloud writes a vibe are one`() {
        assertEquals(setOf("hiphop"), listOf("Hip Hop", "Hip-Hop", "hiphop").map(::vibeKey).toSet())
        assertEquals("rnb", vibeKey("R&B"))
    }

    @Test
    fun `without SoundCloud the tags are read as whole words`() {
        val vibes = vibesFromTags(listOf(song(1, "Trap"), song(2, "House"), song(3, null, "\"hip hop\" summer"), song(4, "Therapy")))
        assertEquals(setOf(1L, 3L), vibes.first { it.id == "hiphop" }.trackIds)
        assertEquals(setOf(2L), vibes.first { it.id == "electronic" }.trackIds)
    }
}
