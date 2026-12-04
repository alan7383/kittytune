package com.alananasss.kittytune.ui.player.lyrics

import com.alananasss.kittytune.data.network.LrcLibResponse

internal data class LrcLibLyrics(
    val lines: List<LyricLine>,
    val plain: String?,
    val rawContent: String?,
)

internal fun List<LyricLine>.withoutWordTimings(): List<LyricLine> =
    if (none { it.words.isNotEmpty() }) this
    else map { if (it.words.isEmpty()) it else it.copy(words = emptyList()) }

internal fun LrcLibResponse.parseLyrics(durationMs: Long): LrcLibLyrics =
    if (instrumental) LrcLibLyrics(emptyList(), null, null)
    else parseLrcLibLyrics(syncedLyrics, lyricsFile, plainLyrics, durationMs)

/** LRCLIB has reliable line timings. Enhanced LRC and lyricsfile words are only used to recover text. */
internal fun parseLrcLibLyrics(
    syncedLyrics: String?,
    lyricsFile: String?,
    plainLyrics: String?,
    durationMs: Long,
): LrcLibLyrics {
    val timed = listOfNotNull(syncedLyrics, lyricsFile).asSequence().filter(String::isNotBlank)
        .map { raw -> raw to LyricsUtils.parseLyricsContent(raw, durationMs) }
        .firstOrNull { (_, lines) -> lines.isNotEmpty() }
    val plain = plainLyrics?.takeIf(String::isNotBlank)
        ?: lyricsFile?.let(LyricsUtils::plainLyricsFromFile)
        ?: syncedLyrics?.let(LyricsUtils::plainLyricsFromFile)
        ?: syncedLyrics?.takeIf {
            timed == null && it.isNotBlank() && !LyricsUtils.looksLikeTtml(it) && !LyricsUtils.looksLikeLyricsFile(it)
        }
    return LrcLibLyrics(timed?.second.orEmpty().withoutWordTimings(), plain, timed?.first ?: plain)
}
