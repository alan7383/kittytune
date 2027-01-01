package com.alananasss.kittytune.ui.track

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Copyright
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import com.alananasss.kittytune.ui.common.ShimmerBox
import com.alananasss.kittytune.ui.common.ShimmerCircle
import com.alananasss.kittytune.ui.common.ShimmerHost
import com.alananasss.kittytune.ui.common.ShimmerLine
import com.alananasss.kittytune.ui.common.ShimmerPill
import com.alananasss.kittytune.ui.common.ShimmerShape
import com.alananasss.kittytune.ui.common.ShimmerTone
import com.alananasss.kittytune.ui.common.shimmerGroupShape
import com.alananasss.kittytune.ui.common.shimmerSubtitleFraction
import com.alananasss.kittytune.ui.common.shimmerTitleFraction
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.GoPlusBadge
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.ui.common.viewableCover
import com.alananasss.kittytune.ui.library.TrackListItem
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.player.TrackArtistText
import com.alananasss.kittytune.ui.profile.ArtistAvatar
import com.alananasss.kittytune.ui.profile.ReleaseDate
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.makeTimeString
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val SLOW_SORT_THRESHOLD_MS = 5_000L
private val TWO_COLUMN_BREAKPOINT = 760.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackDetailScreen(
    trackId: Long,
    initialTab: Int = 0,
    onBackClick: () -> Unit,
    onNavigate: (String) -> Unit,
    playerViewModel: PlayerViewModel,
    detailViewModel: TrackDetailViewModel = viewModel()
) {
    val pagerState = rememberPagerState(initialPage = initialTab.coerceIn(0, 3)) { 4 }
    val scope = rememberCoroutineScope()
    val tabs = listOf(
        stringResource(R.string.detail_likers),
        stringResource(R.string.detail_reposters),
        stringResource(R.string.detail_in_playlists),
        stringResource(R.string.detail_related),
    )

    LaunchedEffect(trackId) {
        detailViewModel.loadTrackDetails(trackId)
    }

    val track = detailViewModel.track

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        stringResource(R.string.detail_track_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = onBackClick,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.btn_close))
                    }
                }
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = detailViewModel.isLoading || track == null,
            transitionSpec = {
                (fadeIn(tween(280)) + scaleIn(tween(280), initialScale = 0.97f))
                    .togetherWith(fadeOut(tween(180)))
            },
            label = "trackDetailContent",
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) { isLoadingState ->
            if (isLoadingState) {
                TrackDetailShimmer()
            } else {
                val safeTrack = track!!
                val detailTabs = listOf(
                    DetailTab(Icons.Rounded.Favorite, tabs[0], safeTrack.likesCount),
                    DetailTab(Icons.Rounded.Repeat, tabs[1], safeTrack.repostsCount),
                    DetailTab(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        tabs[2],
                        detailViewModel.inPlaylists.size.takeIf { it > 0 },
                    ),
                    DetailTab(Icons.Rounded.AutoAwesome, tabs[3], null),
                )
                val selectTab: (Int) -> Unit = { index ->
                    scope.launch { pagerState.animateScrollToPage(index) }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isTwoColumn = maxWidth >= TWO_COLUMN_BREAKPOINT

                    if (isTwoColumn) {
                        val leftPaneWidth = if (maxWidth >= 1020.dp) 360.dp else 312.dp
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(leftPaneWidth)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 180.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TrackDetailHeroCard(
                                    track = safeTrack,
                                    trackAlbum = detailViewModel.trackAlbum,
                                    playerViewModel = playerViewModel,
                                    onNavigate = onNavigate,
                                    onSelectTab = selectTab,
                                    horizontalPadding = 0.dp,
                                )
                                TrackAboutSection(
                                    track = safeTrack,
                                    trackAlbum = detailViewModel.trackAlbum,
                                    onNavigate = onNavigate,
                                    initialExpanded = true,
                                    horizontalPadding = 0.dp,
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                DetailConnectedTabs(
                                    selected = pagerState.currentPage,
                                    tabs = detailTabs,
                                    onSelect = selectTab,
                                    horizontalPadding = 0.dp,
                                )
                                TrackDetailPager(
                                    pagerState = pagerState,
                                    detailViewModel = detailViewModel,
                                    playerViewModel = playerViewModel,
                                    onNavigate = onNavigate,
                                    listHorizontalPadding = 0.dp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        // ── Phone / Narrow: Collapsing Hero Card + Pinned Tabs on Scroll ──
                        var headerHeightPx by remember(safeTrack.id) { mutableIntStateOf(0) }
                        var headerOffsetPx by remember(safeTrack.id) { mutableFloatStateOf(0f) }

                        val nestedScrollConnection = remember {
                            object : NestedScrollConnection {
                                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                    if (available.y < 0f && headerHeightPx > 0) {
                                        val prev = headerOffsetPx
                                        val next = (prev + available.y).coerceIn(-headerHeightPx.toFloat(), 0f)
                                        val consumed = next - prev
                                        if (consumed != 0f) {
                                            headerOffsetPx = next
                                            return Offset(0f, consumed)
                                        }
                                    }
                                    return Offset.Zero
                                }

                                override fun onPostScroll(
                                    consumed: Offset,
                                    available: Offset,
                                    source: NestedScrollSource,
                                ): Offset {
                                    if (available.y > 0f && headerOffsetPx < 0f) {
                                        val prev = headerOffsetPx
                                        val next = (prev + available.y).coerceIn(-headerHeightPx.toFloat(), 0f)
                                        val used = next - prev
                                        if (used != 0f) {
                                            headerOffsetPx = next
                                            return Offset(0f, used)
                                        }
                                    }
                                    return Offset.Zero
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(nestedScrollConnection),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clipToBounds()
                                    .layout { measurable, constraints ->
                                        val placeable = measurable.measure(constraints)
                                        val visibleH = (placeable.height + headerOffsetPx.roundToInt()).coerceAtLeast(0)
                                        layout(placeable.width, visibleH) {
                                            placeable.placeRelative(0, headerOffsetPx.roundToInt())
                                        }
                                    }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onSizeChanged { size ->
                                            headerHeightPx = size.height
                                            headerOffsetPx = headerOffsetPx.coerceIn(-size.height.toFloat(), 0f)
                                        }
                                ) {
                                    TrackDetailHeroCard(
                                        track = safeTrack,
                                        trackAlbum = detailViewModel.trackAlbum,
                                        playerViewModel = playerViewModel,
                                        onNavigate = onNavigate,
                                        onSelectTab = selectTab,
                                        horizontalPadding = 16.dp,
                                    )
                                    TrackAboutSection(
                                        track = safeTrack,
                                        trackAlbum = detailViewModel.trackAlbum,
                                        onNavigate = onNavigate,
                                        initialExpanded = false,
                                        horizontalPadding = 16.dp,
                                    )
                                }
                            }

                            DetailConnectedTabs(
                                selected = pagerState.currentPage,
                                tabs = detailTabs,
                                onSelect = selectTab,
                                horizontalPadding = 16.dp,
                            )

                            TrackDetailPager(
                                pagerState = pagerState,
                                detailViewModel = detailViewModel,
                                playerViewModel = playerViewModel,
                                onNavigate = onNavigate,
                                listHorizontalPadding = 16.dp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackDetailPager(
    pagerState: PagerState,
    detailViewModel: TrackDetailViewModel,
    playerViewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
    listHorizontalPadding: Dp,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(
        state = pagerState,
        modifier = modifier,
    ) { page ->
        when (page) {
            0 -> UserList(
                users = detailViewModel.likers,
                onNavigate = onNavigate,
                onLoadMore = { detailViewModel.loadMoreLikers() },
                isLoadingMore = detailViewModel.isLikersLoadingMore,
                isSortedByFollowers = detailViewModel.isUsersSortedByFollowers,
                onToggleSort = { detailViewModel.toggleUsersSort() },
                onSelectSortByFollowers = { detailViewModel.setUsersSortByFollowers(it) },
                isSortLoading = detailViewModel.isUsersSortLoading,
                sortStartedAtMs = detailViewModel.usersSortStartedAtMs,
                sortScannedCount = detailViewModel.usersSortScannedCount,
                horizontalPadding = listHorizontalPadding,
            )
            1 -> UserList(
                users = detailViewModel.reposters,
                onNavigate = onNavigate,
                onLoadMore = { detailViewModel.loadMoreReposters() },
                isLoadingMore = detailViewModel.isRepostersLoadingMore,
                isSortedByFollowers = detailViewModel.isUsersSortedByFollowers,
                onToggleSort = { detailViewModel.toggleUsersSort() },
                onSelectSortByFollowers = { detailViewModel.setUsersSortByFollowers(it) },
                isSortLoading = detailViewModel.isUsersSortLoading,
                sortStartedAtMs = detailViewModel.usersSortStartedAtMs,
                sortScannedCount = detailViewModel.usersSortScannedCount,
                horizontalPadding = listHorizontalPadding,
            )
            2 -> PlaylistList(
                playlists = detailViewModel.inPlaylists,
                onNavigate = onNavigate,
                onLoadMore = { detailViewModel.loadMorePlaylists() },
                isLoadingMore = detailViewModel.isPlaylistsLoadingMore,
                isSortedByLikes = detailViewModel.isPlaylistsSortedByLikes,
                onToggleSort = { detailViewModel.toggleSortPlaylists() },
                onSelectSortByLikes = { detailViewModel.setPlaylistsSortByLikes(it) },
                isSortLoading = detailViewModel.isPlaylistsSortLoading,
                sortStartedAtMs = detailViewModel.playlistsSortStartedAtMs,
                sortScannedCount = detailViewModel.playlistsSortScannedCount,
                horizontalPadding = listHorizontalPadding,
            )
            3 -> TrackList(
                tracks = detailViewModel.relatedTracks,
                playerViewModel = playerViewModel,
                onLoadMore = { detailViewModel.loadMoreRelated() },
                isLoadingMore = detailViewModel.isRelatedLoadingMore,
                horizontalPadding = listHorizontalPadding,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TrackDetailHeroCard(
    track: Track,
    trackAlbum: Playlist?,
    playerViewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
    onSelectTab: (Int) -> Unit,
    horizontalPadding: Dp = 16.dp,
) {
    val cs = MaterialTheme.colorScheme
    val likedTracks by LikeRepository.likedTracks.collectAsState()
    val isLiked = remember(track.id, likedTracks) { LikeRepository.isTrackLiked(track.id) }
    val isThisPlaying = playerViewModel.uiCurrentTrack?.id == track.id && playerViewModel.isPlaying

    val releaseDateText = remember(track.id, track.releaseDate, track.createdAt) {
        ReleaseDate.shortText(track.releaseDate ?: track.createdAt)
    }
    val durationText = remember(track.id, track.durationMs, track.fullDuration) {
        val ms = track.actualDurationMs
        if (ms > 0L) makeTimeString(ms) else ""
    }
    val genre = track.genre?.trim()?.takeIf { it.isNotEmpty() }
    val albumTitle = trackAlbum?.title?.takeIf { it.isNotBlank() }
        ?: track.publisherMetadata?.albumTitle?.takeIf { it.isNotBlank() }
        ?: track.publisherMetadata?.releaseTitle?.takeIf { it.isNotBlank() && !it.equals(track.title, ignoreCase = true) }
    val albumNavTarget = trackAlbum?.id?.toString()
        ?: track.publisherMetadata?.albumId?.takeIf { it.isNotBlank() }

    val cardShape = RoundedCornerShape(28.dp)
    val gradientStart = cs.secondaryContainer
    val gradientEnd = lerp(cs.secondaryContainer, cs.surfaceContainerHigh, 0.48f)
    val watermarkShape = MaterialShapes.SoftBurst.toShape()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .clip(cardShape)
            .background(Brush.linearGradient(listOf(gradientStart, gradientEnd)))
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 40.dp, y = (-36).dp)
                .size(148.dp)
                .clip(watermarkShape)
                .background(cs.onSecondaryContainer.copy(alpha = 0.08f))
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (releaseDateText.isNotEmpty()) {
                    HeroMetaPill(icon = Icons.Rounded.Event, label = releaseDateText)
                }
                if (durationText.isNotEmpty()) {
                    HeroMetaPill(icon = Icons.Rounded.Schedule, label = durationText)
                }
                if (genre != null) {
                    HeroMetaPill(
                        icon = Icons.Rounded.MusicNote,
                        label = genre,
                        accentIcon = true,
                        onClick = { onNavigate("tag:$genre") },
                    )
                }
                if (albumTitle != null) {
                    HeroMetaPill(
                        icon = Icons.Rounded.Album,
                        label = albumTitle,
                        accentIcon = albumNavTarget != null,
                        onClick = albumNavTarget?.let { dest -> { onNavigate(dest) } },
                    )
                }
                if (track.publisherMetadata?.explicit == true) {
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerLow,
                        contentColor = cs.onSurface,
                    ) {
                        Text(
                            text = "E",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                }
                if (track.isGoPlus) {
                    GoPlusBadge(compact = true)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val coverShape = RoundedCornerShape(20.dp)
                AsyncImage(
                    model = track.fullResArtwork,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(92.dp)
                        .clip(coverShape)
                        .border(2.dp, cs.onSecondaryContainer.copy(alpha = 0.14f), coverShape)
                        .background(cs.surfaceContainerLow)
                        .viewableCover(track.fullResArtwork),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = track.title.orEmpty(),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.35).sp,
                        ),
                        color = cs.onSecondaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        TrackArtistText(
                            track = track,
                            viewModel = playerViewModel,
                            text = track.displayArtist.ifBlank { track.user?.username.orEmpty() },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSecondaryContainer.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (track.user?.verified == true) {
                            Icon(
                                Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainerLow,
                contentColor = cs.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (track.playbackCount > 0) {
                            TrayStatChip(
                                icon = Icons.Rounded.PlayArrow,
                                value = compactCount(track.playbackCount.toLong()),
                            )
                        }
                        if (track.likesCount > 0) {
                            TrayStatChip(
                                icon = Icons.Rounded.Favorite,
                                value = compactCount(track.likesCount.toLong()),
                                onClick = { onSelectTab(0) },
                            )
                        }
                        if (track.repostsCount > 0) {
                            TrayStatChip(
                                icon = Icons.Rounded.Repeat,
                                value = compactCount(track.repostsCount.toLong()),
                                onClick = { onSelectTab(1) },
                            )
                        }
                        if (track.commentCount > 0) {
                            TrayStatChip(
                                icon = Icons.Rounded.ChatBubble,
                                value = compactCount(track.commentCount.toLong()),
                                onClick = { playerViewModel.openComments(track) },
                            )
                        }
                        com.alananasss.kittytune.ui.player.TrackHonoursPills(playerViewModel, track)
                        com.alananasss.kittytune.ui.player.TrackSupportPill(playerViewModel, track)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val likeBg = animatePaletteColor(
                            selected = isLiked,
                            selectedColor = cs.primaryContainer,
                            unselectedColor = cs.surfaceContainerHigh,
                            label = "heroLikeBg",
                        )
                        val likeFg = animatePaletteColor(
                            selected = isLiked,
                            selectedColor = cs.onPrimaryContainer,
                            unselectedColor = cs.onSurfaceVariant,
                            label = "heroLikeFg",
                        )
                        FilledTonalIconButton(
                            onClick = hapticAction(HapticKind.UI) { playerViewModel.toggleTrackLike(track) },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = likeBg,
                                contentColor = likeFg,
                            ),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (isLiked) stringResource(R.string.action_unlike) else stringResource(R.string.player_like_action),
                                modifier = Modifier.size(19.dp),
                            )
                        }

                        SplitButtonLayout(
                            leadingButton = {
                                SplitButtonDefaults.LeadingButton(
                                    onClick = hapticAction(HapticKind.UI) {
                                        if (isThisPlaying) playerViewModel.togglePlayPause()
                                        else playerViewModel.playPlaylist(listOf(track), 0)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = cs.primary,
                                        contentColor = cs.onPrimary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (isThisPlaying) stringResource(R.string.btn_pause) else stringResource(R.string.btn_play),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            },
                            trailingButton = {
                                SplitButtonDefaults.TrailingButton(
                                    checked = false,
                                    onCheckedChange = { playerViewModel.showTrackOptions(track) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = cs.primary,
                                        contentColor = cs.onPrimary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetaPill(
    icon: ImageVector,
    label: String,
    accentIcon: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerLow.copy(alpha = 0.92f),
        contentColor = cs.onSurface,
        modifier = Modifier
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.hapticClickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accentIcon) cs.primary else cs.onSurfaceVariant,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TrayStatChip(
    icon: ImageVector,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
        modifier = Modifier
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.hapticClickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(13.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackAboutSection(
    track: Track,
    trackAlbum: Playlist?,
    onNavigate: (String) -> Unit,
    initialExpanded: Boolean = false,
    horizontalPadding: Dp = 16.dp,
) {
    val tags = remember(track.id, track.tagList) { parseTrackTags(track.tagList) }
    val description = track.description?.trim()?.takeIf { it.isNotEmpty() }
    val label = track.labelName?.trim()?.takeIf { it.isNotEmpty() }
        ?: track.publisherMetadata?.publisher?.trim()?.takeIf { it.isNotEmpty() }
    val isrc = track.publisherMetadata?.isrc?.trim()?.takeIf { it.isNotEmpty() }
    val copyright = track.publisherMetadata?.pLine?.trim()?.takeIf { it.isNotEmpty() }
        ?: track.publisherMetadata?.cLine?.trim()?.takeIf { it.isNotEmpty() }
    val license = remember(track.id, track.license) { formatTrackLicense(track.license) }
    val releasedText = remember(track.id, track.releaseDate) { ReleaseDate.shortText(track.releaseDate) }
    val uploadedText = remember(track.id, track.createdAt) { ReleaseDate.shortText(track.createdAt) }
    val showSeparateUploadDate = uploadedText.isNotEmpty() && uploadedText != releasedText && releasedText.isNotEmpty()

    val hasExtraInfo = description != null || tags.isNotEmpty() || label != null ||
        isrc != null || copyright != null || license != null || showSeparateUploadDate
    if (!hasExtraInfo) return

    var expanded by remember(track.id, initialExpanded) { mutableStateOf(initialExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
        label = "aboutChevron",
    )

    val previewHint = remember(tags, label, description, license) {
        when {
            tags.isNotEmpty() -> tags.take(3).joinToString(" · ") { "#$it" }
            label != null -> label
            description != null -> description.lineSequence().firstOrNull { it.isNotBlank() }?.take(56).orEmpty()
            license != null -> license
            else -> ""
        }
    }

    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hapticClickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = cs.primary, modifier = Modifier.size(17.dp))
                Text(
                    text = stringResource(R.string.detail_about_track),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                )
                if (!expanded && previewHint.isNotEmpty()) {
                    Text(
                        text = previewHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) + fadeIn(tween(180)),
                exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 480f)) + fadeOut(tween(140)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (description != null) {
                        SelectionContainer {
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface.copy(alpha = 0.88f),
                                maxLines = 10,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val releasedLabel = stringResource(R.string.detail_released)
                    val uploadedLabel = stringResource(R.string.detail_uploaded)
                    val albumLabel = stringResource(R.string.release_kind_album)
                    val labelLabel = stringResource(R.string.detail_label)
                    val licenseLabel = stringResource(R.string.detail_license)

                    val facts = buildList {
                        if (releasedText.isNotEmpty()) add(Triple(Icons.Rounded.Event, releasedLabel, releasedText))
                        if (showSeparateUploadDate) add(Triple(Icons.Rounded.Schedule, uploadedLabel, uploadedText))
                        trackAlbum?.title?.takeIf { it.isNotBlank() }?.let {
                            add(Triple(Icons.Rounded.Album, albumLabel, it))
                        }
                        label?.let { add(Triple(Icons.Rounded.MusicNote, labelLabel, it)) }
                        license?.let { add(Triple(Icons.Rounded.Copyright, licenseLabel, it)) }
                        isrc?.let { add(Triple(Icons.Rounded.Tag, "ISRC", it)) }
                    }
                    if (facts.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            facts.forEach { (icon, title, value) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.surfaceContainerLow,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                        )
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (copyright != null) {
                        Text(
                            text = copyright,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }

                    if (tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            tags.take(10).forEach { tag ->
                                Surface(
                                    shape = CircleShape,
                                    color = cs.secondaryContainer.copy(alpha = 0.72f),
                                    contentColor = cs.onSecondaryContainer,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .hapticClickable { onNavigate("tag:$tag") },
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class DetailTab(val icon: ImageVector, val label: String, val count: Int?)

@Composable
private fun DetailConnectedTabs(
    selected: Int,
    tabs: List<DetailTab>,
    onSelect: (Int) -> Unit,
    horizontalPadding: Dp = 16.dp,
) {
    val indices = remember(tabs.size) { List(tabs.size) { it } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        ExpressiveConnectedButtonGroup(
            options = indices,
            selectedOption = selected,
            onOptionSelected = onSelect,
            fillMaxWidth = false,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            uncheckedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconSpacing = 5.dp,
            iconProvider = { idx ->
                Icon(tabs[idx].icon, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            labelProvider = { idx ->
                val tab = tabs[idx]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (idx == selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    if (tab.count != null && tab.count > 0) {
                        Text(
                            text = compactCount(tab.count.toLong()),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SlowSortNoticeCard(
    visible: Boolean,
    bodyText: String,
    horizontalPadding: Dp,
    onSwitchToRecent: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) + fadeIn(tween(220)),
        exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 460f)) + fadeOut(tween(150)),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 4.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cs.secondaryContainer,
                        contentColor = cs.onSecondaryContainer,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.HourglassTop, contentDescription = null, modifier = Modifier.size(17.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.detail_slow_sort_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        Text(
                            text = bodyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        onClick = hapticAction(HapticKind.UI, onSwitchToRecent),
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.detail_slow_sort_switch_recent),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private fun groupedCardShape(index: Int, totalCount: Int): RoundedCornerShape = when {
    totalCount <= 1 -> RoundedCornerShape(22.dp)
    index == 0 -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == totalCount - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
    else -> RoundedCornerShape(6.dp)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UserList(
    users: List<User>,
    onNavigate: (String) -> Unit,
    onLoadMore: () -> Unit,
    isLoadingMore: Boolean,
    isSortedByFollowers: Boolean? = null,
    onToggleSort: () -> Unit = {},
    isSortLoading: Boolean = false,
    onSelectSortByFollowers: ((Boolean) -> Unit)? = null,
    sortStartedAtMs: Long? = null,
    sortScannedCount: Int = 0,
    horizontalPadding: Dp = 16.dp,
) {
    var showSlowNotice by remember { mutableStateOf(false) }

    LaunchedEffect(isSortLoading, sortStartedAtMs) {
        if (!isSortLoading) {
            showSlowNotice = false
            return@LaunchedEffect
        }
        val elapsed = sortStartedAtMs?.let { System.currentTimeMillis() - it } ?: 0L
        val remaining = (SLOW_SORT_THRESHOLD_MS - elapsed).coerceAtLeast(0L)
        if (remaining > 0L) delay(remaining)
        showSlowNotice = true
    }

    if (users.isEmpty() && !isLoadingMore && !isSortLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.detail_no_one_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else Column(Modifier.fillMaxSize()) {
        if (isSortedByFollowers != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ExpressiveConnectedButtonGroup(
                    options = listOf(true, false),
                    selectedOption = isSortedByFollowers,
                    onOptionSelected = { target ->
                        if (onSelectSortByFollowers != null) onSelectSortByFollowers(target)
                        else if (target != isSortedByFollowers) onToggleSort()
                    },
                    fillMaxWidth = false,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    uncheckedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    iconSpacing = 5.dp,
                    iconProvider = { byFollowers ->
                        Icon(
                            if (byFollowers) Icons.AutoMirrored.Rounded.TrendingUp else Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    labelProvider = { byFollowers ->
                        Text(
                            text = if (byFollowers) stringResource(R.string.detail_sort_followers) else stringResource(R.string.detail_sort_recent),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    },
                )
                if (isSortLoading) {
                    ContainedLoadingIndicator(modifier = Modifier.size(22.dp))
                }
            }

            SlowSortNoticeCard(
                visible = showSlowNotice && isSortLoading && isSortedByFollowers,
                bodyText = stringResource(R.string.detail_slow_sort_users_body, maxOf(sortScannedCount, users.size)),
                horizontalPadding = horizontalPadding,
                onSwitchToRecent = {
                    if (onSelectSortByFollowers != null) onSelectSortByFollowers(false)
                    else if (isSortedByFollowers) onToggleSort()
                },
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 6.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.weight(1f),
        ) {
            itemsIndexed(users, key = { _, user -> user.id }) { index, user ->
                if (index >= users.size - 5) {
                    LaunchedEffect(users.size, isLoadingMore) { onLoadMore() }
                }

                val shape = groupedCardShape(index, users.size)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .hapticClickable { onNavigate("profile:${user.numericId}") }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isSortedByFollowers == true && index < 3) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(24.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }

                    ArtistAvatar(avatarUrl = user.avatarUrl, modifier = Modifier.size(46.dp).clip(CircleShape))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = user.username ?: stringResource(R.string.unknown_artist),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (user.verified) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        Text(
                            text = "${compactCount(user.followersCount.toLong())} ${stringResource(R.string.profile_followers)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }

                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (isLoadingMore) {
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        ContainedLoadingIndicator(modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistList(
    playlists: List<Playlist>,
    onNavigate: (String) -> Unit,
    onLoadMore: () -> Unit,
    isLoadingMore: Boolean,
    isSortedByLikes: Boolean,
    onToggleSort: () -> Unit,
    isSortLoading: Boolean = false,
    onSelectSortByLikes: ((Boolean) -> Unit)? = null,
    sortStartedAtMs: Long? = null,
    sortScannedCount: Int = 0,
    horizontalPadding: Dp = 16.dp,
) {
    var showSlowNotice by remember { mutableStateOf(false) }

    LaunchedEffect(isSortLoading, sortStartedAtMs) {
        if (!isSortLoading) {
            showSlowNotice = false
            return@LaunchedEffect
        }
        val elapsed = sortStartedAtMs?.let { System.currentTimeMillis() - it } ?: 0L
        val remaining = (SLOW_SORT_THRESHOLD_MS - elapsed).coerceAtLeast(0L)
        if (remaining > 0L) delay(remaining)
        showSlowNotice = true
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveConnectedButtonGroup(
                options = listOf(false, true),
                selectedOption = isSortedByLikes,
                onOptionSelected = { target ->
                    if (onSelectSortByLikes != null) onSelectSortByLikes(target)
                    else if (target != isSortedByLikes) onToggleSort()
                },
                fillMaxWidth = false,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                uncheckedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                iconSpacing = 5.dp,
                iconProvider = { byLikes ->
                    Icon(
                        if (byLikes) Icons.Rounded.LocalFireDepartment else Icons.Rounded.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
                labelProvider = { byLikes ->
                    Text(
                        text = if (byLikes) stringResource(R.string.detail_sort_popular) else stringResource(R.string.detail_sort_recent),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                },
            )
            if (isSortLoading) {
                ContainedLoadingIndicator(modifier = Modifier.size(22.dp))
            }
        }

        SlowSortNoticeCard(
            visible = showSlowNotice && isSortLoading && isSortedByLikes,
            bodyText = stringResource(R.string.detail_slow_sort_playlists_body, maxOf(sortScannedCount, playlists.size)),
            horizontalPadding = horizontalPadding,
            onSwitchToRecent = {
                if (onSelectSortByLikes != null) onSelectSortByLikes(false)
                else if (isSortedByLikes) onToggleSort()
            },
        )

        if (playlists.isEmpty() && !isLoadingMore && !isSortLoading) {
            Box(Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.detail_no_public_playlist), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 6.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(playlists, key = { _, playlist -> playlist.id }) { index, playlist ->
                    if (index >= playlists.size - 5) {
                        LaunchedEffect(playlists.size, isLoadingMore, isSortLoading) { onLoadMore() }
                    }

                    val shape = groupedCardShape(index, playlists.size)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .hapticClickable { onNavigate("${playlist.id}") }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = playlist.fullResArtwork,
                            contentDescription = null,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentScale = ContentScale.Crop,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.title ?: stringResource(R.string.lib_playlists),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val trackCount = playlist.trackCount ?: 0
                            Text(
                                text = pluralStringResource(R.plurals.playlist_num_tracks, trackCount, trackCount) +
                                    " · " + stringResource(R.string.playlist_by_user, playlist.user?.username ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val likes = playlist.likesCount ?: 0
                        if (likes > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = compactCount(likes.toLong()),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
                if (isLoadingMore || (isSortLoading && playlists.isEmpty())) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            ContainedLoadingIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackList(
    tracks: List<Track>,
    playerViewModel: PlayerViewModel,
    onLoadMore: () -> Unit,
    isLoadingMore: Boolean,
    horizontalPadding: Dp = 16.dp,
) {
    val downloadProgress by DownloadManager.downloadProgress.collectAsState()
    val downloadedIds by DownloadManager.downloadedIds.collectAsState()

    if (tracks.isEmpty() && !isLoadingMore) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.detail_no_similar), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        LazyColumn(contentPadding = PaddingValues(bottom = 180.dp)) {
            item {
                val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
                val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                Row(
                    modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    Button(
                        onClick = hapticAction(HapticKind.UI) { playerViewModel.playPlaylist(tracks, 0) },
                        shapes = ButtonDefaults.shapes(
                            shape = leadingShapes.shape,
                            pressedShape = leadingShapes.pressedShape,
                        ),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_play), fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = hapticAction(HapticKind.UI) { playerViewModel.playPlaylist(tracks.shuffled(), 0) },
                        shapes = ButtonDefaults.shapes(
                            shape = trailingShapes.shape,
                            pressedShape = trailingShapes.pressedShape,
                        ),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_shuffle), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            itemsIndexed(tracks) { index, track ->
                if (index >= tracks.size - 5) {
                    LaunchedEffect(tracks.size, isLoadingMore) { onLoadMore() }
                }

                val progress = downloadProgress[track.id]
                val isDownloading = progress != null
                val isDownloaded = remember(track.id, downloadedIds) {
                    downloadedIds.contains(track.id)
                }

                TrackListItem(
                    track = track,
                    currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                    index = index,
                    isDownloading = isDownloading,
                    isDownloaded = isDownloaded,
                    downloadProgress = progress ?: 0,
                    onClick = hapticAction(HapticKind.UI) { playerViewModel.playPlaylist(tracks, index) },
                    onOptionClick = hapticAction(HapticKind.UI) { playerViewModel.showTrackOptions(track) },
                )
            }
            if (isLoadingMore) {
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        ContainedLoadingIndicator(modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

private val QUOTED_TAG_REGEX = Regex("\"([^\"]+)\"|(\\S+)")

internal fun parseTrackTags(tagList: String?): List<String> {
    if (tagList.isNullOrBlank()) return emptyList()
    return QUOTED_TAG_REGEX.findAll(tagList)
        .map { match -> match.groupValues[1].ifEmpty { match.groupValues[2] }.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .toList()
}

internal fun formatTrackLicense(raw: String?): String? {
    val clean = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when (clean) {
        "all-rights-reserved" -> "All rights reserved"
        "cc-by" -> "CC BY"
        "cc-by-sa" -> "CC BY-SA"
        "cc-by-nd" -> "CC BY-ND"
        "cc-by-nc" -> "CC BY-NC"
        "cc-by-nc-sa" -> "CC BY-NC-SA"
        "cc-by-nc-nd" -> "CC BY-NC-ND"
        "no-rights-reserved" -> "CC0 Public Domain"
        else -> raw.trim().replace('-', ' ').replaceFirstChar { it.uppercase() }
    }
}

private fun compactCount(value: Long): String {
    return when {
        value >= 1_000_000_000L -> String.format(java.util.Locale.getDefault(), "%.1fB", value / 1_000_000_000.0)
        value >= 1_000_000L -> String.format(java.util.Locale.getDefault(), "%.1fM", value / 1_000_000.0)
        value >= 1_000L -> String.format(java.util.Locale.getDefault(), "%.1fK", value / 1_000.0)
        else -> java.text.NumberFormat.getNumberInstance(java.util.Locale.getDefault()).format(value)
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrackDetailShimmer() {
    ShimmerHost(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isTwoColumn = maxWidth >= TWO_COLUMN_BREAKPOINT
            if (isTwoColumn) {
                val leftPaneWidth = if (maxWidth >= 1020.dp) 360.dp else 312.dp
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .width(leftPaneWidth)
                            .padding(top = 4.dp),
                    ) {
                        TrackDetailHeroShimmer(horizontalPadding = 0.dp)
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        TrackDetailTabsShimmer(horizontalPadding = 0.dp)
                        GroupedUserListShimmer(horizontalPadding = 0.dp, count = 8)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    TrackDetailHeroShimmer(horizontalPadding = 16.dp)
                    TrackDetailTabsShimmer(horizontalPadding = 16.dp)
                    GroupedUserListShimmer(horizontalPadding = 16.dp, count = 7)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrackDetailHeroShimmer(horizontalPadding: androidx.compose.ui.unit.Dp) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth().clipToBounds()) {
            ShimmerShape(
                shape = MaterialShapes.SoftBurst.toShape(),
                modifier = Modifier
                    .size(148.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 40.dp, y = (-36).dp),
                tone = ShimmerTone.Accent,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerPill(width = 74.dp, height = 24.dp, tone = ShimmerTone.OnContainer)
                    ShimmerPill(width = 58.dp, height = 24.dp, tone = ShimmerTone.OnContainer)
                    ShimmerPill(width = 82.dp, height = 24.dp, tone = ShimmerTone.OnContainer)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShimmerBox(
                        modifier = Modifier.size(92.dp),
                        shape = RoundedCornerShape(20.dp),
                        tone = ShimmerTone.OnContainer,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ShimmerLine(Modifier.fillMaxWidth(0.86f).height(20.dp), tone = ShimmerTone.OnContainer)
                        ShimmerLine(Modifier.fillMaxWidth(0.56f).height(14.dp), tone = ShimmerTone.OnContainer)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShimmerPill(width = 68.dp, height = 26.dp, tone = ShimmerTone.Surface)
                            ShimmerPill(width = 74.dp, height = 26.dp, tone = ShimmerTone.Surface)
                            ShimmerPill(width = 62.dp, height = 26.dp, tone = ShimmerTone.Surface)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShimmerCircle(size = 38.dp, tone = ShimmerTone.Surface)
                            ShimmerPill(width = 118.dp, height = 40.dp, tone = ShimmerTone.Accent)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrackDetailTabsShimmer(horizontalPadding: androidx.compose.ui.unit.Dp) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        val count = 4
        repeat(count) { idx ->
            val shape = when (idx) {
                0 -> RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                count - 1 -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp)
                else -> RoundedCornerShape(6.dp)
            }
            ShimmerBox(
                modifier = Modifier.weight(1f).height(40.dp),
                shape = shape,
                tone = if (idx == 0) ShimmerTone.Accent else ShimmerTone.Surface,
            )
        }
    }
}

@Composable
internal fun GroupedUserListShimmer(
    horizontalPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    count: Int = 8,
    showRankOnTop: Boolean = false,
) {
    ShimmerHost(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = horizontalPadding, end = horizontalPadding, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            repeat(count) { index ->
                Surface(
                    shape = shimmerGroupShape(index, count),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showRankOnTop && index < 3) {
                            ShimmerCircle(size = 26.dp, tone = if (index == 0) ShimmerTone.Accent else ShimmerTone.Surface)
                        }
                        ShimmerCircle(size = 46.dp, tone = ShimmerTone.Surface)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ShimmerLine(Modifier.fillMaxWidth(shimmerTitleFraction(index) * 0.8f).height(14.dp), tone = ShimmerTone.Surface)
                            ShimmerLine(Modifier.fillMaxWidth(shimmerSubtitleFraction(index)).height(11.dp), tone = ShimmerTone.Surface)
                        }
                        ShimmerCircle(size = 18.dp, tone = ShimmerTone.Surface)
                    }
                }
            }
        }
    }
}
