package com.alananasss.kittytune.data.cover

import com.alananasss.kittytune.data.artist.ArtistClips.ClipStream
import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

class MusicVideoTest {
    private var now = 0L

    private fun video(id: String, title: String, channel: String, seconds: Long) =
        StreamInfoItem(0, id, title, StreamType.VIDEO_STREAM).apply {
            duration = seconds
            uploaderName = channel
        }

    @Test fun `only a video of the same length follows the song`() {
        assertTrue(followsSong(213_000, 211_500))
        assertFalse(followsSong(240_000, 211_500))
        assertFalse(followsSong(213_000, 0))
    }

    @Test fun `the excerpt stays inside the video`() {
        assertEquals(60_000L..85_000L, excerptOf(240_000))
        assertEquals(5_000L..30_000L, excerptOf(30_000))
        assertEquals(0L..10_000L, excerptOf(10_000))
    }

    @Test fun `the song clock moves between two reports and follows a seek`() {
        val clock = SongClock { now }
        assertEquals(10_000L, clock.position(10_000, true, 1f))
        now = 200
        assertEquals(10_200L, clock.position(10_000, true, 1f))
        now = 250
        assertEquals(90_000L, clock.position(90_000, true, 2f))
        now = 350
        assertEquals(90_200L, clock.position(90_000, true, 2f))
    }

    @Test fun `the song clock waits for a song that is loading and stops with a pause`() {
        val clock = SongClock { now }
        clock.position(0, true, 1f)
        now = 9_000
        assertEquals(1_000L, clock.position(0, true, 1f))
        assertEquals(500L, clock.position(500, false, 1f))
        now = 20_000
        assertEquals(500L, clock.position(500, false, 1f))
        assertEquals(500L, clock.position(500, true, 1f))
    }

    @Test fun `a transition does not make the pictures jump`() {
        val clock = SongClock { now }
        clock.position(200_000, true, 1f)
        now = 1_000
        assertEquals(201_000L, clock.position(5_000, true, 1f, free = true))
        now = 3_000
        assertEquals(203_000L, clock.position(7_000, true, 1f, free = true))
        now = 3_100
        assertEquals(7_100L, clock.position(7_100, true, 1f))
    }

    @Test fun `the artist's own video wins, even in a longer cut`() {
        val picked = MusicVideoFinder.pickVideo("Blinding Lights", "The Weeknd", 200, listOf(
            video("audio", "The Weeknd - Blinding Lights (Official Audio)", "The Weeknd", 204),
            video("lyrics", "The Weeknd - Blinding Lights (Lyrics)", "7clouds", 200),
            video("repost", "The Weeknd - Blinding Lights (Official Video)", "Pop Stars Inc.", 200),
            video("live", "The Weeknd - Blinding Lights (Live On The 2020 MTV VMAs)", "The Weeknd", 199),
            video("official", "The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO", 263),
        ))
        assertEquals("official", picked?.url)
    }

    @Test fun `a better scan is the same video but a remastered recording is not`() {
        val scan = video("scan", "Rick Astley - Never Gonna Give You Up (Official Video) (4K Remaster)", "Rick Astley", 214)
        val recording = video("recording", "Never Gonna Give You Up (2022 Remaster)", "Rick Astley", 213)
        assertEquals("scan", MusicVideoFinder.pickVideo("Never Gonna Give You Up", "Rick Astley", 213, listOf(recording, scan))?.url)
    }

    @Test fun `no video is better than a wrong one`() {
        assertNull(MusicVideoFinder.pickVideo("Song", "Artist", 200, listOf(
            video("other", "Artist - Another Song (Official Video)", "Artist", 200),
            video("cover", "Song (Official Video)", "Somebody", 200),
            video("fan", "Artist - Song", "Some Channel", 200),
            video("topic", "Song", "Artist - Topic", 200),
            video("remix", "Artist - Song (Other Remix) (Official Video)", "Artist", 200),
        )))
    }

    @Test fun `streams within the height limit are preferred in H264 and without sound`() {
        val h264 = "video/mp4; codecs=\"avc1.4d401f\""
        val streams = listOf(
            ClipStream("1080", 1080, "audio", h264),
            ClipStream("av1", 720, "audio", "video/mp4; codecs=\"av01.0\""),
            ClipStream("muxed", 720, null, h264),
            ClipStream("silent", 720, "audio", h264),
            ClipStream("360", 360, "audio", h264),
        )
        assertEquals("silent", MusicVideoFinder.pickStream(streams, 720)?.videoUrl)
        assertEquals("360", MusicVideoFinder.pickStream(streams, 360)?.videoUrl)
        assertNull(MusicVideoFinder.pickStream(streams, 100))
    }

    @Test fun `pieces are asked for ahead and only once`() {
        val size = PieceStore.PIECE_BYTES * 3 + 10
        val asked = mutableListOf<Long>()
        val store = PieceStore { range, done ->
            asked += range.first / PieceStore.PIECE_BYTES
            done(Result.success(PieceStore.Piece(ByteArray((minOf(range.last + 1, size) - range.first).toInt()), size)))
            ({})
        }
        assertEquals(10, store.pieceAt(size - 1).bytes.size)
        store.pieceAt(0)
        store.pieceAt(PieceStore.PIECE_BYTES)
        store.pieceAt(5)
        assertEquals(listOf(3L, 0L, 1L, 2L), asked)
    }

    @Test fun `a small drift is made up by speed and a large one by a seek`() {
        assertEquals(Correction.Speed(1f), correctionFor(20, 1f))
        assertEquals(Correction.Speed(1.5f), correctionFor(-1_000, 1f))
        assertEquals(Correction.Speed(0.5f), correctionFor(2_000, 1f))
        assertEquals(Correction.Speed(1.25f), correctionFor(0, 1.25f))
        assertEquals(Correction.Seek, correctionFor(-30_000, 1f))
    }
}
