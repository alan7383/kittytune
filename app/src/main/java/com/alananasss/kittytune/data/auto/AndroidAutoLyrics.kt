package com.alananasss.kittytune.data.auto

import com.alananasss.kittytune.ui.player.lyrics.LyricLine

object AndroidAutoLyrics {
    const val UPDATE_INTERVAL_MS = 250L

    data class CurrentLine(
        val index: Int,
        val segmentIndex: Int,
        val text: String,
        val windowStartMs: Long,
        val windowEndMs: Long,
        val segments: List<AutomotiveLyricSegmenter.TimedSegment>,
    )

    fun currentLine(
        lines: List<LyricLine>,
        positionMs: Long,
        offsetMs: Long = 0L,
        trackDurationMs: Long? = null,
    ): CurrentLine? {
        if (lines.isEmpty()) return null

        val effectivePosition = (positionMs + offsetMs).coerceAtLeast(0L)
        val activeIndices = findActiveLineIndices(lines, effectivePosition)
        val index = activeIndices
            .filterNot { lines[it].isBackground }
            .maxByOrNull { lines[it].startTime }
            ?: findCurrentLineIndex(lines, effectivePosition)
        return render(lines, index, effectivePosition, offsetMs, trackDurationMs, null)
    }

    /** Owned by one Auto worker. Rebuild the index when the lyrics list is replaced. */
    internal class Timeline(val lines: List<LyricLine>) {
        private val ends = LongArray(lines.size)
        private val latestEnd = LongArray(lines.size)
        private var sorted = true
        private var previous: CurrentLine? = null
        private var previousOffset = 0L
        private var previousDuration: Long? = null

        init {
            var maxEnd = Long.MIN_VALUE
            for (i in lines.indices) {
                val line = lines[i]
                if (i > 0 && line.startTime < lines[i - 1].startTime) sorted = false
                ends[i] = endOf(lines, i)
                if (!line.isBackground) maxEnd = maxOf(maxEnd, ends[i])
                latestEnd[i] = maxEnd
            }
        }

        private fun lastStarted(position: Long): Int {
            var lo = 0
            var hi = lines.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (lines[mid].startTime <= position) lo = mid + 1 else hi = mid
            }
            return lo - 1
        }

        private fun indexAt(position: Long): Int {
            var best = -1
            var i = lastStarted(position)
            // Earlier vocal lines can outlive a short overlapping line. On equal
            // timestamps keep the first active lead, just like maxByOrNull.
            while (i >= 0 && latestEnd[i] >= position) {
                if (best >= 0 && lines[i].startTime < lines[best].startTime) break
                if (!lines[i].isBackground && ends[i] >= position) best = i
                i--
            }
            return if (best >= 0) best else lastStarted(position + 99L)
        }

        fun at(positionMs: Long, offsetMs: Long, trackDurationMs: Long?): CurrentLine? {
            if (!sorted) return currentLine(lines, positionMs, offsetMs, trackDurationMs)
            val position = (positionMs + offsetMs).coerceAtLeast(0L)
            if (previousOffset != offsetMs || previousDuration != trackDurationMs) previous = null
            previousOffset = offsetMs
            previousDuration = trackDurationMs
            return render(lines, indexAt(position), position, offsetMs, trackDurationMs, previous)
                .also { previous = it }
        }
    }

    private fun select(previous: CurrentLine, position: Long): CurrentLine? {
        val i = AutomotiveLyricSegmenter.segmentAt(previous.segments, position)
        val segment = previous.segments.getOrNull(i) ?: return null
        return if (i == previous.segmentIndex) previous else previous.copy(segmentIndex = i, text = segment.text)
    }

    private fun render(
        lines: List<LyricLine>, index: Int, effectivePosition: Long, offsetMs: Long,
        trackDurationMs: Long?, previous: CurrentLine?,
    ): CurrentLine? {
        if (index !in lines.indices) return null

        if (previous != null && previous.index == index && effectivePosition < previous.windowEndMs) {
            return select(previous, effectivePosition)
        }
        val line = lines[index]
        if (line.isInstrumental) return null

        val text = AutomotiveLyricSegmenter.normalize(line.text)
        if (text.isEmpty()) return null

        val windowStartMs = line.startTime
        val nextTimestamp = lines.subList(index + 1, lines.size).asSequence()
            .filterNot { it.isBackground || it.isInstrumental }
            .map { it.startTime }
            .firstOrNull { it > windowStartMs }
        val trackEndInLyricsTime = trackDurationMs
            ?.takeIf { it > 0L }
            ?.plus(offsetMs)
            ?.takeIf { it > windowStartMs }
        val lineEndMs = if (line.endTime > windowStartMs) line.endTime else null
        val windowEndMs = nextTimestamp
            ?: lineEndMs
            ?: trackEndInLyricsTime
            ?: (windowStartMs + AutomotiveLyricSegmenter.LAST_LINE_FALLBACK_DURATION_MS)

        if (effectivePosition >= windowEndMs) return null

        val segments = AutomotiveLyricSegmenter.timedSegments(text, windowStartMs, windowEndMs)
        val segmentIndex = AutomotiveLyricSegmenter.segmentAt(segments, effectivePosition)
        val segment = segments.getOrNull(segmentIndex) ?: return null
        return CurrentLine(
            index = index,
            segmentIndex = segmentIndex,
            text = segment.text,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            segments = segments,
        )
    }

    private fun findCurrentLineIndex(lines: List<LyricLine>, position: Long): Int {
        val threshold = 100L
        for (index in lines.indices) {
            if (lines[index].startTime >= position + threshold) {
                return index - 1
            }
        }
        return lines.lastIndex
    }

    private fun findActiveLineIndices(lines: List<LyricLine>, position: Long): Set<Int> {
        val active = mutableSetOf<Int>()
        for (index in lines.indices) {
            val line = lines[index]
            if (line.startTime > position) break
            val lineEndMs = endOf(lines, index)
            if (position <= lineEndMs) {
                active.add(index)
            }
        }
        return active
    }

    private fun endOf(lines: List<LyricLine>, index: Int): Long {
        val line = lines[index]
        return when {
            line.endTime > line.startTime -> line.endTime
            !line.words.isNullOrEmpty() -> line.words.last().endTime
            else -> lines.getOrNull(index + 1)?.startTime ?: Long.MAX_VALUE
        }
    }
}
