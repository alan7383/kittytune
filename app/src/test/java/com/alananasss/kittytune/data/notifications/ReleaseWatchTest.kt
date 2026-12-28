package com.alananasss.kittytune.data.notifications

import com.alananasss.kittytune.domain.StreamItem
import com.alananasss.kittytune.domain.StreamResponse
import com.alananasss.kittytune.ui.profile.ReleaseNotices
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReleaseWatchTest {
    private val start = Instant.parse("2026-12-28T12:00:00Z").toEpochMilli()
    private val minute = 60_000L
    private var feed = listOf<StreamItem>()
    private var levels = mutableMapOf<Long, ReleaseNotices?>()
    private var history: Set<Long>? = emptySet()
    private var saved: String? = null
    private var asked = 0

    private fun watch(pageSize: Int = 20) = ReleaseWatch(
        page = { next ->
            val at = next?.toInt() ?: 0
            StreamResponse(feed.drop(at).take(pageSize), (at + pageSize).takeIf { it < feed.size }?.toString())
        },
        level = { asked++; levels[it] },
        listened = { history },
        load = { saved },
        save = { saved = it },
    )

    private fun item(id: Long, artist: Long, at: Long, type: String = "track"): StreamItem {
        val kind = if ("playlist" in type) "playlist" else "track"
        return Gson().fromJson(
            """{"type":"$type","created_at":"${Instant.ofEpochMilli(at)}","user":{"id":$artist,"username":"a$artist"},"$kind":{"id":$id,"title":"t$id","user":{"id":$artist,"username":"a$artist"}}}""",
            StreamItem::class.java,
        )
    }

    private fun ReleaseWatch.look(at: Long, me: Long = 1) = runBlocking { check(me, at) }
    private fun List<ReleaseNews>.ids() = map { n -> n.releases.map { it.id } }

    @Test
    fun `the first look is silent, then each release is told once`() {
        levels[7] = ReleaseNotices.NEW_RELEASES
        feed = listOf(item(1, 7, start - 5 * minute))
        assertTrue(watch().look(start).isEmpty())
        assertTrue("what was there before stays silent", watch().look(start + minute).isEmpty())
        feed = listOf(item(2, 7, start + 2 * minute)) + feed
        assertEquals(listOf(listOf(2L)), watch().look(start + 3 * minute).ids())
        assertTrue("also after a restart", watch().look(start + 4 * minute).isEmpty())
        // The feed shows some posts late, behind newer ones.
        feed = feed + item(3, 7, start + minute)
        assertEquals(listOf(listOf(3L)), watch().look(start + 5 * minute).ids())
    }

    @Test
    fun `each artist's level decides, and a repost is no release`() {
        watch().look(start)
        levels.putAll(mapOf(2L to ReleaseNotices.NEW_RELEASES, 3L to ReleaseNotices.NONE, 4L to ReleaseNotices.PERSONALIZED, 5L to ReleaseNotices.PERSONALIZED))
        history = setOf(4L)
        feed = (2L..5L).map { item(it * 10, it, start + it * minute) } + item(60, 2, start + minute, "track-repost") + item(70, 1, start + minute)
        assertEquals(setOf(20L, 40L), watch().look(start + 10 * minute).ids().flatten().toSet())
        assertEquals("a repost and the listener's own are not asked about", 4, asked)
    }

    @Test
    fun `a release whose level is not known yet is told later, the others only once`() {
        watch().look(start)
        levels[2] = ReleaseNotices.NEW_RELEASES
        levels[3] = null
        levels[4] = ReleaseNotices.PERSONALIZED
        history = null
        feed = listOf(item(40, 4, start + 3 * minute), item(20, 2, start + 2 * minute), item(30, 3, start + minute))
        assertEquals(listOf(listOf(20L)), watch().look(start + 5 * minute).ids())
        levels[3] = ReleaseNotices.NEW_RELEASES
        history = setOf(4L)
        assertEquals(listOf(listOf(30L), listOf(40L)), watch().look(start + 6 * minute).ids())
        assertTrue(watch().look(start + 7 * minute).isEmpty())
    }

    @Test
    fun `an album and its tracks are one notification`() {
        watch().look(start)
        levels[2] = ReleaseNotices.NEW_RELEASES
        val tracks = (1L..3L).map { item(it, 2, start + it * minute) }
        feed = listOf(item(9, 2, start + 2 * minute, "playlist")) + tracks
        val album = watch().look(start + 5 * minute).single()
        assertEquals("t9", album.lead.title)
        assertTrue(album.alone)
        assertEquals("9", album.destination)
        val loose = ReleaseNews(album.releases.filter { !it.isPlaylist })
        assertEquals("profile:2", loose.destination)
        assertEquals("t3", loose.lead.title)
        assertEquals("track_detail:3", ReleaseNews(loose.releases.takeLast(1)).destination)
    }

    @Test
    fun `releases behind a page of reposts are found, very old ones are not brought back`() {
        watch().look(start)
        levels[2] = ReleaseNotices.NEW_RELEASES
        val day = 24 * 60 * minute
        val later = start + 5 * day
        feed = (1L..25L).map { item(100 + it, 9, later - it * minute, "track-repost") } + item(5, 2, later - 60 * minute) + item(6, 2, later - 4 * day)
        assertEquals(listOf(listOf(5L)), watch(pageSize = 10).look(later).ids())
    }

    @Test
    fun `another account and a pause both start afresh`() {
        levels[2] = ReleaseNotices.NEW_RELEASES
        watch().look(start)
        feed = listOf(item(5, 2, start + minute))
        assertTrue(watch().look(start + 2 * minute, me = 8).isEmpty())
        runBlocking { watch().forget() }
        assertNull(saved)
        assertTrue(watch().look(start + 3 * minute, me = 8).isEmpty())
        saved = "broken"
        assertTrue(watch().look(start + 4 * minute, me = 8).isEmpty())
    }

    @Test
    fun `the listening history gives its artists, whatever else it holds`() {
        val json = """{"next_href":null,"collection":[{"played_at":1,"track_id":5,"track":{"id":5,"user":{"id":99},"user_id":7}},{"track":null},{"track":{"user_id":null}},{"track":{"user_id":8,"media":{"x":[1]}}}]}"""
        assertEquals(setOf(7L, 8L), listenedArtists(json.reader()))
    }
}
