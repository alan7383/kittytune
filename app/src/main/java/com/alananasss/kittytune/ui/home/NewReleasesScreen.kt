    package com.alananasss.kittytune.ui.home

    import android.view.HapticFeedbackConstants
    import androidx.compose.foundation.ExperimentalFoundationApi
    import androidx.compose.foundation.background
    import androidx.compose.foundation.clickable
    import androidx.compose.foundation.combinedClickable
    import androidx.compose.foundation.layout.*
    import androidx.compose.ui.platform.LocalView
    import androidx.compose.foundation.lazy.LazyColumn
    import androidx.compose.foundation.lazy.LazyRow
    import androidx.compose.foundation.lazy.items
    import androidx.compose.foundation.lazy.itemsIndexed
    import androidx.compose.foundation.shape.RoundedCornerShape
    import androidx.compose.material.icons.Icons
    import androidx.compose.material.icons.automirrored.filled.ArrowBack
    import androidx.compose.material.icons.filled.MoreVert
    import androidx.compose.material.icons.rounded.GraphicEq
    import androidx.compose.material3.*
import com.alananasss.kittytune.ui.icons.Icon
    import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
    import androidx.compose.runtime.Composable
    import androidx.compose.runtime.collectAsState
    import androidx.compose.runtime.getValue
    import androidx.compose.runtime.remember
    import androidx.compose.ui.Alignment
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.draw.clip
    import androidx.compose.ui.graphics.RectangleShape
    import androidx.compose.ui.input.nestedscroll.nestedScroll
    import androidx.compose.ui.layout.ContentScale
    import androidx.compose.ui.res.pluralStringResource
    import androidx.compose.ui.res.stringResource
    import androidx.compose.ui.text.font.FontWeight
    import androidx.compose.ui.text.style.TextAlign
    import androidx.compose.ui.text.style.TextOverflow
    import androidx.compose.ui.unit.dp
    import androidx.compose.ui.unit.sp
    import androidx.lifecycle.viewmodel.compose.viewModel
    import coil.compose.AsyncImage
    import com.alananasss.kittytune.R
    import com.alananasss.kittytune.audio.haptics.performAppHaptic
    import com.alananasss.kittytune.data.local.TrackSwipeAction
    import com.alananasss.kittytune.ui.common.HapticKind
    import com.alananasss.kittytune.ui.common.LocalPlayNextHandler
    import com.alananasss.kittytune.ui.common.LocalTrackSwipeAction
    import com.alananasss.kittytune.ui.common.SwipeToPlayNextItem
    import com.alananasss.kittytune.ui.common.hapticAction
    import com.alananasss.kittytune.ui.common.hapticClickable
    import com.alananasss.kittytune.domain.Playlist
    import com.alananasss.kittytune.domain.Track
    import com.alananasss.kittytune.ui.common.ShimmerBox
    import com.alananasss.kittytune.ui.common.ShimmerCircle
    import com.alananasss.kittytune.ui.common.ShimmerHost
    import com.alananasss.kittytune.ui.common.ShimmerLine
    import com.alananasss.kittytune.ui.common.ShimmerTone
    import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
    import com.alananasss.kittytune.ui.common.shimmerCardSubtitleFraction
    import com.alananasss.kittytune.ui.common.shimmerCardTitleFraction
    import com.alananasss.kittytune.ui.common.shimmerSubtitleFraction
    import com.alananasss.kittytune.ui.common.shimmerTitleFraction
    import com.alananasss.kittytune.ui.player.PlayerViewModel
    import java.util.Locale

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun NewReleasesScreen(
        onBackClick: () -> Unit,
        onPlaylistClick: (Long) -> Unit,
        playerViewModel: PlayerViewModel,
        viewModel: NewReleasesViewModel = viewModel()
    ) {
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.explorer_new_releases),
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        )
                    },
                    navigationIcon = {
                        FilledTonalIconButton(
                            onClick = onBackClick,
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.btn_back))
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) { innerPadding ->
            if (viewModel.isLoading) {
                val isTablet = rememberWindowSizeInfo().isTablet
                ShimmerHost(Modifier.fillMaxSize().padding(innerPadding)) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val pageWidth = if (isTablet) 360.dp else (maxWidth - 48.dp).coerceIn(272.dp, 340.dp)
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            userScrollEnabled = false
                        ) {
                            item {
                                Text(
                                    text = stringResource(R.string.new_releases_all_playlists),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    userScrollEnabled = false
                                ) {
                                    items(5) { idx ->
                                        Card(
                                            shape = RoundedCornerShape(16.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                            modifier = Modifier.width(if (isTablet) 172.dp else 152.dp)
                                        ) {
                                            Column {
                                                ShimmerBox(
                                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                                    shape = RectangleShape,
                                                    tone = ShimmerTone.OnContainer
                                                )
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    ShimmerLine(
                                                        Modifier.fillMaxWidth(shimmerCardTitleFraction(idx)).height(14.dp),
                                                        tone = ShimmerTone.OnContainer
                                                    )
                                                    ShimmerLine(
                                                        Modifier.fillMaxWidth(shimmerCardSubtitleFraction(idx)).height(11.dp),
                                                        tone = ShimmerTone.OnContainer
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Text(
                                    text = stringResource(R.string.new_releases_popular_tracks),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    userScrollEnabled = false
                                ) {
                                    items(3) { page ->
                                        Column(
                                            modifier = Modifier.width(pageWidth),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            repeat(5) { row ->
                                                val idx = page * 5 + row
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                                                        ShimmerLine(Modifier.width(16.dp).height(12.dp))
                                                    }
                                                    ShimmerBox(
                                                        modifier = Modifier.size(56.dp),
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    Spacer(Modifier.width(16.dp))
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                                    ) {
                                                        ShimmerLine(Modifier.fillMaxWidth(shimmerTitleFraction(idx)).height(14.dp))
                                                        ShimmerLine(Modifier.fillMaxWidth(shimmerSubtitleFraction(idx)).height(11.dp))
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    ShimmerCircle(size = 20.dp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (viewModel.playlists.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
                val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
                val unblockedTracks = remember(viewModel.popularTracks, blockedTrackIds, blockedArtistIds) {
                    viewModel.popularTracks.filter { it.id !in blockedTrackIds && (it.user?.id == null || it.user.id !in blockedArtistIds) }
                }

                // main content in a vertically scrollable column
                LazyColumn(
                    modifier = Modifier.padding(innerPadding),
                    contentPadding = PaddingValues(bottom = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // playlists section in a horizontal row
                    if (viewModel.playlists.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.new_releases_all_playlists),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(viewModel.playlists, key = { it.id }) { playlist ->
                                    NewReleasePlaylistCard(
                                        playlist = playlist,
                                        onClick = { onPlaylistClick(playlist.id) },
                                        onOptions = { playerViewModel.showPlaylistOptions(playlist) }
                                    )
                                }
                            }
                        }
                    }

                    // popular tracks section with horizontal swiping by groups of 5
                    if (unblockedTracks.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.new_releases_popular_tracks),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
                            )
                        }

                        // split the list into pages of 5 tracks
                        val pages = unblockedTracks.chunked(5)
                        item {
                            val isTablet = com.alananasss.kittytune.ui.common.rememberWindowSizeInfo().isTablet
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val pageWidth = if (isTablet) 360.dp else (maxWidth - 48.dp).coerceIn(272.dp, 340.dp)
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    itemsIndexed(pages) { pageIndex, trackColumn ->
                                        Column(
                                            modifier = Modifier.width(pageWidth),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            trackColumn.forEachIndexed { itemIndexInColumn, track ->
                                                // calculate the absolute index in the original list for playback
                                                val absoluteIndex = pageIndex * 5 + itemIndexInColumn
                                                PopularTrackRow(
                                                    track = track,
                                                    rank = absoluteIndex + 1,
                                                    currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                                    onClick = { playerViewModel.playPlaylist(unblockedTracks, absoluteIndex) },
                                                    onOptionClick = { playerViewModel.showTrackOptions(track) }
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
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun PopularTrackRow(
        track: Track,
        rank: Int,
        currentlyPlayingTrack: Track?,
        onClick: () -> Unit,
        onOptionClick: () -> Unit
    ) {
        val view = LocalView.current
        val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
        val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
        if (track.id in blockedTrackIds || (track.user?.id != null && track.user.id in blockedArtistIds)) {
            return
        }

        val isCurrent = currentlyPlayingTrack?.id == track.id
        val titleColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        val useSwipePlayNext = LocalTrackSwipeAction.current == TrackSwipeAction.PLAY_NEXT
        val onPlayNext = LocalPlayNextHandler.current

        SwipeToPlayNextItem(
            key = track.id,
            enabled = useSwipePlayNext,
            onPlayNext = { onPlayNext(track) },
            shape = RoundedCornerShape(12.dp),
            horizontalPadding = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = hapticAction(HapticKind.UI, onClick),
                        onLongClick = {
                            view.performAppHaptic(HapticFeedbackConstants.LONG_PRESS)
                            onOptionClick()
                        }
                    )
                    .padding(vertical = 6.dp), // no horizontal padding here, it's on the column
                verticalAlignment = Alignment.CenterVertically
            ) {
            // rank index
            Text(
                text = "$rank",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.width(32.dp),
                textAlign = TextAlign.Center
            )

            // artwork + playing indicator overlay
            Box(contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = track.fullResArtwork,
                    contentDescription = null,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )

                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.player_playing_now),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(16.dp))

            // track details
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title ?: stringResource(R.string.untitled_track),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = titleColor
                )
                // artist and play count
                Text(
                    text = "${track.displayArtist.ifBlank { track.user?.username ?: stringResource(R.string.unknown_artist) }} • ${formatNumber(track.playbackCount)} ${stringResource(R.string.playback_count_formatted)}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // kebab menu
            IconButton(onClick = onOptionClick) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.btn_options))
            }
        }
        }
    }

    @Composable
    fun NewReleasePlaylistCard(
        playlist: Playlist,
        onClick: () -> Unit,
        onOptions: () -> Unit
    ) {
        val isTablet = com.alananasss.kittytune.ui.common.rememberWindowSizeInfo().isTablet
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier
                .width(if (isTablet) 172.dp else 152.dp)
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = hapticAction(HapticKind.MEDIUM, onClick),
                    onLongClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        onOptions()
                    },
                )
        ) {
            Column {
                AsyncImage(
                    model = playlist.fullResArtwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f) // square image
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Text(
                        text = playlist.title ?: stringResource(R.string.lib_playlists),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val typeLabel = if (playlist.isRealAlbum) stringResource(R.string.release_kind_album) else stringResource(R.string.search_kind_playlist)
                    val trackCount = playlist.trackCount
                    val subtitle = when {
                        trackCount != null && trackCount > 0 -> "$typeLabel • ${pluralStringResource(R.plurals.playlist_num_tracks, trackCount, trackCount)}"
                        !playlist.user?.username.isNullOrBlank() -> playlist.user?.username.orEmpty()
                        else -> typeLabel
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // helper to format big numbers (1k, 1m...)
    private fun formatNumber(count: Int): String {
        if (count < 1000) return count.toString()
        val k = count / 1000.0
        val m = count / 1000000.0
        return when {
            m >= 1.0 -> String.format(Locale.getDefault(), "%.1fM", m)
            k >= 1.0 -> String.format(Locale.getDefault(), "%.1fk", k)
            else -> count.toString()
        }
    }

