package com.alananasss.kittytune.data.coloros

import com.alananasss.kittytune.data.LyricsSync
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.TrackPublisherMetadata
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import com.google.gson.JsonParser
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.parser.AutoParser
import com.mocharealm.accompanist.lyrics.core.parser.TTMLParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorOSLyricsSerializerTest {

    private val sampleIdentity = ColorOSLyricsSerializer.TrackIdentityInput(
        songId = "424242",
        title = "Midnight Rain",
        artist = "Luna Echo",
        album = "Nightfall",
        durationMs = 215_400L,
    )

    @Test
    fun lineTimedOnly_emitsLyricAndOmitsRawLyricAndTtml() {
        val lines = listOf(
            LyricLine(text = "", startTime = 0L, endTime = 8_000L, isInstrumental = true),
            LyricLine(text = "First line", startTime = 8_000L, endTime = 12_000L),
            LyricLine(text = "Second line", startTime = 12_500L, endTime = 16_000L),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 3L,
        )
        assertNotNull(payload)
        payload!!
        assertFalse(payload.hasWordTiming)
        assertFalse(payload.hasTranslations)
        assertFalse(payload.hasTtml)

        val json = JsonParser.parseString(payload.json).asJsonObject
        assertEquals("Midnight Rain", json.get("songName").asString)
        assertEquals("Luna Echo", json.get("artist").asString)
        assertEquals("Nightfall", json.get("album").asString)
        assertEquals("424242", json.get("songId").asString)
        assertEquals(0, json.get("lyricType").asInt)
        assertEquals(false, json.get("noLyric").asBoolean)
        assertEquals(3L, json.get("sessionGeneration").asLong)
        assertEquals(ColorOSLyricsContract.PROVIDER_ID, json.get("provider").asString)
        assertEquals(ColorOSLyricsContract.SOURCE_ID, json.get("source").asString)
        assertEquals("424242|Midnight Rain|Luna Echo|215", json.get("trackKey").asString)

        val lyric = json.get("lyric").asString
        assertEquals("[00:08.000]First line\n[00:12.500]Second line\n", lyric)
        assertFalse(json.has("rawLyric"))
        assertFalse(json.has("translationLyric"))
        assertFalse(json.has("ttml"))
    }

    @Test
    fun wordTimedEnglish_emitsEnhancedLrcAndRoundTripsThroughAutoParser() {
        val lines = listOf(
            LyricLine(
                text = "Hello world tonight",
                startTime = 10_000L,
                endTime = 12_400L,
                words = listOf(
                    LyricWord("Hello", 10_000L, 10_600L),
                    LyricWord("world", 10_700L, 11_400L),
                    LyricWord("tonight", 11_500L, 12_400L),
                ),
            ),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 1L,
        )!!
        assertTrue(payload.hasWordTiming)
        assertFalse(payload.hasTtml)

        val json = JsonParser.parseString(payload.json).asJsonObject
        val rawLyric = json.get("rawLyric").asString
        assertEquals(
            "[00:10.000]<00:10.000>Hello <00:10.700>world <00:11.500>tonight<00:12.400>\n",
            rawLyric,
        )

        val parsed = AutoParser().parse(rawLyric)
        assertEquals(1, parsed.lines.size)
        val karaokeLine = parsed.lines[0] as KaraokeLine.MainKaraokeLine
        assertEquals(3, karaokeLine.syllables.size)
        assertEquals("Hello world tonight", karaokeLine.syllables.joinToString("") { it.content })
    }

    @Test
    fun wordTimedCjk_doesNotInventSpacesBetweenCharacters() {
        val lines = listOf(
            LyricLine(
                text = "夜空中最亮的星",
                startTime = 5_000L,
                endTime = 8_000L,
                words = listOf(
                    LyricWord("夜", 5_000L, 5_400L),
                    LyricWord("空", 5_400L, 5_800L),
                    LyricWord("中", 5_800L, 6_200L),
                    LyricWord("最", 6_200L, 6_600L),
                    LyricWord("亮", 6_600L, 7_000L),
                    LyricWord("的", 7_000L, 7_500L),
                    LyricWord("星", 7_500L, 8_000L),
                ),
            ),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 1L,
        )!!
        val rawLyric = JsonParser.parseString(payload.json).asJsonObject.get("rawLyric").asString
        assertFalse("CJK word-timed export must not insert spaces", rawLyric.contains(" "))
        assertTrue(rawLyric.contains("<00:05.000>夜<00:05.400>空"))
    }

    @Test
    fun translations_excludesRomanizationAndDuplicatesAndAlignsTimestamps() {
        val lines = listOf(
            LyricLine(
                text = "こんにちは世界",
                startTime = 2_000L,
                endTime = 5_000L,
                translation = "Hello world",
                romanization = "Konnichiwa sekai",
            ),
            LyricLine(
                text = "Yeah yeah",
                startTime = 6_000L,
                endTime = 8_000L,
                translation = "yeah yeah!", // duplicate -> must be filtered out
            ),
            LyricLine(
                text = "さようなら",
                startTime = 9_000L,
                endTime = 11_000L,
                translation = null,
                romanization = "Sayounara", // romanization only -> must NEVER leak into translationLyric
            ),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 2L,
        )!!
        assertTrue(payload.hasTranslations)

        val json = JsonParser.parseString(payload.json).asJsonObject
        val trans = json.get("translationLyric").asString
        assertEquals("[00:02.000]Hello world\n", trans)
        assertFalse(trans.contains("Konnichiwa"))
        assertFalse(trans.contains("Sayounara"))
        assertFalse(trans.contains("yeah"))
    }

    @Test
    fun romanizationOnly_omitsTranslationLyricAndReportsNoTranslations() {
        val lines = listOf(
            LyricLine(
                text = "さようなら",
                startTime = 9_000L,
                endTime = 11_000L,
                translation = null,
                romanization = "Sayounara",
            ),
        )
        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 1L,
        )!!
        assertFalse(payload.hasTranslations)
        assertFalse(JsonParser.parseString(payload.json).asJsonObject.has("translationLyric"))
    }

    @Test
    fun duetAndBackgroundVocals_emitsCompactTtmlRoundTrippingAccompanistParser() {
        val lines = listOf(
            LyricLine(
                text = "Lead &amp; echo",
                startTime = 10_000L,
                endTime = 14_000L,
                singer = LyricSinger.SINGER_1,
                words = listOf(
                    LyricWord("Lead ", 10_000L, 10_700L, isBackground = false),
                    LyricWord("& ", 10_700L, 11_100L, isBackground = false),
                    LyricWord("echo", 11_100L, 12_200L, isBackground = false),
                    LyricWord("(ooh ", 12_300L, 13_000L, isBackground = true, backgroundPhrase = 0),
                    LyricWord("yeah)", 13_000L, 13_900L, isBackground = true, backgroundPhrase = 0),
                ),
            ),
            LyricLine(
                text = "Answer back",
                startTime = 15_000L,
                endTime = 18_000L,
                singer = LyricSinger.SINGER_2,
                words = listOf(
                    LyricWord("Answer ", 15_000L, 16_200L, isBackground = false),
                    LyricWord("back", 16_200L, 17_800L, isBackground = false),
                ),
            ),
            LyricLine(
                text = "Sing together",
                startTime = 19_000L,
                endTime = 22_000L,
                singer = LyricSinger.BOTH,
                words = listOf(
                    LyricWord("Sing ", 19_000L, 20_000L, isBackground = false),
                    LyricWord("together", 20_000L, 21_800L, isBackground = false),
                ),
            ),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 4L,
        )!!
        assertTrue(payload.hasTtml)
        val json = JsonParser.parseString(payload.json).asJsonObject
        val ttml = json.get("ttml").asString

        // Single-line TTML without indentation/newline whitespace or lyricOffset
        assertFalse(ttml.contains('\n'))
        assertFalse(ttml.contains('\r'))
        assertFalse(ttml.contains("lyricOffset"))
        assertTrue(ttml.contains("&amp;"))

        // Parse with the exact Accompanist TTMLParser used inside Bridge's LyricsCoreAdapter
        val parsed = TTMLParser().parse(ttml)
        assertEquals(3, parsed.lines.size)

        val first = parsed.lines[0] as KaraokeLine.MainKaraokeLine
        assertEquals(KaraokeAlignment.Start, first.alignment)
        assertEquals("Lead & echo", first.syllables.joinToString("") { it.content })
        val accompaniments = first.accompanimentLines.orEmpty()
        assertEquals(1, accompaniments.size)
        // Accompanist TTMLParser strips surrounding parentheses on ttm:role="x-bg" accompaniment lines.
        assertEquals(
            "ooh yeah",
            accompaniments[0].syllables.joinToString("") { it.content },
        )

        val second = parsed.lines[1] as KaraokeLine.MainKaraokeLine
        assertEquals(KaraokeAlignment.End, second.alignment)
        assertEquals("Answer back", second.syllables.joinToString("") { it.content })

        val third = parsed.lines[2] as KaraokeLine.MainKaraokeLine
        assertEquals(KaraokeAlignment.Start, third.alignment)
    }

    @Test
    fun lineTimedDuet_emitsSingleSpanPerLineSoAlignmentIsPreservedWithoutFakeKaraoke() {
        val lines = listOf(
            LyricLine(text = "Singer one line", startTime = 3_000L, endTime = 6_000L, singer = LyricSinger.SINGER_1),
            LyricLine(text = "Singer two line", startTime = 7_000L, endTime = 10_000L, singer = LyricSinger.SINGER_2),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 1L,
        )!!
        assertFalse(payload.hasWordTiming)
        assertTrue(payload.hasTtml)

        val json = JsonParser.parseString(payload.json).asJsonObject
        assertFalse(json.has("rawLyric"))
        val ttml = json.get("ttml").asString
        val parsed = TTMLParser().parse(ttml)
        assertEquals(2, parsed.lines.size)

        val line1 = parsed.lines[0] as KaraokeLine.MainKaraokeLine
        val line2 = parsed.lines[1] as KaraokeLine.MainKaraokeLine
        assertEquals(KaraokeAlignment.Start, line1.alignment)
        assertEquals(KaraokeAlignment.End, line2.alignment)
        assertEquals(1, line1.syllables.size)
        assertEquals(1, line2.syllables.size)
    }

    @Test
    fun backgroundVocalsOnlyWithoutDuet_emitsTtmlAndParsesAccompanimentLines() {
        val lines = listOf(
            LyricLine(
                text = "Hold on",
                startTime = 4_000L,
                endTime = 8_000L,
                words = listOf(
                    LyricWord("Hold ", 4_000L, 4_800L, isBackground = false),
                    LyricWord("on", 4_800L, 5_600L, isBackground = false),
                    LyricWord("stay", 5_800L, 6_600L, isBackground = true, backgroundPhrase = 0),
                    LyricWord("now", 6_600L, 7_600L, isBackground = true, backgroundPhrase = 0),
                ),
            ),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sessionGeneration = 1L,
        )!!
        assertTrue(payload.hasTtml)

        val ttml = JsonParser.parseString(payload.json).asJsonObject.get("ttml").asString
        val parsed = TTMLParser().parse(ttml)
        assertEquals(1, parsed.lines.size)
        val main = parsed.lines[0] as KaraokeLine.MainKaraokeLine
        val accompaniments = main.accompanimentLines.orEmpty()
        assertEquals(1, accompaniments.size)
        assertEquals("stay now", accompaniments[0].syllables.joinToString("") { it.content })
    }

    @Test
    fun singleAndTwoPointSync_bakesOffsetsIntoAllLanes() {
        // Two-point sync: offset=+1000ms at anchor 0ms, +3000ms at 20_000ms (slope = +0.1)
        val sync = LyricsSync(
            offsetMs = 1_000L,
            anchorMs = 0L,
            endAtMs = 20_000L,
            endOffsetMs = 3_000L,
        )
        val lines = listOf(
            LyricLine(
                text = "Start line",
                startTime = 12_000L,
                endTime = 14_200L,
                translation = "Ligne de départ",
                singer = LyricSinger.SINGER_1,
                words = listOf(
                    LyricWord("Start ", 12_000L, 13_100L),
                    LyricWord("line", 13_100L, 14_200L),
                ),
            ),
            LyricLine(
                text = "Reply",
                startTime = 23_000L,
                endTime = 25_200L,
                singer = LyricSinger.SINGER_2,
            ),
        )

        val payload = ColorOSLyricsSerializer.encode(
            identity = sampleIdentity,
            lines = lines,
            sync = sync,
            sessionGeneration = 5L,
        )!!
        // audioPositionFor(12_000) = (12_000 - 1_000) / 1.1 = 10_000ms
        // audioPositionFor(23_000) = (23_000 - 1_000) / 1.1 = 20_000ms
        val json = JsonParser.parseString(payload.json).asJsonObject
        assertTrue(json.get("lyric").asString.startsWith("[00:10.000]Start line\n[00:20.000]Reply\n"))
        assertTrue(json.get("rawLyric").asString.startsWith("[00:10.000]<00:10.000>Start <00:11.000>line<00:12.000>\n"))
        assertEquals("[00:10.000]Ligne de départ\n", json.get("translationLyric").asString)
        assertTrue(json.get("ttml").asString.contains("""begin="00:10.000""""))
        assertTrue(json.get("ttml").asString.contains("""begin="00:20.000""""))
    }

    @Test
    fun trackKey_sanitizesPipesAndFollowsFourPartFormat() {
        val identity = ColorOSLyricsSerializer.TrackIdentityInput(
            songId = "12|34",
            title = "Song | Remix",
            artist = "A | B",
            album = "",
            durationMs = 185_900L,
        )
        val key = ColorOSLyricsSerializer.buildTrackKey(identity)
        val parts = key.split("|")
        assertEquals(4, parts.size)
        assertEquals("12 34", parts[0])
        assertEquals("Song   Remix", parts[1])
        assertEquals("A   B", parts[2])
        assertEquals("185", parts[3])
    }

    @Test
    fun sizeDegradationLadder_dropsTtmlThenTranslationThenRawThenFailOpen() {
        val lines = (0 until 20).map { idx ->
            val start = (idx + 1) * 3_000L
            LyricLine(
                text = "Line number $idx with rich karaoke words",
                startTime = start,
                endTime = start + 2_500L,
                translation = "Traduction ligne $idx avec des mots",
                singer = if (idx % 2 == 0) LyricSinger.SINGER_1 else LyricSinger.SINGER_2,
                words = listOf(
                    LyricWord("Line ", start, start + 500L),
                    LyricWord("number ", start + 500L, start + 1_000L),
                    LyricWord("$idx ", start + 1_000L, start + 1_500L),
                    LyricWord("words", start + 1_500L, start + 2_500L),
                ),
            )
        }

        val full = ColorOSLyricsSerializer.encode(sampleIdentity, lines, sessionGeneration = 1L)!!
        assertTrue(full.hasTtml && full.hasTranslations && full.hasWordTiming)

        // Tight budget that drops ttml but keeps translation + rawLyric
        val noTtml = ColorOSLyricsSerializer.encode(
            sampleIdentity,
            lines,
            sessionGeneration = 1L,
            maxUtf8Bytes = full.utf8Bytes - 1,
        )!!
        assertFalse(noTtml.hasTtml)
        assertTrue(noTtml.hasTranslations)
        assertTrue(noTtml.hasWordTiming)

        // Tighter budget that drops translation too
        val noTrans = ColorOSLyricsSerializer.encode(
            sampleIdentity,
            lines,
            sessionGeneration = 1L,
            maxUtf8Bytes = noTtml.utf8Bytes - 1,
        )!!
        assertFalse(noTrans.hasTtml)
        assertFalse(noTrans.hasTranslations)
        assertTrue(noTrans.hasWordTiming)

        // Tighter budget that drops rawLyric too (plain LRC only)
        val plainOnly = ColorOSLyricsSerializer.encode(
            sampleIdentity,
            lines,
            sessionGeneration = 1L,
            maxUtf8Bytes = noTrans.utf8Bytes - 1,
        )!!
        assertFalse(plainOnly.hasTtml)
        assertFalse(plainOnly.hasTranslations)
        assertFalse(plainOnly.hasWordTiming)

        // Impossible budget -> fail-open null
        val failOpen = ColorOSLyricsSerializer.encode(
            sampleIdentity,
            lines,
            sessionGeneration = 1L,
            maxUtf8Bytes = 64,
        )
        assertNull(failOpen)
    }

    @Test
    fun bridgeState_incrementsSessionGenerationOnlyOnRealTrackChange() {
        val state = ColorOSLyricsBridgeState()
        val trackA = Track(
            id = 1001L,
            title = "Track A",
            durationMs = 180_000L,
            artworkUrl = null,
            user = User(id = 1L, username = "Artist A", avatarUrl = null),
            publisherMetadata = TrackPublisherMetadata(albumTitle = "Album A"),
        )
        val trackAHydrated = trackA.copy(durationMs = 182_000L, fullDuration = 182_000L)
        val trackB = Track(
            id = 2002L,
            title = "Track B",
            durationMs = 200_000L,
            artworkUrl = null,
            user = User(id = 2L, username = "Artist B", avatarUrl = null),
        )
        val linesA = listOf(LyricLine("Hello A", 1_000L, 3_000L))
        val linesATranslated = listOf(LyricLine("Hello A", 1_000L, 3_000L, translation = "Bonjour A"))

        assertTrue(state.onTrackUpdated(trackA))
        assertEquals(1L, state.current.sessionGeneration)
        assertNull(state.current.payload)

        // Lyrics arrive -> same sessionGeneration, revision bumps
        val revBeforeLyrics = state.current.revision
        assertTrue(state.onLyricsUpdated(trackA, linesA, LyricsSync.NONE))
        assertEquals(1L, state.current.sessionGeneration)
        assertTrue(state.current.revision > revBeforeLyrics)
        assertFalse(state.current.hasTranslations)

        // Duplicate identical update -> no revision bump
        assertFalse(state.onLyricsUpdated(trackA, linesA, LyricsSync.NONE))

        // Translations arrive -> same sessionGeneration, revision bumps, hasTranslations flips true
        assertTrue(state.onLyricsUpdated(trackA, linesATranslated, LyricsSync.NONE))
        assertEquals(1L, state.current.sessionGeneration)
        assertTrue(state.current.hasTranslations)

        // Metadata hydration on same track -> same sessionGeneration
        assertTrue(state.onTrackUpdated(trackAHydrated, durationMs = 182_000L))
        assertEquals(1L, state.current.sessionGeneration)

        // Offset change on same track -> same sessionGeneration, revision bumps
        assertTrue(state.onLyricsUpdated(trackAHydrated, linesATranslated, LyricsSync(offsetMs = 500L)))
        assertEquals(1L, state.current.sessionGeneration)

        // Real track change -> sessionGeneration increments and previous track's payload is immediately cleared
        assertTrue(state.onTrackUpdated(trackB))
        assertEquals(2L, state.current.sessionGeneration)
        assertNull(state.current.payload)
        assertFalse(state.current.hasTranslations)
    }
}
