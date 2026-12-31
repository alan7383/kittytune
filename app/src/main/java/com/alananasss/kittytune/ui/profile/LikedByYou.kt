package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.home.rememberFilteredTracks
import com.alananasss.kittytune.ui.player.PlayerViewModel
import java.text.NumberFormat

/** The section of an artist's page that lists the songs of theirs the listener likes. */
internal const val LIKED_BY_YOU = "liked_by_you"

/** The liked songs uploaded by [artistId], in the order of the likes: what the official app lists too. */
internal fun likedSongsOf(likes: List<Track>, artistId: Long): List<Track> =
    if (artistId == 0L) emptyList() else likes.filter { it.user?.id == artistId }

@Composable
internal fun rememberLikedByYou(artistId: Long): List<Track> {
    val likes by LikeRepository.likedTracks.collectAsState()
    return rememberFilteredTracks(remember(likes, artistId) { likedSongsOf(likes, artistId) })
}

/** "Liked by you" with their number, among the artist's facts; not there at all when nothing of theirs is liked. */
@Composable
internal fun LikedByYouSection(count: Int, avatarUrl: String?, onOpen: () -> Unit) {
    if (count <= 0) return
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.surfaceContainerHigh, modifier = Modifier.clip(CircleShape).clickable(onClick = onOpen)) {
        Row(
            Modifier.padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                ArtistAvatar(Modifier.matchParentSize().clip(CircleShape), avatarUrl)
                Box(Modifier.matchParentSize().background(scheme.primary.copy(alpha = 0.72f), CircleShape))
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(13.dp))
            }
            Text(
                "${stringResource(R.string.liked_by_you)} · ${NumberFormat.getIntegerInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(count)}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Those songs, with play and shuffle and when each was liked; it follows the likes as they change. */
@Composable
internal fun LikedByYouScreen(artistId: Long, playerViewModel: PlayerViewModel, onBack: () -> Unit) {
    ArtistRepostsScreen(
        title = stringResource(R.string.liked_by_you),
        tracks = rememberLikedByYou(artistId),
        captions = emptyMap(),
        playerViewModel = playerViewModel,
        onBack = onBack,
        emptyText = stringResource(R.string.liked_by_you_empty),
    )
}
