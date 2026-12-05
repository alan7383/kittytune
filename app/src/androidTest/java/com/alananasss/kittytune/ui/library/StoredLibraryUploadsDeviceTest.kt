package com.alananasss.kittytune.ui.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.utils.AppUtils
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StoredLibraryUploadsDeviceTest {
    private val gson = AppUtils.gson
    private fun tracks() = listOf(Track(7, "Unicode 日本語 🎵", null, 1234,
        User(42, "Artist", null), sharing = "private", description = "description".repeat(500)))
    private fun directory(): File = File(ApplicationProvider.getApplicationContext<Context>().cacheDir,
        "library-upload-test-${UUID.randomUUID()}").apply { mkdirs() }

    @Test fun legacyMigrationPreservesFieldsAndEmptyFileCannotResurrectOldData() {
        val directory = directory()
        try {
            val file = File(directory, "uploads.json")
            val original = tracks()
            var legacy: String? = gson.toJson(original)
            val store = StoredLibraryUploads(file, gson, { legacy }, { legacy = null }, { throw it }, { "test-session" })
            assertEquals(original, store.read().tracks)
            assertNull(legacy)
            assertTrue(file.exists())
            assertEquals(original, store.read().tracks)
            store.write(LibraryUploadsSnapshot("test-session", emptyList()))
            legacy = gson.toJson(original) // Simulate process death before legacy removal reached disk.
            assertTrue(store.read().tracks.isEmpty())
            assertNull(legacy)
        } finally { directory.deleteRecursively() }
    }

    @Test fun failedMigrationKeepsLegacyCopyAndReturnsCachedUploads() {
        val directory = directory()
        try {
            val blockedParent = File(directory, "not-a-directory").apply { writeText("blocked") }
            var legacy: String? = gson.toJson(tracks())
            var failed = false
            val store = StoredLibraryUploads(File(blockedParent, "uploads.json"), gson,
                { legacy }, { legacy = null }, { failed = true }, { "test-session" })
            assertEquals(tracks(), store.read().tracks)
            assertTrue(failed)
            assertNotNull(legacy)
        } finally { directory.deleteRecursively() }
    }

    @Test fun unfinishedTemporaryFileIsIgnoredAndCommittedFileWinsOverLegacy() {
        val directory = directory()
        try {
            val file = File(directory, "uploads.json")
            file.writeText(gson.toJson(LibraryUploadsSnapshot("test-session", tracks())), Charsets.UTF_8)
            File(file.path + ".tmp").writeText("[{\"id\":", Charsets.UTF_8)
            var readLegacy = false
            val store = StoredLibraryUploads(file, gson, { readLegacy = true; "[]" }, {}, { throw it }, { "test-session" })
            assertEquals(tracks(), store.read().tracks)
            assertFalse(readLegacy)
            assertTrue(file.exists())
            store.write(LibraryUploadsSnapshot("test-session", emptyList()))
            assertFalse(File(file.path + ".tmp").exists())
        } finally { directory.deleteRecursively() }
    }
}
