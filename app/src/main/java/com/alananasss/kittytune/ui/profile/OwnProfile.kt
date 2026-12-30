@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.profile

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.data.notifications.NotificationsRepository
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.common.viewableCover
import com.alananasss.kittytune.ui.home.shelfAccent
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.LocaleUtils
import java.text.NumberFormat

@Composable
internal fun OwnProfileHero(
    user: User,
    routeUserId: String,
    profileViewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    onEdit: () -> Unit,
    onNavigate: (String) -> Unit,
    onFollowers: () -> Unit,
    onFollowings: () -> Unit,
    onAbout: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val portrait = user.avatarUrl.takeIf { !it.isDefaultAvatar() }?.getHighResAvatarUrl()
    val banner = user.bannerUrl
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    fun count(n: Int) = NumberFormat.getIntegerInstance(locale).format(n)

    val gutter = artistGutter()
    val isTablet = rememberWindowSizeInfo().isTablet
    val bannerHeight = if (isTablet) 260.dp else 180.dp
    val avatarSize = if (isTablet) 152.dp else 104.dp
    val avatarRing = if (isTablet) 7.dp else 5.dp
    val avatarOverlap = if (isTablet) 80.dp else 50.dp
    val bannerCorner = if (isTablet) 32.dp else 24.dp

    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 56.dp)
                .padding(horizontal = gutter),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = avatarOverlap)
                    .height(bannerHeight)
                    .clip(RoundedCornerShape(bannerCorner))
                    .clipToBounds()
                    .background(scheme.surfaceContainerHigh)
                    .then(if (banner != null) Modifier.viewableCover(banner) else Modifier),
            ) {
                if (banner != null) {
                    AsyncImage(banner, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.offset(x = (-40).dp, y = (-80).dp).size(if (isTablet) 300.dp else 200.dp).rotate(-12f).clip(MaterialShapes.Cookie12Sided.toShape()).background(scheme.primaryContainer))
                    Box(Modifier.align(Alignment.TopEnd).offset(x = 50.dp, y = (-30).dp).size(if (isTablet) 320.dp else 210.dp).rotate(14f).clip(MaterialShapes.Sunny.toShape()).background(scheme.tertiaryContainer))
                    Box(Modifier.align(Alignment.BottomCenter).offset(y = 60.dp).size(if (isTablet) 180.dp else 130.dp).rotate(20f).clip(MaterialShapes.Clover4Leaf.toShape()).background(scheme.secondaryContainer))
                }
            }
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = if (isTablet) 22.dp else 14.dp, end = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box {
                    ArtistCookieAvatar(
                        avatar = portrait ?: user.avatarUrl,
                        viewable = portrait,
                        ring = scheme.background,
                        size = avatarSize,
                        ringWidth = avatarRing,
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(if (isTablet) 44.dp else 36.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(scheme.background)
                            .padding(3.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(scheme.primary)
                            .clickable(onClick = hapticAction(HapticKind.UI, onEdit)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.profile_edit),
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(if (isTablet) 18.dp else 15.dp),
                        )
                    }
                }
                Spacer(Modifier.width(if (isTablet) 20.dp else 14.dp))
                Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                    Text(
                        text = stringResource(R.string.profile_your_profile).uppercase(locale),
                        style = if (isTablet) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                        letterSpacing = 1.6.sp,
                        maxLines = 1,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = user.username ?: stringResource(R.string.unknown_artist),
                            style = (if (isTablet) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium).copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-0.5).sp,
                            ),
                            autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = if (isTablet) 44.sp else 30.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (user.verified) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.Verified, null, tint = scheme.primary, modifier = Modifier.size(if (isTablet) 26.dp else 20.dp))
                        }
                    }
                }
            }
        }

        val encodedRouteId = encodeRouteParam(routeUserId)
        val collection: (String) -> Unit = { section -> onNavigate("profile_section/$encodedRouteId/$section") }
        Column(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 14.dp).widthIn(max = 1100.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ArtistFactPill(Icons.Rounded.Group, "${count(user.followersCount)} ${stringResource(R.string.profile_followers)}", onFollowers)
                ArtistFactPill(Icons.Rounded.PersonAdd, "${count(user.followingsCount)} ${stringResource(R.string.profile_followings)}", onFollowings)
                val likes = rememberOwnLikesCount(apiCount = if (user.likesCount > 0) user.likesCount else profileViewModel.likedTracks.size)
                if (likes > 0) ArtistFactPill(Icons.Rounded.Favorite, "${count(likes)} ${stringResource(R.string.profile_tab_likes)}") { collection("likes") }
                if (user.trackCount > 0) ArtistFactPill(Icons.Rounded.MusicNote, pluralStringResource(R.plurals.playlist_num_tracks, user.trackCount, user.trackCount)) { collection("tracks") }
                com.alananasss.kittytune.domain.CountryCatalog.formatLocation(
                    city = user.city,
                    countryCode = user.countryCode,
                    countryName = user.country,
                    displayLocale = locale,
                )?.let {
                    ArtistFactPill(Icons.Rounded.Place, it)
                }
            }
            user.description.nonBlankBio()?.let(::decodeHtmlEntities)?.let { about ->
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = about.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = hapticAction(HapticKind.UI, onAbout), shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.artist_read_more), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            OwnProfileActions(playerViewModel, onEdit, onNavigate)
            Spacer(Modifier.height(16.dp))
            OwnProfileShortcuts(onNavigate)
        }
    }
}

@Composable
private fun OwnProfileActions(playerViewModel: PlayerViewModel, onEdit: () -> Unit, onNavigate: (String) -> Unit) {
    val unreadMessages by MessagesRepository.unreadCount.collectAsState()
    val unreadNotifs by NotificationsRepository.unreadCount.collectAsState()
    val hasMessaging = messagingAvailable(playerViewModel.currentUserId)
    LaunchedEffect(hasMessaging) {
        if (hasMessaging) {
            MessagesRepository.refreshUnread()
            NotificationsRepository.refreshUnread()
        }
    }
    val actionHeight = if (rememberWindowSizeInfo().isTablet) 56.dp else 48.dp
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = hapticAction(HapticKind.UI) { onNavigate("upload") },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(actionHeight),
            contentPadding = PaddingValues(horizontal = 20.dp),
        ) {
            Icon(Icons.Rounded.CloudUpload, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.upload_screen_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        FilledTonalButton(
            onClick = hapticAction(HapticKind.UI) { onNavigate("studio") },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(actionHeight),
        ) {
            Icon(Icons.Rounded.BarChart, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.studio_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        FilledTonalButton(
            onClick = hapticAction(HapticKind.UI, onEdit),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(actionHeight),
        ) {
            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.profile_edit), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        FilledTonalButton(
            onClick = hapticAction(HapticKind.UI) { onNavigate("history") },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(actionHeight),
        ) {
            Icon(Icons.Rounded.History, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        if (hasMessaging) {
            FilledTonalButton(
                onClick = hapticAction(HapticKind.UI) { onNavigate("conversations") },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.height(actionHeight),
            ) {
                BadgedBox(badge = { if (unreadMessages > 0) Badge { Text(if (unreadMessages > 99) "99+" else unreadMessages.toString()) } }) {
                    Icon(Icons.Rounded.Forum, null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.messages_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = hapticAction(HapticKind.UI) { onNavigate("notifications") },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.height(actionHeight),
            ) {
                BadgedBox(badge = { if (unreadNotifs > 0) Badge { Text(if (unreadNotifs > 99) "99+" else unreadNotifs.toString()) } }) {
                    Icon(Icons.Rounded.Notifications, null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.profile_menu_notifications), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun OwnProfileShortcuts(onNavigate: (String) -> Unit) {
    val tiles = listOf(
        Triple(Icons.Rounded.Badge, R.string.passport_title to R.string.passport_tagline, "music_passport"),
        Triple(Icons.Rounded.Celebration, R.string.profile_wrapped_title to R.string.profile_wrapped_sub, "wrapped_hub"),
        Triple(Icons.Rounded.Insights, R.string.nav_stats to R.string.profile_stats_sub, "listening_stats"),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                tiles.forEachIndexed { i, (icon, texts, destination) ->
                    val shape = RoundedCornerShape(
                        topStart = if (i == 0) 24.dp else 8.dp, bottomStart = if (i == 0) 24.dp else 8.dp,
                        topEnd = if (i == tiles.lastIndex) 24.dp else 8.dp, bottomEnd = if (i == tiles.lastIndex) 24.dp else 8.dp,
                    )
                    OwnShortcutTile(icon, stringResource(texts.first), stringResource(texts.second), i, shape, Modifier.weight(1f)) {
                        onNavigate(destination)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                tiles.forEachIndexed { i, (icon, texts, destination) ->
                    OwnShortcutTile(
                        icon = icon,
                        title = stringResource(texts.first),
                        subtitle = stringResource(texts.second),
                        index = i,
                        shape = artistGroupShape(i, tiles.size, outer = 24.dp, inner = 8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { onNavigate(destination) }
                }
            }
        }
    }
}

@Composable
private fun OwnShortcutTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    index: Int,
    shape: Shape,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = shelfAccent(index)
    val bg = animatePaletteColor(
        selected = pressed,
        selectedColor = accent.container,
        unselectedColor = MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = tween(140),
        label = "ownShortcut",
    )
    Row(
        modifier
            .height(72.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(bg)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = hapticAction(HapticKind.UI, onClick))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(accent.shape).background(if (pressed) accent.onContainer else accent.container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (pressed) accent.container else accent.onContainer, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (pressed) accent.onContainer else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (pressed) accent.onContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun LazyListScope.ownProfileBody(
    user: User,
    routeUserId: String,
    profileViewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    context: PlaybackContext?,
    allTracks: List<Track>,
    likedTracks: List<Track>,
    repostedTracks: List<Track>,
    onNavigate: (String) -> Unit,
) {
    val encodedRouteId = encodeRouteParam(routeUserId)
    val open: (String) -> Unit = { section -> onNavigate("profile_section/$encodedRouteId/$section") }

    if (likedTracks.isNotEmpty()) item(key = "own_likes") {
        Column {
            ArtistSectionTitle(
                title = stringResource(R.string.profile_tab_likes),
                onOpen = { open("likes") },
                icon = Icons.Rounded.Favorite,
                accentIndex = 0,
                subtitle = stringResource(R.string.profile_likes_sub),
            )
            val notes = likedTracks.take(6).mapNotNull { t -> agoLabel(t.likedAt)?.let { t.id to it } }.toMap()
            ArtistTrackGroup(likedTracks.take(6), likedTracks, playerViewModel, null, showDate = false, showPlays = true, notes = notes)
        }
    }
    if (allTracks.isNotEmpty()) item(key = "own_tracks") {
        Column {
            ArtistSectionTitle(
                title = stringResource(R.string.profile_tab_tracks),
                onOpen = { open("tracks") },
                icon = Icons.Rounded.MusicNote,
                accentIndex = 1,
                subtitle = stringResource(R.string.artist_tracks_sub),
            )
            ArtistTrackGroup(allTracks.take(5), allTracks, playerViewModel, context, showDate = true, showPlays = true)
        }
    }
    if (profileViewModel.playlists.isNotEmpty()) item(key = "own_playlists") {
        Column {
            ArtistSectionTitle(
                title = stringResource(R.string.lib_playlists),
                onOpen = { open("playlists") },
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                accentIndex = 2,
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = artistGutter()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(profileViewModel.playlists, key = { i, p -> "$i:${p.id}" }) { _, playlist ->
                    SquareCard(playlist) { onNavigate(playlist.id.toString()) }
                }
            }
        }
    }
    if (repostedTracks.isNotEmpty()) item(key = "own_reposts") {
        val captions = profileViewModel.ownRepostCaptions()
        val shown = repostedTracks.take(20)
        val reserve = shown.any { !captions[it.id].isNullOrBlank() }
        Column {
            ArtistSectionTitle(
                title = stringResource(R.string.profile_tab_reposts),
                onOpen = { open("reposts") },
                icon = Icons.Rounded.Repeat,
                accentIndex = 3,
                subtitle = stringResource(R.string.profile_reposts_sub),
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
    if (profileViewModel.userComments.isNotEmpty()) item(key = "own_comments") {
        Column {
            ArtistSectionTitle(
                title = stringResource(R.string.profile_tab_comments),
                onOpen = { open("comments") },
                icon = Icons.AutoMirrored.Rounded.Comment,
                accentIndex = 4,
                subtitle = stringResource(R.string.profile_comments_sub),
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
    if (likedTracks.isEmpty() && allTracks.isEmpty() && profileViewModel.playlists.isEmpty() && repostedTracks.isEmpty()) {
        item(key = "own_empty") {
            Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(88.dp).clip(MaterialShapes.SoftBurst.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(38.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.profile_empty),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The words on the listener's own reposts, with what was just changed from a track's menu on top. */
@Composable
internal fun ProfileViewModel.ownRepostCaptions(): Map<Long, String> {
    val current by com.alananasss.kittytune.data.RepostRepository.repostCaptions.collectAsState()
    return repostCaptions + current
}
