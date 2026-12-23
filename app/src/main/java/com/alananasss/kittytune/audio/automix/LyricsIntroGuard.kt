package com.alananasss.kittytune.audio.automix

import com.alananasss.kittytune.data.LyricsSync
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Keeps Automix's Smart Intro Skip (#22) from ever jumping over sung lyrics.
 *
 * Acoustic energy detection alone cannot always distinguish a soft vocal opening or quiet verse
 * from an instrumental intro, and rounding *up* (`ceil`) onto an 8- or 16-beat phrase boundary
 * routinely pushes the entry point past the first one or two lines of singing.
 *
 * When synced lyrics are available, this guard clamps the intro skip strictly before the earliest
 * sung vocal timestamp (with [VOCAL_PREROLL_MS] of breathing room) and quantizes *down* (`floor`)
 * onto a clean musical bar/phrase boundary so playback never enters mid-lyric.
 */
object LyricsIntroGuard {

    /** Breathing room kept before the very first sung syllable so vocals never feel clipped. */
    const val VOCAL_PREROLL_MS = 1_500L

    /** Don't bother skipping tiny openings; start cleanly from 0:00 instead. */
    const val MIN_USEFUL_INTRO_SKIP_MS = 2_000L

    private val SECTION_TAG_REGEX = Regex(
        "^\\[[^\\]]+\\]$|^\\([^\\)]*(intro|verse|chorus|bridge|outro|hook|instrumental|интро|куплет|припев|бридж|аутро)[^\\)]*\\)$",
        RegexOption.IGNORE_CASE,
    )
    private val CREDIT_LINE_REGEX = Regex(
        "^(lyrics|written|composed|produced|music|words|arrang(ed|ement)|vocals|mixed|mastered)\\s*(by|:)|^(作词|作曲|编曲|词|曲|制作人)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val SYMBOL_ONLY_REGEX = Regex("^[\\s♪♫♬♩•·.…~—–\\-_*|/\\\\]+$")

    /**
     * Earliest audio-timeline timestamp (ms) where real singing begins, or null when no timed
     * vocal line exists.
     */
    fun firstVocalTimestampMs(
        lines: List<LyricLine>,
        sync: LyricsSync = LyricsSync.NONE,
    ): Long? {
        if (lines.isEmpty()) return null
        val firstSung = lines
            .asSequence()
            .filter { isVocalLine(it) }
            .minByOrNull { effectiveLineStartMs(it) }
            ?: return null

        val lyricMs = effectiveLineStartMs(firstSung)
        return sync.audioPositionFor(lyricMs).coerceAtLeast(0L)
    }

    /**
     * Computes a safe incoming start position (ms) for Smart Intro Skip:
     * - Never exceeds `firstVocalMs - VOCAL_PREROLL_MS` when synced lyrics exist.
     * - Quantizes *down* (`floor`) onto the beat grid rather than jumping forward (`ceil`).
     * - Returns `0L` whenever the safe intro is too short (< [MIN_USEFUL_INTRO_SKIP_MS]) to skip.
     */
    fun resolveSafeIntroStartMs(
        rawMixInMs: Long?,
        anchorMs: Long,
        periodMs: Double,
        phraseBeats: Int = 4,
        firstVocalMs: Long? = null,
        maxSkipMs: Long = 20_000L,
    ): Long {
        val vocalCeilingMs = firstVocalMs?.let { (it - VOCAL_PREROLL_MS).coerceAtLeast(0L) }
        if (vocalCeilingMs != null && vocalCeilingMs < MIN_USEFUL_INTRO_SKIP_MS) {
            return 0L
        }

        val detected = rawMixInMs?.takeIf { it > 0L }?.coerceAtMost(maxSkipMs) ?: return 0L
        val targetMs = if (vocalCeilingMs != null) minOf(detected, vocalCeilingMs) else detected
        if (targetMs < MIN_USEFUL_INTRO_SKIP_MS) return 0L

        val safeAnchor = anchorMs.coerceAtLeast(0L)
        if (periodMs <= 0.0) {
            return targetMs.coerceAtLeast(0L)
        }

        val gridBeats = phraseBeats.coerceAtLeast(1)
        val gridMs = periodMs * gridBeats
        val barMs = periodMs * 4.0

        var snapped = if (targetMs >= safeAnchor) {
            val k = floor((targetMs - safeAnchor) / gridMs).toLong().coerceAtLeast(0L)
            (safeAnchor + k * gridMs).roundToLong()
        } else {
            0L
        }

        if (snapped < MIN_USEFUL_INTRO_SKIP_MS && gridBeats > 4 && targetMs >= safeAnchor + barMs) {
            val bars = floor((targetMs - safeAnchor) / barMs).toLong().coerceAtLeast(0L)
            val barSnapped = (safeAnchor + bars * barMs).roundToLong()
            if (barSnapped <= targetMs) {
                snapped = barSnapped
            }
        }

        if (vocalCeilingMs != null && snapped > vocalCeilingMs) {
            return 0L
        }
        return if (snapped >= MIN_USEFUL_INTRO_SKIP_MS) snapped else 0L
    }

    private fun isVocalLine(line: LyricLine): Boolean {
        if (line.isInstrumental) return false
        val trimmed = line.text.trim()
        if (trimmed.isEmpty()) return false
        if (SYMBOL_ONLY_REGEX.matches(trimmed)) return false
        if (SECTION_TAG_REGEX.matches(trimmed)) return false
        if (CREDIT_LINE_REGEX.containsMatchIn(trimmed)) return false
        return true
    }

    private fun effectiveLineStartMs(line: LyricLine): Long {
        val wordMin = line.words
            .asSequence()
            .filter { it.text.isNotBlank() && it.startTime >= 0L }
            .minOfOrNull { it.startTime }
        return if (wordMin != null && (line.startTime <= 0L || wordMin < line.startTime)) {
            wordMin
        } else {
            line.startTime.coerceAtLeast(0L)
        }
    }
}
