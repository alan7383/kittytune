package com.alananasss.kittytune.ui.profile

import androidx.compose.material.icons.rounded.Sell
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.home.ArtistBubble
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel

internal fun LazyListScope.artistPageBody(
    user: User,
    routeUserId: String,
    profileViewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    context: PlaybackContext?,
    popularTracks: List<Track>,
    allTracks: List<Track>,
    repostedTracks: List<Track>,
    similarArtists: List<User>,
    artistMixes: List<ArtistMix>,
    onNavigate: (String) -> Unit,
) {
    val name = user.username.orEmpty()
    val encodedRouteId = encodeRouteParam(routeUserId)
    val openCollection: (String) -> Unit = { section -> onNavigate("profile_section/$encodedRouteId/$section") }

    item(key = "artist_popular") {
        val popular = popularTracks.ifEmpty { allTracks }
        val latest = rememberArtistReleases(profileViewModel).take(3)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val popularColumn: @Composable (Modifier) -> Unit = { m ->
                if (popular.isNotEmpty()) Column(m) {
                    ArtistSectionTitle(
                        title = stringResource(R.string.profile_tab_popular),
                        onOpen = { openCollection("popular") },
                        icon = Icons.Rounded.LocalFireDepartment,
                        accentIndex = 0,
                        subtitle = stringResource(R.string.artist_popular_sub),
                    )
                    ArtistTrackGroup(popular.take(5), popular, playerViewModel, context, showDate = false, showPlays = true)
                }
            }
            val releaseColumn: @Composable (Modifier) -> Unit = { m ->
                if (latest.isNotEmpty()) Column(m) {
                    ArtistSectionTitle(
                        title = stringResource(R.string.artist_new_releases),
                        onOpen = { openCollection("releases_all") },
                        icon = Icons.Rounded.NewReleases,
                        accentIndex = 1,
                        subtitle = stringResource(R.string.artist_releases_sub),
                    )
                    Column(
                        Modifier.padding(horizontal = artistGutter()),
                        verticalArrangement = Arrangement.spacedBy(GROUP_GAP),
                    ) {
                        latest.forEachIndexed { index, release ->
                            NewReleaseCard(
                                release = release,
                                playerViewModel = playerViewModel,
                                context = context,
                                onNavigate = onNavigate,
                                modifier = Modifier.fillMaxWidth(),
                                previous = index > 0,
                                shape = artistGroupShape(index, latest.size),
                            )
                        }
                    }
                }
            }
            if (maxWidth >= 900.dp && latest.isNotEmpty() && popular.isNotEmpty()) {
                Row(Modifier.fillMaxWidth()) {
                    popularColumn(Modifier.weight(1.45f))
                    releaseColumn(Modifier.weight(1f))
                }
            } else {
                Column {
                    popularColumn(Modifier.fillMaxWidth())
                    releaseColumn(Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (allTracks.isNotEmpty()) {
        item(key = "artist_tracks") {
            Column {
                ArtistSectionTitle(
                    title = stringResource(R.string.profile_tab_tracks),
                    onOpen = { openCollection("tracks") },
                    icon = Icons.Rounded.MusicNote,
                    accentIndex = 2,
                    subtitle = stringResource(R.string.artist_tracks_sub),
                )
                ArtistTrackGroup(allTracks.take(6), allTracks, playerViewModel, context, showDate = true, showPlays = true)
            }
        }
    }

    fun openRelease(playlist: Playlist, isDiscoveredOn: Boolean = false) {
        val target = when {
            playlist.urn?.let {
                it.startsWith("spotify:") || it.startsWith("deezer:") || it.startsWith("tidal:") || it.startsWith("qobuz:") || it.startsWith("vk:")
            } == true -> playlist.urn!!
            profileViewModel.isSpotifyProfile && !playlist.permalink.isNullOrBlank() -> {
                if (isDiscoveredOn) "spotify_playlist:${playlist.permalink}" else "spotify_album:${playlist.permalink}"
            }
            else -> playlist.id.toString()
        }
        onNavigate(target)
    }

    fun releaseShelf(
        key: String,
        titleRes: Int,
        items: List<Playlist>,
        icon: ImageVector,
        accent: Int,
        section: String?,
        albumStyle: Boolean = true,
        isDiscoveredOn: Boolean = false,
    ) {
        if (items.isEmpty()) return
        item(key = key) {
            Column {
                ArtistSectionTitle(
                    title = stringResource(titleRes),
                    onOpen = section?.let { s -> { openCollection(s) } },
                    icon = icon,
                    accentIndex = accent,
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = artistGutter()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(items, key = { i, p -> "$i:${p.id}" }) { _, playlist ->
                        SquareCard(playlist, isAlbumStyle = albumStyle) { openRelease(playlist, isDiscoveredOn) }
                    }
                }
            }
        }
    }

    releaseShelf("artist_popular_releases", R.string.spotify_popular_releases, profileViewModel.popularReleases, Icons.Rounded.Star, 3, "discography?filter=popular")
    releaseShelf("artist_albums", R.string.profile_tab_albums, profileViewModel.albums, Icons.Rounded.Album, 4, "discography?filter=albums")
    releaseShelf("artist_singles", R.string.spotify_singles_eps, profileViewModel.singles, Icons.Rounded.LibraryMusic, 5, "discography?filter=singles")
    releaseShelf("artist_compilations", R.string.spotify_compilations, profileViewModel.compilations, Icons.AutoMirrored.Rounded.QueueMusic, 6, "discography?filter=compilations")

    if (artistMixes.isNotEmpty()) {
        item(key = "artist_mixes") {
            Column {
                ArtistSectionTitle(
                    title = stringResource(R.string.artist_mixes_title),
                    onOpen = null,
                    icon = Icons.Rounded.AutoAwesome,
                    accentIndex = 7,
                    subtitle = stringResource(R.string.artist_mixes_sub, name),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = artistGutter()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(artistMixes.size) { index ->
                        ArtistMixCard(artistMixes[index], accentIndex = index) { tracks ->
                            playerViewModel.playPlaylist(tracks, 0, context, respectShuffle = false)
                        }
                    }
                }
            }
        }
    }

    if (!profileViewModel.isExternalProfile && repostedTracks.isNotEmpty()) {
        item(key = "artist_reposts") {
            val captions = profileViewModel.repostCaptions
            val shown = repostedTracks.take(20)
            val reserve = shown.any { !captions[it.id].isNullOrBlank() }
            Column {
                ArtistSectionTitle(
                    title = stringResource(R.string.profile_tab_reposts),
                    onOpen = { openCollection("reposts") },
                    icon = Icons.Rounded.Repeat,
                    accentIndex = 8,
                    subtitle = stringResource(R.string.artist_reposts_sub, name),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = artistGutter()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(shown, key = { _, t -> t.id }) { index, track ->
                        ArtistRepostCard(track, captions[track.id], reserve, playerViewModel) {
                            playerViewModel.playPlaylist(repostedTracks, startIndex = index)
                        }
                    }
                }
            }
        }
    }

    if (!profileViewModel.isExternalProfile && profileViewModel.userComments.isNotEmpty()) {
        item(key = "artist_comments") {
            Column {
                ArtistSectionTitle(
                    title = stringResource(R.string.profile_tab_comments),
                    onOpen = { openCollection("comments") },
                    icon = Icons.AutoMirrored.Rounded.Comment,
                    accentIndex = 2,
                    subtitle = stringResource(R.string.artist_comments_sub, name),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = artistGutter()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(profileViewModel.userComments.take(20), key = { _, c -> c.id }) { _, comment ->
                        ArtistCommentCard(comment, playerViewModel)
                    }
                }
            }
        }
    }

    if (user.isArtist) {
        item(key = "artist_clips") {
            ArtistClipsSection(
                artistName = name,
                playerViewModel = playerViewModel,
                owner = user,
                profileViewModel = profileViewModel,
                onSeeAll = { onNavigate("artist_clips/${encodeRouteParam(name)}") },
            )
        }
    }

    releaseShelf("artist_appears_on", R.string.spotify_appears_on, profileViewModel.appearsOn, Icons.Rounded.Group, 9, "appears_on")
    releaseShelf("artist_discovered_on", R.string.spotify_discovered_on, profileViewModel.discoveredOn, Icons.Rounded.Explore, 10, "discovered_on", albumStyle = false, isDiscoveredOn = true)

    // Low on the page: it is there for those who look for it.
    item(key = "artist_sales") {
        com.alananasss.kittytune.ui.player.ArtistSales(playerViewModel, user.id, Modifier.padding(horizontal = artistGutter())) { title, onAll ->
            ArtistSectionTitle(title, onOpen = onAll, icon = Icons.Rounded.Sell, accentIndex = 8)
        }
    }

    if (similarArtists.isNotEmpty()) {
        item(key = "artist_similar") {
            Column {
                ArtistSectionTitle(stringResource(R.string.profile_similar_artists), onOpen = null, icon = Icons.Rounded.Group, accentIndex = 11)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = artistGutter()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val sorted = similarArtists
                        .filter { a -> a.urn != "spotify:artist:" && (!a.urn.isNullOrBlank() || a.id > 0L) }
                        .distinctBy { a -> a.urn ?: a.id.toString() }
                        .sortedByDescending { it.followersCount }
                    itemsIndexed(sorted, key = { _, a -> a.urn ?: a.id.toString() }) { index, artist ->
                        ArtistBubble(artist, index) { onNavigate(artist.profileNavId) }
                    }
                }
            }
        }
    }

    val playlistsCount = if (profileViewModel.isExternalProfile) 0 else if (user.playlistCount > 0) user.playlistCount else profileViewModel.playlists.size
    val likesCount = if (profileViewModel.isExternalProfile) 0 else if (user.likesCount > 0) user.likesCount else profileViewModel.likedTracks.size
    if (playlistsCount > 0 || likesCount > 0) {
        item(key = "artist_more") {
            val moreLabelPlaylists = stringResource(R.string.artist_more_playlists)
            val moreLabelLikes = stringResource(R.string.profile_tab_likes)
            val entries = listOfNotNull(
                playlistsCount.takeIf { it > 0 }?.let { ArtistMoreEntry(Icons.AutoMirrored.Rounded.QueueMusic, moreLabelPlaylists, it, "playlists") },
                likesCount.takeIf { it > 0 }?.let { ArtistMoreEntry(Icons.Rounded.FavoriteBorder, moreLabelLikes, it, "likes") },
            )
            ArtistMoreRow(entries) { section -> openCollection(section) }
        }
    }
}
