package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoredLibraryUploadsTest {
    @get:Rule val temporary = TemporaryFolder()
    private val gson = Gson()

    @Test fun `migration streams complete Unicode tracks and removes legacy only after successful write`() {
        val file = File(temporary.root, "uploads.json")
        val original = listOf(upload(1, "日本語 🎵"), upload(2, sharing = "private"))
        var legacy: String? = gson.toJson(original)
        val store = StoredLibraryUploads(file, gson, { legacy }, {
            assertTrue(file.exists()); legacy = null
        }, { throw it }, { "test-session" })
        assertEquals(original, store.read().tracks)
        assertNull(legacy)
        assertEquals(original, store.read().tracks)
        store.write(LibraryUploadsSnapshot("test-session", emptyList()))
        legacy = gson.toJson(original)
        assertTrue(store.read().tracks.isEmpty())
        assertNull(legacy)
    }

    @Test fun `write failure preserves previous complete file and legacy preference`() {
        val file = File(temporary.root, "uploads.json")
        file.writeText(gson.toJson(LibraryUploadsSnapshot("test-session", listOf(upload(1)))))
        val before = file.readBytes()
        var removed = false
        val failingGson = GsonBuilder().registerTypeAdapter(Track::class.java, object : TypeAdapter<Track>() {
            override fun read(reader: JsonReader): Track = error("not used")
            override fun write(writer: JsonWriter, value: Track) {
                writer.beginObject(); writer.name("id").value(value.id)
                throw IllegalStateException("mid-write failure")
            }
        }).create()
        val store = StoredLibraryUploads(file, failingGson, { "[]" }, { removed = true }, {}, { "test-session" })
        try { store.write(LibraryUploadsSnapshot("test-session", listOf(upload(2)))); fail("Expected error") } catch (_: IllegalStateException) { }
        assertArrayEquals(before, file.readBytes())
        assertFalse(removed)
        assertFalse(File(file.path + ".tmp").exists())
    }

    @Test fun `failed migration still supplies cached tracks and retains fallback`() {
        val parent = temporary.newFile("blocked")
        val original = listOf(upload(1))
        var legacy: String? = gson.toJson(original)
        var failed = false
        val store = StoredLibraryUploads(File(parent, "cache"), gson, { legacy }, { legacy = null }, { failed = true }, { "test-session" })
        assertEquals(original, store.read().tracks)
        assertTrue(failed)
        assertNotNull(legacy)
    }

    @Test fun `interrupted temporary write cannot replace valid cache`() {
        val file = File(temporary.root, "uploads.json")
        val original = listOf(upload(1))
        file.writeText(gson.toJson(LibraryUploadsSnapshot("test-session", original)))
        File(file.path + ".tmp").writeText("[{\"id\":")
        val store = StoredLibraryUploads(file, gson, { error("must not restore legacy") }, {}, {}, { "test-session" })
        assertEquals(original, store.read().tracks)
        store.write(LibraryUploadsSnapshot("test-session", listOf(upload(2))))
        assertEquals(listOf(upload(2)), store.read().tracks)
    }

    @Test fun `logout session invalidates disk data and queued writes from previous account`() {
        val file = File(temporary.root, "uploads.json")
        var session = "first-account"
        var legacy: String? = null
        val store = StoredLibraryUploads(file, gson, { legacy }, { legacy = null }, { throw it }, { session })
        val first = LibraryUploadsSnapshot(session, listOf(upload(1)))
        store.write(first)
        session = "second-account" // library_prefs.clear() removes the old session on logout.
        assertTrue(store.read().tracks.isEmpty())
        legacy = gson.toJson(listOf(upload(2)))
        store.write(first) // An already-queued operation still carries its original session.
        assertNotNull(legacy)
        assertEquals(listOf(upload(2)), store.read().tracks)
        assertEquals(session, store.read().session)
        assertNull(legacy)
    }
}
