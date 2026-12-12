package com.alananasss.kittytune.ui.player.lyrics

import com.alananasss.kittytune.data.lyrics.parsers.QRCParser
import com.alananasss.kittytune.data.lyrics.parsers.TTMLParser
import com.mpatric.mp3agic.Mp3File
import java.io.File
import java.util.regex.Pattern

fun isRtlText(text: String): Boolean {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE -> return false
        }
    }
    return false
}

fun String.toLyricsWrappingUnits(): List<String> {
    if (isEmpty()) return emptyList()

    val units = mutableListOf<String>()
    val currentWord = StringBuilder()
    val characterIterator = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT)
    characterIterator.setText(this)

    fun flushCurrentWord() {
        if (currentWord.isNotEmpty()) {
            units += currentWord.toString()
            currentWord.clear()
        }
    }

    var start = characterIterator.first()
    var end = characterIterator.next()
    while (end != java.text.BreakIterator.DONE) {
        val grapheme = substring(start, end)
        val codePoint = grapheme.codePointAt(0)
        when {
            grapheme.all(Char::isWhitespace) -> {
                currentWord.append(grapheme)
                flushCurrentWord()
            }
            codePoint.isCjkCodePoint() -> {
                flushCurrentWord()
                units += grapheme
            }
            else -> {
                currentWord.append(grapheme)
            }
        }
        start = end
        end = characterIterator.next()
    }
    flushCurrentWord()

    return units
}

internal fun Int.isCjkCodePoint(): Boolean =
    when (Character.UnicodeScript.of(this)) {
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HANGUL,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA -> true
        else -> false
    }

private val NoSpaceAfterChars: Set<Char> = setOf('(', '[', '{', '«', '‹', '“', '‘')

fun shouldAppendWordSpace(
    current: String,
    next: String,
): Boolean {
    if (current.isEmpty() || next.isEmpty()) return false
    val last = current.last()
    val first = next.first()
    if (last.isWhitespace() || first.isWhitespace()) return false
    if (!first.isLetterOrDigit()) return false
    return last !in NoSpaceAfterChars
}

/** Fix stray spaces and repeated commas without changing lyric words or other punctuation. */
fun String.normalizeLyricCommas(): String = LYRIC_COMMAS.replace(this, ",")

private val LYRIC_COMMAS = Regex("""(?<=\S)\h*,(?:\h*,)*|,(?:\h*,)+""")

fun formatLyricWordContents(lineText: String, words: List<LyricWord>): List<String> {
    val decoded = words.map { LyricsUtils.decodeHtmlEntities(it.word) }
    val line = LyricsUtils.decodeHtmlEntities(lineText).normalizeLyricCommas().trim()
    alignLyricWords(line, decoded)?.let { return it }

    val hasExplicitSpaces = decoded.any {
        it.firstOrNull()?.isWhitespace() == true || it.lastOrNull()?.isWhitespace() == true
    }
    val contents = if (hasExplicitSpaces) decoded else decoded.mapIndexed { index, word ->
        val next = decoded.getOrNull(index + 1).orEmpty()
        if (shouldAppendWordSpace(word, next)) "$word " else word
    }
    return normalizeLyricWordCommas(contents)
}

private fun Char.isLyricSeparator(): Boolean = isWhitespace() || this == ','

/** Keep the line's spelling and spacing when the timed segments describe the same text in order. */
private fun alignLyricWords(line: String, words: List<String>): List<String>? {
    val letters = line.indices.filterNot { line[it].isLyricSeparator() }
    if (letters.isEmpty()) return null
    val lineText = letters.joinToString("") { line[it].toString() }
    val timedText = words.joinToString("").filterNot { it.isLyricSeparator() }
    if (!lineText.equals(timedText, ignoreCase = true)) return null

    var textOffset = 0
    var letterOffset = 0
    return words.map { word ->
        val count = word.count { !it.isLyricSeparator() }
        if (count == 0) {
            ""
        } else {
            letterOffset += count
            val end = letters.getOrElse(letterOffset) { line.length }
            line.substring(textOffset, end).also { textOffset = end }
        }
    }
}

/** Retain one string per timing slot, even when a punctuation-only slot disappears. */
internal fun normalizeLyricWordCommas(contents: List<String>): List<String> {
    val joined = contents.joinToString("")
    val runs = LYRIC_COMMAS.findAll(joined).filter { it.value.length > 1 }.toList()
    if (runs.isEmpty()) return contents

    val removed = BooleanArray(joined.length)
    for (run in runs) {
        val firstComma = joined.indexOf(',', run.range.first)
        for (index in run.range) {
            removed[index] = index != firstComma
        }
    }
    var offset = 0
    return contents.map { content ->
        buildString {
            for (char in content) {
                if (!removed[offset]) append(char)
                offset++
            }
        }
    }
}

object LyricsUtils {

        private val NUMERIC_ENTITY_REGEX = Regex("&#(x|X)?([0-9a-fA-F]+);")
        private val TTML_ROOT_REGEX = Regex("""<(?:[A-Za-z_][\w.-]*:)?tt(?:\s|>)""", RegexOption.IGNORE_CASE)
        private const val MAX_TTML_DETECTION_CHARS = 4096

        fun decodeHtmlEntities(text: String): String {
            if (!text.contains('&')) return text
            var out = text
            if (out.contains("&apos;")) out = out.replace("&apos;", "'")
            if (out.contains("&quot;")) out = out.replace("&quot;", "\"")
            if (out.contains("&lt;")) out = out.replace("&lt;", "<")
            if (out.contains("&gt;")) out = out.replace("&gt;", ">")
            if (out.contains("&nbsp;")) out = out.replace("&nbsp;", " ")
            if (out.contains("&copy;")) out = out.replace("&copy;", "©")
            if (out.contains("&trade;")) out = out.replace("&trade;", "™")
            if (out.contains("&ndash;")) out = out.replace("&ndash;", "–")
            if (out.contains("&mdash;")) out = out.replace("&mdash;", "—")
            if (out.contains("&bull;")) out = out.replace("&bull;", "•")
            if (out.contains("&hellip;")) out = out.replace("&hellip;", "…")

            if (out.contains("&#")) {
                out = NUMERIC_ENTITY_REGEX.replace(out) { match ->
                    val isHex = match.groupValues[1].isNotEmpty()
                    val digits = match.groupValues[2]
                    val codePoint = digits.toIntOrNull(if (isHex) 16 else 10)
                    if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                        String(Character.toChars(codePoint))
                    } else {
                        match.value
                    }
                }
            }

            if (out.contains("&amp;")) {
                out = out.replace("&amp;", "&")
                if (out.contains("&#") || out.contains("&quot;") || out.contains("&apos;") || out.contains("&lt;") || out.contains("&gt;")) {
                    return decodeHtmlEntities(out)
                }
            }

            return out
        }

        fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int =
            lines.indexOfLast { positionMs >= it.startTime }

        private val LRC_PATTERN = Pattern.compile("\\[(\\d{2}):(\\d{2})\\.(\\d{2,3})\\](.*)")

        private val ENHANCED_WORD_PATTERN = Pattern.compile("<(\\d{2}):(\\d{2})\\.(\\d{2,3})>([^<]*)")

        /**
         * Determines whether [translation] is identical or near-identical to [original].
         * Filters out duplicate subtitles, identical machine translation echo lines,
         * and minor punctuation/whitespace variances (e.g. trailing periods or casing).
         */
        fun isDuplicateTranslation(original: String?, translation: String?): Boolean {
            if (original.isNullOrBlank() || translation.isNullOrBlank()) return false
            val o = original.trim()
            val t = translation.trim()
            if (o.equals(t, ignoreCase = true)) return true
            val normO = o.filter { it.isLetterOrDigit() }.lowercase()
            val normT = t.filter { it.isLetterOrDigit() }.lowercase()
            return normO.isNotEmpty() && normO == normT
        }

        fun insertInstrumentalBreaks(lines: List<LyricLine>): List<LyricLine> {
            if (lines.isEmpty()) return lines
            val result = mutableListOf<LyricLine>()
            if (lines.first().startTime > 5000L) {
                result.add(
                    LyricLine(
                        text = "",
                        startTime = 0L,
                        endTime = lines.first().startTime,
                        isInstrumental = true,
                        durationMs = lines.first().startTime
                    )
                )
            }
            for (i in lines.indices) {
                val current = lines[i]
                result.add(current)
                if (i < lines.size - 1) {
                    val next = lines[i + 1]
                    val gap = next.startTime - current.endTime
                    if (gap >= 4000L) {
                        result.add(
                            LyricLine(
                                text = "",
                                startTime = current.endTime,
                                endTime = next.startTime,
                                isInstrumental = true,
                                durationMs = gap
                            )
                        )
                    }
                }
            }
            return result
        }

        /** True when [content] is TTML (Apple Music, BetterLyrics, YouLyPlus…), not LRC or plain text. */
        fun looksLikeTtml(content: String): Boolean {
            val trimmed = content.removePrefix("\uFEFF").trimStart()
            if (trimmed.isEmpty()) return false
            if (trimmed.startsWith("<?xml")) return true
            return TTML_ROOT_REGEX.containsMatchIn(trimmed.take(MAX_TTML_DETECTION_CHARS))
        }

        fun parseLyricsContent(content: String, totalDurationMs: Long): List<LyricLine> {
            // TTML is XML: it must be parsed *before* any HTML-entity decoding. Running
            // decodeHtmlEntities() first turned valid entities inside the lyrics ("R&amp;B",
            // "&lt;3", numeric references) into bare & / <, which made the document invalid.
            // The parse then failed and callers fell back to showing the raw <tt> markup.
            val raw = content.removePrefix("\uFEFF").trim()
            val parsed = when {
                looksLikeTtml(raw) -> {
                    parseTtml(raw, totalDurationMs)
                }
                else -> {
                    val decodedContent = decodeHtmlEntities(content)
                    val trimmed = decodedContent.trim()
                    when {
                        // Some feeds HTML-escape the whole TTML document: decode once, retry as XML.
                        looksLikeTtml(trimmed) -> parseTtml(trimmed, totalDurationMs)
                        QRCParser.isQrc(trimmed) -> parseQrc(trimmed, totalDurationMs)
                        looksLikeLyricsFile(trimmed) -> parseLyricsFile(decodedContent, totalDurationMs)
                        else -> parseLrc(decodedContent, totalDurationMs)
                    }
                }
            }
            return insertInstrumentalBreaks(parsed)
        }

        fun parseTtml(ttml: String, totalDurationMs: Long): List<LyricLine> {
            val parsedLines = TTMLParser.parseTTML(ttml)
            if (parsedLines.isEmpty()) return emptyList()
            return parsedLines.map { line ->
                val words = line.words.filter { it.text.isNotEmpty() }.map { word ->
                    LyricWord(
                        word = decodeHtmlEntities(word.text),
                        startTime = (word.startTime * 1000.0).toLong(),
                        endTime = (word.endTime * 1000.0).toLong(),
                        isBackground = word.isBackground,
                        backgroundPhrase = word.backgroundPhrase,
                    )
                }
                LyricLine(
                    text = decodeHtmlEntities(line.text),
                    startTime = (line.startTime * 1000.0).toLong(),
                    endTime = (line.endTime * 1000.0).toLong(),
                    words = words,
                    translation = line.providerTranslationText?.let(::decodeHtmlEntities),
                    romanization = line.providerRomanizedText?.let(::decodeHtmlEntities),
                    singer = when (line.agent?.lowercase()) {
                        "v1", "singer1" -> LyricSinger.SINGER_1
                        "v2", "singer2" -> LyricSinger.SINGER_2
                        "both", "all", "v1000" -> LyricSinger.BOTH
                        else -> LyricSinger.DEFAULT
                    },
                    isBackground = line.isBackground,
                    agent = line.agent
                )
            }
        }

        fun parseQrc(qrc: String, totalDurationMs: Long): List<LyricLine> {
            val parsedLines = QRCParser.parseQrc(qrc)
            if (parsedLines.isEmpty()) return emptyList()
            return parsedLines.map { line ->
                val words = line.words.filter { it.text.isNotEmpty() }.map { word ->
                    LyricWord(
                        word = decodeHtmlEntities(word.text),
                        startTime = (word.startTime * 1000.0).toLong(),
                        endTime = (word.endTime * 1000.0).toLong(),
                    )
                }
                LyricLine(
                    text = decodeHtmlEntities(line.text),
                    startTime = (line.startTime * 1000.0).toLong(),
                    endTime = (line.endTime * 1000.0).toLong(),
                    words = words,
                    singer = when (line.agent?.lowercase()) {
                        "v1", "singer1" -> LyricSinger.SINGER_1
                        "v2", "singer2" -> LyricSinger.SINGER_2
                        "both", "all", "v1000" -> LyricSinger.BOTH
                        else -> LyricSinger.DEFAULT
                    }
                )
            }
        }

        private fun parseLyricsFile(yamlContent: String, totalDurationMs: Long): List<LyricLine> {
            val parsedLines = mutableListOf<LyricLine>()
            try {
                val rawLines = yamlContent.split("\n")
                    .map { it.trimEnd() }
                    .filter { it.isNotBlank() }
                    .filter { !it.trimStart().startsWith("#") }
                if (rawLines.isEmpty()) return emptyList()

                val listMarker = rawLines.indexOfFirst { it.trim() == "lines:" || it.trim() == "words:" }
                if (listMarker < 0) return emptyList()

                var i = listMarker + 1
                val firstItem = rawLines.getOrNull(i)?.takeIf { it.trimStart().startsWith("- ") } ?: return emptyList()
                val itemIndent = indentOf(firstItem)
                if (itemIndent < indentOf(rawLines[listMarker])) return emptyList()
                while (i < rawLines.size && indentOf(rawLines[i]) == itemIndent) {
                    val line = rawLines[i].trim()
                    if (!line.startsWith("- ")) break

                    val lineMap = HashMap<String, Any>()
                    var key = ""
                    var value: String? = null
                    val kv = parseKeyValue(line.substring(2).trim())
                    if (kv != null) { key = kv.first; value = kv.second }

                    var j = i + 1
                    var wordsIndent: Int? = null
                    val wordMaps = mutableListOf<Map<String, Any>>()
                    var wordMap = HashMap<String, Any>()

                    while (j < rawLines.size && indentOf(rawLines[j]) > itemIndent) {
                        val subLine = rawLines[j]
                        val subIndent = indentOf(subLine)
                        val subTrim = subLine.trim()

                        if (wordsIndent != null && subIndent >= wordsIndent && subTrim.startsWith("- ")) {
                            wordMap = HashMap()
                            val wordKv = parseKeyValue(subTrim.substring(2).trim())
                            if (wordKv != null) wordMap[wordKv.first] = if (wordKv.first == "text") yamlText(wordKv.second) else parseValue(wordKv.second)
                            wordMaps.add(wordMap)
                            j++
                            continue
                        }

                        val subKv = parseKeyValue(subTrim)
                        if (subKv != null) {
                            if (subKv.first == "words") {
                                wordsIndent = subIndent
                            } else if (wordsIndent != null && subIndent > wordsIndent) {
                                wordMap[subKv.first] = if (subKv.first == "text") yamlText(subKv.second) else parseValue(subKv.second)
                            } else {
                                wordsIndent = null
                                lineMap[subKv.first] = if (subKv.first == "text") yamlText(subKv.second) else parseValue(subKv.second)
                            }
                        }
                        j++
                    }

                    if (key.isNotEmpty()) lineMap[key] = if (key == "text") yamlText(value.orEmpty()) else parseValue(value.orEmpty())

                    val text = lineMap["text"] as? String
                    val start = (lineMap["start_ms"] as? Number)?.toLong()
                    if (text != null && start != null) {
                        val nextStart = rawLines.getOrNull(j)?.takeIf {
                            indentOf(it) == itemIndent && it.trimStart().startsWith("- ")
                        }?.let {
                            val nextFields = sequenceOf(it.trim().removePrefix("- ")) +
                                rawLines.asSequence().drop(j + 1).takeWhile { next -> indentOf(next) > itemIndent }.map(String::trim)
                            nextFields.mapNotNull(::parseKeyValue)
                                .firstOrNull { (field, _) -> field == "start_ms" }?.second?.let(::parseValue) as? Number
                        }?.toLong()
                        val end = ((lineMap["end_ms"] as? Number)?.toLong() ?: nextStart ?: totalDurationMs)
                            .coerceAtLeast(start)
                        val timings = wordMaps.mapNotNull { w ->
                            val wText = w["text"] as? String ?: return@mapNotNull null
                            val wStart = (w["start_ms"] as? Number)?.toLong() ?: return@mapNotNull null
                            LyricWord(decodeHtmlEntities(wText), wStart, (w["end_ms"] as? Number)?.toLong() ?: -1L)
                        }
                        val words = timings.mapIndexed { index, word ->
                            val wordEnd = word.endTime.takeIf { it >= 0L } ?: timings.getOrNull(index + 1)?.startTime ?: end
                            word.copy(endTime = wordEnd.coerceAtLeast(word.startTime))
                        }
                        val singer = when ((lineMap["singer"] as? String)?.lowercase()
                            ?: (lineMap["singer"] as? Number)?.toString()) {
                            "1", "singer1", "v1" -> LyricSinger.SINGER_1
                            "2", "singer2", "v2" -> LyricSinger.SINGER_2
                            "both", "3", "v3", "group" -> LyricSinger.BOTH
                            else -> LyricSinger.DEFAULT
                        }
                        // A backing vocal: written as a line of its own by the lyrics editor.
                        val background = lineMap["background"]?.toString().equals("true", ignoreCase = true)
                        parsedLines.add(
                            LyricLine(
                                decodeHtmlEntities(text), start, end,
                                if (background) words.map { it.copy(isBackground = true) } else words,
                                singer = singer,
                                isBackground = background,
                            )
                        )
                    }

                    i = j
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return parsedLines
        }

        private fun yamlText(raw: String): String {
            val value = raw.trim()
            return if (value.startsWith("'") && value.endsWith("'")) {
                value.removeSurrounding("'").replace("''", "'")
            } else value.removeSurrounding("\"")
        }

        internal fun looksLikeLyricsFile(content: String): Boolean {
            val header = content.removePrefix("\uFEFF").lineSequence().map(String::trim)
                .firstOrNull { it.isNotEmpty() && it != "---" && !it.startsWith("#") } ?: return false
            return header.startsWith("version:") || header == "lines:" || header == "words:"
        }

        internal fun plainLyricsFromFile(content: String): String? {
            if (!looksLikeLyricsFile(content)) return null
            val lines = content.lineSequence().map(String::trimEnd).toList()
            val i = lines.indexOfFirst { indentOf(it) == 0 && it.startsWith("plain:") }
            if (i < 0) return null
            val plain = lines[i].substringAfter(':').trim()
            return if (plain.startsWith("|") || plain.startsWith(">")) {
                lines.drop(i + 1).takeWhile { it.isBlank() || indentOf(it) > 0 }
                    .joinToString("\n") { it.trimStart() }.trim().takeIf(String::isNotBlank)
            } else yamlText(plain).takeIf(String::isNotBlank)
        }

        private fun indentOf(line: String): Int = line.length - line.trimStart().length

        private fun parseKeyValue(part: String): Pair<String, String>? {
            val idx = part.indexOf(":")
            if (idx <= 0) return null
            return part.substring(0, idx).trim() to part.substring(idx + 1).trim()
        }

        private fun parseValue(raw: String): Any {
            val value = raw.removeSurrounding("\"").trim()
            return value.toLongOrNull() ?: value.toDoubleOrNull() ?: value
        }

        fun parseLrc(lrcContent: String, totalDurationMs: Long): List<LyricLine> {
            val lines = lrcContent.split("\n")
            val parsedLines = mutableListOf<ParsedLineTemp>()

            for (line in lines) {
                val matcher = LRC_PATTERN.matcher(line.trim())
                if (matcher.matches()) {
                    val min = matcher.group(1)?.toLong() ?: 0
                    val sec = matcher.group(2)?.toLong() ?: 0
                    val msStr = matcher.group(3) ?: "00"
                    val ms = if (msStr.length == 2) msStr.toLong() * 10 else msStr.toLong()

                    val rawText = decodeHtmlEntities(matcher.group(4)?.trim() ?: "")
                    val startTime = (min * 60 * 1000) + (sec * 1000) + ms

                    var singer = LyricSinger.DEFAULT
                    var processedText = rawText
                    val lower = rawText.trim().lowercase()
                    when {
                        lower.startsWith("v1:") || lower.startsWith("[v1]") || lower.startsWith("(v1)") || lower.startsWith("[singer1]") -> {
                            singer = LyricSinger.SINGER_1
                            processedText = processedText.trim().replaceFirst(Regex("^(?i)(v1:|\\[v1\\]|\\(v1\\)|\\[singer1\\])\\s*"), "")
                        }
                        lower.startsWith("v2:") || lower.startsWith("[v2]") || lower.startsWith("(v2)") || lower.startsWith("[singer2]") -> {
                            singer = LyricSinger.SINGER_2
                            processedText = processedText.trim().replaceFirst(Regex("^(?i)(v2:|\\[v2\\]|\\(v2\\)|\\[singer2\\])\\s*"), "")
                        }
                        lower.startsWith("v3:") || lower.startsWith("[v3]") || lower.startsWith("(v3)") || lower.startsWith("[both]") || lower.startsWith("[all]") -> {
                            singer = LyricSinger.BOTH
                            processedText = processedText.trim().replaceFirst(Regex("^(?i)(v3:|\\[v3\\]|\\(v3\\)|\\[both\\]|\\[all\\])\\s*"), "")
                        }
                        lower.startsWith("[bg:") && lower.endsWith("]") -> {
                            singer = LyricSinger.SINGER_2
                            processedText = processedText.trim().removePrefix("[bg:").removeSuffix("]").trim()
                        }
                    }

                    val words = mutableListOf<LyricWord>()
                    var cleanText = processedText
                    if (processedText.contains("<")) {
                        val wordMatcher = ENHANCED_WORD_PATTERN.matcher(processedText)
                        val extractedWords = mutableListOf<LyricWord>()
                        while (wordMatcher.find()) {
                            val wMin = wordMatcher.group(1)?.toLong() ?: 0
                            val wSec = wordMatcher.group(2)?.toLong() ?: 0
                            val wMsStr = wordMatcher.group(3) ?: "00"
                            val wMs = if (wMsStr.length == 2) wMsStr.toLong() * 10 else wMsStr.toLong()
                            val wText = decodeHtmlEntities(wordMatcher.group(4) ?: "")

                            val wTime = (wMin * 60 * 1000) + (wSec * 1000) + wMs
                            extractedWords.add(LyricWord(wText, wTime, 0L))
                        }
                        if (extractedWords.isNotEmpty()) {
                            cleanText = extractedWords.joinToString("") { it.word }.trim()
                            for (idx in extractedWords.indices) {
                                val current = extractedWords[idx]
                                val nextTime = if (idx < extractedWords.size - 1) extractedWords[idx + 1].startTime else 0L
                                words.add(current.copy(endTime = nextTime))
                            }
                        }
                    }

                    cleanText = decodeHtmlEntities(cleanText)
                    if (cleanText.isNotEmpty()) {
                        parsedLines.add(ParsedLineTemp(cleanText, startTime, words, singer))
                    }
                }
            }

            if (parsedLines.isEmpty()) return emptyList()

            return parsedLines.mapIndexed { index, current ->
                val nextTime = if (index < parsedLines.size - 1) {
                    parsedLines[index + 1].startTime
                } else {
                    totalDurationMs
                }
                val updatedWords = current.words.map { word ->
                    if (word.endTime == 0L) word.copy(endTime = nextTime) else word
                }
                LyricLine(current.text, current.startTime, nextTime, updatedWords, singer = current.singer)
            }
        }

        private data class ParsedLineTemp(
            val text: String,
            val startTime: Long,
            val words: List<LyricWord> = emptyList(),
            val singer: LyricSinger = LyricSinger.DEFAULT
        )

        private val PLAIN_SECTION_TAG_LINE = Regex("""^\s*\[[^\]\r\n]{1,80}\]\s*$""")
        private val PLAIN_REPEAT_MARKER = Regex("""^\[\s*(?:x\s*\d+|\d+\s*x)\s*\]$""", RegexOption.IGNORE_CASE)
        private val EXCESS_BLANK_LINES = Regex("""\n{3,}""")

        /**
         * Removes bracketed section headers (e.g. `[Intro]`, `[Куплет]`, `[текст песни]`) from
         * plain/unsynced lyrics when [hideSectionTags] is enabled, preserving vocal repeat tags like `[x2]`.
         */
        fun formatPlainLyricsForDisplay(raw: String, hideSectionTags: Boolean): String {
            val decoded = decodeHtmlEntities(raw)
            if (!hideSectionTags || decoded.isBlank()) return decoded.trim('\n')
            return decoded.lines()
                .filterNot { line ->
                    val trimmed = line.trim()
                    PLAIN_SECTION_TAG_LINE.matches(trimmed) && !PLAIN_REPEAT_MARKER.matches(trimmed)
                }
                .joinToString("\n")
                .replace(EXCESS_BLANK_LINES, "\n\n")
                .trim('\n')
        }

        fun seekTargetFor(line: LyricLine, lyricsOffsetMs: Long, durationMs: Long): Long? {
            val target = line.startTime - lyricsOffsetMs
            if (durationMs > 0L && target >= durationMs) return null
            return target.coerceAtLeast(0L)
        }

    /**
     * Filters synced [lines] against an active [com.alananasss.kittytune.audio.TrackTrim],
     * dropping lines/words inside cut segments and tightening straddling boundaries so
     * playback jumps cleanly to the next kept lyric line.
     */
    fun filterLyricsForTrim(
        lines: List<LyricLine>,
        trim: com.alananasss.kittytune.audio.TrackTrim,
        fallbackDurationMs: Long = 0L,
    ): List<LyricLine> {
        if (lines.isEmpty()) return lines
        if (trim.segments.isEmpty() && trim.mode == com.alananasss.kittytune.audio.TrimMode.CUT) {
            return lines
        }
        val maxLineEnd = lines.maxOf { maxOf(it.endTime, it.startTime + it.durationMs.coerceAtLeast(0L)) }
        val maxTrimEnd = trim.segments.maxOfOrNull { it.endMs } ?: 0L
        val maxEndMs = maxOf(fallbackDurationMs, maxLineEnd, maxTrimEnd) + 60_000L
        val keptIntervals = trim.keptIntervals(maxEndMs)
        if (keptIntervals.isEmpty()) return emptyList()
        if (keptIntervals.size == 1 && keptIntervals[0].first == 0L && keptIntervals[0].second >= maxEndMs) {
            return lines
        }

        fun overlapMs(startMs: Long, endMs: Long, interval: Pair<Long, Long>): Long =
            (minOf(endMs, interval.second) - maxOf(startMs, interval.first)).coerceAtLeast(0L)

        fun totalOverlapMs(startMs: Long, endMs: Long): Long =
            keptIntervals.sumOf { overlapMs(startMs, endMs, it) }

        val filtered = ArrayList<LyricLine>(lines.size)
        for (i in lines.indices) {
            val line = lines[i]
            val lineStart = line.startTime
            val nextStart = lines.getOrNull(i + 1)?.startTime ?: maxEndMs
            val lineEnd = when {
                line.endTime > lineStart -> line.endTime
                line.durationMs > 0L -> lineStart + line.durationMs
                line.words.isNotEmpty() -> maxOf(line.words.last().endTime, line.words.last().startTime + 250L)
                else -> minOf(nextStart, lineStart + 5_000L).coerceAtLeast(lineStart + 1L)
            }
            val span = (lineEnd - lineStart).coerceAtLeast(1L)

            if (keptIntervals.any { (ks, ke) -> lineStart >= ks && lineEnd <= ke }) {
                filtered += line
                continue
            }

            if (line.words.isNotEmpty()) {
                val keptWords = mutableListOf<LyricWord>()
                var changed = false
                for (word in line.words) {
                    val wStart = word.startTime
                    val wEnd = maxOf(word.endTime, wStart + 1L)
                    val wSpan = (wEnd - wStart).coerceAtLeast(1L)
                    val total = totalOverlapMs(wStart, wEnd)
                    if (total <= 0L) {
                        changed = true
                        continue
                    }
                    val passesThreshold = wSpan <= 1L || total * 2 >= wSpan || total >= 200L
                    if (!passesThreshold) {
                        changed = true
                        continue
                    }
                    val best = keptIntervals.maxByOrNull { overlapMs(wStart, wEnd, it) } ?: continue
                    val clampedStart = maxOf(word.startTime, best.first)
                    val clampedEnd = if (word.endTime > word.startTime) {
                        minOf(word.endTime, best.second).coerceAtLeast(clampedStart)
                    } else {
                        word.endTime
                    }
                    if (clampedStart != word.startTime || clampedEnd != word.endTime) {
                        changed = true
                    }
                    keptWords += word.copy(startTime = clampedStart, endTime = clampedEnd)
                }
                if (keptWords.isEmpty()) continue
                if (!changed) {
                    filtered += line
                    continue
                }
                val lastIdx = keptWords.lastIndex
                keptWords[0] = keptWords.first().let { it.copy(word = it.text.trimStart()) }
                keptWords[lastIdx] = keptWords[lastIdx].let { it.copy(word = it.text.trimEnd()) }
                val newText = keptWords.joinToString("") { it.text }.trim()
                if (newText.isBlank()) continue
                val newStart = keptWords.first().startTime
                val newEnd = keptWords.maxOf { maxOf(it.endTime, it.startTime) }
                val newDuration = if (line.durationMs > 0L && newEnd >= newStart) newEnd - newStart else line.durationMs
                filtered += line.copy(
                    text = newText,
                    startTime = newStart,
                    endTime = newEnd,
                    words = keptWords,
                    durationMs = newDuration,
                )
            } else {
                val best = keptIntervals.maxByOrNull { overlapMs(lineStart, lineEnd, it) } ?: continue
                val bestOverlap = overlapMs(lineStart, lineEnd, best)
                if (bestOverlap <= 0L) continue
                val passesThreshold = span <= 1L || bestOverlap * 2 >= span || bestOverlap >= 450L
                if (!passesThreshold) continue
                val newStart = maxOf(lineStart, best.first)
                val newEnd = if (line.endTime > line.startTime) {
                    minOf(line.endTime, best.second).coerceAtLeast(newStart)
                } else {
                    line.endTime
                }
                val newDuration = if (line.durationMs > 0L && newEnd > newStart) newEnd - newStart else line.durationMs
                filtered += if (newStart == lineStart && newEnd == line.endTime) {
                    line
                } else {
                    line.copy(startTime = newStart, endTime = newEnd, durationMs = newDuration)
                }
            }
        }
        return filtered
    }

    fun extractLocalLyrics(filePath: String): String? {
            return try {
                val file = File(filePath)
                if (!file.exists()) return null

                val mp3file = Mp3File(filePath)
                if (mp3file.hasId3v2Tag()) {
                    val tag = mp3file.id3v2Tag
                    tag.lyrics
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

