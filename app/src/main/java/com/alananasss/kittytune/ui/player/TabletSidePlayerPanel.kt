package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.player.lyrics.lyricsSwitchTransitionSpec
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.audio.haptics.performAppHaptic
import com.alananasss.kittytune.ui.common.hapticClickable
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.viewableCover
import com.alananasss.kittytune.ui.player.lyrics.LyricsEnhancedView
import com.alananasss.kittytune.ui.player.lyrics.PlainLyricsView as ThemedPlainLyricsView
import com.alananasss.kittytune.ui.player.lyrics.SyncedLyricsView as ThemedSyncedLyricsView
import com.alananasss.kittytune.utils.makeTimeString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.text.NumberFormat
import java.util.Locale
import com.alananasss.kittytune.ui.glass.GlassComponent
import com.alananasss.kittytune.ui.design.DesignSegmentedControl
import com.alananasss.kittytune.ui.design.designSegmentedEnabled
import com.alananasss.kittytune.ui.glass.glassEnabled
import com.alananasss.kittytune.ui.design.OutlinedButton
import com.alananasss.kittytune.ui.design.TextButton
import com.alananasss.kittytune.ui.design.IconButton
import com.alananasss.kittytune.ui.design.SuggestionChip
import com.alananasss.kittytune.ui.design.AlertDialog
import com.alananasss.kittytune.ui.design.DropdownMenu
import com.alananasss.kittytune.ui.design.OutlinedTextField
import com.alananasss.kittytune.ui.design.Icon


/**
 * Sound wave animation indicator (ılı) for currently playing queue track
 */
@Composable
private fun SoundWaveIndicator(
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "soundwave")
    val bar1Height by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = LinearEasing),
            repeatMode = RepeatModeAnimation.Reverse
        ),
        label = "bar1"
    )
    val bar2Height by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(350, easing = LinearEasing),
            repeatMode = RepeatModeAnimation.Reverse
        ),
        label = "bar2"
    )
    val bar3Height by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(450, easing = LinearEasing),
            repeatMode = RepeatModeAnimation.Reverse
        ),
        label = "bar3"
    )

    Row(
        modifier = modifier.size(width = 18.dp, height = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(bar1Height)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(bar3Height)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(bar2Height)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
    }
}

private typealias RepeatModeAnimation = androidx.compose.animation.core.RepeatMode

/**
 * Right Side Player Panel for Tablet (Matching KittyTune Desktop NowPlayingPanel)
 */
@Composable
fun TabletSidePlayerPanel(
    viewModel: PlayerViewModel,
    onExpandFullScreen: () -> Unit,
    onClose: () -> Unit,
    onNavigateToArtist: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = viewModel.uiCurrentTrack ?: return
    var selectedTab by remember { mutableIntStateOf(0) }

    // The full screen player draws this one itself; here nobody did, so the menu entry did nothing.
    SleepTimerDialog(viewModel)

    Surface(
        modifier = modifier.fillMaxHeight(),
        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PanelToolbarGroup {
                    IconButton(
                        onClick = onExpandFullScreen,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = stringResource(R.string.desc_fullscreen),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.btn_close),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Text(
                    text = viewModel.currentContext?.displayText ?: track.title.orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .hapticClickable { viewModel.navigateToContext() }
                )

                PanelToolbarGroup {
                    IconButton(
                        onClick = hapticAction(HapticKind.UI) { viewModel.showTrackOptions(track, fromPlayer = true) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.btn_options),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            val tabs = listOf(
                Triple(0, stringResource(R.string.detail_track_title), Icons.Rounded.MusicNote),
                Triple(1, stringResource(R.string.player_queue), Icons.AutoMirrored.Rounded.QueueMusic),
                Triple(2, stringResource(R.string.player_lyrics), Icons.Rounded.Description),
                Triple(3, stringResource(R.string.player_effects), Icons.Rounded.Tune)
            )

            if (designSegmentedEnabled()) {
                val haptics = com.alananasss.kittytune.ui.common.rememberAppHaptics()
                DesignSegmentedControl(
                    count = tabs.size,
                    selectedIndex = selectedTab,
                    onSelect = { index ->
                        haptics.perform(HapticKind.UI)
                        selectedTab = index
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) { index ->
                    Text(
                        text = tabs[index].second,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                SecondaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    tabs.forEach { (index, title, _) ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = hapticAction(HapticKind.UI) { selectedTab = index },
                            text = {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (selectedTab) {
                    0 -> DesktopTrackInfoTabContent(
                        viewModel = viewModel,
                        onNavigateToArtist = onNavigateToArtist,
                        onSelectTab = { selectedTab = it }
                    )

                    1 -> TabletQueueList(
                        viewModel = viewModel,
                        onNavigateToArtist = onNavigateToArtist,
                        onOpenExpandedQueue = { viewModel.navigateToExpandedQueue() }
                    )

                    2 -> {
                        val source = viewModel.currentLyricsSource?.let {
                            com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider.fromName(it)?.displayName ?: it
                        }
                        val syncLabel = com.alananasss.kittytune.ui.player.lyrics.localizedLyricsSyncLabel(
                            viewModel.lyricsLines,
                            viewModel.rawPlainLyrics,
                        )
                        val nowShowingText = source?.let {
                            com.alananasss.kittytune.ui.player.lyrics.formatNowShowingWithSyncMode(
                                stringResource(R.string.lyrics_search_now_showing, it),
                                syncLabel,
                            )
                        } ?: if (viewModel.isLyricsLoading) stringResource(R.string.lyrics_searching) else ""
                        val snapshot = com.alananasss.kittytune.ui.player.lyrics.rememberSettledLyricsSnapshot(
                            trackKey = viewModel.uiCurrentTrack?.let { "${it.source}:${it.id}" },
                            lines = viewModel.lyricsLines.toList(),
                            plainText = viewModel.rawPlainLyrics,
                            isLoading = viewModel.isLyricsLoading,
                            revision = viewModel.lyricsRevision,
                        )
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = nowShowingText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = hapticAction(HapticKind.UI) { viewModel.isSearchingLyrics = true },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.lyrics_manual_search),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                IconButton(
                                    onClick = hapticAction(HapticKind.UI) { viewModel.showLyricsSheet = true },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInFull,
                                        contentDescription = stringResource(R.string.desc_fullscreen),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            AnimatedContent(
                                targetState = snapshot,
                                transitionSpec = { lyricsSwitchTransitionSpec() },
                                contentKey = { "${it.trackKey}_${it.hasContent}_${it.isLoading}_${it.revision}" },
                                label = "tabletPanelLyricsSwitch",
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            ) { snap ->
                                if (snap.lines.isNotEmpty()) {
                                    LyricsEnhancedView(
                                        viewModel = viewModel,
                                        isSidebar = true,
                                        textColorOverride = MaterialTheme.colorScheme.onSurface,
                                        linesOverride = snap.lines,
                                        trackKeyOverride = snap.trackKey,
                                    )
                                } else {
                                    ThemedPlainLyricsView(
                                        viewModel = viewModel,
                                        isThemeBg = true,
                                        isSidebar = true,
                                        plainTextOverride = snap.plainText,
                                    )
                                }
                            }
                        }
                    }

                    3 -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            AudioControlDock(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}

/** The panel's header buttons: one glass capsule per side when icon buttons are glass. */
@Composable
private fun PanelToolbarGroup(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    if (glassEnabled(GlassComponent.TOP_BARS)) {
        com.alananasss.kittytune.ui.design.GlassToolbarGroup(content = content)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/**
 * Full Desktop TrackInfoTab implementation for Tablet with complete threaded & guest-aware comments
 */
@Composable
private fun DesktopTrackInfoTabContent(
    viewModel: PlayerViewModel,
    onNavigateToArtist: (Long) -> Unit,
    onSelectTab: ((Int) -> Unit)? = null
) {
    val track = viewModel.uiCurrentTrack ?: return
    val context = LocalContext.current
    val myId = viewModel.currentUserId
    val isGuest = myId == 0L
    val loginToCommentMsg = stringResource(R.string.login_to_comment)
    val loginToInteractMsg = stringResource(R.string.login_to_interact)
    val replyingTo = viewModel.replyingToComment

    val animatedColor by animateColorAsState(
        targetValue = viewModel.backgroundColor,
        animationSpec = tween(durationMillis = 600, easing = LinearEasing),
        label = "bgColor"
    )

    var commentToDelete by remember { mutableStateOf<Comment?>(null) }
    var newCommentText by remember { mutableStateOf("") }

    LaunchedEffect(replyingTo) {
        if (replyingTo != null) {
            val username = replyingTo.user?.username ?: ""
            newCommentText = "@$username: "
        }
    }

    LaunchedEffect(track.id) {
        if (track.id > 0L) {
            viewModel.loadComments(refresh = true, specificTrack = track)
        }
    }

    val organizedComments = remember(viewModel.commentsList.toList()) {
        val list = mutableListOf<Comment>()
        val alreadyNestedIds = mutableSetOf<Long>()
        for (c in viewModel.commentsList) {
            c.replies?.forEach { r -> if (r.id > 0) alreadyNestedIds.add(r.id) }
        }
        val mentionRegex = Regex("""^@([^:\n]+?)(?::\s*|\s+|$)""")
        for (comment in viewModel.commentsList) {
            if (alreadyNestedIds.contains(comment.id)) {
                continue
            }
            if (comment.body.trim().startsWith("@") && list.isNotEmpty()) {
                val match = mentionRegex.find(comment.body.trim())
                val targetUser = match?.groupValues?.getOrNull(1)
                val parentIndex = list.indexOfLast {
                    it.trackTimestamp == comment.trackTimestamp && (targetUser == null || it.user?.username.equals(targetUser, ignoreCase = true))
                }.takeIf { it != -1 } ?: list.indexOfLast {
                    it.trackTimestamp != null && it.trackTimestamp == comment.trackTimestamp
                }.takeIf { it != -1 } ?: list.indexOfLast {
                    targetUser != null && it.user?.username.equals(targetUser, ignoreCase = true)
                }

                if (parentIndex != -1) {
                    val parent = list[parentIndex]
                    val existingReplies = parent.replies ?: emptyList()
                    if (existingReplies.none { it.id == comment.id }) {
                        list[parentIndex] = parent.copy(replies = existingReplies + comment)
                    }
                    continue
                }
            }
            list.add(comment)
        }
        list
    }

    if (commentToDelete != null) {
        AlertDialog(
            onDismissRequest = { commentToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_comment_title)) },
            text = { Text(stringResource(R.string.dialog_delete_comment_msg)) },
            confirmButton = {
                TextButton(
                    onClick = hapticAction(HapticKind.UI) {
                        viewModel.deleteComment(commentToDelete!!)
                        commentToDelete = null
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.btn_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = hapticAction(HapticKind.UI) { commentToDelete = null },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(stringResource(R.string.btn_cancel))
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }

    val isExternalTrack = track.source in listOf("deezer", "tidal", "qobuz", "youtube", "youtube_music", "spotify", "vk") ||
        track.user?.urn?.startsWith("deezer:") == true ||
        track.user?.urn?.startsWith("tidal:") == true ||
        track.user?.urn?.startsWith("qobuz:") == true
    val showStatsRow = !isExternalTrack && (track.playbackCount > 0 || track.likesCount > 0 || track.repostsCount > 0)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 680.dp
        val itemSpacing = if (isCompactHeight) 10.dp else 16.dp
        val topPadding = if (isCompactHeight) 8.dp else 12.dp
        val controlsSpacing = if (isCompactHeight) 8.dp else 16.dp
        val statsVerticalPadding = if (isCompactHeight) 0.dp else 4.dp
        val belowCoverReserve = if (isCompactHeight) {
            if (showStatsRow) 288.dp else 246.dp
        } else {
            340.dp
        }
        val maxArtworkSize = minOf(
            (maxWidth - 32.dp).coerceAtLeast(120.dp),
            (maxHeight - belowCoverReserve).coerceAtLeast(140.dp)
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
            contentPadding = PaddingValues(top = topPadding, bottom = 32.dp)
        ) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = track.fullResArtwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(maxArtworkSize)
                            .shadow(12.dp, RoundedCornerShape(16.dp), spotColor = animatedColor)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .viewableCover(track.fullResArtwork)
                    )
                }
            }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PremiumMarqueeText(
                    text = track.title ?: stringResource(R.string.untitled_track),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .hapticClickable {
                                viewModel.navigateToTrackArtist(track)
                            }
                    ) {
                        Text(
                            text = track.displayArtist.ifBlank { stringResource(R.string.unknown_artist) },
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (track.user?.verified == true) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    val aiResult = viewModel.uiAiDetectionResult
                    com.alananasss.kittytune.ui.player.ai.AiDetectionBadge(
                        result = aiResult,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        onClick = hapticAction(HapticKind.UI) { viewModel.showAiDetectionSheet = true },
                        modifier = Modifier.padding(start = 8.dp)
                    )
                    com.alananasss.kittytune.ui.common.TrackSourceBadge(
                        track = track,
                        resolvedSource = viewModel.currentStreamSource,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }

        if (showStatsRow) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = statsVerticalPadding),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatItem(
                        icon = Icons.Rounded.PlayArrow,
                        count = track.playbackCount
                    )
                    StatItem(
                        icon = Icons.Rounded.Favorite,
                        count = track.likesCount,
                        tint = if (viewModel.uiIsLiked) animatedColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = hapticAction(HapticKind.UI) { viewModel.navigateToTrackDetails(track.id, 0) }
                    )
                    StatItem(
                        icon = Icons.Rounded.Repeat,
                        count = track.repostsCount,
                        onClick = hapticAction(HapticKind.UI) { viewModel.navigateToTrackDetails(track.id, 1) }
                    )
                    StatItem(
                        icon = Icons.AutoMirrored.Rounded.Comment,
                        count = track.commentCount
                    )
                    IconButton(
                        onClick = hapticAction(HapticKind.UI) { viewModel.navigateToTrackDetails(track.id, 0) },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = "Details",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(controlsSpacing)
            ) {
                PlayerProgress(viewModel, MaterialTheme.colorScheme.onSurface)

                PlayerControls(
                    viewModel = viewModel,
                    animatedMainColor = animatedColor,
                    contentColorOverride = MaterialTheme.colorScheme.onSurface,
                    onEffectsClick = {
                        if (onSelectTab != null) onSelectTab(3) else viewModel.showDetailsSheet = true
                    },
                    onQueueClick = {
                        if (onSelectTab != null) onSelectTab(1) else viewModel.showDetailsSheet = true
                    }
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                track.releaseDate?.let { dateStr ->
                    val formattedDate = remember(dateStr) { formatReleaseDate(dateStr) }
                    if (formattedDate.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${stringResource(R.string.detail_release_date)}: $formattedDate",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                track.genre?.let { genre ->
                    Row(
                        modifier = Modifier.hapticClickable { viewModel.navigateToTag(genre) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.detail_genre)}: $genre",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        track.tagList?.let { tagStr ->
            if (tagStr.isNotBlank()) {
                val tags = tagStr.split(" ", ",").filter { it.isNotBlank() }
                if (tags.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tags.forEach { tag ->
                                SuggestionChip(
                                    onClick = hapticAction(HapticKind.UI) { viewModel.navigateToTag(tag.removePrefix("#")) },
                                    label = { Text(tag) }
                                )
                            }
                        }
                    }
                }
            }
        }

        track.description?.let { desc ->
            if (desc.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.menu_comments)} (${track.commentCount ?: organizedComments.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    var isSortMenuExpanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(
                            onClick = hapticAction(HapticKind.UI) { isSortMenuExpanded = true },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(viewModel.commentSort.labelResId),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                        }

                        DropdownMenu(
                            expanded = isSortMenuExpanded,
                            onDismissRequest = { isSortMenuExpanded = false }
                        ) {
                            CommentSort.entries.forEach { sortOption ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(sortOption.labelResId)) },
                                    onClick = hapticAction(HapticKind.UI) {
                                        viewModel.onCommentSortChanged(sortOption)
                                        isSortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                AnimatedVisibility(visible = replyingTo != null && !isGuest) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.comment_replying_to,
                                    "@${replyingTo?.user?.username ?: ""}"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            IconButton(
                                onClick = { viewModel.cancelReplying(); newCommentText = "" },
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                if (isGuest) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .hapticClickable { Toast.makeText(context, loginToCommentMsg, Toast.LENGTH_SHORT).show() }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = loginToCommentMsg,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newCommentText,
                            onValueChange = { newCommentText = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(if (replyingTo != null) "Write a reply..." else stringResource(R.string.add_comment_hint))
                            },
                            singleLine = true,
                            enabled = !viewModel.isPostingComment,
                            shape = RoundedCornerShape(20.dp)
                        )
                        IconButton(
                            onClick = hapticAction(HapticKind.UI) {
                                if (newCommentText.isNotBlank()) {
                                    viewModel.postComment(newCommentText, null)
                                    newCommentText = ""
                                }
                            },
                            shapes = IconButtonDefaults.shapes(),
                            enabled = !viewModel.isPostingComment && newCommentText.isNotBlank(),
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            if (viewModel.isPostingComment) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.chat_send),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (viewModel.isCommentsLoading && organizedComments.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }
        } else if (organizedComments.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.comment_no_comments),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        } else {
            itemsIndexed(organizedComments, key = { _, comment -> comment.id }) { index, comment ->
                if (index >= organizedComments.size - 2 && !viewModel.isCommentsLoading && viewModel.commentNextHref != null) {
                    LaunchedEffect(index) {
                        viewModel.loadComments(refresh = false)
                    }
                }

                CommentItemUI(
                    comment = comment,
                    viewModel = viewModel,
                    myId = myId,
                    isGuest = isGuest,
                    isReply = false,
                    onDeleteComment = { commentToDelete = it },
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }

            if (viewModel.isCommentsLoading && organizedComments.isNotEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun StatItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Int?,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        Text(
            text = formatCount(count ?: 0),
            style = MaterialTheme.typography.labelMedium,
            color = tint
        )
    }
}

private fun formatCount(count: Int): String {
    return when {
        count >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format(Locale.getDefault(), "%.1fK", count / 1_000.0)
        else -> NumberFormat.getNumberInstance(Locale.getDefault()).format(count)
    }
}

@Composable
private fun TabletQueueList(
    viewModel: PlayerViewModel,
    onNavigateToArtist: (Long) -> Unit,
    onOpenExpandedQueue: () -> Unit
) {
    val view = LocalView.current
    val listState = rememberLazyListState()
    val queue = viewModel.uiQueueState
    val keys = remember(queue) { queueItemKeys(queue) }
    val currentIndex = viewModel.uiCurrentQueueIndex
    val currentTrack = viewModel.uiCurrentTrack

    val reorderableState = rememberReorderableLazyListState(
        lazyListState = listState,
        onMove = { from, to ->
            viewModel.moveQueueItem(from.index, to.index)
            view.performAppHaptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        }
    )

    AnchorCurrentQueueItem(
        listState = listState,
        currentIndex = currentIndex,
        currentTrackId = currentTrack?.id,
        currentKey = keys.getOrNull(currentIndex),
        targetIndex = (currentIndex - 2).coerceAtLeast(0)
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "${stringResource(R.string.player_queue)} (${queue.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (queue.isNotEmpty()) {
                    val totalDuration = remember(queue) {
                        val sumMs = queue.sumOf { it.actualDurationMs }
                        if (sumMs > 0) makeTimeString(sumMs) else null
                    }
                    totalDuration?.let { dur ->
                        Text(
                            text = dur,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { viewModel.toggleShuffle() },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.btn_shuffle),
                        tint = if (viewModel.uiShuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(Modifier.width(4.dp))

                IconButton(
                    onClick = onOpenExpandedQueue,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = stringResource(R.string.slot_queue),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                    Text(
                        text = stringResource(R.string.player_queue),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                itemsIndexed(
                    items = queue,
                    key = { index, _ -> keys[index] }
                ) { index, trackItem ->
                    ReorderableItem(
                        state = reorderableState,
                        key = keys[index],
                        animateItemModifier = Modifier,
                    ) { isDragging ->
                        val isCurrent = index == currentIndex
                        val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "elevation")
                        val backgroundColor = when {
                            isDragging -> MaterialTheme.colorScheme.surfaceContainerHighest
                            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = backgroundColor,
                            shadowElevation = elevation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { viewModel.skipToQueueItem(index) },
                                    onLongClick = {
                                        view.performAppHaptic(HapticFeedbackConstants.LONG_PRESS)
                                        viewModel.showTrackOptions(trackItem, fromPlayer = true, queueIndex = index)
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = trackItem.artworkUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                    if (isCurrent && viewModel.uiIsPlaying) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.Black.copy(alpha = 0.4f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            SoundWaveIndicator(color = Color.White)
                                        }
                                    }
                                }

                                Spacer(Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = trackItem.title ?: stringResource(R.string.untitled_track),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.hapticClickable {
                                            viewModel.navigateToTrackArtist(trackItem)
                                        }
                                    ) {
                                        Text(
                                            text = trackItem.user?.username ?: stringResource(R.string.unknown_artist),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (trackItem.user?.verified == true) {
                                            Spacer(Modifier.width(3.dp))
                                            Icon(
                                                Icons.Rounded.Verified,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }

                                trackItem.actualDurationMs.takeIf { it > 0 }?.let { durMs ->
                                    Text(
                                        text = makeTimeString(durMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { viewModel.showTrackOptions(trackItem, fromPlayer = true, queueIndex = index) },
                                    shapes = IconButtonDefaults.shapes(),
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = stringResource(R.string.btn_options),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = stringResource(R.string.desc_move),
                                    tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = 0.4f
                                    ),
                                    modifier = Modifier
                                        .size(28.dp)
                                        .draggableHandle(
                                            onDragStarted = {
                                                view.performAppHaptic(HapticFeedbackConstants.LONG_PRESS)
                                            },
                                            onDragStopped = {
                                                view.performAppHaptic(HapticFeedbackConstants.GESTURE_END)
                                            }
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatReleaseDate(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val date = runCatching { java.time.Instant.parse(raw).let { java.util.Date.from(it) } }.getOrNull()
        ?: runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).parse(raw)
        }.getOrNull()
        ?: runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).parse(raw)
        }.getOrNull()
        ?: runCatching {
            java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss Z", java.util.Locale.US).parse(raw)
        }.getOrNull()
        ?: runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(raw) }.getOrNull()
        ?: return raw

    val displayFormat = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.getDefault())
    return displayFormat.format(date)
}
