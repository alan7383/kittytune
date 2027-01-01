package com.alananasss.kittytune.wear.common

import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class WearLibraryProtocolTest {
    @Test fun `a page of songs survives the trip and stays small`() {
        val page = WearTracksPage(List(WearTracksRequest.PAGE_SIZE) {
            WearTrack(it.toLong(), "Título № $it", "Artist", "https://i1.sndcdn.com/artworks-$it-t500x500.jpg", 180_000, ref = "{\"id\":$it}")
        }, 0, 500)
        val reply = WearReply.document(Json.encodeToString(page))
        assertEquals(page, Json.decodeFromString<WearTracksPage>(WearReply.readDocument(reply)))
        assertTrue(reply.size < 4_000, "${reply.size} bytes")
    }

    @Test fun `bytes come back as they were, even none`() {
        for (size in listOf(0, 1, WearReadRequest.MAX_LENGTH)) {
            val data = ByteArray(size) { (it * 7).toByte() }
            assertContentEquals(data, WearReply.readBytes(WearReply.bytes(data)))
        }
        assertTrue(WearReply.bytes(ByteArray(WearReadRequest.MAX_LENGTH + 8)).size < 100_000, "fits one Data Layer message")
    }

    @Test fun `an error keeps its reason and an older phone is recognised`() {
        assertEquals("No stream", assertFailsWith<WearPhoneException> { WearReply.readDocument(WearReply.error("No stream")) }.message)
        assertFailsWith<WearPhoneOutdatedException> { WearReply.readDocument(WearCommandResult(error = "Unknown").encode()) }
        assertFailsWith<WearPhoneOutdatedException> { WearReply.readBytes(ByteArray(0)) }
    }

    @Test fun `only a real position moves the song`() {
        assertEquals(7_500_000L, WearCodecs.decodePosition(WearCodecs.encodePosition(7_500_000L)))
        assertNull(WearCodecs.decodePosition(null))
        assertNull(WearCodecs.decodePosition(ByteArray(3)))
        assertNull(WearCodecs.decodePosition(ByteArray(8) { -1 }))
    }
}
