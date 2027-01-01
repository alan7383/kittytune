package com.alananasss.kittytune.data

import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalMediaTreeScanTest {
    @Test fun onlyTrustCompleteDocumentRevisions() {
        assertNull(importRevision(0, 100))
        assertNull(importRevision(10, 0))
        assertNotEquals(importRevision(10, 100), importRevision(11, 100))
        assertNotEquals(importRevision(10, 100), importRevision(10, 101))
    }

    @Test fun projectedTraversalLoadsOnlyOneListingPerFolderAndKeepsDepthFirstTrackOrder() = runBlocking {
        val folders = mutableListOf<String>()
        val listing = mapOf(
            "root" to listOf(
                LocalMediaTreeEntry("1", "one.mp3", "application/octet-stream"),
                LocalMediaTreeEntry("sub", "folder.mp3", LOCAL_MEDIA_DIRECTORY_MIME),
                LocalMediaTreeEntry("2", "photo.jpg", "image/jpeg"),
                LocalMediaTreeEntry("4", null, "audio/mpeg"),
            ),
            "sub" to listOf(
                LocalMediaTreeEntry("3", "THREE.FLAC", "application/octet-stream"),
                LocalMediaTreeEntry("root", "repeat", LOCAL_MEDIA_DIRECTORY_MIME),
            ),
        )
        val audio = collectLocalMediaTree("root") { id -> folders.add(id); listing[id] }
        assertEquals(listOf("root", "sub"), folders)
        assertEquals(listOf("1", "3", "4"), audio?.map { it.id })
    }

    @Test fun unavailableListingDiscardsPartialResultsForLegacyFallback() = runBlocking {
        val listing = listOf(
            LocalMediaTreeEntry("audio", "song.mp3", "audio/mpeg"),
            LocalMediaTreeEntry("broken", "broken", LOCAL_MEDIA_DIRECTORY_MIME),
        )
        assertNull(collectLocalMediaTree("root") { if (it == "root") listing else null })
        assertEquals(emptyList<LocalMediaTreeEntry>(), collectLocalMediaTree("empty") { emptyList() })
    }

    @Test fun thousandFilesNeedElevenProviderListingsNotOnePerEntry() = runBlocking {
        var requests = 0
        val files = List(100) { LocalMediaTreeEntry("song-$it", "song.mp3", "audio/mpeg") }
        val roots = List(10) { LocalMediaTreeEntry("dir-$it", "dir-$it", LOCAL_MEDIA_DIRECTORY_MIME) }
        val audio = collectLocalMediaTree("root") {
            requests++
            if (it == "root") roots else files
        }
        assertEquals(1_000, audio?.size)
        assertEquals(11, requests)
    }
    @Test fun cancelStopsTraversalInsteadOfReturningAPartialTree() = runBlocking {
        var returned = false
        val scan = launch {
            collectLocalMediaTree("root") {
                cancel()
                listOf(LocalMediaTreeEntry("song", "song.mp3", "audio/mpeg"))
            }
            returned = true
        }
        scan.join()
        assertTrue(scan.isCancelled)
        assertFalse(returned)
    }

}
