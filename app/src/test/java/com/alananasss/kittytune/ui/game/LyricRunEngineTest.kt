package com.alananasss.kittytune.ui.game

import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LyricRunEngineTest {
    /** A word-synced line: [words] of [wordMs] each, starting at [start], [gapMs] of silence between them. */
    private fun line(start: Long, vararg words: String, wordMs: Long = 300L, gapMs: Long = 0L): LyricLine {
        var at = start
        val timed = words.map { w -> LyricWord(w, at, at + wordMs).also { at += wordMs + gapMs } }
        return LyricLine(words.joinToString(" "), start, at - gapMs, timed)
    }

    private val short = listOf(
        line(2_000, "we", "keep", "on", "running"),
        line(3_400, "through", "the", "night"),
        line(5_000, "jump", "over", "gaps", gapMs = 400),
        // A long pause (an instrumental), then the last line.
        line(14_000, "and", "we", "float", "away"),
    )

    /** A three-minute song: verses, a chorus sung four times, an instrumental break. */
    private val song: List<LyricLine> = buildList {
        val words = "walking down the empty street lights are fading one by one every step a little closer to the place where we begun cold wind calling out my name silver rivers in the rain paper hearts and broken glass".split(" ")
        val chorus = listOf("we run run run tonight", "under all the neon light")
        var t = 4_000L
        repeat(4) { round ->
            repeat(4) { v -> add(line(t, *List(5) { words[(round * 20 + v * 5 + it) % words.size] + round }.toTypedArray(), wordMs = 380L)); t += 3_000L }
            chorus.forEach { add(line(t, *it.split(" ").toTypedArray(), wordMs = 330L)); t += 2_600L }
            if (round == 1) t += 9_000L
        }
    }

    private val songLength = 86_000L

    @Test fun buildsGroundForEveryWord() {
        val c = RunCourse.build(short, 20_000, 1L)!!
        assertEquals(14, c.wordCount)
        c.grounds.zipWithNext().forEach { (a, b) -> assertTrue("${a.end} > ${b.start}", a.end <= b.start) }
        c.lines.forEach { l -> assertEquals(1, (l.firstGround..l.lastGround).map { c.grounds[it].top }.distinct().size) }
    }

    @Test fun longPausesFloat() {
        val c = RunCourse.build(short, 20_000, 1L)!!
        assertNotNull(c.floatAt(10_000))
        assertNull(c.floatAt(2_500))
        assertTrue(c.stars.any { it.t in 7_000..13_000 })
    }

    @Test fun gapsBetweenWordsArePits() {
        val c = RunCourse.build(short, 20_000, 1L)!!
        assertNull(c.groundAt(5_450))
        assertNotNull(c.groundAt(5_100))
    }

    @Test fun obstaclesSitOnFlatGroundOnTheBeat() {
        val c = RunCourse.build(song, songLength, 3L)!!
        val ground = c.obstacles.filter { it.kind != ObstacleKind.DRIFTER }
        assertTrue("only ${ground.size} obstacles", ground.size >= 25)
        ground.forEach { o ->
            assertNull(c.floatAt(o.t))
            val g = c.groundAt(o.t)
            assertNotNull("obstacle over a gap at ${o.t}", g)
            assertNotNull(c.groundAt(o.t - 200))
            assertNotNull(c.groundAt(o.t + 200))
        }
        // Several kinds, birds included.
        assertTrue(ground.map { it.kind }.toSet().size >= 4)
        // None in the first seconds of singing.
        assertTrue(ground.first().t >= 4_000L + 2_500L)
    }

    @Test fun hardcoreIsDenserAndFasterThanChill() {
        val chill = RunCourse.build(song, songLength, 3L, RunMode.CHILL)!!
        val hard = RunCourse.build(song, songLength, 3L, RunMode.HARDCORE)!!
        assertTrue("${hard.obstacles.size} vs ${chill.obstacles.size}", hard.obstacles.size > chill.obstacles.size)
        assertTrue(hard.speedAt(60_000) > chill.speedAt(60_000))
        assertFalse(chill.obstacles.any { it.kind == ObstacleKind.FLYER_MID })
    }

    @Test fun speedGrowsThroughTheSongAndFromSongToSong() {
        val c = RunCourse.build(song, songLength, 3L)!!
        assertTrue(c.speedAt(84_000) > c.speedAt(6_000) * 1.2f)
        val later = RunCourse.build(song, songLength, 3L, songIndex = 3)!!
        assertTrue(later.speedAt(10_000) > c.speedAt(10_000))
        var last = Float.NEGATIVE_INFINITY
        for (t in 0L..songLength step 500L) { val d = c.distAt(t); assertTrue(d >= last); last = d }
    }

    @Test fun theChorusIsFound() {
        val c = RunCourse.build(song, songLength, 3L)!!
        assertTrue(c.choruses.size >= 3)
        val chorusLine = c.lines.first { it.chorus }
        assertTrue(c.chorusAmount((chorusLine.start + chorusLine.end) / 2) > 0.9f)
        assertEquals(0f, c.chorusAmount(5_000), 0f)
    }

    @Test fun autoRunIsClean() {
        val c = RunCourse.build(song, songLength, 7L)!!
        val e = LyricRunEngine()
        e.auto = true
        e.load(c, 0L)
        e.start(0L)
        val events = run(e, songLength)
        assertFalse(events.contains(RunEvent.FALL))
        assertFalse(events.contains(RunEvent.HIT))
        assertEquals(c.wordCount, e.wordsHit)
        assertEquals(0, e.score)
    }

    @Test fun doingNothingLoses() {
        val c = RunCourse.build(song, songLength, 7L)!!
        val e = LyricRunEngine()
        e.load(c, 0L)
        e.start(0L)
        run(e, songLength)
        assertEquals(RunPhase.OVER, e.phase)
    }

    private fun botRun(mode: RunMode, seed: Long): LyricRunEngine {
        val c = RunCourse.build(song, songLength, seed, mode)!!
        val e = LyricRunEngine()
        e.mode = mode
        e.load(c, 0L)
        e.start(0L)
        val bot = RunBot()
        run(e, songLength) { at -> bot.play(c, e, at) }
        return e
    }

    @Test fun aDecentPlayerClearsASongOnChill() {
        // A bot that reacts like a decent player: hops pits and spikes, holds for tall ones, ducks under birds.
        for (seed in 1L..4L) {
            val e = botRun(RunMode.CHILL, seed)
            assertEquals("seed $seed", RunPhase.RUNNING, e.phase)
            assertTrue(e.cleared >= 15)
        }
    }

    @Test fun normalIsAChallengeButFair() {
        val runs = (1L..4L).map { botRun(RunMode.NORMAL, it) }
        assertTrue("cleared ${runs.map { it.cleared }}", runs.sumOf { it.cleared } >= 50)
        assertTrue("scores ${runs.map { it.score }}", runs.all { it.score > 1_000 })
    }

    @Test fun holdingJumpsHigherThanTapping() {
        fun apex(hold: Long): Float {
            val c = RunCourse.build(short, 20_000, 1L)!!
            val e = LyricRunEngine()
            e.load(c, 2_000L)
            e.start(2_000L)
            e.advance(2_016L)
            e.press()
            var top = 0f
            var t = 2_016L
            while (t < 2_700L) {
                t += 8
                if (t - 2_016L >= hold) e.release()
                e.advance(t)
                top = maxOf(top, e.y)
            }
            return top - c.groundAt(2_016L)!!.top
        }
        val tap = apex(16)
        val held = apex(400)
        assertTrue("tap $tap, held $held", held > tap + 0.4f)
        assertTrue(tap > 0.6f)
    }

    @Test fun seekTeleportsWithoutPenalty() {
        val c = RunCourse.build(short, 20_000, 7L)!!
        val e = LyricRunEngine()
        e.load(c, 0L)
        e.start(0L)
        e.advance(16)
        val events = e.advance(9_000)
        assertTrue(events.isEmpty())
        assertEquals(9_000L, e.t)
        assertEquals(RunMode.NORMAL.hearts, e.hearts)
    }

    @Test fun lineSyncedLyricsAreSpreadOverWords() {
        val lrc = listOf(LyricLine("hello there my friend", 1_000, 3_000), LyricLine("how are you", 3_000, 5_000))
        val c = RunCourse.build(lrc, 8_000, 1L)!!
        assertEquals(7, c.wordCount)
        assertEquals(1_000L, c.grounds.first { it.text != null }.start)
    }

    @Test fun unsyncedLyricsAreRefused() {
        val plain = listOf(LyricLine("a", 0, 0), LyricLine("b", 0, 0), LyricLine("c", 0, 0))
        assertNull(RunCourse.build(plain, 60_000, 1L))
    }

    private fun run(e: LyricRunEngine, until: Long, input: (Long) -> Unit = {}): List<RunEvent> {
        val events = mutableListOf<RunEvent>()
        var t = e.t
        while (t < until) {
            t += 16
            input(t)
            events += e.advance(t)
        }
        return events
    }

}
