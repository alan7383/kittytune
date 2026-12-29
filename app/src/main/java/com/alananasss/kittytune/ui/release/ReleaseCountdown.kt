@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.release

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.release.ArtistReleases
import com.alananasss.kittytune.data.release.dropsAt
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.ui.studio.StudioCover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val CARD = RoundedCornerShape(28.dp)

/** Days, hours, minutes and seconds left, two digits each. A second that has begun counts, so it ends on 00 as it drops. */
internal fun countdownParts(leftMs: Long): List<String> {
    val seconds = (leftMs.coerceAtLeast(0) + 999) / 1000
    return listOf(seconds / 86_400, seconds / 3600 % 24, seconds / 60 % 60, seconds % 60).map { it.toString().padStart(2, '0') }
}

/** The time, read again as each second of the countdown to [target] ends, and no more once it is reached. */
@Composable
private fun rememberNow(target: Long?, clock: () -> Long): Long {
    var now by remember(target) { mutableLongStateOf(clock()) }
    LaunchedEffect(target) {
        while (target != null && now < target) {
            delay((target - clock()).mod(1000L) + 1)
            now = clock()
        }
    }
    return now
}

/** At the top of a profile, where SoundCloud has it: the release an artist announces, or their latest. Mostly nothing. */
@Composable
internal fun ArtistReleaseCountdown(userId: Long, onOpen: (Playlist) -> Unit, modifier: Modifier = Modifier) {
    var releases by remember(userId) { mutableStateOf(ArtistReleases.peek(userId)) }
    LaunchedEffect(userId) {
        try {
            releases = ArtistReleases.of(userId, RetrofitClient.create(com.alananasss.kittytune.KittyTuneApp.instance))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
    if (releases.isEmpty()) return
    val liked by LikeRepository.likedPlaylists.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        releases.forEach { release ->
            ReleaseCountdown(release, release.id in liked, onOpen = { onOpen(release) }, onLike = { like ->
                LikeRepository.togglePlaylistLike(release.id, like, release.permalinkUrl ?: "", release.urn ?: "")
                if (like) LikeRepository.rememberPlaylistLike(release)
            })
        }
    }
}

/** One release of an artist: the time left while it is announced, "latest release" once it is out. */
@Composable
internal fun ReleaseCountdown(release: Playlist, liked: Boolean, onOpen: () -> Unit, onLike: (Boolean) -> Unit, modifier: Modifier = Modifier, clock: () -> Long = System::currentTimeMillis) {
    val drop = remember(release) { release.dropsAt(clock()) }
    val now = rememberNow(drop, clock)
    val upcoming = drop != null && now < drop
    ReleaseCard(release.fullResArtwork, modifier.clip(CARD).clickable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReleaseHeading(if (upcoming) Icons.Rounded.Timer else Icons.Rounded.Star, str(if (upcoming) "release_upcoming" else "release_latest"), Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudioCover(release.fullResArtwork, 72.dp, RoundedCornerShape(18.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(release.title.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(release.user?.username.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalIconToggleButton(checked = liked, onCheckedChange = onLike, shapes = IconButtonDefaults.toggleableShapes()) {
                Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, str(if (liked) "action_unlike" else "player_like_action"))
            }
        }
        if (upcoming) {
            Spacer(Modifier.height(16.dp))
            CountdownTimer(drop!! - now)
        }
    }
}

/** On an announced album's own page, between what it says of itself and its tracks. Leaves by itself when the album drops. */
@Composable
internal fun AlbumReleaseCountdown(releaseCountdown: Long?, artwork: String?, modifier: Modifier = Modifier, clock: () -> Long = System::currentTimeMillis) {
    val drop = releaseCountdown?.takeIf { it > 0 }?.times(1000) ?: return
    val now = rememberNow(drop, clock)
    if (now >= drop) return
    ReleaseCard(artwork, modifier.clip(CARD)) {
        ReleaseHeading(Icons.Rounded.Timer, str("release_album_in"))
        Spacer(Modifier.height(14.dp))
        CountdownTimer(drop - now)
    }
}

/** The artwork, blurred, under a veil of the theme's own surface: its colours show and the text stays readable. */
@Composable
private fun ReleaseCard(artwork: String?, modifier: Modifier, content: @Composable () -> Unit) {
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(modifier.fillMaxWidth().background(surface)) {
        if (!artwork.isNullOrBlank()) Box(Modifier.matchParentSize()) {
            AsyncImage(model = artwork, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(40.dp))
            Box(Modifier.fillMaxSize().background(surface.copy(alpha = 0.8f)))
        }
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
private fun ReleaseHeading(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CountdownTimer(leftMs: Long) {
    val parts = countdownParts(leftMs)
    val names = listOf(str("release_days"), str("release_hours"), str("release_minutes"), str("release_seconds"))
    // Read out without the seconds: a screen reader would never be done.
    val spoken = parts.zip(names).take(3).joinToString(" ") { (value, name) -> "${value.toInt()} $name" }
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEachIndexed { index, value ->
            val shape: Shape = when (index) {
                0 -> RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                parts.lastIndex -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp)
                else -> RoundedCornerShape(6.dp)
            }
            CountdownTile(value, names[index], shape, last = index == parts.lastIndex, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CountdownTile(value: String, name: String, shape: Shape, last: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (last) scheme.onPrimaryContainer else scheme.onSecondaryContainer
    Column(
        modifier.clip(shape).background(if (last) scheme.primaryContainer else scheme.secondaryContainer).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            // Only the digit that changes rolls. "tnum" keeps them all as wide, so nothing shifts each second.
            value.forEach { digit ->
                AnimatedContent(digit, transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) }, label = "digit") {
                    Text(it.toString(), style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold, color = ink, maxLines = 1)
                }
            }
        }
        Text(name, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
