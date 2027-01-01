package com.alananasss.kittytune.wear.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.alananasss.kittytune.wear.R
import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.WearPlaylist
import com.alananasss.kittytune.wear.common.WearTrack
import com.alananasss.kittytune.wear.library.LibraryError
import com.alananasss.kittytune.wear.library.LibraryUiState
import com.alananasss.kittytune.wear.library.PlaylistUiState
import com.alananasss.kittytune.wear.presentation.components.Artwork
import com.alananasss.kittytune.wear.presentation.components.CookieShape
import com.alananasss.kittytune.wear.presentation.components.thumbnailOf

private val CoverSize = 40.dp

/** What [SurfaceTransformation] does for buttons, for what is not one: shrink and fade towards the edges. */
private fun Modifier.shrinking(item: TransformingLazyColumnItemScope, spec: TransformationSpec): Modifier =
    transformedHeight(item, spec).graphicsLayer {
        with(spec) { applyContainerTransformation(with(item) { scrollProgress }) }
    }

/** The phone's library, liked songs first. */
@Composable
fun LibraryScreen(uiState: LibraryUiState, onOpen: (WearPlaylist) -> Unit, onRetry: () -> Unit) {
    val playlists = uiState.playlists
    if (playlists.isNullOrEmpty()) {
        ScreenScaffold { ListMessage(uiState.isLoading, uiState.error, R.string.library_empty, onRetry) }
        return
    }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item {
                ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(stringResource(R.string.library_title))
                }
            }
            items(playlists, key = { it.id }) { playlist ->
                val modifier = Modifier.fillMaxWidth().transformedHeight(this, spec)
                if (playlist.isLikes) LikesCard(playlist, { onOpen(playlist) }, modifier, SurfaceTransformation(spec))
                else PlaylistButton(playlist, { onOpen(playlist) }, modifier, SurfaceTransformation(spec))
            }
            // The list on screen is the last one read: said here, out of the way of the music.
            if (uiState.isLoading || uiState.error != null) item(key = "status") {
                StatusRow(uiState.isLoading, uiState.error, onRetry, Modifier.fillMaxWidth().shrinking(this, spec))
            }
        }
    }
}

/** The one list everybody has gets the colours and the room. */
@Composable
private fun LikesCard(playlist: WearPlaylist, onClick: () -> Unit, modifier: Modifier, transformation: SurfaceTransformation) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier.height(68.dp),
        transformation = transformation,
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary, contentColor = colors.onPrimary, secondaryContentColor = colors.onPrimary.copy(alpha = 0.8f)
        ),
        icon = {
            Artwork(
                null, 44.dp, CookieShape(0.08f), icon = Icons.Rounded.Favorite,
                container = colors.primaryContainer, content = colors.onPrimaryContainer,
            )
        },
        secondaryLabel = { Text(songs(playlist.trackCount), maxLines = 1) },
        label = { Text(playlist.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun PlaylistButton(playlist: WearPlaylist, onClick: () -> Unit, modifier: Modifier, transformation: SurfaceTransformation) {
    val subtitle = when {
        playlist.isDownloads || playlist.subtitle.isBlank() -> if (playlist.trackCount > 0) songs(playlist.trackCount) else ""
        playlist.trackCount > 0 -> "${songs(playlist.trackCount)} • ${playlist.subtitle}"
        else -> playlist.subtitle
    }
    Button(
        onClick = onClick,
        modifier = modifier,
        transformation = transformation,
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = {
            Artwork(
                thumbnailOf(playlist.artworkUrl), CoverSize,
                shape = if (playlist.isDownloads) CookieShape(0.08f) else RoundedCornerShape(if (playlist.isAlbum) 6.dp else 13.dp),
                icon = playlist.icon,
            )
        },
        secondaryLabel = if (subtitle.isEmpty()) null else {
            { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        label = { Text(playlist.title, maxLines = if (subtitle.isEmpty()) 2 else 1, overflow = TextOverflow.Ellipsis) },
    )
}

private val WearPlaylist.icon
    get() = when {
        isLikes -> Icons.Rounded.Favorite
        isDownloads -> Icons.Rounded.Download
        isAlbum -> Icons.Rounded.Album
        else -> Icons.AutoMirrored.Rounded.QueueMusic
    }

@Composable
private fun songs(count: Int): String = pluralStringResource(R.plurals.songs, count, count)

/** A playlist: its cover, what plays it and where, then its songs. */
@Composable
fun PlaylistScreen(
    uiState: PlaylistUiState,
    playback: WearPlaybackUiState,
    onPlay: (index: Int, track: WearTrack?, shuffle: Boolean) -> Unit,
    onSelectTarget: (TargetDeviceInfo) -> Unit,
    onLoadMore: () -> Unit,
) {
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val colors = MaterialTheme.colorScheme
    val playlist = uiState.playlist
    var devicesOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            item(key = "cover") {
                Column(
                    Modifier.fillMaxWidth().shrinking(this, spec),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Artwork(
                        playlist.artworkUrl, screen * 0.36f,
                        shape = if (playlist.isAlbum) RoundedCornerShape(screen * 0.07f) else CookieShape(0.06f),
                        icon = playlist.icon, container = colors.primaryContainer, content = colors.onPrimaryContainer,
                    )
                    Text(
                        playlist.title, Modifier.padding(top = 6.dp).fillMaxWidth(0.86f),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (uiState.total > 0) Text(
                        songs(uiState.total), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item(key = "play") {
                val ready = uiState.tracks.isNotEmpty() && playback.isConnected
                Row(
                    Modifier.fillMaxWidth().shrinking(this, spec),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WideAction(
                        Icons.Rounded.PlayArrow, stringResource(R.string.action_play), ready, true, Modifier.weight(1.25f)
                    ) { onPlay(0, uiState.tracks.first(), false) }
                    WideAction(
                        Icons.Rounded.Shuffle, stringResource(R.string.options_shuffle), ready, false, Modifier.weight(1f)
                    ) { onPlay(0, null, true) }
                }
            }
            item(key = "device") {
                Button(
                    onClick = { devicesOpen = true },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(playback.selectedTarget.icon, contentDescription = null, tint = colors.tertiary) },
                    secondaryLabel = {
                        Text(playback.selectedTarget.label(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    label = { Text(stringResource(R.string.options_device), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            itemsIndexed(uiState.tracks, key = { index, track -> "$index:${track.id}" }) { index, track ->
                TrackButton(
                    track, isCurrent = track.id == playback.trackId, enabled = playback.isConnected,
                    onClick = { onPlay(index, track, false) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }
            if (!uiState.isComplete || uiState.tracks.isEmpty()) item(key = "more") {
                // Only composed once the end of what is loaded comes near the screen.
                if (uiState.error == null) LaunchedEffect(uiState.tracks.size) { onLoadMore() }
                if (uiState.isComplete) {
                    Text(
                        stringResource(R.string.playlist_empty), Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                } else {
                    StatusRow(true, uiState.error, onLoadMore, Modifier.fillMaxWidth().shrinking(this, spec))
                }
            }
        }
    }
    Dialog(visible = devicesOpen, onDismissRequest = { devicesOpen = false }) {
        DevicesScreen(playback) {
            devicesOpen = false
            onSelectTarget(it)
        }
    }
}

@Composable
private fun WideAction(
    icon: ImageVector, label: String, enabled: Boolean, main: Boolean,
    modifier: Modifier, onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = label },
        shape = if (main) RoundedCornerShape(18.dp) else CircleShape,
        colors = if (main) ButtonDefaults.buttonColors() else ButtonDefaults.filledVariantButtonColors(),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(26.dp))
        }
    }
}

@Composable
private fun TrackButton(
    track: WearTrack, isCurrent: Boolean, enabled: Boolean, onClick: () -> Unit,
    modifier: Modifier, transformation: SurfaceTransformation,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        transformation = transformation,
        colors = if (isCurrent) ButtonDefaults.filledVariantButtonColors() else ButtonDefaults.filledTonalButtonColors(),
        icon = {
            if (isCurrent) Artwork(
                null, CoverSize, CookieShape(0.08f), icon = Icons.Rounded.GraphicEq,
                container = colors.primary, content = colors.onPrimary,
            ) else Artwork(thumbnailOf(track.artworkUrl), CoverSize, RoundedCornerShape(10.dp))
        },
        secondaryLabel = {
            Text(
                track.artist.ifBlank { stringResource(R.string.track_unknown_artist) },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        label = {
            Text(
                track.title.ifBlank { stringResource(R.string.track_unknown_title) },
                fontWeight = if (isCurrent) FontWeight.Bold else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

private fun LibraryError.message(): Int = when (this) {
    LibraryError.UNREACHABLE -> R.string.error_unreachable
    LibraryError.PHONE_OUTDATED -> R.string.error_phone_outdated
}

/** At the foot of a list: more is coming, or did not come. */
@Composable
private fun StatusRow(isLoading: Boolean, error: LibraryError?, onRetry: () -> Unit, modifier: Modifier) {
    if (error != null) {
        Button(
            onClick = onRetry, modifier = modifier, colors = ButtonDefaults.outlinedButtonColors(),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true),
            icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
            secondaryLabel = { Text(stringResource(error.message()), maxLines = 2) },
            label = { Text(stringResource(R.string.action_retry), maxLines = 1) },
        )
    } else if (isLoading) {
        Box(modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
    }
}

/** Instead of a list: it is on its way, there is none, or the phone did not answer. */
@Composable
private fun ListMessage(isLoading: Boolean, error: LibraryError?, empty: Int, onRetry: () -> Unit) {
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (error == null && isLoading) {
            CircularProgressIndicator(Modifier.size(screen * 0.28f))
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.status_loading), tint = colors.primary)
        } else {
            Column(
                Modifier.fillMaxWidth(0.76f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Artwork(
                    null, screen * 0.24f, CookieShape(0.08f),
                    icon = if (error != null) Icons.Rounded.CloudOff else Icons.AutoMirrored.Rounded.QueueMusic,
                    container = if (error != null) colors.errorContainer else colors.primaryContainer,
                    content = if (error != null) colors.onErrorContainer else colors.onPrimaryContainer,
                )
                Text(
                    stringResource(error?.message() ?: empty), style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center, maxLines = 3,
                )
                Button(
                    onClick = onRetry, colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                ) { Text(stringResource(R.string.action_retry), maxLines = 1) }
            }
        }
    }
}
