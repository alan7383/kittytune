package com.alananasss.kittytune.ui.player.lyrics

data class LyricWord(
    val word: String,
    val startTime: Long,
    val endTime: Long,
    val isBackground: Boolean = false,
    val backgroundPhrase: Int? = null,
) {
    val text: String get() = word
}

enum class LyricSinger {
    DEFAULT,
    SINGER_1,
    SINGER_2,
    BOTH
}

data class LyricLine(
    val text: String,
    val startTime: Long,
    val endTime: Long,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
    val romanization: String? = null,
    val singer: LyricSinger = LyricSinger.DEFAULT,
    val isBackground: Boolean = false,
    val isInstrumental: Boolean = false,
    val durationMs: Long = 0L,
    val agent: String? = null
)

internal fun LyricLine.resolvedRawSinger(): LyricSinger =
    singer.takeIf { it != LyricSinger.DEFAULT } ?: when (agent?.trim()?.lowercase()) {
        "v2", "singer2", "2" -> LyricSinger.SINGER_2
        "v1", "singer1", "1" -> LyricSinger.SINGER_1
        "both", "group", "all", "v1000", "v2000", "3", "v3" -> LyricSinger.BOTH
        else -> LyricSinger.DEFAULT
    }

internal fun LyricLine.isLeadVocal(): Boolean =
    !isInstrumental && !isBackground && text.isNotBlank() &&
        (words.isEmpty() || words.any { !it.isBackground && it.text.isNotBlank() })

/** Require separately attributed lead lines on each side before changing the song's alignment. */
internal fun hasDuetSecondSinger(lines: List<LyricLine>): Boolean {
    var hasFirst = false
    var hasSecond = false
    for (line in lines) {
        if (!line.isLeadVocal()) continue
        when (line.resolvedRawSinger()) {
            LyricSinger.SINGER_1 -> hasFirst = true
            LyricSinger.SINGER_2 -> hasSecond = true
            else -> Unit
        }
        if (hasFirst && hasSecond) return true
    }
    return false
}

internal fun LyricLine.effectiveDuetSinger(hasDuetLayout: Boolean): LyricSinger =
    if (hasDuetLayout) resolvedRawSinger() else LyricSinger.DEFAULT
