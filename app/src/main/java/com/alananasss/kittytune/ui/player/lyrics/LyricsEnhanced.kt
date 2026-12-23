package com.alananasss.kittytune.ui.player.lyrics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.LyricsFontFamily
import com.alananasss.kittytune.ui.theme.rememberLyricsFontFamily
import com.alananasss.kittytune.data.local.LyricsAlignment
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.alananasss.kittytune.ui.player.lyrics.accompanist.KaraokeLyricsView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToLong

private const val LRC_LEAD_MS = 300L
private const val WORD_SYNC_LEAD_MS = 0L
private const val MIN_KARAOKE_SYLLABLE_DURATION_MS = 1

@Composable
fun LyricsEnhancedView(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    textColorOverride: Color? = null,
    fontSizeOverride: Float? = null,
    isFullScreen: Boolean = false,
    isSidebar: Boolean = false,
    linesOverride: List<LyricLine>? = null,
    trackKeyOverride: Any? = null,
    onLineClick: ((Long) -> Unit)? = null
) {
    val rawLines = linesOverride ?: viewModel.lyricsLines
    val isSynced = rawLines.any { it.endTime > 0 }
    val isWordSyncedFormat = viewModel.wordSyncEnabledFor(isFullScreen, isSidebar) && rawLines.any { it.words.isNotEmpty() }
    val lyricsClick = true
    val lyricsTextSize = fontSizeOverride ?: viewModel.fontSizeFor(isFullScreen, isSidebar)
    val lyricsLineBlur = viewModel.lineBlurFor(isFullScreen, isSidebar)
    val textColor = textColorOverride ?: Color.White

    val showTranslations = viewModel.translationEnabledFor(isFullScreen, isSidebar) && rawLines.any { !it.translation.isNullOrBlank() }
    val showPhonetics = viewModel.romanizationEnabledFor(isFullScreen, isSidebar) && rawLines.any { !it.romanization.isNullOrBlank() }

    val baseLayoutDirection = LocalLayoutDirection.current
    val lyricsLayoutDirection = remember(rawLines, baseLayoutDirection) {
        if (rawLines.firstOrNull { it.text.isNotBlank() }?.let { isRtlText(it.text) } == true) {
            LayoutDirection.Rtl
        } else {
            baseLayoutDirection
        }
    }

    val effectiveTrackKey = trackKeyOverride ?: viewModel.uiCurrentTrack?.id
    val lyricsSessionKey = remember(effectiveTrackKey, rawLines.size) {
        "${effectiveTrackKey ?: 0L}_${rawLines.size}"
    }

    val isDuetEnabled = viewModel.isDuetActiveForTrack(viewModel.uiCurrentTrack, isFullScreen, isSidebar)
    val userAlignment = viewModel.alignmentFor(isFullScreen, isSidebar)
    val splitBacking = viewModel.splitBackingVocalsFor(isFullScreen, isSidebar)
    // Sweep (the top-to-bottom fill) and word-by-word reveal are two different looks for
    // the same line-timed lines, but word reveal converts every line into syllables, which
    // bypasses the sweep entirely - that is why the fill never showed. When the Sweep
    // animation is selected it wins; otherwise the word reveal keeps working as before.
    val sweepSelected = viewModel.sweepEnabledFor(isFullScreen, isSidebar) && !isWordSyncedFormat
    val revealWords = viewModel.revealWordsFor(isFullScreen, isSidebar) && !sweepSelected
    val syncedLyrics = remember(
        viewModel.lyricsRevision,
        // The lines themselves: translations arrive later, and must not count as new lyrics.
        rawLines.toList(),
        isWordSyncedFormat,
        isDuetEnabled,
        userAlignment,
        showTranslations,
        showPhonetics,
        splitBacking,
        revealWords
    ) {
        buildSyncedLyrics(rawLines, isWordSyncedFormat, isDuetEnabled, userAlignment, splitBacking, revealWords)
    }

    val leadMs = if (isWordSyncedFormat) WORD_SYNC_LEAD_MS else LRC_LEAD_MS
    val latestLyricsSyncOffset = rememberUpdatedState(viewModel.lyricsOffset)
    val latestLeadMs = rememberUpdatedState(leadMs)
    val latestPlaybackSpeed = rememberUpdatedState(viewModel.uiPlaybackSpeed)

    val isRemote = viewModel.isRemotePlayback
    val playbackPositionMs = remember(lyricsSessionKey, isRemote) {
        mutableLongStateOf(if (isRemote) viewModel.remotePositionForLyrics() else MusicManager.player.currentPosition.coerceAtLeast(0L))
    }
    val listState = key(lyricsSessionKey, isRemote) { rememberLazyListState() }

    // High-precision smooth frame interpolation loop with PLL drift tracking
    LaunchedEffect(lyricsSessionKey, isRemote) {
        if (isRemote) {
            while (isActive) {
                playbackPositionMs.longValue = viewModel.remotePositionForLyrics()
                if (viewModel.uiIsPlaying) withFrameNanos { } else delay(50L)
            }
            return@LaunchedEffect
        }
        var smoothPositionMs = MusicManager.player.currentPosition.coerceAtLeast(0L).toDouble()
        var lastOutputPositionMs = smoothPositionMs.toLong()
        var lastFrameNanos = 0L

        while (isActive) {
            val isSliderActive = viewModel.isScrubbing
            val rawPosition = if (isSliderActive) {
                viewModel.uiCurrentPosition.coerceAtLeast(0L)
            } else {
                val enginePos = MusicManager.player.currentPosition.coerceAtLeast(0L)
                val modelPos = viewModel.uiCurrentPosition.coerceAtLeast(0L)
                if (kotlin.math.abs(enginePos - modelPos) > 1500L) {
                    modelPos
                } else {
                    enginePos
                }
            }
            val isPlaying = MusicManager.player.isPlaying

            if (isSliderActive || !isPlaying) {
                smoothPositionMs = rawPosition.toDouble()
                lastOutputPositionMs = rawPosition
                lastFrameNanos = 0L
                if (playbackPositionMs.longValue != rawPosition) {
                    playbackPositionMs.longValue = rawPosition
                }
                delay(if (isSliderActive) 16L else 50L)
            } else {
                val frameNanos = withFrameNanos { frameTimeNanos -> frameTimeNanos }

                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    smoothPositionMs = rawPosition.toDouble()
                    lastOutputPositionMs = rawPosition
                } else {
                    val elapsedNanos = frameNanos - lastFrameNanos
                    lastFrameNanos = frameNanos

                    val currentSpeed = latestPlaybackSpeed.value
                    val deltaMs = (elapsedNanos / 1_000_000.0).coerceIn(0.0, 100.0) * currentSpeed
                    val driftMs = rawPosition.toDouble() - smoothPositionMs

                    // True backward seek or loop discontinuity (jump back >= 1200ms) or huge forward seek (>= 1500ms)
                    val isSeekJump = rawPosition < lastOutputPositionMs - 1200L || driftMs > 1500.0
                    if (isSeekJump) {
                        smoothPositionMs = rawPosition.toDouble()
                        lastOutputPositionMs = rawPosition
                    } else {
                        // Phase-Locked Loop (PLL) gentle frequency adjustment:
                        // Pulls smoothPosition towards rawPosition smoothly.
                        // When smoothPosition is running ahead (driftMs < 0), gently decelerate but never run backwards!
                        val rateCorrection = (driftMs / 300.0).coerceIn(-0.6, 0.6)
                        val effectiveSpeed = (1.0 + rateCorrection).coerceIn(0.2, 1.8)
                        smoothPositionMs += deltaMs * effectiveSpeed

                        // Enforce strict monotonicity during forward playback:
                        val targetMs = smoothPositionMs.roundToLong()
                        if (targetMs >= lastOutputPositionMs) {
                            lastOutputPositionMs = targetMs
                        } else {
                            smoothPositionMs = lastOutputPositionMs.toDouble()
                        }
                    }
                }

                if (playbackPositionMs.longValue != lastOutputPositionMs) {
                    playbackPositionMs.longValue = lastOutputPositionMs
                }
            }
        }
    }

    val playbackSyncPosition: () -> Int = remember(playbackPositionMs) {
        {
            (playbackPositionMs.longValue +
                latestLyricsSyncOffset.value.toLong() +
                latestLeadMs.value).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        }
    }
    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 12.dp)
    ) {
        val isCompact = maxHeight < 450.dp
        val effectiveFontSize = lyricsTextSize
        val lyricsFontFamily = rememberLyricsFontFamily(viewModel.lyricsFontFor(isFullScreen, isSidebar))
        val lrcBounceEnabled = viewModel.lrcBounceEnabledFor(isFullScreen, isSidebar)
        val bounceFactor = viewModel.bounceFactorFor(isFullScreen, isSidebar)
        val glowFactor = viewModel.glowFactorFor(isFullScreen, isSidebar)
        val fillTransitionWidth = viewModel.fillTransitionWidthFor(isFullScreen, isSidebar)
        val lineSpacingVal = viewModel.lineSpacingFor(isFullScreen, isSidebar)
        val activeScaleVal = viewModel.activeScaleFor(isFullScreen, isSidebar)
        val horizontalMarginVal = viewModel.horizontalMarginFor(isFullScreen, isSidebar)
        val verticalOffsetVal = viewModel.verticalOffsetFor(isFullScreen, isSidebar)
        val interludeIndicatorStyle = viewModel.instrumentalIndicatorStyleFor(isFullScreen, isSidebar)
        val lyricsViewportOffset = maxHeight * (if (isCompact) verticalOffsetVal.coerceAtMost(0.32f) else verticalOffsetVal)
        val normalTextStyle = MaterialTheme.typography.headlineMedium.copy(
            fontSize = effectiveFontSize.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = lyricsFontFamily
        )
        val accompanimentTextStyle = MaterialTheme.typography.titleLarge.copy(
            fontSize = (effectiveFontSize * 0.82f).sp,
            fontWeight = FontWeight.Bold,
            fontFamily = lyricsFontFamily
        )
        val phoneticTextStyle = MaterialTheme.typography.bodyMedium.copy(
            fontSize = (effectiveFontSize * 0.55f).sp,
            fontWeight = FontWeight.Normal,
            fontFamily = lyricsFontFamily
        )

        if (syncedLyrics.lines.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.lyrics_no_data),
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            CompositionLocalProvider(LocalLayoutDirection provides lyricsLayoutDirection) {
                key(
                    lyricsSessionKey,
                    syncedLyrics,
                    showTranslations,
                    showPhonetics,
                    userAlignment,
                    activeScaleVal,
                    lineSpacingVal,
                    lrcBounceEnabled,
                    lyricsFontFamily,
                    horizontalMarginVal,
                    verticalOffsetVal,
                    bounceFactor,
                    glowFactor,
                    fillTransitionWidth,
                ) {
                    KaraokeLyricsView(
                        listState = listState,
                        lyrics = syncedLyrics,
                        userAlignment = userAlignment,
                        currentPosition = playbackSyncPosition,
                        onLineClicked = { line ->
                            if (lyricsClick && isSynced && line.start >= 0) {
                                val target = line.start.toLong() - viewModel.lyricsOffsetAtLyricTime(line.start.toLong())
                                if (viewModel.uiDuration > 0L && target >= viewModel.uiDuration) return@KaraokeLyricsView
                                val finalTarget = target.coerceAtLeast(0L)
                                playbackPositionMs.longValue = finalTarget
                                onLineClick?.invoke(finalTarget) ?: viewModel.seekTo(finalTarget)
                            }
                        },
                        onLinePressed = { },
                        textColor = textColor,
                        normalLineTextStyle = normalTextStyle,
                        accompanimentLineTextStyle = accompanimentTextStyle,
                        phoneticTextStyle = phoneticTextStyle,
                        blendMode = BlendMode.SrcOver,
                        useBlurEffect = lyricsLineBlur,
                        showTranslation = showTranslations,
                        showPhonetic = showPhonetics,
                        offset = lyricsViewportOffset,
                        startsAtTop = isSidebar,
                        keepAliveZone = if (isCompact) 36.dp else 72.dp,
                        isScrubbing = viewModel.isScrubbing,
                        lrcBounceEnabled = lrcBounceEnabled,
                        bounceFactor = bounceFactor,
                        lineSpacing = if (lineSpacingVal > 0f) lineSpacingVal.dp else (if (isCompact) 0.dp else (effectiveFontSize * 0.22f).dp),
                        activeScale = activeScaleVal,
                        horizontalMargin = horizontalMarginVal.dp,
                        // Sweep works here too: the current plain (line-timed) line fills
                        // top-to-bottom exactly like the classic line-by-line view.
                        lineSweepEnabled = sweepSelected,
                        interludeIndicatorStyle = interludeIndicatorStyle,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}


internal fun buildSyncedLyrics(
    lines: List<LyricLine>,
    isWordSynced: Boolean,
    isDuetEnabled: Boolean = true,
    userAlignment: LyricsAlignment = LyricsAlignment.LEFT,
    /** Backing vocals in round brackets go on a line of their own; see [splitBackingVocals]. */
    splitBacking: Boolean = false,
    /** Line-timed lines light up word by word as they start; see [revealSyllables]. */
    revealWords: Boolean = false
): SyncedLyrics {
    if (lines.isEmpty()) return SyncedLyrics(emptyList())
    val resultLines = mutableListOf<ISyncedLine>()
    val hasDuetLayout = isDuetEnabled && hasDuetSecondSinger(lines)

    lines.forEachIndexed { index, line ->
        if (line.startTime < 0L) return@forEachIndexed
        if (line.isInstrumental) return@forEachIndexed
        if (line.text.isBlank() && line.words.isEmpty()) return@forEachIndexed

        val effectiveSinger = line.effectiveDuetSinger(hasDuetLayout)

        val alignment = if (isDuetEnabled && effectiveSinger != LyricSinger.DEFAULT) {
            when (effectiveSinger) {
                LyricSinger.SINGER_2 -> KaraokeAlignment.End
                LyricSinger.SINGER_1 -> KaraokeAlignment.Start
                LyricSinger.BOTH -> KaraokeAlignment.Unspecified
                else -> when (userAlignment) {
                    LyricsAlignment.RIGHT -> KaraokeAlignment.End
                    LyricsAlignment.CENTER -> KaraokeAlignment.Unspecified
                    LyricsAlignment.LEFT -> KaraokeAlignment.Start
                }
            }
        } else {
            when (userAlignment) {
                LyricsAlignment.RIGHT -> KaraokeAlignment.End
                LyricsAlignment.CENTER -> KaraokeAlignment.Unspecified
                LyricsAlignment.LEFT -> KaraokeAlignment.Start
            }
        }

        if (isWordSynced && line.words.any { it.text.isNotBlank() }) {
            val lineText = LyricsUtils.decodeHtmlEntities(line.text).normalizeLyricCommas()
            val parts = splitTimedLyricParts(line.words, splitBacking)
            val mainText = if (parts.hasBracketedVocals) splitBackingVocals(lineText).first else lineText

            var wordsForMain = parts.mainWords
            var formattedMainWords = formatLyricWordContents(mainText, wordsForMain)
            if (formattedMainWords.joinToString("").trim() != mainText.trim()) {
                val chronological = wordsForMain.sortedBy { it.startTime }
                if (chronological != wordsForMain) {
                    val formatted = formatLyricWordContents(mainText, chronological)
                    if (formatted.joinToString("").trim() == mainText.trim()) {
                        wordsForMain = chronological
                        formattedMainWords = formatted
                    }
                }
            }
            val lineStart = line.startTime.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

            var lastMainEnd = lineStart
            val mainSyllables = wordsForMain.mapIndexedNotNull { idx, word ->
                val content = formattedMainWords[idx].takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
                val rawStart = word.startTime.toInt().coerceAtLeast(lineStart)
                val start = maxOf(rawStart, lastMainEnd)
                val rawEnd = word.endTime.toInt()
                val end = maxOf(rawEnd, start + MIN_KARAOKE_SYLLABLE_DURATION_MS)
                lastMainEnd = end
                KaraokeSyllable(
                    content = content,
                    start = start,
                    end = end,
                    phonetic = null
                )
            }

            val declaredEnd = if (line.durationMs > 0L) {
                (line.startTime + line.durationMs).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            } else if (line.endTime > line.startTime) {
                line.endTime.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            } else {
                lineStart + 4000
            }
            val lineEnd = maxOf(declaredEnd, mainSyllables.maxOfOrNull { it.end } ?: 0)
            if (lineEnd <= lineStart) return@forEachIndexed

            val accompanimentLines = timedBackingVocalLines(parts.backingPhrases, alignment).takeIf { it.isNotEmpty() }

            val cleanText = LyricsUtils.decodeHtmlEntities(line.text).normalizeLyricCommas()
            val cleanTranslation = line.translation?.let(LyricsUtils::decodeHtmlEntities)
                ?.takeUnless { LyricsUtils.isDuplicateTranslation(cleanText, it) }

            resultLines.add(
                KaraokeLine.MainKaraokeLine(
                    syllables = mainSyllables,
                    translation = cleanTranslation,
                    alignment = alignment,
                    start = lineStart,
                    end = lineEnd,
                    phonetic = line.romanization?.let(LyricsUtils::decodeHtmlEntities),
                    accompanimentLines = accompanimentLines
                )
            )
        } else {
            val nextLine = lines.getOrNull(index + 1)
            val lineEnd = if (line.endTime > line.startTime) {
                line.endTime.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            } else if (line.durationMs > 0L) {
                (line.startTime + line.durationMs).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            } else if (nextLine != null && nextLine.startTime > line.startTime) {
                val gap = nextLine.startTime - line.startTime
                if (gap > 3000L) {
                    minOf((nextLine.startTime - 1L).toInt(), (line.startTime + 4000L).toInt())
                        .coerceAtLeast(line.startTime.toInt() + 1)
                } else {
                    (nextLine.startTime - 1L).coerceAtLeast(line.startTime + 1L).toInt()
                }
            } else {
                (line.startTime + 4000L).toInt()
            }

            val cleanLineText = LyricsUtils.decodeHtmlEntities(line.text).normalizeLyricCommas()
            val cleanTranslation = line.translation?.let(LyricsUtils::decodeHtmlEntities)
                ?.takeUnless { LyricsUtils.isDuplicateTranslation(cleanLineText, it) }
            val cleanRomanization = line.romanization?.let(LyricsUtils::decodeHtmlEntities)
                ?.takeUnless { LyricsUtils.isDuplicateTranslation(cleanLineText, it) }

            if (cleanRomanization != null) {
                val syllables = buildWrappingKaraokeSyllables(
                    content = cleanLineText,
                    romanizedText = cleanRomanization,
                    start = line.startTime.toInt(),
                    end = lineEnd
                )
                resultLines.add(
                    KaraokeLine.MainKaraokeLine(
                        syllables = syllables,
                        translation = cleanTranslation,
                        alignment = alignment,
                        start = line.startTime.toInt(),
                        end = lineEnd
                    )
                )
            } else {
                val lineStart = line.startTime.toInt()
                val isRightDuet = alignment == KaraokeAlignment.End
                val (mainText, backing) = if (splitBacking) splitBackingVocals(cleanLineText) else cleanLineText to null
                if (!isRightDuet && backing == null && !revealWords) {
                    resultLines.add(
                        SyncedLine(
                            content = cleanLineText,
                            translation = cleanTranslation,
                            start = lineStart,
                            end = lineEnd
                        )
                    )
                } else {
                    val syllables = when {
                        revealWords -> revealSyllables(mainText, lineStart, lineEnd)
                        // Word by word, so the line can wrap. As one syllable holding the whole line it could not
                        // break anywhere, and a long right-aligned line ran off the left edge (issue #66).
                        isRightDuet && backing == null -> buildWrappingKaraokeSyllables(
                            content = cleanLineText,
                            romanizedText = "",
                            start = lineStart,
                            end = lineEnd,
                        )
                        else -> instantSyllables(mainText, lineStart, lineEnd)
                    }
                    // Sung over the same line, so it shows while the line does, smaller and under it.
                    val backingLine = backing?.let { text ->
                        val backingStart = if (revealWords) {
                            (lineStart + revealDurationMs(mainText)).coerceAtMost(lineEnd - 1)
                        } else {
                            lineStart
                        }
                        KaraokeLine.AccompanimentKaraokeLine(
                            syllables = if (revealWords) revealSyllables(text, backingStart, lineEnd)
                            else instantSyllables(text, lineStart, lineEnd),
                            translation = null,
                            alignment = alignment,
                            start = lineStart,
                            end = lineEnd,
                            phonetic = null,
                        )
                    }
                    resultLines.add(
                        KaraokeLine.MainKaraokeLine(
                            syllables = syllables,
                            translation = cleanTranslation,
                            alignment = alignment,
                            start = lineStart,
                            end = lineEnd,
                            phonetic = null,
                            accompanimentLines = backingLine?.let(::listOf),
                        )
                    )
                }
            }
        }
    }
    return SyncedLyrics(lines = resultLines)
}

private fun buildWrappingKaraokeSyllables(
    content: String,
    romanizedText: String,
    start: Int,
    end: Int,
): List<KaraokeSyllable> {
    val contentUnits = content.toLyricsWrappingUnits().ifEmpty { listOf(content) }
    val phoneticWords = romanizedText.split(Regex("\\s+")).filter(String::isNotEmpty)
    val phoneticAnchorIndices = contentUnits.indices.filter { index ->
        contentUnits[index].any(Char::isLetterOrDigit)
    }
    val phoneticsByUnit = MutableList<String?>(contentUnits.size) { null }

    if (phoneticAnchorIndices.isNotEmpty()) {
        phoneticWords.forEachIndexed { wordIndex, word ->
            val anchorIndex = wordIndex * phoneticAnchorIndices.size / phoneticWords.size
            val unitIndex = phoneticAnchorIndices[anchorIndex]
            phoneticsByUnit[unitIndex] = listOfNotNull(phoneticsByUnit[unitIndex], word).joinToString(" ")
        }
    }

    return contentUnits.mapIndexed { index, unit ->
        KaraokeSyllable(
            content = unit,
            start = start,
            end = (start + 1).coerceAtMost(end),
            phonetic = phoneticsByUnit[index],
        )
    }
}
