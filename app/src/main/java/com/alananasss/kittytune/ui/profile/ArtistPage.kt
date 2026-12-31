@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.profile

import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.ThumbDown
import com.alananasss.kittytune.ui.common.BlockPersonDialog
import com.alananasss.kittytune.data.AccountBlocks
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.data.mix.ArtistMixes
import com.alananasss.kittytune.data.spotify.SpotifyRepository
import com.alananasss.kittytune.data.wave.WaveFeedback
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.PlayingBars
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.common.rememberArtistBannerFor
import com.alananasss.kittytune.ui.common.rememberArtistProfileFor
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.common.viewableCover
import com.alananasss.kittytune.ui.home.ShelfHeader
import com.alananasss.kittytune.ui.home.rememberFilteredTracks
import com.alananasss.kittytune.ui.home.shelfAccent
import com.alananasss.kittytune.ui.library.LibraryViewModel
import com.alananasss.kittytune.ui.messages.MessageShare
import com.alananasss.kittytune.ui.messages.ShareInMessage
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.LocalDate

@Composable
private fun ArtistCoverCollage(covers: List<String>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val lead = covers.first()
    var extracted by remember(lead) { mutableStateOf<Color?>(null) }
    LaunchedEffect(lead) {
        extracted = withContext(Dispatchers.IO) {
            val bmp = ArtistShare.fetchAvatar(lead) ?: return@withContext null
            val palette = Palette.from(bmp).generate()
            val argb = palette.getVibrantColor(palette.getDominantColor(0))
            if (argb != 0) collageTone(Color(argb)) else null
        }
    }
    val base by animateColorAsState(extracted ?: scheme.surfaceContainerHigh, tween(450), label = "collageTone")
    BoxWithConstraints(
        modifier
            .clipToBounds()
            .background(Brush.linearGradient(listOf(base, lerp(base, Color.Black, 0.6f)))),
    ) {
        val side = maxHeight * 0.6f
        val shown = covers.take(4)
        val middle = (shown.size - 1) / 2f
        Box(Modifier.align(Alignment.CenterEnd).padding(end = side * 0.55f).offset(y = -maxHeight * 0.08f)) {
            shown.indices.sortedByDescending { kotlin.math.abs(it - middle) }.forEach { i ->
                val step = i - middle
                AsyncImage(
                    model = shown[i],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(side)
                        .graphicsLayer {
                            translationX = step * side.toPx() * 0.52f
                            translationY = kotlin.math.abs(step) * side.toPx() * 0.06f
                            rotationZ = step * 7f
                        }
                        .shadow(18.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
        }
    }
}

private fun collageTone(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (color.red * 255).toInt(),
        (color.green * 255).toInt(),
        (color.blue * 255).toInt(),
        hsv,
    )
    val saturation = if (hsv[1] < 0.08f) hsv[1] else hsv[1].coerceIn(0.4f, 0.75f)
    return Color.hsv(hsv[0], saturation, hsv[2].coerceIn(0.3f, 0.5f))
}

@Composable
private fun rememberOwnTitles(user: User, profileViewModel: ProfileViewModel): List<String> =
    remember(profileViewModel.popularTracks.size, profileViewModel.allTracks.size, user.id) { profileViewModel.ownTrackTitles }

/** The streaming profile of the artist this page is about, never that of someone who only shares the name. */
@Composable
internal fun rememberCheckedArtistProfile(user: User, profileViewModel: ProfileViewModel) =
    rememberArtistProfileFor(user, rememberOwnTitles(user, profileViewModel), profileViewModel.isSpotifyProfile)

@Composable
internal fun ArtistHero(
    user: User,
    profileViewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    artistContext: PlaybackContext?,
    onNavigate: (String) -> Unit,
    onAbout: () -> Unit,
    onShare: (() -> Unit)? = null,
) {
    val profile = rememberCheckedArtistProfile(user, profileViewModel)
    val streamingBanner = rememberArtistBannerFor(user, rememberOwnTitles(user, profileViewModel), profileViewModel.isSpotifyProfile)
    val banner = user.bannerUrl ?: profileViewModel.spotifyArtist?.headerImageUrl ?: streamingBanner
    val portrait = user.avatarUrl.takeIf { !it.isDefaultAvatar() }?.getHighResAvatarUrl() ?: profile?.avatarUrl
    val heroCovers = remember(profileViewModel.popularTracks.size) {
        profileViewModel.popularTracks.mapNotNull { it.fullResArtwork.takeIf { url -> url.isNotBlank() } }.distinct().take(4)
    }
    val scheme = MaterialTheme.colorScheme
    val about = (user.description.nonBlankBio() ?: profile?.biography.nonBlankBio())?.let(::decodeHtmlEntities)
    val verified = user.verified || profile?.isVerified == true
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val gutter = artistGutter()
    val isTablet = rememberWindowSizeInfo().isTablet
    val bannerHeight = if (isTablet) 280.dp else 188.dp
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
                    .background(scheme.surfaceContainerHigh)
                    .then(if (banner != null) Modifier.viewableCover(banner) else Modifier),
            ) {
                when {
                    banner != null -> AsyncImage(
                        model = banner,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    heroCovers.size >= 3 -> ArtistCoverCollage(heroCovers, Modifier.fillMaxSize())
                    portrait != null -> AsyncImage(
                        model = portrait,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(48.dp),
                    )
                    else -> Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer))))
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.22f),
                                0.35f to Color.Transparent,
                                0.7f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.3f),
                            )
                        ),
                )
            }
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = if (isTablet) 22.dp else 14.dp, end = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                ArtistCookieAvatar(
                    avatar = portrait ?: user.avatarUrl,
                    viewable = portrait,
                    ring = scheme.background,
                    size = avatarSize,
                    ringWidth = avatarRing,
                )
                Spacer(Modifier.width(if (isTablet) 20.dp else 14.dp))
                Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val eyebrow = profileViewModel.externalProviderLabel?.let {
                            "${stringResource(R.string.generic_artist)} • $it".uppercase(locale)
                        } ?: stringResource(R.string.generic_artist).uppercase(locale)
                        Text(
                            text = eyebrow,
                            style = if (isTablet) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = scheme.primary,
                            letterSpacing = 1.6.sp,
                            maxLines = 1,
                        )
                        if (verified) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.Verified, null, tint = scheme.primary, modifier = Modifier.size(if (isTablet) 18.dp else 16.dp))
                        }
                    }
                    Text(
                        text = user.username ?: stringResource(R.string.unknown_artist),
                        style = (if (isTablet) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium).copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                        ),
                        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = if (isTablet) 44.sp else 30.sp),
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 14.dp).widthIn(max = 1100.dp)) {
            val me = playerViewModel.currentUserId
            val socialId = if (messagingAvailable(me) && !profileViewModel.isExternalProfile && !profileViewModel.isCurrentUser && user.id != me) user.id else 0L
            LaunchedEffect(socialId) { profileViewModel.social.load(socialId) }
            val listeners = profileViewModel.spotifyArtist?.monthlyListeners?.takeIf { it > 0 } ?: profile?.monthlyListeners
            val followerCount = when {
                profileViewModel.isSpotifyProfile -> profileViewModel.spotifyArtist?.followers?.takeIf { it > 0 }
                else -> user.followersCount.takeIf { it > 0 }?.toLong()
            }
            val facts = listOfNotNull(
                listeners?.let { Icons.Rounded.Headphones to stringResource(R.string.artist_monthly_listeners, it) },
                profileViewModel.spotifyArtist?.worldRank?.takeIf { it > 0 }?.let {
                    Icons.Rounded.AutoAwesome to stringResource(R.string.spotify_world_rank, it)
                },
                followerCount?.let {
                    Icons.Rounded.Group to "${NumberFormat.getIntegerInstance(locale).format(it)} ${stringResource(R.string.profile_followers)}"
                },
                user.trackCount.takeIf { it > 0 && !profileViewModel.isExternalProfile }?.let {
                    Icons.Rounded.MusicNote to pluralStringResource(R.plurals.playlist_num_tracks, it, it)
                },
                com.alananasss.kittytune.domain.CountryCatalog.formatLocation(
                    city = user.city,
                    countryCode = user.countryCode,
                    countryName = user.country,
                    displayLocale = locale,
                )?.let { Icons.Rounded.Place to it },
            )
            val likedByYou = rememberLikedByYou(if (profileViewModel.isExternalProfile || profileViewModel.isCurrentUser) 0L else user.id)
            if (facts.isNotEmpty() || likedByYou.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    facts.forEach { (icon, text) -> ArtistFactPill(icon, text) }
                    KnownFollowersPill(profileViewModel.social, onPerson = playerViewModel::navigateToArtist)
                    LikedByYouSection(likedByYou.size, user.avatarUrl, onOpen = { onNavigate("profile_section/${user.id}/$LIKED_BY_YOU") })
                }
            }
            if (about != null) {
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
            ArtistActions(user, profileViewModel, playerViewModel, artistContext, onNavigate, onAbout, onShare)
        }
    }
}

internal fun String?.nonBlankBio(): String? =
    this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

internal fun decodeHtmlEntities(text: String): String {
    if ('&' !in text) return text
    return Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|#39);").replace(text) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos", "#39" -> "'"
            else -> {
                val code = if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                code?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: m.value
            }
        }
    }
}

@Composable
internal fun ArtistCookieAvatar(
    avatar: String?,
    viewable: String?,
    ring: Color,
    size: Dp = 152.dp,
    ringWidth: Dp = 6.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val turn by animateFloatAsState(
        if (pressed) 18f else 0f,
        spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow),
        label = "artistAvatarTurn",
    )
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    Box(
        Modifier
            .size(size)
            .graphicsLayer { rotationZ = turn }
            .clip(cookie)
            .background(ring),
        contentAlignment = Alignment.Center,
    ) {
        ArtistAvatar(
            avatarUrl = avatar,
            enableViewer = false,
            modifier = Modifier
                .size(size - ringWidth * 2)
                .graphicsLayer { rotationZ = -turn }
                .clip(cookie)
                .let { if (viewable != null) it.viewableCover(viewable) else it },
        )
    }
}

@Composable
internal fun ArtistFactPill(icon: ImageVector, text: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(onClick = hapticAction(HapticKind.UI, onClick)) else Modifier)
            .padding(start = 11.dp, end = 13.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun ArtistActions(
    user: User,
    profileViewModel: ProfileViewModel,
    playerViewModel: PlayerViewModel,
    artistContext: PlaybackContext?,
    onNavigate: (String) -> Unit,
    onAbout: () -> Unit,
    onOpenShare: (() -> Unit)? = null,
) {
    val contextApp = LocalContext.current
    val prefs = remember(contextApp) { PlayerPreferences(contextApp) }
    val libraryViewModel: LibraryViewModel = viewModel()
    val isSaved by DownloadManager.isArtistSavedFlow(user.id).collectAsState(initial = null)
    val pinKey = "artist_${user.id}"
    val itemMetas by libraryViewModel.allItemMetas.collectAsState()
    val isPinned = itemMetas[pinKey]?.isPinned == true
    var menuOpen by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var shuffling by remember { mutableStateOf(false) }
    // On SoundCloud, unlike "Hide artist" which only concerns this app. The social part is loaded for signed-in people only.
    val canBlock = profileViewModel.social.artistId == user.id && user.id > 0L
    val blocked = canBlock && AccountBlocks.isBlocked(user.id)
    var askBlock by remember { mutableStateOf(false) }
    if (askBlock) BlockPersonDialog(user.id, user.username) { askBlock = false }
    // Asking SoundCloud for a track or an album this artist does not have there.
    var askMissing by remember { mutableStateOf(false) }
    if (askMissing) MissingMusicDialog(user.id, user.username) { askMissing = false }
    val scope = rememberCoroutineScope()
    val popular = rememberFilteredTracks(profileViewModel.popularTracks.ifEmpty { profileViewModel.allTracks })
    val inOrder = rememberFilteredTracks(profileViewModel.allTracks.ifEmpty { profileViewModel.popularTracks })
    val context = artistContext ?: PlaybackContext(user.username.orEmpty(), "profile:${user.id}")

    val playingContext = playerViewModel.currentContext?.navigationId
    val isListening = playingContext == context.navigationId
    val isTrailer = playingContext == "trailer:" + context.navigationId
    val isPlaying = playerViewModel.isPlaying

    val isTablet = rememberWindowSizeInfo().isTablet
    val actionHeight = if (isTablet) 56.dp else 48.dp

    if (showShare) {
        ArtistShareDialog(
            card = rememberArtistShareCard(user, profileViewModel),
            onDismiss = { showShare = false },
            canMessage = messagingAvailable(playerViewModel.currentUserId),
        )
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (blocked) {
            FilledTonalButton(
                onClick = hapticAction(HapticKind.UI) { askBlock = true },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                modifier = Modifier.height(actionHeight),
            ) {
                Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.blocked_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!blocked) PlayShuffleRow(
            onPlay = {
                if (isListening) playerViewModel.togglePlayPause()
                else if (inOrder.isNotEmpty()) playerViewModel.playPlaylist(inOrder.toList(), 0, context, respectShuffle = false)
            },
            onShuffle = {
                if (shuffling) return@PlayShuffleRow
                scope.launch {
                    shuffling = true
                    try {
                        val all = if (profileViewModel.isExternalProfile) profileViewModel.allTracks.toList() else profileViewModel.loadAllTracks()
                        val pool = BlockManager.filterBlocked((all + profileViewModel.popularTracks).distinctBy { it.id })
                        playerViewModel.playPlaylistShuffled(pool, context)
                    } finally {
                        shuffling = false
                    }
                }
            },
            enabled = inOrder.isNotEmpty() || isListening,
            height = actionHeight,
            playContent = {
                if (isListening) {
                    PlayingBars(isPlaying = isPlaying, color = LocalContentColor.current, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        when {
                            !isListening -> R.string.artist_listen
                            isPlaying -> R.string.artist_listening
                            else -> R.string.artist_resume
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            },
            shuffleContent = {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    if (shuffling) LoadingIndicator(Modifier.size(22.dp), color = LocalContentColor.current)
                    else Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.btn_shuffle), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            },
        )

        if (!blocked) FilledTonalButton(
            onClick = hapticAction(HapticKind.UI) {
                if (isTrailer) playerViewModel.togglePlayPause()
                else playerViewModel.playTrailer(popular.toList(), context)
            },
            enabled = popular.isNotEmpty() || isTrailer,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(actionHeight),
        ) {
            if (isTrailer) {
                PlayingBars(isPlaying = isPlaying, color = LocalContentColor.current, modifier = Modifier.size(18.dp))
            } else {
                Icon(Icons.Rounded.SlowMotionVideo, null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(
                    when {
                        !isTrailer -> R.string.artist_trailer
                        isPlaying -> R.string.artist_trailer_playing
                        else -> R.string.artist_resume
                    }
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (blocked) {
            // Nothing to follow, write to or pin.
        } else if (!profileViewModel.isExternalProfile) {
            val following = isSaved != null
            ToggleButton(
                checked = following,
                onCheckedChange = {
                    if (following) profileViewModel.social.forgetNotices()
                    DownloadManager.toggleSaveArtist(user)
                },
                modifier = Modifier.height(actionHeight),
            ) {
                Icon(if (following) Icons.Rounded.Check else Icons.Rounded.PersonAdd, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(if (following) R.string.artist_following else R.string.btn_follow),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (following) ArtistNoticesButton(profileViewModel.social, actionHeight)
            if (messagingAvailable(playerViewModel.currentUserId)) {
                FilledTonalIconButton(
                    onClick = hapticAction(HapticKind.UI) {
                        onNavigate("chat/${user.id}/${Uri.encode(user.username.orEmpty())}")
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(actionHeight),
                ) {
                    Icon(Icons.Rounded.Forum, contentDescription = stringResource(R.string.messages_send_to, user.username.orEmpty()))
                }
            }
            FilledTonalIconToggleButton(
                checked = isPinned,
                onCheckedChange = {
                    if (isSaved == null) DownloadManager.toggleSaveArtist(user)
                    libraryViewModel.togglePinItem(pinKey)
                },
                shapes = IconButtonDefaults.toggleableShapes(),
                modifier = Modifier.size(actionHeight),
            ) {
                Icon(
                    if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = stringResource(if (isPinned) R.string.artist_unpin else R.string.artist_pin),
                )
            }
        } else if (profileViewModel.isSpotifyProfile) {
            val spotifyId = user.permalink ?: user.urn?.removePrefix("spotify:artist:") ?: ""
            val spotifyLiked = isSaved != null || prefs.isSpotifyArtistLiked(spotifyId)
            ToggleButton(
                checked = spotifyLiked,
                onCheckedChange = {
                    val stableArtistId = user.numericId.takeIf { it != 0L }
                        ?: kotlin.math.abs(spotifyId.hashCode().toLong() shl 16 or (spotifyId.reversed().hashCode().toLong() and 0xFFFFL))
                    val targetUser = user.copy(id = stableArtistId, permalink = spotifyId, urn = "spotify:artist:$spotifyId")
                    DownloadManager.toggleSaveArtist(targetUser)
                },
                modifier = Modifier.height(actionHeight),
            ) {
                Icon(if (spotifyLiked) Icons.Rounded.Check else Icons.Rounded.PersonAdd, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(if (spotifyLiked) R.string.artist_following else R.string.btn_follow),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Box {
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI) { menuOpen = true },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(actionHeight),
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.artist_more))
            }
            val artistLabel = stringResource(R.string.generic_artist)
            val links = androidx.compose.ui.platform.LocalUriHandler.current
            val dislikedMsg = stringResource(R.string.artist_disliked)
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, shape = RoundedCornerShape(16.dp)) {
                ArtistMenuItem(Icons.Rounded.AutoAwesome, stringResource(R.string.artist_mix_style, user.username.orEmpty())) {
                    menuOpen = false
                    scope.launch {
                        val tracks = ArtistMixes.inTheStyleOf(user.id.takeIf { !profileViewModel.isExternalProfile }, user.username.orEmpty())
                        if (tracks.isNotEmpty()) playerViewModel.playPlaylist(tracks, 0, context, respectShuffle = false)
                    }
                }
                val radioDest = artistRadioDestination(user, profileViewModel)
                if (radioDest != null) {
                    ArtistMenuItem(Icons.Rounded.Radio, stringResource(R.string.artist_mix_radio, user.username.orEmpty())) {
                        menuOpen = false
                        onNavigate(radioDest)
                    }
                }
                ArtistMenuItem(Icons.Rounded.Share, stringResource(R.string.btn_share)) {
                    menuOpen = false
                    if (onOpenShare != null) onOpenShare() else showShare = true
                }
                val artistLink = user.permalinkUrl?.takeIf { it.contains("soundcloud.com") }
                if (artistLink != null && messagingAvailable(playerViewModel.currentUserId)) {
                    ArtistMenuItem(Icons.Rounded.Forum, stringResource(R.string.messages_send_in_message)) {
                        menuOpen = false
                        MessageShare.open(
                            ShareInMessage(
                                title = user.username.orEmpty(),
                                subtitle = artistLabel,
                                artworkUrl = user.avatarUrl?.getHighResAvatarUrl(),
                                link = artistLink,
                                roundArtwork = true,
                                shareable = com.alananasss.kittytune.ui.share.ShareLink.shareableOf(user, artistLink),
                            )
                        )
                    }
                }
                ArtistMenuItem(Icons.Rounded.Info, stringResource(R.string.artist_about)) {
                    menuOpen = false
                    onAbout()
                }
                if (!profileViewModel.isExternalProfile && user.id > 0L && user.id != playerViewModel.currentUserId) {
                    ArtistMenuItem(Icons.Rounded.LibraryMusic, stringResource(R.string.missing_music_menu)) {
                        menuOpen = false
                        askMissing = true
                    }
                }
                if (profileViewModel.social.artistId == user.id && user.id > 0L) {
                    ArtistMenuItem(Icons.Rounded.Flag, stringResource(R.string.menu_report)) {
                        menuOpen = false
                        links.openUri(com.alananasss.kittytune.ui.player.reportUrl(playerViewModel.currentUserId, "soundcloud:users:${user.id}"))
                    }
                }
                if (canBlock) {
                    ArtistMenuItem(
                        icon = if (blocked) Icons.Rounded.PersonAdd else Icons.Rounded.Block,
                        text = stringResource(if (blocked) R.string.comment_unblock_user else R.string.comment_block_user),
                        danger = !blocked,
                    ) {
                        menuOpen = false
                        askBlock = true
                    }
                }
                val blockedArtistIds by BlockManager.blockedArtistIdsFlow.collectAsState()
                val isArtistBlocked = user.id in blockedArtistIds
                ArtistMenuItem(
                    icon = if (isArtistBlocked) Icons.Rounded.Person else Icons.Rounded.PersonOff,
                    text = stringResource(if (isArtistBlocked) R.string.menu_unblock_artist else R.string.menu_block_artist),
                    danger = !isArtistBlocked,
                ) {
                    menuOpen = false
                    if (isArtistBlocked) {
                        BlockManager.unblockArtist(user.id)
                    } else {
                        BlockManager.blockArtist(
                            artistId = user.id,
                            artistName = user.username.orEmpty(),
                            avatarUrl = user.avatarUrl,
                            source = profileViewModel.providerSource,
                            currentlyPlayingTrack = playerViewModel.currentTrack,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                ArtistMenuItem(Icons.Rounded.ThumbDown, stringResource(R.string.artist_dislike), danger = true) {
                    menuOpen = false
                    WaveFeedback.dislikeArtist(user.username.orEmpty())
                    Toaster.show(dislikedMsg)
                }
            }
        }
    }
}

@Composable
private fun ArtistMenuItem(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(text, color = color) },
        leadingIcon = { Icon(icon, null, tint = if (danger) color else MaterialTheme.colorScheme.onSurfaceVariant) },
        onClick = onClick,
    )
}

internal data class ArtistMoreEntry(val icon: ImageVector, val label: String, val count: Int, val section: String)

@Composable
internal fun ArtistMoreRow(entries: List<ArtistMoreEntry>, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    Column(Modifier.fillMaxWidth()) {
        ArtistSectionTitle(stringResource(R.string.artist_more_title), onOpen = null, icon = Icons.Rounded.Apps, accentIndex = 2)
        FlowRow(
            modifier = Modifier.padding(horizontal = artistGutter()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            entries.forEach { entry ->
                FilledTonalButton(
                    onClick = hapticAction(HapticKind.UI) { onOpen(entry.section) },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(entry.icon, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(entry.label, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        NumberFormat.getIntegerInstance(locale).format(entry.count),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

internal fun externalCollectionDestination(playlist: com.alananasss.kittytune.domain.Playlist, isPlaylistFallback: Boolean = false): String {
    val rawUrn = playlist.urn
    return when {
        rawUrn != null && (
            rawUrn.startsWith("spotify:") ||
                rawUrn.startsWith("deezer:") ||
                rawUrn.startsWith("tidal:") ||
                rawUrn.startsWith("qobuz:") ||
                rawUrn.startsWith("vk:")
            ) -> rawUrn
        !playlist.permalink.isNullOrBlank() && playlist.permalinkUrl?.contains("spotify") == true ->
            if (isPlaylistFallback) "spotify_playlist:${playlist.permalink}" else "spotify_album:${playlist.permalink}"
        else -> playlist.id.toString()
    }
}

internal fun artistRadioDestination(user: User, profileViewModel: ProfileViewModel): String? =
    when (profileViewModel.providerSource) {
        "spotify" -> {
            val id = SpotifyRepository.extractId(user.permalink ?: user.urn ?: "")
            id.takeIf { it.isNotBlank() }?.let { "spotify_radio:$it" }
        }
        "deezer" -> {
            val id = (user.permalink ?: user.urn?.removePrefix("deezer:artist:")).orEmpty().trim()
            id.takeIf { it.isNotBlank() }?.let { "deezer_radio:$it" }
        }
        "tidal" -> {
            val seed = profileViewModel.popularTracks.firstOrNull()?.permalink?.removePrefix("tidal:track:")?.trim()
            seed?.takeIf { it.isNotBlank() }?.let { "tidal_radio:$it" }
        }
        "qobuz" -> {
            val seed = profileViewModel.popularTracks.firstOrNull()?.permalink?.removePrefix("qobuz:track:")?.trim()
            seed?.takeIf { it.isNotBlank() }?.let { "qobuz_radio:$it" }
        }
        "vk" -> null
        else -> "station_artist:${user.id}"
    }

@Composable
internal fun ArtistSectionTitle(
    title: String,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.MusicNote,
    accentIndex: Int = 0,
    subtitle: String? = null,
) {
    ShelfHeader(
        title = title,
        subtitle = subtitle,
        icon = icon,
        accent = shelfAccent(accentIndex),
        modifier = modifier.padding(top = 24.dp),
        onSeeAll = onOpen,
    )
}

@Composable
internal fun NewReleaseCard(
    release: ArtistRelease,
    playerViewModel: PlayerViewModel,
    context: PlaybackContext?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    previous: Boolean = false,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(if (previous) 20.dp else 24.dp),
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val isTablet = rememberWindowSizeInfo().isTablet
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scheme = MaterialTheme.colorScheme
    val container = animatePaletteColor(
        selected = pressed,
        selectedColor = scheme.surfaceContainerHigh,
        unselectedColor = scheme.surfaceContainer,
        label = "newReleaseContainer",
    )
    val cover = when {
        previous -> 68.dp
        isTablet -> 132.dp
        else -> 104.dp
    }
    Surface(
        shape = shape,
        color = container,
        modifier = modifier
            .pressScale(interaction, pressedScale = 0.98f)
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onLongClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    playerViewModel.showArtistReleaseOptions(release)
                },
            ) { playerViewModel.openArtistRelease(release, context, onNavigate) },
    ) {
        Row(Modifier.padding(if (previous) 12.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = release.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(cover).clip(RoundedCornerShape(if (previous) 14.dp else 16.dp)).background(scheme.surfaceVariant),
            )
            Spacer(Modifier.width(if (previous) 12.dp else 14.dp))
            Column(Modifier.weight(1f)) {
                val today = LocalDate.now()
                if (!previous) release.freshness(today)?.let {
                    ReleaseFreshnessBadge(it)
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = release.title,
                    style = if (previous) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = if (previous) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                release.artist.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(2.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val released = release.day?.let { formatReleaseDay(it, today) }
                val facts = listOfNotNull(released, release.sizeLabel())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReleaseKindBadge(release)
                    if (facts.isNotEmpty()) {
                        Text(
                            text = facts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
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
private fun ArtistRelease.sizeLabel(): String? = when (this) {
    is ArtistRelease.Song -> track.actualDurationMs.takeIf { it > 0 }?.let {
        val seconds = it / 1000
        String.format("%d:%02d", seconds / 60, seconds % 60)
    }
    is ArtistRelease.Record -> playlist.trackCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.playlist_num_tracks, it, it) }
}

internal data class ArtistMix(
    val label: String,
    val title: String,
    val imageUrl: String?,
    val icon: ImageVector,
    val load: suspend () -> List<Track>,
)

@Composable
internal fun rememberArtistMixes(user: User, profileViewModel: ProfileViewModel): List<ArtistMix> {
    val name = user.username.orEmpty()
    val members = remember(name) { ArtistMixes.membersOf(name) }
    val avatar = user.avatarUrl?.takeIf { !it.isDefaultAvatar() }
    val labelBest = stringResource(R.string.artist_mix_label_best)
    val labelStyle = stringResource(R.string.artist_mix_label_style)
    val labelRare = stringResource(R.string.artist_mix_label_rare)
    val titleStyle = stringResource(R.string.artist_mix_style, name)
    val titleRare = stringResource(R.string.artist_mix_rare)
    val bestTitles = members.associateWith { stringResource(R.string.artist_mix_best, it) }
    val selfBestTitle = stringResource(R.string.artist_mix_best, name)

    return remember(user.id, members, profileViewModel.popularTracks.size, profileViewModel.allTracks.size) {
        buildList {
            if (members.size >= 2) {
                members.forEach { member ->
                    add(ArtistMix(labelBest, bestTitles[member] ?: selfBestTitle, null, Icons.Rounded.LocalFireDepartment) {
                        ArtistMixes.bestOf(member)
                    })
                }
            } else {
                val bestCover = profileViewModel.popularTracks.firstOrNull()?.fullResArtwork?.takeIf { it.isNotBlank() } ?: avatar
                add(ArtistMix(labelBest, selfBestTitle, bestCover, Icons.Rounded.LocalFireDepartment) {
                    (profileViewModel.popularTracks + profileViewModel.allTracks).distinctBy { it.id }.sortedByDescending { it.playbackCount }
                })
            }
            add(ArtistMix(labelStyle, titleStyle, avatar, Icons.Rounded.AutoAwesome) {
                ArtistMixes.inTheStyleOf(user.id.takeIf { !profileViewModel.isExternalProfile }, name)
            })
            if (profileViewModel.allTracks.size > 8) {
                val rareCover = profileViewModel.allTracks.lastOrNull()?.fullResArtwork?.takeIf { it.isNotBlank() } ?: avatar
                add(ArtistMix(labelRare, titleRare, rareCover, Icons.Rounded.Diamond) {
                    ArtistMixes.rareTracks(profileViewModel.allTracks.toList())
                })
            }
        }
    }
}

@Composable
internal fun ArtistMixCard(mix: ArtistMix, accentIndex: Int = 0, onPlay: (List<Track>) -> Unit) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val cardWidth = if (isTablet) 330.dp else 284.dp
    val cardHeight = if (isTablet) 156.dp else 138.dp
    val artSize = if (isTablet) 124.dp else 104.dp

    val scheme = MaterialTheme.colorScheme
    val (container, onContainer, strong, onStrong) = when (Math.floorMod(accentIndex, 3)) {
        0 -> listOf(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary)
        1 -> listOf(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary, scheme.onTertiary)
        else -> listOf(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary, scheme.onSecondary)
    }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val turn by animateFloatAsState(
        if (pressed) 22f else 0f,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow),
        label = "mixTurn",
    )
    val corner by animateDpAsState(if (pressed) 34.dp else 26.dp, label = "mixCorner")
    val shape = when (mix.icon) {
        Icons.Rounded.LocalFireDepartment -> MaterialShapes.Sunny
        Icons.Rounded.AutoAwesome -> MaterialShapes.Clover4Leaf
        Icons.Rounded.Diamond -> MaterialShapes.Gem
        else -> MaterialShapes.Cookie9Sided
    }.toShape()
    val play: () -> Unit = {
        if (!isLoading) scope.launch {
            isLoading = true
            try {
                val tracks = mix.load()
                if (tracks.isNotEmpty()) onPlay(tracks)
            } finally {
                isLoading = false
            }
        }
    }
    Row(
        Modifier
            .width(cardWidth)
            .height(cardHeight)
            .pressScale(interaction)
            .clip(RoundedCornerShape(corner))
            .background(container)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = hapticAction(HapticKind.UI, play))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(artSize), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer { rotationZ = turn }.clip(shape).background(strong.copy(alpha = 0.22f)))
            if (mix.imageUrl != null) {
                AsyncImage(
                    model = mix.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(artSize - 16.dp).graphicsLayer { rotationZ = turn }.clip(shape).background(scheme.surfaceContainerHighest),
                )
            } else {
                Icon(mix.icon, null, tint = onContainer, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(mix.icon, null, tint = onContainer.copy(alpha = 0.8f), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    mix.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = onContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                mix.title,
                style = if (isTablet) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = onContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(strong)
                    .clickable(onClick = hapticAction(HapticKind.UI, play)),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) LoadingIndicator(Modifier.size(26.dp), color = onStrong)
                else Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_play), tint = onStrong, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
internal fun ArtistAboutDialog(
    user: User,
    profileViewModel: ProfileViewModel,
    onDismiss: () -> Unit,
    playerViewModel: PlayerViewModel,
    socialLinks: List<com.alananasss.kittytune.domain.ProfileSocialLink> = emptyList(),
    supportLink: com.alananasss.kittytune.domain.ProfileSocialLink? = null,
) {
    val profile = rememberCheckedArtistProfile(user, profileViewModel)
    val text = (user.description.nonBlankBio() ?: profile?.biography.nonBlankBio())?.let(::decodeHtmlEntities).orEmpty()
    val uriHandler = LocalUriHandler.current
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(user.username ?: stringResource(R.string.artist_about), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                profile?.monthlyListeners?.let {
                    Text(
                        stringResource(R.string.artist_monthly_listeners, it),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (text.isNotBlank()) {
                    ExpandableDescription(
                        text = text,
                        onUrlClick = { url -> runCatching { uriHandler.openUri(url) } },
                        onMentionClick = { username -> playerViewModel.resolveAndNavigateToArtist(username.removePrefix("@")) },
                    )
                }
                LaunchedEffect(user.id) { if (user.id != playerViewModel.currentUserId) playerViewModel.artistSupport.load(user.id) }
                playerViewModel.artistSupport.offerOf(user.id)?.takeIf { user.id != playerViewModel.currentUserId }?.let { offer ->
                    var paying by remember { mutableStateOf(false) }
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = hapticAction(HapticKind.UI) { paying = true }) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.support_artist, user.username.orEmpty()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (paying) com.alananasss.kittytune.ui.player.SupportArtistDialog(
                        artist = user.username.orEmpty(),
                        offer = offer,
                        opening = playerViewModel.artistSupport.opening,
                        onPay = { playerViewModel.supportArtist(user.id, 0L, it) { paying = false } },
                        onClose = { paying = false },
                    )
                }
                if (supportLink != null) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.profile_support_link).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = hapticAction(HapticKind.UI) { runCatching { uriHandler.openUri(supportLink.url) } },
                    ) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = supportLink.title?.takeIf { it.isNotBlank() } ?: supportLink.url,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (socialLinks.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.profile_social_links).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        socialLinks.forEach { link ->
                            val label = link.title?.takeIf { it.isNotBlank() }
                                ?: link.network.replaceFirstChar { it.uppercase() }
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { runCatching { uriHandler.openUri(link.url) } },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                shape = CircleShape,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) {
                Text(stringResource(R.string.btn_close))
            }
        },
    )
}
