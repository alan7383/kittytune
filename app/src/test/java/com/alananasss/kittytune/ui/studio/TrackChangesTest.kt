package com.alananasss.kittytune.ui.studio

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.studio.StudioAccess
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

class TrackChangesTest {
    /** SoundCloud goes on listing all four, even the deleted ones. */
    private val four = (1..4).joinToString { """{"urn":"soundcloud:tracks:$it","title":"Track $it","share":{"access":"PUBLIC"}}""" }
    private val api = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SoundCloudApi::class.java)) { _, _, args ->
        val answer = when ((args[1] as GraphQlRequest).operationName) {
            "FetchMyTracks", "MyTracks" -> """{"data":{"me":{"urn":"soundcloud:users:7"},"myTracks":{"tracks":[$four]}}}"""
            else -> """{"data":{}}"""
        }
        JsonParser.parseString(answer).asJsonObject
    } as SoundCloudApi

    private val told = mutableListOf<Triple<TrackChange, Int, Int>>()
    private fun studio(apply: suspend (Long, TrackChange) -> Boolean) =
        ArtistStudio(CoroutineScope(Dispatchers.Unconfined), api, 7, { track, change -> apply(track.id, change) }, { change, done, refused -> told += Triple(change, done, refused) }) {}
            .apply { loadHome(); loadTracks() }

    private fun ArtistStudio.ids() = tracks.map { it.id }

    @Test
    fun deletedTracksLeaveAndRefusedOnesStayPicked() {
        val studio = studio { id, _ -> id != 2L }
        studio.select(listOf(1, 2, 3))
        studio.change(studio.tracks.filter { it.id in studio.selection!! }, TrackChange.Delete)
        assertEquals(listOf(2L, 4L), studio.ids())
        assertEquals(setOf(2L), studio.selection)
        assertEquals(listOf(Triple(TrackChange.Delete, 2, 1)), told)
        // Read again, SoundCloud's late answer does not bring them back.
        studio.loadTracks()
        assertEquals(listOf(2L, 4L), studio.ids())
        assertEquals(listOf(2L, 4L), studio.home!!.tracks!!.map { it.id })
    }

    @Test
    fun visibilityChangesOnlyThePickedTracks() {
        val asked = mutableListOf<Long>()
        val studio = studio { id, _ -> asked.add(id) }
        studio.select(listOf(1, 3))
        TrackChanges(studio).ask(studio.tracks.filter { it.id in studio.selection!! }, TrackChange.Access(StudioAccess.PRIVATE))
        assertEquals(listOf(1L, 3L), asked)
        assertEquals(mapOf(1L to StudioAccess.PRIVATE, 2L to StudioAccess.PUBLIC, 3L to StudioAccess.PRIVATE, 4L to StudioAccess.PUBLIC), studio.tracks.associate { it.id to it.access })
        assertNull("done, so nothing is picked any more", studio.selection)
    }

    @Test
    fun deletingAndPublishingWaitForAYes() {
        val asked = mutableListOf<Long>()
        val studio = studio { id, _ -> asked.add(id) }
        val changes = TrackChanges(studio)
        changes.ask(studio.tracks.take(2), TrackChange.Delete)
        changes.answer(false)
        assertEquals(emptyList<Long>(), asked)
        studio.change(studio.tracks.take(1), TrackChange.Access(StudioAccess.PRIVATE))
        changes.ask(studio.tracks, TrackChange.Access(StudioAccess.PUBLIC))
        assertEquals("only the one that is not public yet", listOf(1L), changes.asked!!.first.map { it.id })
        changes.answer(true)
        assertEquals(listOf(1L, 1L), asked)
    }

    @Test
    fun nothingElseCanBePickedWhileAChangeIsUnderWay() {
        val gate = CompletableDeferred<Boolean>()
        val studio = studio { _, _ -> gate.await() }
        studio.select(listOf(1))
        studio.change(studio.tracks.take(1), TrackChange.Delete)
        assertEquals(ChangeProgress(0, 1), studio.changing)
        studio.toggle(2)
        studio.stopSelecting()
        studio.change(studio.tracks, TrackChange.Delete)
        assertEquals(setOf(1L), studio.selection)
        gate.complete(true)
        assertNull(studio.changing)
        assertEquals(listOf(2L, 3L, 4L), studio.ids())
    }
}
