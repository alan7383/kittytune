@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.alananasss.kittytune.ui.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.TrackSwipeAction
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.GoPlusBadge
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.LocalTrackSwipeAction
import com.alananasss.kittytune.ui.common.PlayingBars
import com.alananasss.kittytune.ui.common.SwipeToPlayNextItem
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.home.homeGutter
import com.alananasss.kittytune.ui.home.rememberFilteredTracks
import com.alananasss.kittytune.ui.library.formatApiDate
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.player.TrackArtistText
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.LocaleUtils
import java.util.Locale

@Composable
internal fun artistGutter(): Dp = homeGutter()

internal val ARTIST_GUTTER: Dp = 16.dp
private val GROUP_OUTER = 22.dp
private val GROUP_INNER = 6.dp
internal val GROUP_GAP = 3.dp

internal fun artistGroupShape(index: Int, count: Int, outer: Dp = GROUP_OUTER, inner: Dp = GROUP_INNER): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
    index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    else -> RoundedCornerShape(inner)
}

internal fun compactCount(count: Long): String = when {
    count >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1fB", count / 1_000_000_000.0).replace(".0B", "B")
    count >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
    count >= 1_000 -> String.format(Locale.ROOT, "%.1fK", count / 1_000.0).replace(".0K", "K")
    else -> count.toString()
}

private fun durationLabel(ms: Long?): String {
    if (ms == null || ms <= 0) return ""
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
internal fun trackDayLabel(track: Track): String? {
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    return remember(track.releaseDate, track.createdAt, locale) {
        formatApiDate(track.releaseDate ?: track.createdAt, locale).takeIf { it.isNotBlank() }
    }
}

@Composable
internal fun agoLabel(millis: Long?): String? {
    if (millis == null || millis <= 0L) return null
    val minutes = ((System.currentTimeMillis() - millis).coerceAtLeast(0)) / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> stringResource(R.string.time_now)
        minutes < 60 -> stringResource(R.string.time_minutes_ago, minutes)
        hours < 24 -> stringResource(R.string.time_hours_ago, hours)
        days < 7 -> stringResource(R.string.time_days_ago, days)
        days < 35 -> stringResource(R.string.time_weeks_ago, days / 7)
        days < 365 -> stringResource(R.string.time_months_ago, (days / 30).coerceAtLeast(1L))
        else -> stringResource(R.string.time_years_ago, (days / 365).coerceAtLeast(1L))
    }
}

@Composable
internal fun ArtistTrackRow(
    track: Track,
    position: Int,
    shape: Shape,
    playerViewModel: PlayerViewModel,
    showDate: Boolean,
    showPlays: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    note: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val current = playerViewModel.uiCurrentTrack?.id == track.id
    val scheme = MaterialTheme.colorScheme
    val bg = animatePaletteColor(
        selected = current,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainer,
        animationSpec = tween(120),
        label = "artistTrackRow",
    )
    val onBg = if (current) scheme.onSecondaryContainer else scheme.onSurface
    val onBgVariant = if (current) scheme.onSecondaryContainer.copy(alpha = 0.75f) else scheme.onSurfaceVariant

    val swipePlayNext = LocalTrackSwipeAction.current == TrackSwipeAction.PLAY_NEXT

    SwipeToPlayNextItem(
        key = track.id,
        enabled = swipePlayNext,
        onPlayNext = { playerViewModel.insertNext(listOf(track)) },
        shape = shape,
        horizontalPadding = 0.dp,
        modifier = modifier,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(bg)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    onClick = hapticAction(HapticKind.UI, onPlay),
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        playerViewModel.showTrackOptions(track)
                    },
                )
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val boxMaxWidth = maxWidth
            val showDateCol = showDate && boxMaxWidth >= 600.dp
            val showPlaysCol = showPlays && boxMaxWidth >= 440.dp
            val plays = track.playbackCount.takeIf { it > 0 }
            val hasCompactSubtitleStats = !showPlaysCol && showPlays && plays != null

            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = track.fullResArtwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().background(scheme.surfaceContainerHighest),
                    )
                    if (current) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                            if (playerViewModel.isPlaying) PlayingBars(true, Modifier.size(20.dp), color = Color.White)
                            else Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Text(
                    text = position.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Black,
                    color = if (current) scheme.onSecondaryContainer else scheme.primary,
                    modifier = Modifier.width(if (boxMaxWidth >= 480.dp) 40.dp else 32.dp),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = track.title ?: stringResource(R.string.untitled_track),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold,
                            color = onBg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (track.isGoPlus) {
                            Spacer(Modifier.width(6.dp))
                            GoPlusBadge(compact = true)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArtistText(
                            track = track,
                            viewModel = playerViewModel,
                            style = MaterialTheme.typography.bodySmall,
                            color = onBgVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (hasCompactSubtitleStats) {
                            Text(
                                text = "  ·  ${compactCount(plays!!.toLong())}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = onBgVariant,
                                maxLines = 1,
                            )
                        }
                        if (note != null) {
                            Text(
                                text = "  ·  $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = onBgVariant,
                                maxLines = 1,
                            )
                        }
                        com.alananasss.kittytune.ui.common.SaleMark(track)
                    }
                }
                if (showDateCol) {
                    val day = trackDayLabel(track)
                    Text(
                        text = day.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = onBgVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = 10.dp).width(108.dp),
                    )
                }
                if (showPlaysCol) {
                    Row(
                        Modifier
                            .padding(start = 10.dp)
                            .width(76.dp)
                            .clip(CircleShape),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (plays != null) {
                            Icon(Icons.Rounded.Headphones, null, tint = onBgVariant, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = compactCount(plays.toLong()),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = onBgVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                val dur = durationLabel(track.actualDurationMs)
                if (dur.isNotEmpty() && boxMaxWidth >= 360.dp) {
                    Text(
                        text = dur,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = onBgVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(start = 8.dp).width(44.dp),
                        maxLines = 1,
                    )
                }
                IconButton(
                    onClick = hapticAction(HapticKind.UI) { playerViewModel.showTrackOptions(track) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.btn_options), tint = onBgVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (!caption.isNullOrBlank()) {
            RepostCaptionBubble(caption, Modifier.padding(start = 76.dp, end = 24.dp, top = 6.dp, bottom = 4.dp))
        }
    }
    }
}

@Composable
internal fun RepostCaptionBubble(caption: String, modifier: Modifier = Modifier, maxLines: Int = 4) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = caption,
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSecondaryContainer,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp))
            .background(scheme.secondaryContainer)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
internal fun ArtistTrackGroup(
    tracks: List<Track>,
    queue: List<Track>,
    playerViewModel: PlayerViewModel,
    context: PlaybackContext?,
    showDate: Boolean,
    showPlays: Boolean,
    modifier: Modifier = Modifier,
    captions: Map<Long, String> = emptyMap(),
    notes: Map<Long, String> = emptyMap(),
) {
    Column(modifier.padding(horizontal = artistGutter()), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        tracks.forEachIndexed { index, track ->
            ArtistTrackRow(
                track = track,
                position = index + 1,
                shape = artistGroupShape(index, tracks.size),
                playerViewModel = playerViewModel,
                showDate = showDate,
                showPlays = showPlays,
                caption = captions[track.id],
                note = notes[track.id],
                onPlay = {
                    val start = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                    playerViewModel.playPlaylist(queue.ifEmpty { tracks }, startIndex = start, context = context)
                },
            )
        }
    }
}

@Composable
internal fun ArtistRepostCard(
    track: Track,
    caption: String?,
    reserveCaption: Boolean,
    playerViewModel: PlayerViewModel,
    onPlay: () -> Unit,
) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val cardWidth = if (isTablet) 188.dp else 164.dp
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val corner by animateDpAsState(if (pressed) 28.dp else 18.dp, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "repostCorner")
    val playing = playerViewModel.isPlaying && playerViewModel.uiCurrentTrack?.id == track.id
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(cardWidth)) {
        if (reserveCaption) {
            Box(Modifier.height(60.dp).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                if (!caption.isNullOrBlank()) RepostCaptionBubble(caption, maxLines = 2)
            }
            Spacer(Modifier.height(8.dp))
        }
        Column(
            Modifier
                .pressScale(interaction)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = false),
                    onClick = hapticAction(HapticKind.UI, onPlay),
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        playerViewModel.showTrackOptions(track)
                    },
                ),
        ) {
            Box {
                AsyncImage(
                    model = track.fullResArtwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(cardWidth)
                        .clip(RoundedCornerShape(corner))
                        .background(scheme.surfaceContainerHighest),
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = playing,
                    enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), initialScale = 0.4f) + fadeIn(tween(120)),
                    exit = scaleOut(tween(140), targetScale = 0.6f) + fadeOut(tween(120)),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(scheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayingBars(true, Modifier.size(18.dp), color = scheme.onPrimary)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(track.title.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TrackArtistText(
            track = track,
            viewModel = playerViewModel,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        agoLabel(track.likedAt)?.let { ago ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Icon(Icons.Rounded.Repeat, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(ago, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistRepostsScreen(
    title: String,
    tracks: List<Track>,
    captions: Map<Long, String>,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
    emptyText: String? = null,
) {
    val visible = rememberFilteredTracks(tracks)
    val notes = remember(visible) {
        visible.mapNotNull { t ->
            t.likedAt?.let { millis ->
                val min = ((System.currentTimeMillis() - millis).coerceAtLeast(0)) / 60_000
                t.id to min
            }
        }
    }
    val gutter = artistGutter()
    val isTablet = rememberWindowSizeInfo().isTablet
    Scaffold(
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(if (isTablet) Modifier.widthIn(max = 900.dp).fillMaxWidth() else Modifier.fillMaxWidth()) {
                    TopAppBar(
                        title = { Text(title, fontWeight = FontWeight.Bold) },
                        navigationIcon = {
                            FilledTonalIconButton(
                                onClick = onBack,
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { inner ->
        Box(Modifier.padding(inner).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = if (isTablet) Modifier.widthIn(max = 900.dp).fillMaxSize() else Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 180.dp),
            ) {
                item(key = "actions") {
                    PlayShuffleRow(
                        onPlay = { playerViewModel.playPlaylist(visible, 0) },
                        onShuffle = { playerViewModel.playPlaylistShuffled(visible) },
                        enabled = visible.isNotEmpty(),
                        modifier = Modifier.padding(horizontal = gutter, vertical = 12.dp),
                    )
                }
                if (visible.isEmpty() && emptyText != null) item(key = "empty") {
                    Text(
                        emptyText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = gutter, vertical = 12.dp),
                    )
                }
                itemsIndexed(visible, key = { _, t -> t.id }) { index, track ->
                    val noteText = track.likedAt?.let { agoLabel(it) }
                    ArtistTrackRow(
                        track = track,
                        position = index + 1,
                        shape = artistGroupShape(index, visible.size),
                        playerViewModel = playerViewModel,
                        showDate = false,
                        showPlays = true,
                        caption = captions[track.id],
                        note = noteText,
                        onPlay = { playerViewModel.playPlaylist(visible, startIndex = index) },
                        modifier = Modifier.padding(horizontal = gutter).padding(bottom = GROUP_GAP),
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlayShuffleRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    playLabel: String = stringResource(R.string.btn_play),
    playContent: (@Composable () -> Unit)? = null,
    shuffleContent: (@Composable () -> Unit)? = null,
    height: Dp = if (rememberWindowSizeInfo().isTablet) 52.dp else 48.dp,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        Button(
            onClick = hapticAction(HapticKind.UI, onPlay),
            enabled = enabled,
            shapes = leadingShapes(),
            contentPadding = PaddingValues(start = 18.dp, end = 22.dp),
            modifier = Modifier.height(height),
        ) {
            if (playContent != null) playContent() else {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(playLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        FilledTonalButton(
            onClick = hapticAction(HapticKind.UI, onShuffle),
            enabled = enabled,
            shapes = trailingShapes(),
            contentPadding = PaddingValues(start = 16.dp, end = 20.dp),
            modifier = Modifier.height(height),
        ) {
            if (shuffleContent != null) shuffleContent() else {
                Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.btn_shuffle), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun leadingShapes() = ButtonDefaults.shapes(
    shape = RoundedCornerShape(topStart = CornerSize(50), bottomStart = CornerSize(50), topEnd = CornerSize(8.dp), bottomEnd = CornerSize(8.dp)),
    pressedShape = RoundedCornerShape(12.dp),
)

@Composable
private fun trailingShapes() = ButtonDefaults.shapes(
    shape = RoundedCornerShape(topStart = CornerSize(8.dp), bottomStart = CornerSize(8.dp), topEnd = CornerSize(50), bottomEnd = CornerSize(50)),
    pressedShape = RoundedCornerShape(12.dp),
)
