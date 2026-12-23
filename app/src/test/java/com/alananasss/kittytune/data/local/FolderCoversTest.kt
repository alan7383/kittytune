package com.alananasss.kittytune.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderCoversTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun clearRemovesOnlyMatchingFolderFiles() {
        val store = temp.newFolder("folder_covers")
        val folderOneOld = File(store, "folder_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val folderOneNew = File(store, "folder_1_12345.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val folderTwelve = File(store, "folder_12_12345.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }

        FolderCovers.clear(store, 1L)

        assertNull(FolderCovers.existingFile(folderOneOld.absolutePath))
        assertNull(FolderCovers.existingFile(folderOneNew.absolutePath))
        assertNotNull(FolderCovers.existingFile(folderTwelve.absolutePath))
    }

    @Test
    fun existingFileRejectsBlankAndMissingPaths() {
        assertNull(FolderCovers.existingFile(null))
        assertNull(FolderCovers.existingFile("   "))
        assertNull(FolderCovers.existingFile(File(temp.root, "missing.jpg").absolutePath))
        val existing = temp.newFile("ok.jpg").apply { writeBytes(byteArrayOf(1)) }
        assertEquals(existing, FolderCovers.existingFile(existing.absolutePath))
        assertTrue(LibraryFolder(name = "Mixes").localCoverPath == null)
    }
}
