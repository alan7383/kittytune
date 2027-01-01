package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.network.MobileApiPlayableSource
import com.alananasss.kittytune.domain.SpotlightItem
import com.alananasss.kittytune.ui.home.rememberFilteredTracks
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel

internal fun List<MobileApiPlayableSource>.spotlightItems(): List<SpotlightItem> = mapNotNull { item ->
    item.track?.toDomainTrack()?.let { SpotlightItem(track = it) } ?: item.playlist?.toDomainPlaylist()?.let { SpotlightItem(playlist = it) }
}.distinctBy { it.track?.id to it.playlist?.id }

/** What SoundCloud calls the Spotlight: up to five tracks and playlists an artist puts before everything else. */
internal fun LazyListScope.profileSpotlight(
    spotlight: List<SpotlightItem>,
    playerViewModel: PlayerViewModel,
    context: PlaybackContext?,
    onNavigate: (String) -> Unit,
    /** Set on one's own profile: opens the choice of what is pinned. */
    onEdit: (() -> Unit)? = null,
) {
    if (spotlight.isNotEmpty()) item(key = "profile_spotlight") { SpotlightRow(spotlight, playerViewModel, context, onNavigate, onEdit) }
    else if (onEdit != null) item(key = "profile_spotlight") { SpotlightInvite(onEdit, Modifier.padding(horizontal = artistGutter()).padding(top = 20.dp)) }
}

@Composable
private fun SpotlightRow(spotlight: List<SpotlightItem>, playerViewModel: PlayerViewModel, context: PlaybackContext?, onNavigate: (String) -> Unit, onEdit: (() -> Unit)?) {
    val tracks = rememberFilteredTracks(spotlight.mapNotNull { it.track })
    val shown = spotlight.filter { it.track == null || tracks.any { track -> track.id == it.track.id } }
    if (shown.isEmpty()) return
    Column {
        ArtistSectionTitle(stringResource(R.string.profile_spotlight), onOpen = onEdit, icon = Icons.Rounded.PushPin, accentIndex = 4, subtitle = stringResource(R.string.profile_spotlight_sub))
        LazyRow(
            contentPadding = PaddingValues(horizontal = artistGutter()),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(shown, key = { "${it.track?.id}/${it.playlist?.id}" }) { item ->
                val track = item.track
                if (track != null) ArtistRepostCard(track, caption = null, reserveCaption = false, playerViewModel) {
                    playerViewModel.playPlaylist(tracks, startIndex = tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0), context = context)
                } else item.playlist?.let { playlist ->
                    SquareCard(playlist, isAlbumStyle = true) { onNavigate(externalCollectionDestination(playlist)) }
                }
            }
        }
    }
}
