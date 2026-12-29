package com.alananasss.kittytune.ui.profile

import com.alananasss.kittytune.data.account.mutualFriends
import com.alananasss.kittytune.data.musicimport.ImportedLikesOutcome
import com.alananasss.kittytune.data.musicimport.MusicApi
import com.alananasss.kittytune.data.musicimport.importedLikes
import com.alananasss.kittytune.data.musicimport.likesWereRemoved
import com.alananasss.kittytune.data.network.SaveSpotlightRequest
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.SpotlightItem
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.musicimport.ConnectedService
import com.alananasss.kittytune.ui.musicimport.ImportedLikesState
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileManagementTest {
    private fun json(text: String) = JsonParser.parseString(text).asJsonObject
    private val now = CoroutineScope(Dispatchers.Unconfined)

    @Test
    fun friendsAreRead() {
        val page = json("""{"data":{"user":{"knownFollowers":{"users":[{"urn":"soundcloud:users:12","avatarUrl":null,"username":"Ann"},{"username":"no urn"}],"total":7,"cursor":"abc"}}}}""").mutualFriends()
        assertEquals(listOf(12L to "Ann"), page.users.map { it.id to it.username })
        assertEquals(7, page.total)
        assertEquals("abc", page.cursor)
        val nobody = json("""{"data":{"user":{"knownFollowers":null}}}""").mutualFriends()
        assertTrue(nobody.users.isEmpty())
        assertNull(nobody.cursor)
    }

    @Test
    fun importedLikesAreCounted() {
        fun answer(body: String) = json("""{"data":{"canRemoveImportedLikes":$body}}""").importedLikes()
        assertEquals(42, answer("""{"canRemove":true,"likesToBeRemoved":42}"""))
        assertEquals(0, answer("""{"canRemove":false,"likesToBeRemoved":42}"""))
        assertEquals(0, answer("""{"__typename":"NotFoundError","errorMessage":"Existing likes import not found"}"""))
        assertNull(answer("""{"__typename":"ClientError","errorMessage":"no"}"""))
        assertTrue(json("""{"data":{"removeImportedLikes":{"likesToBeRemoved":42}}}""").likesWereRemoved())
        assertFalse(json("""{"data":{"removeImportedLikes":{"__typename":"ClientError","errorMessage":"no"}}}""").likesWereRemoved())
        assertFalse(json("""{"errors":[{"message":"no"}]}""").likesWereRemoved())
    }

    @Test
    fun likesAreOnlyTakenOnce() {
        val answer = CompletableDeferred<ImportedLikesOutcome>()
        var asked = 0
        var left = 42
        val outcomes = mutableListOf<ImportedLikesOutcome>()
        val service = ConnectedService(MusicApi.SPOTIFY, "Spotify", "id")
        val state = ImportedLikesState(now, listOf(service), { left }, { asked++; answer.await() }, { error("not asked for") }) { outcomes += it }
        state.take(service, toPlaylist = false)
        assertEquals("nothing is known yet", 0, asked)
        state.load()
        state.take(service, toPlaylist = false)
        state.take(service, toPlaylist = false)
        assertEquals(1, asked)
        left = 0
        answer.complete(ImportedLikesOutcome.REMOVED)
        assertEquals(0, state.counts[MusicApi.SPOTIFY])
        assertEquals(listOf(ImportedLikesOutcome.REMOVED), outcomes)
        assertNull(state.working)
    }

    private fun track(id: Long) = SpotlightItem(track = Track(id = id, title = "Track $id", artworkUrl = null, durationMs = 1000, user = null))

    private inner class Source(val limit: Int?, val pinned: List<SpotlightItem>?, var saves: Boolean = true) : SpotlightSource {
        val sent = mutableListOf<List<String>>()
        override suspend fun limit() = limit
        override suspend fun pinned() = pinned
        override suspend fun own(tab: SpotlightTab, next: String?) =
            if (next == null) SpotlightPage(listOf(track(1), track(2)), "more") else SpotlightPage(listOf(track(2), track(3)), null)
        override suspend fun save(items: List<SpotlightItem>): Boolean { sent += items.map { it.urn }; return saves }
    }

    @Test
    fun theSpotlightIsOrderedAndSaved() {
        val source = Source(3, listOf(track(1), SpotlightItem(playlist = Playlist(id = 9, title = "Set", artworkUrl = null, calculatedArtworkUrl = null, trackCount = 0, user = null, tracks = null, lastModified = null))))
        val editor = SpotlightEditor(now, source).also { it.load() }
        assertFalse(editor.canSave)
        editor.toggle(track(3))
        editor.toggle(track(4))
        assertEquals("no more than the plan allows", 3, editor.pinned.size)
        editor.move(2, -1)
        editor.move(0, -1)
        var kept: List<SpotlightItem>? = null
        editor.save { kept = it }
        assertEquals(listOf(listOf("soundcloud:tracks:1", "soundcloud:tracks:3", "soundcloud:playlists:9")), source.sent)
        assertEquals(3, kept?.size)
        assertFalse(editor.changed)
        assertEquals("""{"items":["soundcloud:tracks:1"]}""", Gson().toJson(SaveSpotlightRequest(listOf("soundcloud:tracks:1"))))
    }

    /** A save replaces the whole list, so a list that could not be read must never be saved over. */
    @Test
    fun anUnreadSpotlightIsNotReplaced() {
        val source = Source(5, null)
        val editor = SpotlightEditor(now, source).also { it.load() }
        assertTrue(editor.failed)
        editor.toggle(track(1))
        editor.save {}
        assertTrue(source.sent.isEmpty())
    }

    @Test
    fun aFreeAccountIsLocked() = assertTrue(SpotlightEditor(now, Source(0, emptyList())).also { it.load() }.locked)

    @Test
    fun aRefusedSaveCanBeTriedAgain() {
        val source = Source(5, emptyList(), saves = false)
        val editor = SpotlightEditor(now, source).also { it.load() }
        editor.toggle(track(1))
        editor.save { assertNull(it) }
        assertTrue(editor.canSave)
    }

    @Test
    fun onesOwnTracksComePageByPage() {
        val editor = SpotlightEditor(now, Source(5, emptyList())).also { it.load() }
        repeat(3) { editor.more(SpotlightTab.TRACKS) }
        assertEquals(listOf(1L, 2L, 3L), editor.shelf(SpotlightTab.TRACKS).items.map { it.track!!.id })
        assertNull(editor.shelf(SpotlightTab.TRACKS).next)
    }
}
