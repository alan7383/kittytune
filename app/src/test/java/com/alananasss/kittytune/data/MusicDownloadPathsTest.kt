package com.alananasss.kittytune.data

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MusicDownloadPathsTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun keepsMigrationInsideOwnedDirectories() {
        val owned=temp.newFolder("owned");val sibling=temp.newFolder("owned-other")
        assertEquals(File(owned,"song.mp3").canonicalFile,legacyDownloadFile(File(owned,"song.mp3").path,listOf(owned)))
        assertNull(legacyDownloadFile(File(sibling,"song.mp3").path,listOf(owned)))
        assertNull(legacyDownloadFile(File(owned,"../song.mp3").path,listOf(owned)))
        assertNull(legacyDownloadFile("content://documents/music",listOf(owned)))
        assertNull(legacyDownloadFile("exo_cache://42::manifest::license",listOf(owned)))
    }
    @Test fun playlistNamesCannotEscapePublicMusicFolder() {
        assertEquals("",safeMusicSubdirectory(".."));assertEquals("",safeMusicSubdirectory("."))
        assertFalse(safeMusicSubdirectory("../other").contains("../"))
        assertFalse(safeMusicSubdirectory("a\\b").contains("\\"))
        assertEquals("Album/",safeMusicSubdirectory("Album"))
    }
    @Test fun mediaTypesMatchExistingDownloadExtensions() {
        assertEquals("audio/flac",audioMimeForExtension("FLAC"));assertEquals("audio/mp4",audioMimeForExtension("m4a"));assertEquals("audio/mpeg",audioMimeForExtension("mp3"))
    }
}
