@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.alananasss.kittytune.ui.profile

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.PlayingBars
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.library.getRelativeTime
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.animatePaletteColor

private fun momentLabel(ms: Long?): String? {
    val t = ms?.takeIf { it > 0 } ?: return null
    val s = t / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun playComment(comment: Comment, playerViewModel: PlayerViewModel) {
    val track = comment.track ?: return
    val at = comment.trackTimestamp
    if (at != null && at > 0) playerViewModel.playTrackAtPosition(track, at) else playerViewModel.playPlaylist(listOf(track), 0)
}

@Composable
private fun MomentPill(ms: Long?, onColor: Color, container: Color) {
    val moment = momentLabel(ms) ?: return
    Row(
        Modifier.clip(CircleShape).background(container).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Schedule, null, tint = onColor, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.artist_comment_at, moment),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = onColor,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ArtistCommentCard(comment: Comment, playerViewModel: PlayerViewModel) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (pressed) 32.dp else 26.dp, label = "commentCorner")
    val bg = animatePaletteColor(
        selected = pressed,
        selectedColor = scheme.tertiaryContainer,
        unselectedColor = scheme.tertiaryContainer.copy(alpha = 0.72f),
        animationSpec = tween(120),
        label = "commentCard",
    )
    val track = comment.track
    val playing = track != null && playerViewModel.isPlaying && playerViewModel.uiCurrentTrack?.id == track.id
    val context = LocalContext.current

    Column(
        Modifier
            .width(if (isTablet) 300.dp else 264.dp)
            .height(if (isTablet) 236.dp else 212.dp)
            .pressScale(interaction)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { playComment(comment, playerViewModel) },
                onLongClick = if (track != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        playerViewModel.showTrackOptions(track)
                    }
                } else null,
            )
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(scheme.tertiary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.FormatQuote, null, tint = scheme.onTertiary, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.weight(1f))
            MomentPill(comment.trackTimestamp, scheme.onTertiaryContainer, scheme.tertiary.copy(alpha = 0.16f))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = decodeHtmlEntities(comment.body),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onTertiaryContainer,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (track != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerLowest.copy(alpha = 0.55f))
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    AsyncImage(track.fullResArtwork, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(scheme.surfaceContainerHighest))
                    if (playing) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        PlayingBars(true, Modifier.size(16.dp), color = Color.White)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title.orEmpty(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val rel = remember(comment.createdAt, context) { getRelativeTime(comment.createdAt, context) }
                    Text(
                        listOfNotNull(track.user?.username, rel.takeIf { it.isNotBlank() }).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistCommentRow(comment: Comment, shape: Shape, playerViewModel: PlayerViewModel, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val track = comment.track
    val playing = track != null && playerViewModel.isPlaying && playerViewModel.uiCurrentTrack?.id == track.id
    val context = LocalContext.current
    val rel = remember(comment.createdAt, context) { getRelativeTime(comment.createdAt, context) }
    val bg = animatePaletteColor(
        selected = playing,
        selectedColor = scheme.surfaceContainerHighest,
        unselectedColor = scheme.surfaceContainer,
        animationSpec = tween(120),
        label = "commentRow",
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { playComment(comment, playerViewModel) },
                onLongClick = if (track != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        playerViewModel.showTrackOptions(track)
                    }
                } else null,
            )
            .padding(12.dp),
    ) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            AsyncImage(track?.fullResArtwork, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(scheme.surfaceContainerHighest))
            if (playing) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                PlayingBars(true, Modifier.size(18.dp), color = Color.White)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track?.title.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(track?.user?.username, rel.takeIf { it.isNotBlank() }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                MomentPill(comment.trackTimestamp, scheme.onTertiaryContainer, scheme.tertiaryContainer)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.FormatQuote, null, tint = scheme.tertiary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = decodeHtmlEntities(comment.body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onTertiaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp))
                        .background(scheme.tertiaryContainer)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistCommentsScreen(
    title: String,
    comments: List<Comment>,
    profileViewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val gutter = artistGutter()
    Scaffold(
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(if (isTablet) Modifier.widthIn(max = 840.dp).fillMaxWidth() else Modifier.fillMaxWidth()) {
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
                modifier = if (isTablet) Modifier.widthIn(max = 840.dp).fillMaxSize() else Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 180.dp),
            ) {
                itemsIndexed(comments, key = { _, c -> c.id }) { index, comment ->
                    if (index >= comments.size - 5 && !profileViewModel.isCommentsLoadingMore) {
                        LaunchedEffect(comments.size) { profileViewModel.loadMoreUserComments() }
                    }
                    ArtistCommentRow(
                        comment = comment,
                        shape = artistGroupShape(index, comments.size),
                        playerViewModel = playerViewModel,
                        modifier = Modifier.padding(horizontal = gutter).padding(bottom = GROUP_GAP),
                    )
                }
                if (profileViewModel.isCommentsLoadingMore) item(key = "more") {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        LoadingIndicator(Modifier.size(36.dp))
                    }
                }
            }
        }
    }
}
