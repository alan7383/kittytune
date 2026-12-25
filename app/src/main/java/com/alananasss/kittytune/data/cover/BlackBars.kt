package com.alananasss.kittytune.data.cover

/** How much of a video's width ([sides]) and height ([ends]) is black on each edge, as fractions of it. */
internal data class Bars(val sides: Float, val ends: Float) {
    companion object {
        val None = Bars(0f, 0f)
    }
}

/**
 * Finds the black bars that are part of a video's pictures, such as those around an old 4:3 video. A dark scene has
 * black edges too, but not the same ones picture after picture with something lit right beside them.
 *
 * Bars that were found stay until a picture fills them, so dark scenes do not make the video zoom in and out. Some
 * videos switch between the two; the bars are found again once that picture is [KEPT] looks ago.
 */
internal class BlackBars {
    /** [weight] is how much a look tells: from 0, all dark beside the edge, to 1. */
    private class Look(val depth: Float, val weight: Float)

    private class Edge {
        private val looks = ArrayDeque<Look>()
        private var filled = 0

        var bar = 0f
            private set

        fun look(depth: Float, weight: Float) {
            looks.addLast(Look(depth, weight))
            if (looks.size > KEPT) looks.removeFirst()
            if (bar > 0f) {
                filled = if (depth < bar - MARGIN - SAME) filled + 1 else 0
                if (filled >= FILLED) bar = 0f
            } else {
                filled = 0
                bar = find()
            }
        }

        private fun find(): Float {
            val smallest = looks.minOf { it.depth }
            if (smallest < SMALLEST_BAR || smallest > LARGEST_BAR) return 0f
            val agreeing = looks.filter { it.depth - smallest <= SAME }
            val sure = agreeing.size * 2 >= looks.size && agreeing.sumOf { it.weight.toDouble() } >= NEEDED
            return if (sure) smallest + MARGIN else 0f
        }
    }

    private val sides = Edge()
    private val ends = Edge()

    /** Takes in one picture of the video, whose brightness from 0 to 255 is [luma], and says what to cut off. */
    fun look(width: Int, height: Int, luma: (x: Int, y: Int) -> Int): Bars {
        measure(sides, width, height, luma)
        measure(ends, height, width) { along, across -> luma(across, along) }
        return Bars(sides.bar, ends.bar)
    }

    private fun measure(edge: Edge, length: Int, breadth: Int, luma: (along: Int, across: Int) -> Int) {
        if (length < 32 || breadth < 32) return
        fun lit(line: Int) = (0 until SAMPLES).count { luma(line, (it * 2 + 1) * breadth / (SAMPLES * 2)) > BLACK }
        val limit = (length * DEEPEST).toInt()
        // Bars are the same on both edges, so the search ends at the first line that is lit on either.
        val depth = (0 until limit).firstOrNull { lit(it) > SPECKS || lit(length - 1 - it) > SPECKS } ?: return
        val inside = (depth + (length * INSIDE).toInt() + 1).coerceAtMost(length / 2)
        val beside = minOf(lit(inside), lit(length - 1 - inside))
        val weight = if (beside < FEW_LIT) 0f else (beside.toFloat() / MANY_LIT).coerceAtMost(1f)
        edge.look(depth.toFloat() / length, weight)
    }

    private companion object {
        const val SAMPLES = 40
        const val BLACK = 28

        /** Samples of a line that may be brighter than black without making it part of the picture. */
        const val SPECKS = 1
        const val DEEPEST = 0.30f
        const val INSIDE = 0.02f
        const val SMALLEST_BAR = 0.015f

        /** A square picture in a 16:9 video has bars of 0.22. */
        const val LARGEST_BAR = 0.24f
        const val SAME = 0.008f

        /** Cut a little into the picture: its edge is blended into the bar. */
        const val MARGIN = 0.004f

        /** Fewer lit samples than this beside a bar say nothing, and this many say all there is to say. */
        const val FEW_LIT = 3
        const val MANY_LIT = 16
        const val NEEDED = 4.0

        /** Looks in a row that show a picture inside the bars before they are given back. */
        const val FILLED = 2
        const val KEPT = 16
    }
}
