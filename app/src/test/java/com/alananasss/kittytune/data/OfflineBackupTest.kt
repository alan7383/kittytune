package com.alananasss.kittytune.data

import com.alananasss.kittytune.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class OfflineBackupTest {
    private fun parts(text: String) = HlsParts.of(text) { URI("https://cdn.test/a/list.m3u8?sig=1").resolve(it).toString() }

    @Test
    fun aPlaylistNamesItsHeaderAndEverySegment() {
        val found = parts("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:10,\n1.m4s?x=1\n#EXTINF:4,\nhttps://other.test/2.m4s\n#EXT-X-ENDLIST\n")
        assertEquals(listOf("https://cdn.test/a/init.mp4", "https://cdn.test/a/1.m4s?x=1", "https://other.test/2.m4s"), found?.map { it.url })
        assertTrue(found!!.all { it.length == -1L })
    }

    @Test
    fun byteRangesFollowOneAnother() {
        val found = parts("#EXTM3U\n#EXT-X-MAP:URI=\"a.mp4\",BYTERANGE=\"100@0\"\n#EXT-X-BYTERANGE:50@100\na.mp4\n#EXT-X-BYTERANGE:30\na.mp4\n#EXT-X-ENDLIST")
        assertEquals(listOf(0L to 100L, 100L to 50L, 150L to 30L), found?.map { it.offset to it.length })
    }

    @Test
    fun whatCannotBePlayedWithoutTheNetworkIsRefused() {
        assertNull(parts("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\"\n#EXTINF:1,\n1.ts\n#EXT-X-ENDLIST"))
        assertNull(parts("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8"))
        assertNull(parts("#EXTM3U\n#EXTINF:1,\n1.ts"))
        assertNull(parts("not a playlist"))
        assertFalse(OfflineBackup.canKeep(ResolvedStream("https://cdn.test/a.m3u8", licenseAuthToken = "t")))
        assertFalse(OfflineBackup.canKeep(ResolvedStream("/storage/a.mp3")))
        assertTrue(OfflineBackup.canKeep(ResolvedStream("https://cdn.test/a.mp3")))
    }

    @Test
    fun theSameSongKeepsItsOlderAddress() {
        fun heard(id: Long, url: String) = HeardStream(Track(id, "T$id", null, 1000L, null), url)
        var list = emptyList<HeardStream>()
        for (it in listOf(heard(1, "a"), heard(2, "b"), heard(1, "c"), heard(2, "b"))) list = OfflineBackup.withNewest(list, it, 3)
        assertEquals(listOf("b", "c", "a"), list.map { it.url })
        assertEquals(listOf("d", "b", "c"), OfflineBackup.withNewest(list, heard(3, "d"), 3).map { it.url })
    }
}
