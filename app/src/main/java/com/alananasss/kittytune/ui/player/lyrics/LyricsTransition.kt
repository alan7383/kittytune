package com.alananasss.kittytune.ui.player.lyrics

import android.content.Context
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.R
import kotlinx.coroutines.delay

internal enum class LyricsSyncKind {
    WORD,
    LINE,
    PLAIN,
    NONE,
}

internal fun resolveLyricsSyncKind(lines: List<LyricLine>, plainText: String?): LyricsSyncKind = when {
    lines.any { it.words.isNotEmpty() } -> LyricsSyncKind.WORD
    lines.any { it.startTime > 0 } || lines.isNotEmpty() -> LyricsSyncKind.LINE
    !plainText.isNullOrBlank() -> LyricsSyncKind.PLAIN
    else -> LyricsSyncKind.NONE
}

internal fun lyricsSyncLabelResId(kind: LyricsSyncKind): Int? = when (kind) {
    LyricsSyncKind.WORD -> R.string.lyrics_badge_word_sync
    LyricsSyncKind.LINE -> R.string.lyrics_badge_line_sync
    LyricsSyncKind.PLAIN -> R.string.lyrics_badge_plain
    LyricsSyncKind.NONE -> null
}

@Composable
internal fun localizedLyricsSyncLabel(lines: List<LyricLine>, plainText: String?): String? =
    lyricsSyncLabelResId(resolveLyricsSyncKind(lines, plainText))?.let { stringResource(it) }

internal fun localizedLyricsSyncLabel(context: Context, lines: List<LyricLine>, plainText: String?): String? =
    lyricsSyncLabelResId(resolveLyricsSyncKind(lines, plainText))?.let { context.getString(it) }

internal fun formatNowShowingWithSyncMode(baseHeader: String, syncLabel: String?): String {
    if (baseHeader.isBlank()) return ""
    return if (!syncLabel.isNullOrBlank()) "$baseHeader • $syncLabel" else baseHeader
}

internal fun shouldShowFloatingLyricChipContent(showsWords: Boolean, showIdleNote: Boolean): Boolean =
    showsWords || showIdleNote

internal data class LyricsVisualSnapshot(
    val trackKey: String?,
    val lines: List<LyricLine>,
    val plainText: String?,
    val isLoading: Boolean,
    val revision: Int,
) {
    val hasContent: Boolean get() = lines.isNotEmpty() || !plainText.isNullOrBlank()
}

private const val AUTOMIX_LYRICS_GRACE_MS = 450L

/**
 * Keeps the previous song's lyrics visible across brief track-change loading windows (e.g.
 * during Automix crossfades) so [AnimatedContent] can slide directly from the outgoing track
 * into the incoming track rather than flashing an empty/searching placeholder in between.
 */
@Composable
internal fun rememberSettledLyricsSnapshot(
    trackKey: String?,
    lines: List<LyricLine>,
    plainText: String?,
    isLoading: Boolean,
    revision: Int,
): LyricsVisualSnapshot {
    val live = remember(trackKey, lines, plainText, isLoading, revision) {
        LyricsVisualSnapshot(trackKey, lines, plainText, isLoading, revision)
    }
    var settled by remember { mutableStateOf(live) }

    LaunchedEffect(live) {
        if (live.trackKey == null) {
            settled = live
        } else if (live.hasContent || !live.isLoading) {
            settled = live
        } else if (settled.hasContent && settled.trackKey != live.trackKey) {
            delay(AUTOMIX_LYRICS_GRACE_MS)
            settled = live
        } else {
            settled = live
        }
    }

    return if (live.hasContent || !live.isLoading || live.trackKey == null) live else settled
}

internal fun AnimatedContentTransitionScope<LyricsVisualSnapshot>.lyricsSwitchTransitionSpec(): ContentTransform {
    val switchingTracks = initialState.trackKey != targetState.trackKey
    return if (switchingTracks && (initialState.hasContent || targetState.hasContent)) {
        (slideInVertically(tween(440, delayMillis = 80, easing = FastOutSlowInEasing)) { height -> height / 3 } +
            fadeIn(tween(440, delayMillis = 80, easing = FastOutSlowInEasing)))
            .togetherWith(
                slideOutVertically(tween(340, easing = FastOutSlowInEasing)) { height -> -height / 3 } +
                    fadeOut(tween(260, easing = FastOutSlowInEasing))
            )
    } else {
        fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
            fadeOut(tween(180, easing = FastOutSlowInEasing))
    }
}
