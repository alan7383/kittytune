package com.alananasss.kittytune.ui.game

import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal const val RUNNER_BEST = "runner_best"

/*
 * Lyric Run: a Dino-style endless runner on the song's lyrics.
 *
 * The cat is always on the word being sung: the world is laid out in song time, each word a stretch of ground as
 * long as it is sung, each lyric line on its own level so a new line is a jump. On top of that come the runner's
 * dangers, placed on the beat: spiky cookies to jump, tall ones to jump high (hold), birds to duck, and birds up
 * high that punish a useless jump. The scroll speed grows through the song and from song to song, the chorus
 * turns the scene to night with double points, a long pause floats, and power-ups (shield, magnet, wings, ×2)
 * keep the run lively.
 *
 * Pure: no Compose, no Android, no player. The screen feeds it the playhead and the buttons.
 */

internal enum class RunMode(val hearts: Int, val density: Float, val speed: Float, val recordKey: String) {
    CHILL(5, 0.6f, 0.9f, "runner_best_chill"),
    NORMAL(3, 1f, 1f, RUNNER_BEST),
    HARDCORE(1, 1.4f, 1.18f, "runner_best_hard"),
}

/** A stretch of ground: a sung word (with its text), a note to hop on, or a runway (text null). y is the top, in levels. */
internal class RunGround(
    val start: Long,
    val end: Long,
    val top: Float,
    val text: String?,
    /** Index of the lyric line (words only, -1 otherwise). */
    val line: Int,
    /** A long held word or a shout: drawn louder, with a gold star above. */
    val highlight: Boolean,
)

internal class RunLine(val index: Int, val start: Long, val end: Long, val text: String, val level: Int, val firstGround: Int, val lastGround: Int, val chorus: Boolean)

/** A long pause: low gravity, nothing to fall into, drifters to dodge. */
internal class RunFloat(val start: Long, val end: Long, val fromTop: Float, val toTop: Float)

internal class RunStar(val t: Long, val y: Float, val big: Boolean) {
    var takenAt = -1L
}

internal enum class ObstacleKind(val jump: Boolean) {
    /** A spiky cookie on the ground: jump. */
    SPIKE(true),
    /** Two stacked: jump high (hold). */
    TALL(true),
    /** Three in a row: a long jump. */
    CLUSTER(true),
    /** A bird skimming the ground: jump. */
    FLYER_LOW(true),
    /** A bird at head height: duck. */
    FLYER_MID(false),
    /** A bird up high: just keep running, a jump hits it. */
    FLYER_HIGH(false),
    /** A floating burst in a weightless pause: steer around it. */
    DRIFTER(false),
}

/** An obstacle box: centred on song time [t], [width] in levels of distance, from [bottom] up [height] levels. */
internal class RunObstacle(val t: Long, val kind: ObstacleKind, val bottom: Float, val height: Float, val width: Float) {
    var hitAt = -1L
    var clearedAt = -1L
    /** Smallest gap between the cat and the box while they overlapped in x: a near miss scores a "Perfect". */
    var closest = Float.MAX_VALUE
    val top: Float get() = bottom + height
}

internal enum class PickupKind { SHIELD, MAGNET, WINGS, DOUBLE, HEART }

internal class RunPickup(val t: Long, val y: Float, val kind: PickupKind) {
    var takenAt = -1L
}

internal class RunCourse(
    val grounds: List<RunGround>,
    val lines: List<RunLine>,
    val floats: List<RunFloat>,
    val stars: List<RunStar>,
    val obstacles: List<RunObstacle>,
    val pickups: List<RunPickup>,
    /** Chorus stretches (song time): night, ×2, a little faster. */
    val choruses: List<LongRange>,
    /** Beat estimated from when the words start, in ms, anchored at [beatAnchor]. */
    val beatMs: Float,
    val beatAnchor: Long,
    val durationMs: Long,
    /** Levels per ms at the start of the song. */
    val baseSpeed: Float,
) {
    val wordCount = grounds.count { it.text != null }
    val lowest = grounds.minOfOrNull { it.top } ?: 0f
    val highest = grounds.maxOfOrNull { it.top } ?: 0f

    // ─── Speed & distance ───────────────────────────────────────────────────────────────
    // The scroll speed depends on song time only (not on the player), so distance can be tabulated once.

    private val distTable: FloatArray = run {
        val n = (durationMs / DIST_STEP).toInt() + 2
        val table = FloatArray(n)
        for (i in 1 until n) table[i] = table[i - 1] + speedAt((i - 1) * DIST_STEP + DIST_STEP / 2) * DIST_STEP
        table
    }

    /** Levels per ms: grows through the song, and a notch in the chorus. */
    fun speedAt(t: Long): Float {
        val p = (t.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        return baseSpeed * (1f + 0.32f * p) * (1f + 0.12f * chorusAmount(t))
    }

    /** Distance run at song time [t], in levels. */
    fun distAt(t: Long): Float {
        if (t <= 0L) return t * baseSpeed
        val i = (t / DIST_STEP).toInt()
        if (i >= distTable.size - 1) return distTable.last() + (t - (distTable.size - 1) * DIST_STEP) * speedAt(durationMs)
        val f = (t - i * DIST_STEP).toFloat() / DIST_STEP
        return distTable[i] + (distTable[i + 1] - distTable[i]) * f
    }

    /** 0 outside a chorus, 1 inside, with soft edges. */
    fun chorusAmount(t: Long): Float {
        for (c in choruses) {
            if (t < c.first - CHORUS_EDGE || t > c.last + CHORUS_EDGE) continue
            val inFrom = ((t - (c.first - CHORUS_EDGE)).toFloat() / CHORUS_EDGE).coerceIn(0f, 1f)
            val outTo = (((c.last + CHORUS_EDGE) - t).toFloat() / CHORUS_EDGE).coerceIn(0f, 1f)
            return min(inFrom, outTo)
        }
        return 0f
    }

    // ─── Lookups ────────────────────────────────────────────────────────────────────────

    /** The ground under time [t], or null over a gap. Binary search: grounds are sorted and never overlap. */
    fun groundAt(t: Long): RunGround? {
        var lo = 0
        var hi = grounds.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val g = grounds[mid]
            when {
                t < g.start -> hi = mid - 1
                t >= g.end -> lo = mid + 1
                else -> return g
            }
        }
        return null
    }

    /** Index of the first ground ending after [t]. */
    fun firstGroundAfter(t: Long): Int {
        var lo = 0
        var hi = grounds.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (grounds[mid].end <= t) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** Index of the first obstacle at or after [t]. */
    fun firstObstacleAfter(t: Long): Int {
        var lo = 0
        var hi = obstacles.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (obstacles[mid].t < t) lo = mid + 1 else hi = mid
        }
        return lo
    }

    fun floatAt(t: Long): RunFloat? = floats.firstOrNull { t >= it.start && t < it.end }

    fun lineAt(t: Long): RunLine? = lines.lastOrNull { it.start <= t }?.takeIf { t < it.end + 600 }

    fun nextLine(t: Long): RunLine? = lines.firstOrNull { it.start > t }

    /** 1 on the beat, fading to 0 before the next one. */
    fun pulse(t: Long): Float {
        if (beatMs <= 0f) return 0f
        val phase = (((t - beatAnchor) % beatMs) + beatMs) % beatMs / beatMs
        return exp(-phase * 5f)
    }

    /** How long, in ms, the cat and an obstacle overlap in x around the obstacle's time. */
    fun overlapHalfMs(o: RunObstacle): Float = (CAT_HALF + o.width * 0.5f * HITBOX) / speedAt(o.t)

    /**
     * Where the cat would be with perfect timing: on the ground, arcing over gaps and obstacles, floating in the
     * pauses. Drives the auto mode (a clean run to film), the idle cat, and places the stars.
     */
    fun idealY(t: Long): Float {
        val base = idealGroundY(t)
        if (obstacles.isEmpty()) return base
        var y = base
        val i = firstObstacleAfter(t - 1_500)
        for (k in i until min(obstacles.size, i + 6)) {
            val o = obstacles[k]
            if (!o.kind.jump || o.kind == ObstacleKind.DRIFTER) continue
            val half = overlapHalfMs(o) + 150f
            val d = abs(t - o.t)
            if (d >= half) continue
            val p = (t - (o.t - half)) / (2f * half)
            val ground = groundAt(o.t)?.top ?: base
            y = max(y, base + (o.top - ground + 0.3f) * 4f * p * (1f - p))
        }
        return y
    }

    /** Whether the perfect run is ducking under a bird at [t]. */
    fun idealDuck(t: Long): Boolean {
        val i = firstObstacleAfter(t - 1_000)
        for (k in i until min(obstacles.size, i + 4)) {
            val o = obstacles[k]
            if (o.kind != ObstacleKind.FLYER_MID) continue
            if (abs(t - o.t) < overlapHalfMs(o) + 120f) return true
        }
        return false
    }

    private fun idealGroundY(t: Long): Float {
        floatAt(t)?.let { f ->
            val span = (f.end - f.start).coerceAtLeast(1L)
            val p = ((t - f.start).toFloat() / span).coerceIn(0f, 1f)
            val rise = smooth((p / 0.18f).coerceIn(0f, 1f))
            val fall = smooth(((1f - p) / 0.18f).coerceIn(0f, 1f))
            val mid = max(f.fromTop, f.toTop) + 1.3f
            val drift = 0.45f * sin((t - f.start) / 900f * PI.toFloat())
            val base = f.fromTop + (mid - f.fromTop) * rise
            val toward = f.toTop + (mid - f.toTop) * fall
            return min(base, toward) + drift * min(rise, fall)
        }
        groundAt(t)?.let { g ->
            // Jump early onto a higher ground right after this one.
            val next = grounds.getOrNull(firstGroundAfter(t) + 1)
            if (next != null && next.top > g.top + 0.05f) {
                val takeoff = (next.start - JUMP_LEAD_MS).coerceAtLeast(g.start)
                if (t >= takeoff) return arc(takeoff, next.start, g.top, next.top, t)
            }
            return g.top
        }
        val after = firstGroundAfter(t)
        val next = grounds.getOrNull(after) ?: return grounds.lastOrNull()?.top ?: 0f
        val prev = grounds.getOrNull(after - 1) ?: return next.top
        val takeoff = if (next.top > prev.top + 0.05f) min(prev.end, next.start - JUMP_LEAD_MS).coerceAtLeast(prev.start) else prev.end
        return arc(takeoff, next.start, prev.top, next.top, t)
    }

    companion object {
        const val JUMP_LEAD_MS = 230L
        private const val DIST_STEP = 20L
        private const val CHORUS_EDGE = 350L
        /** Half the cat's body, in levels of distance. */
        const val CAT_HALF = 0.14f
        /** Boxes are a little smaller than they look: a graze is not a hit. */
        const val HITBOX = 0.7f
        /** Levels per ms at the start of a first song in normal mode: about two seconds of road ahead. */
        const val BASE_SPEED = 0.00235f

        private fun smooth(x: Float) = x * x * (3f - 2f * x)

        fun arc(t0: Long, t1: Long, y0: Float, y1: Float, t: Long): Float {
            val span = (t1 - t0).coerceAtLeast(1L).toFloat()
            val p = ((t - t0) / span).coerceIn(0f, 1f)
            val lift = (0.55f + span / 900f).coerceAtMost(1.6f)
            return y0 + (y1 - y0) * p + 4f * lift * p * (1f - p)
        }

        /** Words below this gap keep running; above it, a pit. */
        const val PIT_MS = 170L
        /** Gaps longer than one jump get notes to hop on. */
        const val NOTES_MS = 640L
        /** Pauses this long float. */
        const val FLOAT_MS = 2_600L

        fun build(
            source: List<LyricLine>,
            durationMs: Long,
            seed: Long,
            mode: RunMode = RunMode.NORMAL,
            /** Songs already run through in this run: each one starts a bit faster and denser. */
            songIndex: Int = 0,
        ): RunCourse? {
            val sung = source
                .filter { !it.isInstrumental && !it.isBackground && it.text.isNotBlank() }
                .sortedBy { it.startTime }
            // Line-synced lyrics need real times; unsynced lyrics come with every line at 0.
            if (sung.size < 2 || sung.map { it.startTime }.distinct().size < 2) return null

            val random = Random(seed)
            val words = mutableListOf<Triple<String, Long, Long>>()
            val wordLine = mutableListOf<Int>()
            sung.forEachIndexed { li, line ->
                val nextStart = sung.getOrNull(li + 1)?.startTime ?: Long.MAX_VALUE
                val lineEnd = when {
                    line.endTime > line.startTime -> min(line.endTime, nextStart)
                    else -> min(nextStart, line.startTime + 4_000L)
                }
                val timed = line.words.filter { !it.isBackground && it.text.isNotBlank() && it.endTime > it.startTime }
                if (timed.isNotEmpty()) {
                    timed.forEach { w ->
                        words += Triple(w.text.trim(), w.startTime, min(w.endTime, nextStart))
                        wordLine += li
                    }
                } else {
                    // Line-synced only: spread the line's words over its time by length.
                    val parts = line.text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                    val total = parts.sumOf { it.length + 1 }.coerceAtLeast(1)
                    // A line held until the next one would stretch its last words: sing at most ~0.65 s a word.
                    val span = (min(lineEnd, line.startTime + 650L * parts.size) - line.startTime).coerceAtLeast(1L)
                    var at = line.startTime
                    parts.forEach { p ->
                        val len = span * (p.length + 1) / total
                        words += Triple(p, at, at + len)
                        wordLine += li
                        at += len
                    }
                }
            }
            if (words.isEmpty()) return null

            // The chorus: lines sung again and again.
            fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim()
            val counts = sung.groupingBy { norm(it.text) }.eachCount()
            val chorusLine = BooleanArray(sung.size) { li -> val n = norm(sung[li].text); n.count { it == ' ' } >= 2 && (counts[n] ?: 0) >= 2 }

            // Levels: every line moves up or down a level from the one before, now and then it stays.
            val lineLevel = IntArray(sung.size)
            var level = 1
            for (li in sung.indices) {
                if (li > 0) {
                    val step = if (random.nextFloat() < 0.78f) (if (random.nextBoolean()) 1 else -1) else 0
                    level = (level + step).let { if (it < 0) 1 else if (it > 3) 2 else it }
                }
                lineLevel[li] = level
            }

            val grounds = mutableListOf<RunGround>()
            val floats = mutableListOf<RunFloat>()
            val stars = mutableListOf<RunStar>()
            var lastEnd = 0L
            var lastTop = lineLevel[0].toFloat()

            fun addGap(from: Long, to: Long, fromTop: Float, toTop: Float) {
                val gap = to - from
                when {
                    gap >= FLOAT_MS -> floats += RunFloat(from, to, fromTop, toTop)
                    gap >= NOTES_MS -> {
                        // A pause between lines: a bridge at the old line's level up to the next line, so the
                        // only thing to do is the step to the new level (and whatever stands on the bridge).
                        grounds += RunGround(from, to, fromTop, null, -1, false)
                        stars += RunStar(to - 260, max(fromTop, toTop) + 1.0f, big = false)
                    }
                    gap >= PIT_MS -> {
                        // A star over the middle of the jump, for those who jump on time.
                        stars += RunStar(from + gap / 2, max(fromTop, toTop) + 0.9f + min(0.5f, gap / 1500f), big = false)
                    }
                }
            }

            val runLines = mutableListOf<RunLine>()
            var i = 0
            while (i < words.size) {
                val li = wordLine[i]
                val top = lineLevel[li].toFloat()
                var first = -1
                var j = i
                while (j < words.size && wordLine[j] == li) {
                    val (text, s0, e0) = words[j]
                    val start = max(s0, lastEnd)
                    var end = max(e0, start + 90L)
                    val nextStart = words.getOrNull(j + 1)?.second
                    // Tiny silences inside a line: keep running.
                    if (nextStart != null && nextStart - end < PIT_MS && nextStart > end) end = nextStart
                    if (grounds.isEmpty() && start > 0L) {
                        // Before the first word: a runway, or a float through a long intro.
                        if (start >= FLOAT_MS) floats += RunFloat(0L, start, top, top)
                        else grounds += RunGround(0L, start, top, null, -1, false)
                    } else if (grounds.isNotEmpty()) {
                        addGap(lastEnd, start, lastTop, top)
                    }
                    val held = end - start >= 680L || text.endsWith("!")
                    if (first < 0) first = grounds.size
                    grounds += RunGround(start, end, top, text, runLines.size, held)
                    if (held) stars += RunStar((start + end) / 2, top + 1.25f, big = true)
                    lastEnd = end
                    lastTop = top
                    j++
                }
                runLines += RunLine(runLines.size, grounds[first].start, lastEnd, sung[li].text.trim(), lineLevel[li], first, grounds.size - 1, chorusLine[li])
                i = j
            }
            // After the last word: float to the end of the song.
            val songEnd = max(durationMs, lastEnd + 1_000L)
            if (songEnd - lastEnd >= FLOAT_MS) floats += RunFloat(lastEnd, songEnd, lastTop, lastTop)
            else grounds += RunGround(lastEnd, songEnd, lastTop, null, -1, false)
            grounds.sortBy { it.start }

            // Choruses: consecutive chorus lines merged into one stretch.
            val choruses = mutableListOf<LongRange>()
            runLines.filter { it.chorus }.forEach { l ->
                val last = choruses.lastOrNull()
                if (last != null && l.start - last.last < 1_800L) choruses[choruses.lastIndex] = last.first..l.end
                else choruses += l.start..l.end
            }

            // The beat: the most common gap between word starts, folded into a walking tempo.
            val onsets = words.map { it.second }
            val intervals = onsets.zipWithNext { a, b -> (b - a).toFloat() }.filter { it in 120f..2_000f }.sorted()
            var beat = intervals.getOrNull(intervals.size / 2) ?: 500f
            while (beat < 330f) beat *= 2f
            while (beat > 760f) beat /= 2f
            val anchor = onsets.first()

            val baseSpeed = BASE_SPEED * mode.speed * (1f + 0.07f * songIndex.coerceAtMost(8))
            val obstacles = mutableListOf<RunObstacle>()
            val pickups = mutableListOf<RunPickup>()
            val course = RunCourse(grounds, runLines, floats, stars, obstacles, pickups, choruses, beat, anchor, songEnd, baseSpeed)

            // Stars in the floats, on the beat, along a slow wave (before the obstacles bend the ideal path).
            floats.forEach { f ->
                var t = f.start + (beat * 2).toLong()
                var k = 0
                while (t < f.end - beat) {
                    stars += RunStar(t, course.idealY(t) + 0.15f * sin(k * 1.3f), big = k % 4 == 3)
                    t += beat.toLong()
                    k++
                }
            }

            // ─── Obstacles, on the beat ─────────────────────────────────────────────────
            fun flatAround(t: Long, reach: Long): Float? {
                val g = course.groundAt(t) ?: return null
                var probe = t - reach
                while (probe <= t + reach) {
                    val h = course.groundAt(probe) ?: return null
                    if (abs(h.top - g.top) > 0.01f) return null
                    probe += 60
                }
                // Not right before a step up either: the cat needs that jump for the line.
                val after = course.groundAt(t + reach + 240)
                if (after != null && after.top > g.top + 0.05f) return null
                return g.top
            }
            val firstWord = onsets.first()
            var last = Long.MIN_VALUE / 2
            var lastPickup = firstWord + 6_000L
            var lastHeart = firstWord
            var k = 0
            while (true) {
                val bt = (anchor + k * beat).toLong()
                k++
                if (bt > lastEnd) break
                if (bt < firstWord + 2_500L) continue
                if (course.floatAt(bt) != null) continue
                val progress = (bt.toFloat() / songEnd).coerceIn(0f, 1f)
                val diff = (mode.density * (0.8f + 0.55f * progress + 0.12f * songIndex)).coerceAtMost(2.2f)
                val minGap = (1_100f / diff).coerceIn(560f, 1_600f).coerceAtLeast(beat * 0.95f)
                if (bt - last < minGap) continue
                val top = flatAround(bt, 200L) ?: continue
                // A pickup now and then, floating at jump height on a quiet beat.
                if (bt - lastPickup > 15_000L && random.nextFloat() < 0.5f) {
                    val heart = mode != RunMode.HARDCORE && bt - lastHeart > 45_000L
                    val kind = if (heart) PickupKind.HEART else listOf(PickupKind.SHIELD, PickupKind.MAGNET, PickupKind.WINGS, PickupKind.DOUBLE)[random.nextInt(4)]
                    pickups += RunPickup(bt, top + 1.15f, kind)
                    if (heart) lastHeart = bt
                    lastPickup = bt
                    last = bt
                    continue
                }
                if (random.nextFloat() > (0.5f * diff).coerceAtMost(0.85f)) continue
                val weights = listOf(
                    ObstacleKind.SPIKE to 1f,
                    ObstacleKind.TALL to if (diff >= 0.9f) 0.35f * diff else 0f,
                    ObstacleKind.CLUSTER to 0.28f * diff,
                    ObstacleKind.FLYER_LOW to 0.25f,
                    ObstacleKind.FLYER_MID to if (mode == RunMode.CHILL) 0f else 0.3f,
                    ObstacleKind.FLYER_HIGH to 0.16f,
                )
                var roll = random.nextFloat() * weights.sumOf { it.second.toDouble() }.toFloat()
                val kind = weights.first { (_, w) -> roll -= w; roll <= 0f }.first
                // A cluster is long: it needs more flat ground.
                if (kind == ObstacleKind.CLUSTER && flatAround(bt, 360L) == null) continue
                obstacles += when (kind) {
                    ObstacleKind.SPIKE -> RunObstacle(bt, kind, top, 0.42f, 0.42f)
                    ObstacleKind.TALL -> RunObstacle(bt, kind, top, 0.8f, 0.42f)
                    ObstacleKind.CLUSTER -> RunObstacle(bt, kind, top, 0.42f, 0.95f)
                    ObstacleKind.FLYER_LOW -> RunObstacle(bt, kind, top + 0.12f, 0.36f, 0.55f)
                    ObstacleKind.FLYER_MID -> RunObstacle(bt, kind, top + 0.42f, 0.36f, 0.55f)
                    else -> RunObstacle(bt, ObstacleKind.FLYER_HIGH, top + 1.05f, 0.36f, 0.55f)
                }
                last = bt
            }
            // Drifters in the floats.
            floats.forEach { f ->
                // Not in the intro: the run has not started yet.
                var t = max(f.start + 1_500L, firstWord + 3_000L)
                while (t < f.end - 1_300L) {
                    if (random.nextFloat() < 0.45f * mode.density) {
                        val y = min(f.fromTop, f.toTop) + random.nextFloat() * 2.3f
                        // Never right on the ideal path: there is always a way through.
                        val ideal = course.idealY(t)
                        val placed = if (abs(y - ideal) < 0.7f) ideal + if (y > ideal) 0.8f else -0.9f else y
                        obstacles += RunObstacle(t, ObstacleKind.DRIFTER, placed, 0.5f, 0.5f)
                    }
                    t += (beat * 2).toLong()
                }
            }
            // The chorus rains stars on the beat.
            course.choruses.forEach { c ->
                var t = (anchor + ceil((c.first - anchor) / beat) * beat).toLong()
                while (t < c.last) {
                    val g = course.groundAt(t)
                    if (g != null && obstacles.none { abs(it.t - t) < 260 }) stars += RunStar(t, g.top + 0.95f, big = false)
                    t += (beat * 2).toLong()
                }
            }
            obstacles.sortBy { it.t }
            stars.sortBy { it.t }
            pickups.sortBy { it.t }
            return course
        }
    }
}

internal enum class RunPhase { READY, RUNNING, OVER }

internal enum class RunEvent { START, JUMP, LAND, WORD, STAR, PICKUP, CLEAR, PERFECT, HIT, SHIELD_BREAK, FALL, MILESTONE, OVER }

/** Something to show where it happened: "+50", "Perfect!", a pickup's name. [value] is the points, if any. */
internal class RunPopup(val at: Long, val t: Long, val y: Float, val kind: RunEvent, val value: Int, val pickup: PickupKind? = null)

/**
 * The cat's run over a [RunCourse]. [advance] moves it to the playhead; everything is measured in song time,
 * so pausing the song freezes the game and a seek simply teleports the cat.
 */
internal class LyricRunEngine {
    var course: RunCourse? = null
        private set
    var mode = RunMode.NORMAL
    var phase = RunPhase.READY
        private set
    var t = 0L
        private set
    var y = 1f
        private set
    var vy = 0f
        private set
    var grounded = true
        private set
    var ducking = false
        private set
    var auto = false
    var score = 0
        private set
    private var scoreFrac = 0f
    var combo = 0
        private set
    var bestCombo = 0
        private set
    var hearts = RunMode.NORMAL.hearts
        private set
    var wordsHit = 0
        private set
    var wordsSeen = 0
        private set
    var cleared = 0
        private set
    var perfects = 0
        private set
    var invulnUntil = 0L
        private set
    var lastHitAt = Long.MIN_VALUE
        private set
    var lastLandAt = Long.MIN_VALUE
        private set
    var overAt = Long.MIN_VALUE
        private set
    var shield = false
        private set
    var magnetUntil = 0L
        private set
    var wingsUntil = 0L
        private set
    var doubleUntil = 0L
        private set
    /** Changes whenever the HUD has something new to show. */
    var rev = 0
        private set
    val popups = ArrayDeque<RunPopup>()

    private var jumpHeld = false
    private var heldMs = 0L
    private var downHeld = false
    private var airJumps = 0
    private var coyoteUntil = 0L
    private var queuedJump = false
    private var jumpBufferUntil = 0L
    private var nextWord = 0
    private var nextObstacle = 0
    private var wordClean = true
    private var nextMilestone = 1_000

    val running: Boolean get() = phase == RunPhase.RUNNING
    val chorus: Float get() = course?.chorusAmount(t) ?: 0f

    /** Points multiplier: the streak, ×2 power-up, ×2 in the chorus. */
    val multiplier: Int
        get() {
            var m = 1 + (combo / 12).coerceAtMost(3)
            if (t < doubleUntil) m *= 2
            if (chorus > 0.5f) m *= 2
            return m
        }

    fun load(course: RunCourse?, at: Long) {
        this.course = course
        course?.stars?.forEach { it.takenAt = -1L }
        course?.pickups?.forEach { it.takenAt = -1L }
        course?.obstacles?.forEach { it.hitAt = -1L; it.clearedAt = -1L; it.closest = Float.MAX_VALUE }
        teleport(at)
    }

    /** A fresh run from where the song is. */
    fun start(at: Long = t) {
        score = 0; scoreFrac = 0f; combo = 0; bestCombo = 0; wordsHit = 0; wordsSeen = 0; cleared = 0; perfects = 0
        hearts = mode.hearts
        shield = false; magnetUntil = 0L; wingsUntil = 0L; doubleUntil = 0L
        nextMilestone = 1_000
        popups.clear()
        load(course, at)
        phase = RunPhase.RUNNING
        invulnUntil = at + 900L
        rev++
    }

    /** Back to the start screen (mode change, auto toggle). */
    fun ready() {
        phase = RunPhase.READY
        rev++
    }

    /** Jump pressed: starts the run from the ready screen, restarts after a game over, jumps otherwise. */
    fun press() {
        when (phase) {
            RunPhase.READY -> { start(); queuedJump = true; jumpBufferUntil = t + JUMP_BUFFER_MS }
            RunPhase.OVER -> if (t - overAt > 700L) start()
            RunPhase.RUNNING -> if (!auto) { queuedJump = true; jumpBufferUntil = t + JUMP_BUFFER_MS }
        }
        jumpHeld = true
    }

    fun release() {
        jumpHeld = false
    }

    fun down(held: Boolean) {
        downHeld = held
    }

    private fun teleport(at: Long) {
        t = at
        val c = course
        y = c?.idealY(at) ?: 1f
        vy = 0f
        grounded = c?.floatAt(at) == null && c?.groundAt(at)?.let { abs(it.top - y) < 0.01f } == true
        airJumps = 0
        invulnUntil = max(invulnUntil, at + 600L)
        nextWord = c?.grounds?.indexOfFirst { it.text != null && it.end > at }?.takeIf { it >= 0 } ?: (c?.grounds?.size ?: 0)
        nextObstacle = c?.firstObstacleAfter(at) ?: 0
        wordClean = true
        rev++
    }

    /** Moves the run to song time [now]; returns what happened, for sounds and haptics. */
    fun advance(now: Long): List<RunEvent> {
        val c = course ?: run { t = now; return emptyList() }
        val events = mutableListOf<RunEvent>()
        if (now < t - 50L || now - t > 600L) {
            // A seek (or a long hitch): put the cat where the song is, no penalty.
            teleport(now)
            return events
        }
        while (t < now) step(c, min(now, t + STEP_MS), events)
        while (popups.isNotEmpty() && now - popups.first().at > 1_200L) popups.removeFirst()
        return events
    }

    private fun popup(kind: RunEvent, value: Int = 0, yy: Float = y + 0.9f, pickup: PickupKind? = null) {
        popups.addLast(RunPopup(t, t, yy, kind, value, pickup))
        if (popups.size > 12) popups.removeFirst()
    }

    private fun points(base: Int): Int {
        val p = base * multiplier
        if (!auto && phase == RunPhase.RUNNING) score += p
        return p
    }

    private fun step(c: RunCourse, at: Long, events: MutableList<RunEvent>) {
        val dt = at - t
        val prevY = y
        t = at
        val zone = c.floatAt(at)
        val playing = phase == RunPhase.RUNNING
        val ghost = !playing || auto

        if (ghost) {
            // The idle cat, the auto run and the run after a game over all follow the perfect path.
            y = c.idealY(at)
            vy = 0f
            ducking = auto && playing && c.idealDuck(at)
            val wasGrounded = grounded
            grounded = zone == null && c.groundAt(at)?.let { abs(it.top - y) < 0.02f } == true
            if (grounded && !wasGrounded) lastLandAt = at
        } else {
            physics(c, at, dt, prevY, zone, events)
        }
        if (!playing) return

        // Distance: about ten points a second, like the Dino's counter.
        if (!auto) {
            scoreFrac += dt / 100f * multiplier
            if (scoreFrac >= 1f) { score += scoreFrac.toInt(); scoreFrac -= scoreFrac.toInt(); rev++ }
        }
        if (score >= nextMilestone) {
            events += RunEvent.MILESTONE
            popup(RunEvent.MILESTONE, nextMilestone, y + 1.6f)
            nextMilestone += 1_000
            rev++
        }

        // Words: points for each one run through without a hit.
        while (nextWord < c.grounds.size) {
            val g = c.grounds[nextWord]
            if (g.text == null) { nextWord++; continue }
            if (g.end > at) break
            wordsSeen++
            if (wordClean) {
                wordsHit++
                combo++
                bestCombo = max(bestCombo, combo)
                points(5)
                events += RunEvent.WORD
            }
            wordClean = true
            nextWord++
            rev++
        }

        obstacles(c, at, events)

        // Stars and pickups: touch them (the magnet pulls stars in from a level away).
        val head = y + if (ducking) 0.2f else 0.35f
        val reach = if (at < magnetUntil) 1.6f else 0f
        for (s in c.stars) {
            if (s.t > at + 120 + (reach / c.speedAt(at)).toLong()) break
            if (s.takenAt >= 0 || s.t < at - 120) continue
            val near = abs(s.t - at) < 120
            val magnet = reach > 0f && abs(c.distAt(s.t) - c.distAt(at)) < reach && abs(s.y - head) < reach * 1.4f
            if ((near && abs(s.y - head) < if (s.big) 0.75f else 0.6f) || magnet) {
                s.takenAt = at
                popup(RunEvent.STAR, points(if (s.big) 80 else 25), s.y + 0.4f)
                events += RunEvent.STAR
                rev++
            }
        }
        for (p in c.pickups) {
            if (p.t > at + 120) break
            if (p.takenAt >= 0 || p.t < at - 120) continue
            if (abs(p.y - head) < 0.7f) {
                p.takenAt = at
                when (p.kind) {
                    PickupKind.SHIELD -> shield = true
                    PickupKind.MAGNET -> magnetUntil = at + 12_000L
                    PickupKind.WINGS -> wingsUntil = at + 12_000L
                    PickupKind.DOUBLE -> doubleUntil = at + 10_000L
                    PickupKind.HEART -> hearts = min(hearts + 1, mode.hearts)
                }
                popup(RunEvent.PICKUP, 0, p.y + 0.5f, p.kind)
                events += RunEvent.PICKUP
                rev++
            }
        }
    }

    private fun physics(c: RunCourse, at: Long, dt: Long, prevY: Float, zone: RunFloat?, events: MutableList<RunEvent>) {
        val canAirJump = at < wingsUntil && airJumps < 1
        if (queuedJump && at > jumpBufferUntil) queuedJump = false
        if (queuedJump) {
            queuedJump = false
            when {
                zone != null -> { vy = max(vy, 0f) + JUMP_V * 0.45f; events += RunEvent.JUMP }
                grounded || at < coyoteUntil -> {
                    vy = JUMP_V; grounded = false; heldMs = 0L; coyoteUntil = 0L; ducking = false
                    events += RunEvent.JUMP
                }
                canAirJump -> {
                    vy = JUMP_V * 0.9f; airJumps++; heldMs = 0L
                    events += RunEvent.JUMP
                }
                // Pressed a hair before landing: keep it, it jumps on touchdown.
                else -> queuedJump = true
            }
        }
        if (zone != null) {
            // Weightless: soft ceiling and floor, ↓ sinks, and a gentle pull to the next line before it starts.
            vy -= GRAVITY * (if (downHeld) 0.4f else 0.07f) * dt
            vy = vy.coerceIn(-0.0034f, 0.0042f)
            y += vy * dt
            y = y.coerceIn(min(zone.fromTop, zone.toTop) - 0.2f, max(zone.fromTop, zone.toTop) + 2.6f)
            val left = zone.end - at
            if (left < 900L) {
                y += (zone.toTop + 0.25f - y) * (dt / 260f).coerceAtMost(1f)
                if (left < 300L) vy = 0f
            }
            grounded = false
            ducking = false
            airJumps = 0
            return
        }

        if (!grounded) {
            // Hold to go higher, let go to drop early; ↓ in the air slams down.
            heldMs += dt
            var g = GRAVITY
            if (jumpHeld && vy > 0f && heldMs < HOLD_MS) g *= 0.5f
            if (!jumpHeld && vy > 0f && heldMs >= MIN_HOLD_MS) vy = min(vy, JUMP_V * 0.7f)
            if (downHeld) { g *= 2.4f; vy = min(vy, -0.004f) }
            vy -= g * dt
            y += vy * dt
        }
        ducking = grounded && downHeld

        // A little slack at the edges: a jump a hair late still counts, a landing a hair short still lands.
        val ground = c.groundAt(at) ?: c.groundAt(at - EDGE_SLACK)?.takeIf { !grounded || y <= it.top + 0.01f }
            ?: c.groundAt(at + EDGE_SLACK)?.takeIf { !grounded }
        if (ground != null) {
            val top = ground.top
            if (grounded) {
                if (abs(y - top) > 0.01f) {
                    when {
                        top < y -> { grounded = false; coyoteUntil = at + COYOTE_MS }
                        top - y <= STEP_UP -> y = top
                        else -> hit(c, at, events, fall = true)
                    }
                }
            } else if (y <= top && vy <= 0f) {
                if (prevY >= top - STEP_UP) {
                    y = top; vy = 0f; grounded = true; airJumps = 0
                    lastLandAt = at
                    events += RunEvent.LAND
                } else {
                    hit(c, at, events, fall = true)
                }
            }
        } else {
            if (grounded) { grounded = false; coyoteUntil = at + COYOTE_MS }
            if (y < c.lowest - 1.4f) hit(c, at, events, fall = true)
        }
    }

    private fun obstacles(c: RunCourse, at: Long, events: MutableList<RunEvent>) {
        val list = c.obstacles
        val catH = if (ducking) DUCK_H else STAND_H
        var k = nextObstacle
        while (k < list.size) {
            val o = list[k]
            val half = c.overlapHalfMs(o)
            if (o.t - half > at) break
            if (o.hitAt >= 0 || o.clearedAt >= 0) { if (k == nextObstacle) nextObstacle++; k++; continue }
            if (at > o.t + half) {
                // Passed it clean.
                o.clearedAt = at
                if (o.kind != ObstacleKind.FLYER_HIGH) {
                    cleared++
                    combo++
                    bestCombo = max(bestCombo, combo)
                    val perfect = o.closest < PERFECT_GAP && !auto
                    if (perfect) {
                        perfects++
                        popup(RunEvent.PERFECT, points(50), o.top + 0.5f)
                        events += RunEvent.PERFECT
                    } else {
                        popup(RunEvent.CLEAR, points(20), o.top + 0.4f)
                        events += RunEvent.CLEAR
                    }
                    rev++
                }
                if (k == nextObstacle) nextObstacle++
                k++
                continue
            }
            // Overlapping in x: is the cat clear of the box?
            val bottom = o.bottom + o.height * (1f - RunCourse.HITBOX) / 2f
            val top = o.top - o.height * (1f - RunCourse.HITBOX) / 2f
            val gap = max(bottom - (y + catH), y - top)
            if (gap < 0f && !auto) {
                if (at < invulnUntil) {
                    // Blinking after a hit: walk through.
                } else if (shield) {
                    shield = false
                    o.clearedAt = at
                    invulnUntil = at + 700L
                    popup(RunEvent.SHIELD_BREAK, points(20), o.top + 0.4f)
                    events += RunEvent.SHIELD_BREAK
                    rev++
                } else {
                    o.hitAt = at
                    hit(c, at, events, fall = false)
                }
            } else {
                o.closest = min(o.closest, gap)
            }
            k++
        }
    }

    private fun hit(c: RunCourse, at: Long, events: MutableList<RunEvent>, fall: Boolean) {
        val shielded = at < invulnUntil
        if (!shielded) {
            lastHitAt = at
            combo = 0
            wordClean = false
            hearts--
            events += if (fall) RunEvent.FALL else RunEvent.HIT
            if (hearts <= 0) {
                hearts = 0
                phase = RunPhase.OVER
                overAt = at
                events += RunEvent.OVER
            }
            invulnUntil = at + 1_300L
            rev++
        }
        if (fall) {
            // Back on the next ground, dropping in from above.
            val next = c.grounds.getOrNull(c.firstGroundAfter(at + 250))
            y = (next?.top ?: c.idealY(at)) + 1.4f
            vy = 0f
            grounded = false
            invulnUntil = max(invulnUntil, at + 1_300L)
        } else {
            // A knock: a little bounce, keep running.
            vy = JUMP_V * 0.45f
            grounded = false
        }
    }

    companion object {
        private const val STEP_MS = 8L
        /** Levels per ms². A tap hops about 1.45 levels, a held jump about 2. */
        const val GRAVITY = 4.6e-5f
        const val JUMP_V = 0.0105f
        const val HOLD_MS = 200L
        const val MIN_HOLD_MS = 90L
        /** Small enough steps up are climbed without a jump. */
        const val STEP_UP = 0.6f
        const val COYOTE_MS = 90L
        const val JUMP_BUFFER_MS = 130L
        const val EDGE_SLACK = 45L
        const val STAND_H = 0.62f
        const val DUCK_H = 0.3f
        /** Cleared by less than this (levels): a Perfect. */
        const val PERFECT_GAP = 0.22f

        fun seedOf(trackId: Long?, lines: List<LyricLine>): Long =
            (trackId ?: 0L) * 31 + lines.size * 7L + (lines.firstOrNull()?.startTime ?: 0L)
    }
}
