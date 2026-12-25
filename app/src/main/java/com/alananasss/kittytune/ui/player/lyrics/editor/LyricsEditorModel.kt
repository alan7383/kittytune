package com.alananasss.kittytune.ui.player.lyrics.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import com.alananasss.kittytune.ui.player.lyrics.LyricWord

/** How the lyrics are timed: a tap per line, or a tap per word. */
enum class SyncMode { LINE, WORD }

/** Where the editor is: the words, their timing, who sings what. */
enum class EditorStage { TEXT, SYNC, DUET }

data class EditorWord(val text: String, val start: Long? = null, val end: Long? = null)

/**
 * One line as the editor holds it. A backing vocal is a line of its own, tapped like any other (tester's list, 29:
 * "backs are separate lines and you tap them too").
 */
data class EditorLine(
    val text: String,
    val isBackground: Boolean = false,
    val singer: LyricSinger = LyricSinger.DEFAULT,
    val start: Long? = null,
    val end: Long? = null,
    val words: List<EditorWord> = splitWords(text),
) {
    val isTimed: Boolean get() = start != null
}

internal fun splitWords(text: String): List<EditorWord> =
    text.split(Regex("""\s+""")).filter { it.isNotBlank() }.map { EditorWord(it) }

/** The text side: what is pasted or fetched, cleaned into lines. */
object LyricsEditorText {

    private val sectionHeader = Regex("""^\s*[\[\(\{]\s*(?:verse|chorus|pre-?chorus|post-?chorus|bridge|hook|intro|outro|refrain|interlude|break|drop|instrumental|couplet|refrain|pont|куплет|припев|бридж|вступление|концовка|проигрыш|strophe|refrán|estribillo|verso|coro|ponte|nakarat|bölüm|điệp khúc|lời)\b[^\]\)\}]*[\]\)\}]\s*$""", RegexOption.IGNORE_CASE)
    private val anyBracketOnly = Regex("""^\s*\[[^\]]*\]\s*$""")
    private val geniusJunk = Regex("""^\s*(?:\d+\s*)?(?:embed|you might also like|see .* live|get tickets as low as.*|\d+\s*contributors?.*|translations?.*)\s*$""", RegexOption.IGNORE_CASE)

    /**
     * Genius and the like, cleaned (tester's list, 29): section labels such as [Verse 1], [Chorus: Artist] or
     * [Куплет] go, as do Genius's "Embed" and "You might also like"; at most one blank line is kept between parts.
     */
    fun clean(raw: String): String {
        val out = mutableListOf<String>()
        for (line in raw.replace("\r\n", "\n").lines()) {
            val t = line.trim()
            if (sectionHeader.matches(t) || anyBracketOnly.matches(t) || geniusJunk.matches(t)) continue
            if (t.isEmpty() && (out.isEmpty() || out.last().isEmpty())) continue
            out += t
        }
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.lastIndex)
        return out.joinToString("\n")
    }

    private val trailingBacking = Regex("""^(.*\S)\s*\(([^()]+)\)\s*$""")

    /**
     * Lines to time. A line all in parentheses is a backing vocal; "words (echo)" becomes the line and, after it,
     * its backing vocal as a line of its own.
     */
    fun toLines(text: String): List<EditorLine> = buildList {
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.isEmpty()) continue
            if (t.startsWith("(") && t.endsWith(")") && t.count { it == '(' } == 1) {
                add(EditorLine(t.removePrefix("(").removeSuffix(")").trim(), isBackground = true))
                continue
            }
            val m = trailingBacking.matchEntire(t)
            if (m != null) {
                add(EditorLine(m.groupValues[1].trim()))
                add(EditorLine(m.groupValues[2].trim(), isBackground = true))
            } else {
                add(EditorLine(t))
            }
        }
    }

    /** Lines already timed elsewhere, to correct or to give their singers (tester's list, 87). */
    fun fromLyrics(lines: List<LyricLine>): List<EditorLine> = lines.filter { !it.isInstrumental && it.text.isNotBlank() }.map { l ->
        EditorLine(
            text = l.text,
            isBackground = l.isBackground,
            singer = l.singer,
            start = l.startTime,
            end = l.endTime.takeIf { it > l.startTime },
            words = if (l.words.isNotEmpty()) l.words.map { EditorWord(it.text, it.startTime, it.endTime) } else splitWords(l.text),
        )
    }
}

/**
 * The editor's state, kept by the player so that leaving for the preview and coming back finds everything where it
 * was. Timing is a cursor moved by taps: Space or a click stamps the next line (or word) at the playhead, Enter
 * stamps the end of the last one, Backspace takes the last stamp back.
 */
class LyricsEditorState(
    val trackId: Long,
    initialText: String,
    initialLines: List<EditorLine> = emptyList(),
) {
    var stage by mutableStateOf(if (initialLines.any { it.isTimed }) EditorStage.SYNC else EditorStage.TEXT)
    var mode by mutableStateOf(if (initialLines.any { l -> l.words.any { it.start != null } }) SyncMode.WORD else SyncMode.LINE)
    var text by mutableStateOf(initialText)
    val lines = mutableStateListOf<EditorLine>().apply { addAll(initialLines) }

    /** The next line to stamp; equal to the line count once every line has its start. */
    var cursor by mutableIntStateOf(initialLines.indexOfFirst { !it.isTimed }.let { if (it < 0) initialLines.size else it })
        private set

    /** In word mode, the next word of the line at [cursor]. */
    var wordCursor by mutableIntStateOf(0)
        private set

    private val history = ArrayDeque<Triple<List<EditorLine>, Int, Int>>()

    val timedCount: Int get() = lines.count { it.isTimed }
    val isComplete: Boolean get() = lines.isNotEmpty() && lines.all { it.isTimed }

    private var appliedText: String? = initialText.takeIf { initialLines.isNotEmpty() }
    private var needsTimingAfterEdit = false

    /** Match repeated lines by occurrence, not just by their words. Never reuse an occurrence twice. */
    fun applyText() {
        if (text == appliedText) return
        val old = mutableMapOf<Pair<String, Boolean>, ArrayDeque<EditorLine>>()
        for (line in lines) {
            old.getOrPut(line.text to line.isBackground) { ArrayDeque() }.addLast(line)
        }
        var introducedLine = false
        val fresh = LyricsEditorText.toLines(LyricsEditorText.clean(text)).map { line ->
            old[line.text to line.isBackground]?.removeFirstOrNull() ?: line.also { introducedLine = true }
        }
        if (introducedLine && timedCount > 0) needsTimingAfterEdit = true
        appliedText = text
        lines.clear()
        lines.addAll(fresh)
        history.clear()
        cursor = lines.indexOfFirst { !it.isTimed }.let { if (it < 0) lines.size else it }
        wordCursor = 0
    }

    /** Reconcile visible edits before saving or publishing; do not silently export only the unchanged lines. */
    fun prepareOutput(requireComplete: Boolean): Boolean {
        if (stage == EditorStage.TEXT) applyText()
        val complete = isComplete && (mode != SyncMode.WORD || lines.none { line ->
            line.words.any { it.start != null } && line.words.any { it.start == null }
        })
        if (complete) {
            needsTimingAfterEdit = false
            return true
        }
        // Keep the existing partial-save workflow for drafts whose timed text was not edited.
        if (!requireComplete && !needsTimingAfterEdit && timedCount > 0) return true
        stage = if (lines.isEmpty()) EditorStage.TEXT else EditorStage.SYNC
        return false
    }

    private fun remember() {
        history.addLast(Triple(lines.toList(), cursor, wordCursor))
        while (history.size > 200) history.removeFirst()
    }

    /** Puts the cursor on [index] (a click on a line), to retime from there. */
    fun moveTo(index: Int) {
        cursor = index.coerceIn(0, lines.size)
        wordCursor = 0
    }

    /** Space, or a click on the tap button: the next line, or word, starts now. */
    fun tap(positionMs: Long) {
        if (lines.isEmpty()) return
        remember()
        if (cursor >= lines.size) {
            // Every line has its start: the tap ends the last one.
            closeAt(lines.lastIndex, positionMs)
            return
        }
        when (mode) {
            SyncMode.LINE -> {
                if (cursor > 0) closeIfOpen(cursor - 1, positionMs)
                val l = lines[cursor]
                lines[cursor] = l.copy(start = positionMs, end = null, words = l.words.map { EditorWord(it.text) })
                cursor++
            }
            SyncMode.WORD -> {
                val l = lines[cursor]
                if (l.words.isEmpty()) {
                    lines[cursor] = l.copy(start = positionMs)
                    cursor++
                    wordCursor = 0
                    return
                }
                val words = l.words.toMutableList()
                if (wordCursor == 0) {
                    if (cursor > 0) closeIfOpen(cursor - 1, positionMs)
                    for (i in words.indices) words[i] = EditorWord(words[i].text)
                } else {
                    val prev = words[wordCursor - 1]
                    if (prev.end == null) words[wordCursor - 1] = prev.copy(end = positionMs)
                }
                words[wordCursor] = words[wordCursor].copy(start = positionMs, end = null)
                lines[cursor] = l.copy(start = if (wordCursor == 0) positionMs else l.start, end = null, words = words)
                wordCursor++
                if (wordCursor >= words.size) {
                    cursor++
                    wordCursor = 0
                }
            }
        }
    }

    /** Enter: what was stamped last ends now (a pause before the next line). */
    fun stampEnd(positionMs: Long) {
        val index = when {
            mode == SyncMode.WORD && wordCursor > 0 -> cursor
            else -> cursor - 1
        }
        if (index !in lines.indices || lines[index].start == null) return
        remember()
        closeAt(index, positionMs)
        if (mode == SyncMode.WORD && wordCursor > 0) {
            cursor++
            wordCursor = 0
        }
    }

    private fun closeIfOpen(index: Int, positionMs: Long) {
        val l = lines[index]
        if (l.end == null && l.start != null) closeAt(index, positionMs)
    }

    private fun closeAt(index: Int, positionMs: Long) {
        val l = lines[index]
        val start = l.start ?: return
        val end = positionMs.coerceAtLeast(start)
        val words = l.words.toMutableList()
        val last = words.indexOfLast { it.start != null }
        if (last >= 0 && words[last].end == null) words[last] = words[last].copy(end = end)
        lines[index] = l.copy(end = end, words = words)
    }

    /** Backspace: the last stamp is taken back; returns where it was, to play from a little before it. */
    fun undo(): Long? {
        val (prevLines, prevCursor, prevWord) = history.removeLastOrNull() ?: return null
        val undone = lines.toList()
        lines.clear()
        lines.addAll(prevLines)
        cursor = prevCursor
        wordCursor = prevWord
        // The stamp that disappeared: the latest start among the lines that changed.
        return undone.zip(prevLines).filter { (now, before) -> now != before }
            .mapNotNull { (now, _) -> (now.words.mapNotNull { it.start } + listOfNotNull(now.start)).maxOrNull() }
            .maxOrNull()
    }

    fun setSinger(index: Int, singer: LyricSinger) {
        if (index in lines.indices) lines[index] = lines[index].copy(singer = singer)
    }

    fun setBackground(index: Int, background: Boolean) {
        if (index in lines.indices) lines[index] = lines[index].copy(isBackground = background)
    }

    /** The timed lines, as the player shows them. Ends not stamped run to the next line (or 4 s on). */
    fun build(durationMs: Long): List<LyricLine> = buildLines(lines, mode, durationMs)
}

internal fun buildLines(lines: List<EditorLine>, mode: SyncMode, durationMs: Long): List<LyricLine> {
    val timed = lines.filter { it.isTimed }.sortedBy { it.start }
    val nextLeadIndices = IntArray(timed.size)
    var nextLeadIndex = -1
    for (i in timed.indices.reversed()) {
        nextLeadIndices[i] = nextLeadIndex
        if (!timed[i].isBackground) nextLeadIndex = i
    }
    return timed.mapIndexed { i, l ->
        val start = l.start!!
        val nextLead = timed.getOrNull(nextLeadIndices[i])?.start
        val fallbackEnd = (nextLead ?: (start + 4_000L)).let { if (durationMs > 0) it.coerceAtMost(durationMs) else it }
        val end = (l.end ?: fallbackEnd).coerceAtLeast(start + 1)
        val words = if (mode == SyncMode.WORD && l.words.any { it.start != null }) {
            val ws = l.words.filter { it.start != null }
            ws.mapIndexed { j, w ->
                val wEnd = w.end ?: ws.getOrNull(j + 1)?.start ?: end
                LyricWord(w.text, w.start!!, wEnd.coerceAtLeast(w.start), isBackground = l.isBackground)
            }
        } else emptyList()
        LyricLine(
            text = l.text,
            startTime = start,
            endTime = end,
            words = words,
            singer = l.singer,
            isBackground = l.isBackground,
            agent = when (l.singer) {
                LyricSinger.SINGER_1 -> "v1"
                LyricSinger.SINGER_2 -> "v2"
                LyricSinger.BOTH -> "v1000"
                else -> null
            },
        )
    }
}

/** The finished lyrics as files: LRC for LRCLIB, the lyricsfile YAML (words, singers) for this app. */
object LyricsEditorExport {

    fun stamp(ms: Long): String {
        val total = ms.coerceAtLeast(0)
        val m = total / 60_000
        val s = (total % 60_000) / 1000
        val cs = (total % 1000) / 10
        return "%02d:%02d.%02d".format(m, s, cs)
    }

    /**
     * LRC, enhanced with word stamps when the words are timed. Backing vocals keep their parentheses, so readers
     * that do not know them still show them as backing.
     */
    fun toLrc(lines: List<LyricLine>): String = lines.joinToString("\n") { l ->
        val text = if (l.isBackground) "(${l.text})" else l.text
        if (l.words.isNotEmpty()) {
            "[${stamp(l.startTime)}] " + l.words.joinToString(" ") { "<${stamp(it.startTime)}> ${it.text}" } + " <${stamp(l.endTime)}>"
        } else "[${stamp(l.startTime)}]$text"
    } + "\n"

    fun toPlain(lines: List<LyricLine>): String = lines.joinToString("\n") { if (it.isBackground) "(${it.text})" else it.text }

    private fun yamlString(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** The lyricsfile format the app already reads back (LyricsUtils), with words and singers. */
    fun toYaml(lines: List<LyricLine>): String = buildString {
        append("version: \"1.0\"\nlines:\n")
        for (l in lines) {
            append("  - text: ").append(yamlString(l.text)).append('\n')
            if (l.isBackground) append("    background: true\n")
            append("    start_ms: ").append(l.startTime).append('\n')
            append("    end_ms: ").append(l.endTime).append('\n')
            when (l.singer) {
                LyricSinger.SINGER_1 -> append("    singer: \"v1\"\n")
                LyricSinger.SINGER_2 -> append("    singer: \"v2\"\n")
                LyricSinger.BOTH -> append("    singer: \"both\"\n")
                else -> Unit
            }
            if (l.words.isNotEmpty()) {
                append("    words:\n")
                for (w in l.words) {
                    append("      - text: ").append(yamlString(w.text)).append('\n')
                    append("        start_ms: ").append(w.startTime).append('\n')
                    append("        end_ms: ").append(w.endTime).append('\n')
                }
            }
        }
    }

    /** SRT subtitles as LRC, so a .srt file can be imported like the other formats (tester's list, 28). */
    fun srtToLrc(srt: String): String? {
        val block = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*\d{1,2}:\d{2}:\d{2}[,.]\d{1,3}\s*\n([\s\S]*?)(?:\n\s*\n|$)""")
        val out = block.findAll(srt.replace("\r\n", "\n")).map { m ->
            val (h, mi, s, ms) = m.destructured
            val t = h.toLong() * 3_600_000 + mi.toLong() * 60_000 + s.toLong() * 1000 + ms.padEnd(3, '0').toLong()
            "[${stamp(t)}]" + m.groupValues[5].lines().joinToString(" ") { it.trim() }.trim()
        }.toList()
        return out.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}
