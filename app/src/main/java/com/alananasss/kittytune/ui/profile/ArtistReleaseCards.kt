package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import java.time.LocalDate

@Composable
internal fun ArtistReleaseStrip(
    releases: List<ArtistRelease>,
    onOpen: (ArtistRelease) -> Unit,
    onOptions: (ArtistRelease) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(releases, key = { it.key }) { release ->
            ArtistReleaseTile(release, today, { onOpen(release) }, { onOptions(release) }, Modifier.width(178.dp))
        }
    }
}

@Composable
internal fun ArtistReleaseTile(
    release: ArtistRelease,
    today: LocalDate,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = scheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = hapticAction(action = onClick),
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOptions()
                },
            ),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.15f).background(scheme.surfaceContainerHigh)) {
                AsyncImage(
                    model = release.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                ReleaseFreshnessBadge(release.freshness(today), Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = release.title.ifBlank { stringResource(R.string.untitled_track) },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = release.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ReleaseKindBadge(release)
                    release.day?.let { day ->
                        Text(
                            text = formatReleaseDay(day, today),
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
}

@Composable
internal fun ReleaseKindBadge(release: ArtistRelease) {
    val scheme = MaterialTheme.colorScheme
    val album = release is ArtistRelease.Record
    Surface(
        shape = CircleShape,
        color = if (album) scheme.secondaryContainer else scheme.surfaceContainerHighest,
        contentColor = if (album) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
    ) {
        Text(
            text = if (album) stringResource(R.string.release_kind_album) else stringResource(R.string.release_kind_track),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
internal fun ReleaseFreshnessBadge(freshness: ReleaseFreshness?, modifier: Modifier = Modifier) {
    if (freshness == null) return

    val scheme = MaterialTheme.colorScheme
    val isToday = freshness == ReleaseFreshness.TODAY
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = if (isToday) scheme.primary else scheme.tertiaryContainer,
        contentColor = if (isToday) scheme.onPrimary else scheme.onTertiaryContainer,
    ) {
        Text(
            text = if (isToday) stringResource(R.string.date_today) else stringResource(R.string.home_releases_recent),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun formatReleaseDay(day: LocalDate, today: LocalDate): String =
    ReleaseDate.shortFormat(day, com.alananasss.kittytune.utils.LocaleUtils.getLocale(LocalContext.current))

@Composable
internal fun rememberVisibleArtistReleases(releases: List<ArtistRelease>): List<ArtistRelease> {
    val blockedTracks by BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtists by BlockManager.blockedArtistIdsFlow.collectAsState()
    return remember(releases, blockedTracks, blockedArtists) {
        releases.filter { release ->
            when (release) {
                is ArtistRelease.Song -> !BlockManager.isBlocked(release.track)
                is ArtistRelease.Record -> release.playlist.user?.id !in blockedArtists
            }
        }
    }
}

@Composable
internal fun rememberArtistReleases(viewModel: ProfileViewModel): List<ArtistRelease> {
    val tracks = if (viewModel.isExternalProfile) emptyList() else viewModel.allTracks.toList()
    val records = viewModel.albums.toList() + viewModel.singles.toList() + viewModel.compilations.toList()
    val releases = remember(tracks, records) { ArtistRelease.latestOf(tracks, records) }
    return rememberVisibleArtistReleases(releases)
}

internal fun PlayerViewModel.openArtistRelease(
    release: ArtistRelease,
    context: PlaybackContext?,
    onAlbum: (String) -> Unit = { navigateToPlaylistId = it },
) {
    when (release) {
        is ArtistRelease.Song -> playPlaylist(listOf(release.track), 0, context)
        is ArtistRelease.Record -> onAlbum(release.destination)
    }
}

/** The menu of a release: a song's own, or the one of the record it is. */
internal fun PlayerViewModel.showArtistReleaseOptions(release: ArtistRelease) {
    when (release) {
        is ArtistRelease.Song -> showTrackOptions(release.track)
        is ArtistRelease.Record -> showPlaylistOptions(release.playlist)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun AllReleasesScreen(
    title: String,
    releases: List<ArtistRelease>,
    onBack: () -> Unit,
    onOpen: (ArtistRelease) -> Unit,
    onOptions: (ArtistRelease) -> Unit,
    isLoading: Boolean = false,
) {
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    val ordered = remember(releases, newestFirst) { orderReleases(releases, newestFirst) }
    val today = LocalDate.now()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        if (isLoading && ordered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 160.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "sort") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExpressiveConnectedButtonGroup(
                        options = listOf(true, false),
                        selectedOption = newestFirst,
                        onOptionSelected = { newestFirst = it },
                        modifier = Modifier.wrapContentWidth(Alignment.Start).widthIn(max = 360.dp),
                        fillMaxWidth = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        labelProvider = { Text(stringResource(if (it) R.string.sort_newest else R.string.sort_oldest)) },
                    )
                    if (newestFirst && ordered.size > 1) {
                        Text(
                            text = stringResource(R.string.all_releases_scroll_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(ordered, key = { it.key }) { release ->
                ArtistReleaseTile(release, today, { onOpen(release) }, { onOptions(release) })
            }
        }
    }
}
