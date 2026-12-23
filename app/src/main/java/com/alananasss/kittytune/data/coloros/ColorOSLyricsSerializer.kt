package com.alananasss.kittytune.data.coloros

import com.alananasss.kittytune.data.LyricsSync
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import com.alananasss.kittytune.ui.player.lyrics.effectiveDuetSinger
import com.alananasss.kittytune.ui.player.lyrics.formatLyricWordContents
import com.alananasss.kittytune.ui.player.lyrics.hasDuetSecondSinger
import com.alananasss.kittytune.ui.player.lyrics.isCjkCodePoint
import com.alananasss.kittytune.ui.player.lyrics.normalizeLyricCommas
import com.alananasss.kittytune.ui.player.lyrics.shouldAppendWordSpace
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure, deterministic serializer producing ColorOS Live Lyrics Bridge `lyricInfo` JSON payloads.
 *
 * Supports:
 * - Line-timed LRC (`lyric`)
 * - Real word-timed Enhanced LRC (`rawLyric`, omitted when line-timed only)
 * - Real translations (`translationLyric`, never romanization or duplicated source text)
 * - Compact single-line TTML (`ttml`) for duet sides (`v1`/`v2`/`v1000`) and `x-bg` backing vocals
 * - Single-point and two-point [LyricsSync] offset baking into every timestamp
 * - Stable 4-part `trackKey` (`id|title|artist|durationSec`) and monotonic `sessionGeneration`
 * - Strict UTF-8 Binder byte budget degradation ladder (`ttml` -> `translationLyric` -> `rawLyric` -> fail-open)
 */
object ColorOSLyricsSerializer {

    private val compactGson = GsonBuilder()
        .disableHtmlEscaping()
        .create()

    data class TrackIdentityInput(
        val songId: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
    )

    data class ColorOSLyricPayload(
        val json: String,
        val trackKey: String,
        val songId: String,
        val sessionGeneration: Long,
        val hasWordTiming: Boolean,
        val hasTranslations: Boolean,
        val hasTtml: Boolean,
        val utf8Bytes: Int,
    )

    private data class ExportWord(
        val content: String,
        val startMs: Long,
        val endMs: Long,
    )

    private data class ExportBackgroundPhrase(
        val words: List<ExportWord>,
    )

    private data class PreparedLine(
        val text: String,
        val startMs: Long,
        val endMs: Long,
        val mainWords: List<ExportWord>,
        val hasRealLineWordTiming: Boolean,
        val translation: String?,
        val singer: LyricSinger,
        val backgroundPhrases: MutableList<ExportBackgroundPhrase> = mutableListOf(),
    )

    fun identityFromTrack(
        track: Track,
        durationMsOverride: Long? = null,
        fallbackArtist: String = "",
    ): TrackIdentityInput {
        val artist = track.displayArtist
            .ifBlank { track.user?.username.orEmpty() }
            .ifBlank { fallbackArtist }
            .trim()
        val album = (
            track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
                ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() }
            ).orEmpty().trim()
        val duration = durationMsOverride?.takeIf { it > 0L } ?: track.actualDurationMs.coerceAtLeast(0L)
        return TrackIdentityInput(
            songId = track.id.toString(),
            title = track.title?.trim().orEmpty(),
            artist = artist,
            album = album,
            durationMs = duration,
        )
    }

    /**
     * Builds the 4-part `id|title|artist|durationSeconds` key expected by Bridge's
     * `LyricInfoTrackMatcher.normalizePayloadTrackHintKey`.
     */
    fun buildTrackKey(identity: TrackIdentityInput): String {
        val safeId = sanitizeTrackKeySegment(identity.songId)
        val safeTitle = sanitizeTrackKeySegment(identity.title)
        val safeArtist = sanitizeTrackKeySegment(identity.artist)
        val durationSec = (identity.durationMs.coerceAtLeast(0L) / 1000L)
        return "$safeId|$safeTitle|$safeArtist|$durationSec"
    }

    fun encode(
        track: Track,
        lines: List<LyricLine>,
        sync: LyricsSync = LyricsSync.NONE,
        sessionGeneration: Long,
        durationMsOverride: Long? = null,
        maxUtf8Bytes: Int = ColorOSLyricsContract.MAX_PAYLOAD_UTF8_BYTES,
        maxTtmlChars: Int = ColorOSLyricsContract.MAX_TTML_CHARS,
    ): ColorOSLyricPayload? = encode(
        identity = identityFromTrack(track, durationMsOverride),
        lines = lines,
        sync = sync,
        sessionGeneration = sessionGeneration,
        maxUtf8Bytes = maxUtf8Bytes,
        maxTtmlChars = maxTtmlChars,
    )

    fun encode(
        identity: TrackIdentityInput,
        lines: List<LyricLine>,
        sync: LyricsSync = LyricsSync.NONE,
        sessionGeneration: Long,
        maxUtf8Bytes: Int = ColorOSLyricsContract.MAX_PAYLOAD_UTF8_BYTES,
        maxTtmlChars: Int = ColorOSLyricsContract.MAX_TTML_CHARS,
    ): ColorOSLyricPayload? {
        if (identity.title.isBlank() || lines.isEmpty()) return null

        val nonInstrumental = lines.filterNot { it.isInstrumental }
        if (nonInstrumental.isEmpty()) return null

        val hasDuetLayout = hasDuetSecondSinger(nonInstrumental)
        val prepared = prepareLines(nonInstrumental, sync, hasDuetLayout, identity.durationMs)
        if (prepared.isEmpty()) return null

        val trackHasWordTiming = prepared.any { it.hasRealLineWordTiming }
        val trackHasBackgroundVocals = prepared.any { it.backgroundPhrases.isNotEmpty() }

        val plainLrc = buildPlainLrc(prepared)
        if (plainLrc.isEmpty()) return null

        val rawLrc = if (trackHasWordTiming) buildEnhancedLrc(prepared) else ""
        val translationLrc = buildTranslationLrc(prepared)
        val ttml = if (hasDuetLayout || trackHasBackgroundVocals) {
            buildCompactTtml(prepared, hasDuetLayout, trackHasWordTiming)
                .takeIf { it.isNotEmpty() && it.length <= maxTtmlChars }
                .orEmpty()
        } else {
            ""
        }

        val trackKey = buildTrackKey(identity)
        val safeGeneration = sessionGeneration.coerceAtLeast(1L)

        // Progressive Binder-budget degradation:
        // 1. Full payload (lyric + rawLyric + translationLyric + ttml)
        // 2. Drop ttml
        // 3. Drop translationLyric
        // 4. Drop rawLyric
        // 5. Fail-open (return null)
        val candidates = listOf(
            CandidateLanes(raw = rawLrc, translation = translationLrc, ttml = ttml),
            CandidateLanes(raw = rawLrc, translation = translationLrc, ttml = ""),
            CandidateLanes(raw = rawLrc, translation = "", ttml = ""),
            CandidateLanes(raw = "", translation = "", ttml = ""),
        ).distinct()

        for (candidate in candidates) {
            val json = buildJsonString(
                identity = identity,
                trackKey = trackKey,
                sessionGeneration = safeGeneration,
                lyric = plainLrc,
                rawLyric = candidate.raw,
                translationLyric = candidate.translation,
                ttml = candidate.ttml,
            )
            val bytes = json.toByteArray(StandardCharsets.UTF_8).size
            if (bytes <= maxUtf8Bytes) {
                return ColorOSLyricPayload(
                    json = json,
                    trackKey = trackKey,
                    songId = identity.songId,
                    sessionGeneration = safeGeneration,
                    hasWordTiming = candidate.raw.isNotEmpty(),
                    hasTranslations = candidate.translation.isNotEmpty(),
                    hasTtml = candidate.ttml.isNotEmpty(),
                    utf8Bytes = bytes,
                )
            }
        }
        return null
    }

    private data class CandidateLanes(
        val raw: String,
        val translation: String,
        val ttml: String,
    )

    private fun prepareLines(
        lines: List<LyricLine>,
        sync: LyricsSync,
        hasDuetLayout: Boolean,
        trackDurationMs: Long,
    ): List<PreparedLine> {
        val result = ArrayList<PreparedLine>(lines.size)
        var lastLineStartMs = 0L

        for (index in lines.indices) {
            val line = lines[index]
            val bakedStartRaw = bakeTime(line.startTime, sync)
            val nextRawStart = lines.getOrNull(index + 1)?.let { bakeTime(it.startTime, sync) }

            val mainSourceWords = line.words.filter { !it.isBackground && it.word.isNotEmpty() }
            val bgSourceWords = line.words.filter { it.isBackground && it.word.isNotEmpty() }

            // Standalone background line: attach to preceding lead line when present so it renders as x-bg.
            if (line.isBackground && mainSourceWords.isEmpty()) {
                val previous = result.lastOrNull()
                if (previous != null) {
                    val bgEndRaw = resolveBakedEnd(line, sync, bakedStartRaw, nextRawStart, trackDurationMs)
                    val phraseWords = if (bgSourceWords.isNotEmpty()) {
                        buildExportWords(
                            lineText = bgSourceWords.joinToString("") { it.word },
                            words = bgSourceWords,
                            sync = sync,
                            minStartMs = bakedStartRaw,
                            fallbackEndMs = bgEndRaw,
                        )
                    } else {
                        val cleanBg = cleanSingleLineText(line.text)
                        if (cleanBg.isNotEmpty()) {
                            listOf(ExportWord(cleanBg, bakedStartRaw, maxOf(bgEndRaw, bakedStartRaw + 1L)))
                        } else {
                            emptyList()
                        }
                    }
                    if (phraseWords.isNotEmpty()) {
                        previous.backgroundPhrases.add(ExportBackgroundPhrase(phraseWords))
                    }
                    continue
                }
            }

            val cleanMainText = cleanSingleLineText(line.text).ifEmpty {
                if (mainSourceWords.isNotEmpty()) {
                    cleanSingleLineText(formatExportWordContents("", mainSourceWords).joinToString(""))
                } else {
                    ""
                }
            }
            if (cleanMainText.isEmpty()) continue

            val startMs = maxOf(bakedStartRaw, lastLineStartMs)
            lastLineStartMs = startMs

            val bakedEnd = resolveBakedEnd(line, sync, startMs, nextRawStart, trackDurationMs)
            val endMs = maxOf(bakedEnd, startMs + 1L)

            val exportMainWords = if (mainSourceWords.isNotEmpty()) {
                buildExportWords(
                    lineText = cleanMainText,
                    words = mainSourceWords,
                    sync = sync,
                    minStartMs = startMs,
                    fallbackEndMs = endMs,
                )
            } else {
                emptyList()
            }

            val hasRealLineWordTiming = hasProgressiveWordTiming(exportMainWords)

            val effectiveEndMs = maxOf(
                endMs,
                exportMainWords.lastOrNull()?.endMs ?: endMs,
            )

            val cleanTranslation = line.translation
                ?.let { cleanSingleLineText(it) }
                ?.takeIf { it.isNotEmpty() && !LyricsUtils.isDuplicateTranslation(cleanMainText, it) }

            val singer = line.effectiveDuetSinger(hasDuetLayout)
            val bgPhrases = buildBackgroundPhrases(bgSourceWords, sync, startMs, effectiveEndMs)

            result.add(
                PreparedLine(
                    text = cleanMainText,
                    startMs = startMs,
                    endMs = effectiveEndMs,
                    mainWords = exportMainWords,
                    hasRealLineWordTiming = hasRealLineWordTiming,
                    translation = cleanTranslation,
                    singer = singer,
                    backgroundPhrases = bgPhrases,
                )
            )
        }

        // Tighten any unresolved end times against the next prepared line start.
        for (i in result.indices) {
            val current = result[i]
            val nextStart = result.getOrNull(i + 1)?.startMs
            if (nextStart != null && current.endMs <= current.startMs) {
                result[i] = current.copy(endMs = maxOf(nextStart, current.startMs + 200L))
            }
        }

        return result
    }

    private fun resolveBakedEnd(
        line: LyricLine,
        sync: LyricsSync,
        startMs: Long,
        nextStartMs: Long?,
        trackDurationMs: Long,
    ): Long {
        val candidateEnd = when {
            line.endTime > line.startTime -> bakeTime(line.endTime, sync)
            line.durationMs > 0L -> bakeTime(line.startTime + line.durationMs, sync)
            line.words.isNotEmpty() -> {
                val maxWordEnd = line.words.maxOf { maxOf(it.endTime, it.startTime) }
                if (maxWordEnd > line.startTime) bakeTime(maxWordEnd, sync) else 0L
            }
            else -> 0L
        }
        if (candidateEnd > startMs) return candidateEnd
        if (nextStartMs != null && nextStartMs > startMs) return nextStartMs
        if (trackDurationMs > startMs) return minOf(trackDurationMs, startMs + 5_000L)
        return startMs + 2_000L
    }

    private fun buildExportWords(
        lineText: String,
        words: List<LyricWord>,
        sync: LyricsSync,
        minStartMs: Long,
        fallbackEndMs: Long,
    ): List<ExportWord> {
        if (words.isEmpty()) return emptyList()
        val formattedContents = formatExportWordContents(lineText, words)
        val out = ArrayList<ExportWord>(words.size)
        var cursorMs = minStartMs

        for (i in words.indices) {
            val content = sanitizeWordContent(formattedContents.getOrElse(i) { words[i].word })
            if (content.isEmpty()) continue

            val w = words[i]
            val bakedStart = bakeTime(w.startTime, sync)
            val startMs = maxOf(bakedStart, cursorMs)

            val bakedEndRaw = if (w.endTime > w.startTime) {
                bakeTime(w.endTime, sync)
            } else {
                val nextBakedStart = words.getOrNull(i + 1)?.let { bakeTime(it.startTime, sync) }
                when {
                    nextBakedStart != null && nextBakedStart > startMs -> nextBakedStart
                    fallbackEndMs > startMs -> fallbackEndMs
                    else -> startMs + 100L
                }
            }
            val endMs = maxOf(bakedEndRaw, startMs)
            out.add(ExportWord(content = content, startMs = startMs, endMs = endMs))
            cursorMs = startMs
        }
        return out
    }

    private fun buildBackgroundPhrases(
        bgWords: List<LyricWord>,
        sync: LyricsSync,
        lineStartMs: Long,
        lineEndMs: Long,
    ): MutableList<ExportBackgroundPhrase> {
        if (bgWords.isEmpty()) return mutableListOf()
        val groups = mutableListOf<MutableList<LyricWord>>()
        var currentPhraseKey: Int? = null
        var currentGroup: MutableList<LyricWord>? = null

        for (word in bgWords) {
            val phraseKey = word.backgroundPhrase
            if (currentGroup == null || (phraseKey != null && phraseKey != currentPhraseKey)) {
                currentGroup = mutableListOf(word)
                groups.add(currentGroup)
                currentPhraseKey = phraseKey
            } else {
                currentGroup.add(word)
            }
        }

        val phrases = mutableListOf<ExportBackgroundPhrase>()
        for (group in groups) {
            val phraseWords = buildExportWords(
                lineText = "",
                words = group,
                sync = sync,
                minStartMs = lineStartMs.coerceAtLeast(0L),
                fallbackEndMs = lineEndMs,
            )
            if (phraseWords.isNotEmpty()) {
                phrases.add(ExportBackgroundPhrase(phraseWords))
            }
        }
        return phrases
    }

    private fun hasProgressiveWordTiming(words: List<ExportWord>): Boolean {
        if (words.size < 2) return false
        val firstStart = words.first().startMs
        val lastStart = words.last().startMs
        return lastStart > firstStart
    }

    private fun buildPlainLrc(lines: List<PreparedLine>): String = buildString {
        for (line in lines) {
            append('[')
            append(formatLrcTimestamp(line.startMs))
            append(']')
            append(line.text)
            append('\n')
        }
    }

    private fun buildEnhancedLrc(lines: List<PreparedLine>): String = buildString {
        for (line in lines) {
            append('[')
            append(formatLrcTimestamp(line.startMs))
            append(']')
            if (line.hasRealLineWordTiming && line.mainWords.isNotEmpty()) {
                var lastEnd = line.startMs
                for (word in line.mainWords) {
                    append('<')
                    append(formatLrcTimestamp(word.startMs))
                    append('>')
                    append(word.content)
                    lastEnd = maxOf(lastEnd, word.endMs, word.startMs)
                }
                append('<')
                append(formatLrcTimestamp(lastEnd))
                append('>')
            } else if (line.mainWords.size == 1 && line.mainWords[0].endMs > line.mainWords[0].startMs) {
                val w = line.mainWords[0]
                append('<')
                append(formatLrcTimestamp(w.startMs))
                append('>')
                append(w.content)
                append('<')
                append(formatLrcTimestamp(w.endMs))
                append('>')
            } else {
                append(line.text)
            }
            append('\n')
        }
    }

    private fun buildTranslationLrc(lines: List<PreparedLine>): String = buildString {
        for (line in lines) {
            val trans = line.translation ?: continue
            append('[')
            append(formatLrcTimestamp(line.startMs))
            append(']')
            append(trans)
            append('\n')
        }
    }

    /**
     * Builds a compact single-line TTML document compatible with `com.mocharealm.accompanist:lyrics-core`
     * and Bridge's `TtmlLyricOverlay`:
     * - No indentation or newlines between XML tags
     * - All timestamps already baked with [LyricsSync] (no `lyricOffset` attribute)
     * - Every `<p>` wraps its lead text in timed `<span>` element(s) (single span for line-timed)
     * - Every `<span ttm:role="x-bg">` wraps background text in inner timed `<span>` element(s)
     */
    private fun buildCompactTtml(
        lines: List<PreparedLine>,
        hasDuetLayout: Boolean,
        trackHasWordTiming: Boolean,
    ): String {
        val usesGroup = hasDuetLayout && lines.any { it.singer == LyricSinger.BOTH }
        return buildString {
            append("""<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">""")
            if (hasDuetLayout) {
                append("<head><metadata>")
                append("""<ttm:agent type="person" xml:id="v1"/>""")
                append("""<ttm:agent type="person" xml:id="v2"/>""")
                if (usesGroup) {
                    append("""<ttm:agent type="group" xml:id="v1000"/>""")
                }
                append("</metadata></head>")
            }
            append("<body><div>")
            for (line in lines) {
                val pEnd = maxOf(
                    line.endMs,
                    line.backgroundPhrases.flatMap { it.words }.maxOfOrNull { it.endMs } ?: line.endMs,
                    line.startMs + 1L,
                )
                append("""<p begin="""")
                append(formatLrcTimestamp(line.startMs))
                append("""" end="""")
                append(formatLrcTimestamp(pEnd))
                append('"')
                if (hasDuetLayout) {
                    val agentId = when (line.singer) {
                        LyricSinger.SINGER_2 -> "v2"
                        LyricSinger.BOTH -> "v1000"
                        LyricSinger.SINGER_1, LyricSinger.DEFAULT -> "v1"
                    }
                    append(""" ttm:agent="""")
                    append(agentId)
                    append('"')
                }
                append('>')

                if (trackHasWordTiming && line.hasRealLineWordTiming && line.mainWords.isNotEmpty()) {
                    for (word in line.mainWords) {
                        val wEnd = maxOf(word.endMs, word.startMs + 1L)
                        append("""<span begin="""")
                        append(formatLrcTimestamp(word.startMs))
                        append("""" end="""")
                        append(formatLrcTimestamp(wEnd))
                        append("""">""")
                        appendXmlEscaped(word.content)
                        append("</span>")
                    }
                } else {
                    append("""<span begin="""")
                    append(formatLrcTimestamp(line.startMs))
                    append("""" end="""")
                    append(formatLrcTimestamp(maxOf(line.endMs, line.startMs + 1L)))
                    append("""">""")
                    appendXmlEscaped(line.text)
                    append("</span>")
                }

                for (phrase in line.backgroundPhrases) {
                    if (phrase.words.isEmpty()) continue
                    append("""<span ttm:role="x-bg">""")
                    for (bgWord in phrase.words) {
                        val bgEnd = maxOf(bgWord.endMs, bgWord.startMs + 1L)
                        append("""<span begin="""")
                        append(formatLrcTimestamp(bgWord.startMs))
                        append("""" end="""")
                        append(formatLrcTimestamp(bgEnd))
                        append("""">""")
                        appendXmlEscaped(bgWord.content)
                        append("</span>")
                    }
                    append("</span>")
                }
                append("</p>")
            }
            append("</div></body></tt>")
        }
    }

    private fun buildJsonString(
        identity: TrackIdentityInput,
        trackKey: String,
        sessionGeneration: Long,
        lyric: String,
        rawLyric: String,
        translationLyric: String,
        ttml: String,
    ): String {
        val obj = JsonObject()
        obj.addProperty("songName", identity.title)
        obj.addProperty("artist", identity.artist)
        if (identity.album.isNotEmpty()) {
            obj.addProperty("album", identity.album)
        }
        if (identity.songId.isNotEmpty()) {
            obj.addProperty("songId", identity.songId)
        }
        obj.addProperty("lyricType", 0)
        obj.addProperty("lyric", lyric)
        if (rawLyric.isNotEmpty()) {
            obj.addProperty("rawLyric", rawLyric)
        }
        if (translationLyric.isNotEmpty()) {
            obj.addProperty("translationLyric", translationLyric)
        }
        if (ttml.isNotEmpty()) {
            obj.addProperty("ttml", ttml)
        }
        obj.addProperty("provider", ColorOSLyricsContract.PROVIDER_ID)
        obj.addProperty("source", ColorOSLyricsContract.SOURCE_ID)
        obj.addProperty("trackKey", trackKey)
        obj.addProperty("sessionGeneration", sessionGeneration)
        obj.addProperty("noLyric", false)
        return compactGson.toJson(obj)
    }

    private fun formatExportWordContents(lineText: String, words: List<LyricWord>): List<String> {
        if (lineText.isNotBlank()) {
            val aligned = formatLyricWordContents(lineText, words)
            val joined = aligned.joinToString("")
            val normLine = lineText.filterNot { it.isWhitespace() || it == ',' }
            val normAligned = joined.filterNot { it.isWhitespace() || it == ',' }
            if (normLine.isNotEmpty() && normLine.equals(normAligned, ignoreCase = true)) {
                return aligned
            }
        }

        val decoded = words.map { LyricsUtils.decodeHtmlEntities(it.word) }
        val hasExplicitSpaces = decoded.any {
            it.firstOrNull()?.isWhitespace() == true || it.lastOrNull()?.isWhitespace() == true
        }
        if (hasExplicitSpaces) return decoded

        return decoded.mapIndexed { index, word ->
            val next = decoded.getOrNull(index + 1).orEmpty()
            if (shouldAppendExportSpace(word, next)) "$word " else word
        }
    }

    private fun shouldAppendExportSpace(current: String, next: String): Boolean {
        if (!shouldAppendWordSpace(current, next)) return false
        val lastCodePoint = Character.codePointBefore(current, current.length)
        val firstCodePoint = Character.codePointAt(next, 0)
        return !lastCodePoint.isCjkCodePoint() && !firstCodePoint.isCjkCodePoint()
    }

    private fun bakeTime(rawTimeMs: Long, sync: LyricsSync): Long =
        sync.audioPositionFor(rawTimeMs).coerceAtLeast(0L)

    private fun cleanSingleLineText(raw: String): String {
        if (raw.isEmpty()) return ""
        return LyricsUtils.decodeHtmlEntities(raw)
            .normalizeLyricCommas()
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()
    }

    private fun sanitizeWordContent(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw.replace('\r', ' ').replace('\n', ' ')
    }

    private fun sanitizeTrackKeySegment(raw: String): String =
        raw.replace('|', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\t', ' ')
            .trim()

    internal fun formatLrcTimestamp(millis: Long): String {
        val safe = millis.coerceAtLeast(0L)
        val minutes = safe / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val ms = safe % 1_000L
        return String.format(Locale.ROOT, "%02d:%02d.%03d", minutes, seconds, ms)
    }

    private fun StringBuilder.appendXmlEscaped(value: String) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
