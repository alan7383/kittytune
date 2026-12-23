@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.alananasss.kittytune.ui.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alananasss.kittytune.data.yearlyplayback.Block
import com.alananasss.kittytune.data.yearlyplayback.WrappedHubAvailability
import com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackData
import com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackRepository
import com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackTarget
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.pressScale
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackRepository.Companion.LATEST_WRAPPED_STORY_YEAR

private data class ArchiveWrappedYear(
    val year: Int,
    val titleKey: Int,
    val subtitleKey: Int,
    val subtitleUsesYear: Boolean,
    val hasInteractiveStory: Boolean,
    val hasPlaylist: Boolean,
    val playlistUrn: String,
)

internal data class WrappedPreviewPeek(
    val topTrackTitle: String?,
    val topTrackArtist: String?,
    val topTrackArt: String?,
    val topArtistName: String?,
    val topArtistArt: String?,
    val hoursLabel: String?,
)

private object WrappedHomeProbeCache {
    private data class Probe(val userId: String, val available: Boolean, val expiresAt: Long)
    private var probe: Probe? = null

    fun get(userId: String): Boolean? =
        probe?.takeIf { it.userId == userId && android.os.SystemClock.elapsedRealtime() < it.expiresAt }?.available

    fun set(userId: String, available: Boolean) {
        val ttl = if (available) 30 * 60_000L else 60_000L
        probe = Probe(userId, available, android.os.SystemClock.elapsedRealtime() + ttl)
    }
}

/**
 * Compact, dismissible Home announcement card shown when live 2026 Wrapped is available on the account.
 */
@Composable
fun HomeWrappedAnnouncementCard(
    userId: String,
    isGuest: Boolean,
    onOpenWrapped: () -> Unit,
    modifier: Modifier = Modifier,
    topSpacing: Dp = 0.dp,
    bottomSpacing: Dp = 0.dp,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("wrapped_announcement", 0) }
    val dismissalKey = "$userId-$LATEST_WRAPPED_STORY_YEAR"
    var dismissed by remember(dismissalKey) { mutableStateOf(prefs.getBoolean(dismissalKey, false)) }
    val isAvailable by produceState(
        initialValue = WrappedHomeProbeCache.get(userId) ?: false,
        key1 = userId,
        key2 = isGuest,
        key3 = dismissed,
    ) {
        if (isGuest || userId.isBlank() || dismissed) {
            value = false
            return@produceState
        }
        val cached = WrappedHomeProbeCache.get(userId)
        if (cached != null) {
            value = cached
            return@produceState
        }
        val available = YearlyPlaybackRepository(context)
            .isPlaybackAvailable(LATEST_WRAPPED_STORY_YEAR, YearlyPlaybackTarget.FAN)
        WrappedHomeProbeCache.set(userId, available)
        value = available
    }

    AnimatedVisibility(
        visible = isAvailable && !dismissed && !isGuest,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        Column {
            if (topSpacing > 0.dp) {
                Spacer(Modifier.height(topSpacing))
            }
            WrappedAnnouncementBannerCard(
                year = LATEST_WRAPPED_STORY_YEAR,
                onOpenWrapped = onOpenWrapped,
                onDismiss = {
                    dismissed = true
                    prefs.edit().putBoolean(dismissalKey, true).apply()
                },
                modifier = if (bottomSpacing > 0.dp) Modifier.padding(bottom = bottomSpacing) else Modifier,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WrappedAnnouncementBannerCard(
    year: Int,
    onOpenWrapped: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onOpenWrapped,
        shape = RoundedCornerShape(28.dp),
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            WrappedHeroAmbientDecor(
                accentColor = scheme.secondary,
                burstSize = 156.dp,
                burstOffsetX = 32.dp,
                burstOffsetY = (-36).dp,
                alpha = 0.11f,
            )

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isCompact = maxWidth < 560.dp

                if (isCompact) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(end = 34.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                WrappedScallopedBadge(
                                    spec = WrappedWaveSpec.Cookie12,
                                    containerColor = scheme.secondary,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Text(
                                        text = "'${year.toString().takeLast(2)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Black,
                                        color = scheme.onSecondary,
                                    )
                                }

                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.yearly_playback_in_prep_title, year.toString()),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(R.string.yearly_playback_ready_desc, year.toString()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSecondaryContainer.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Button(
                                onClick = onOpenWrapped,
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.secondary,
                                    contentColor = scheme.onSecondary,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 36.dp).pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.yearly_playback_home_cta), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .size(32.dp)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.yearly_playback_home_dismiss),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        WrappedScallopedBadge(
                            spec = WrappedWaveSpec.Cookie12,
                            containerColor = scheme.secondary,
                            modifier = Modifier.size(56.dp),
                        ) {
                            Text(
                                text = "'${year.toString().takeLast(2)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = scheme.onSecondary,
                            )
                        }

                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.yearly_playback_in_prep_title, year.toString()),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = stringResource(R.string.yearly_playback_ready_desc, year.toString()),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Button(
                            onClick = onOpenWrapped,
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.secondary,
                                contentColor = scheme.onSecondary,
                            ),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.yearly_playback_home_cta), fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        IconButton(
                            onClick = onDismiss,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(34.dp).pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.yearly_playback_home_dismiss),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WrappedHubScreen(
    user: User?,
    isGuest: Boolean,
    onBackClick: () -> Unit,
    onLaunchStory: (year: Int, target: YearlyPlaybackTarget) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val featuredYear = LATEST_WRAPPED_STORY_YEAR
    val accountCreationYear = remember(user, isGuest, featuredYear) {
        user?.createdAt?.take(4)?.toIntOrNull() ?: if (isGuest) featuredYear else 2025
    }
    val userId = remember(user) {
        user?.id?.takeIf { it > 0L }?.toString().orEmpty()
    }

    var selectedTarget by remember(userId) { mutableStateOf(YearlyPlaybackTarget.FAN) }
    val repository = remember(context) { YearlyPlaybackRepository(context) }

    val availability by produceState(
        initialValue = WrappedHubAvailability(isChecking = !isGuest && userId.isNotEmpty()),
        key1 = userId,
        key2 = featuredYear,
        key3 = isGuest,
    ) {
        value = WrappedHubAvailability(isChecking = !isGuest && userId.isNotBlank())
        value = repository.fetchHubAvailability(userId = userId, featuredYear = featuredYear, isGuest = isGuest)
    }

    val hasCreatorEdition = availability.creatorStoryAvailable[featuredYear] == true
    LaunchedEffect(hasCreatorEdition) {
        if (!hasCreatorEdition && selectedTarget == YearlyPlaybackTarget.CREATOR) {
            selectedTarget = YearlyPlaybackTarget.FAN
        }
    }

    val isFeaturedStoryAvailable = if (selectedTarget == YearlyPlaybackTarget.CREATOR) {
        availability.creatorStoryAvailable[featuredYear] == true
    } else {
        availability.fanStoryAvailable[featuredYear] == true
    }
    val isFeaturedPlaylistAvailable = availability.playlistAvailable[featuredYear] == true
    val featuredPlaylistUrn = remember(userId, featuredYear) {
        if (userId.isNotEmpty()) {
            "soundcloud:system-playlists:your-playback:$userId:$featuredYear"
        } else {
            "soundcloud:playlists:playback_$featuredYear"
        }
    }

    val previewPeek by produceState<WrappedPreviewPeek?>(
        initialValue = null,
        key1 = isFeaturedStoryAvailable,
        key2 = selectedTarget,
        key3 = userId,
    ) {
        value = null
        if (isFeaturedStoryAvailable) {
            value = repository.fetchData(selectedTarget, featuredYear).getOrNull()?.toPreviewPeek()
        }
    }

    val archiveYears = remember(userId, featuredYear, availability) {
        val highestArchive = featuredYear - 1
        (highestArchive downTo 2023).map { yr ->
            val urn = if (userId.isNotEmpty()) {
                "soundcloud:system-playlists:your-playback:$userId:$yr"
            } else {
                "soundcloud:playlists:playback_$yr"
            }
            val hasStory = when {
                yr >= 2026 -> availability.fanStoryAvailable[yr] ?: true
                yr == 2025 -> availability.fanStoryAvailable[2025] == true
                else -> false
            }
            val hasPlaylist = availability.playlistAvailable[yr] ?: (yr >= 2024 && !availability.isChecking)
            val titleKey = if (yr >= 2025) R.string.yearly_playback_year_title else R.string.yearly_playback_playback_year_title
            val (subtitleKey, usesYear) = when {
                yr == 2026 && hasStory -> R.string.yearly_playback_archive_2026_subtitle to false
                yr == 2025 && hasStory -> R.string.yearly_playback_archive_2025_subtitle to false
                yr >= 2025 -> R.string.yearly_playback_archive_playlist_subtitle to true
                yr == 2024 -> R.string.yearly_playback_archive_2024_subtitle to false
                else -> R.string.yearly_playback_archive_2023_subtitle to false
            }
            ArchiveWrappedYear(
                year = yr,
                titleKey = titleKey,
                subtitleKey = subtitleKey,
                subtitleUsesYear = usesYear,
                hasInteractiveStory = hasStory,
                hasPlaylist = hasPlaylist,
                playlistUrn = urn,
            )
        }
    }

    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    val titleStyle = LocalTextStyle.current
                    Text(
                        text = stringResource(R.string.yearly_playback_title),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 20.sp,
                            maxFontSize = titleStyle.fontSize,
                        ),
                    )
                },
                subtitle = {
                    Text(
                        text = if (user?.createdAt != null) {
                            stringResource(R.string.yearly_playback_member_since, accountCreationYear.toString())
                        } else {
                            stringResource(R.string.yearly_playback_hub_subtitle)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = onBackClick,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = scheme.surfaceVariant.copy(alpha = 0.6f),
                            contentColor = scheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_close))
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.background,
                    scrolledContainerColor = scheme.surfaceContainer,
                ),
            )
        },
        containerColor = scheme.background,
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val horizontalPadding = if (maxWidth >= 600.dp) 24.dp else 16.dp
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 340.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 8.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (hasCreatorEdition) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "edition") {
                        ExpressiveConnectedButtonGroup(
                            options = listOf(YearlyPlaybackTarget.FAN, YearlyPlaybackTarget.CREATOR),
                            selectedOption = selectedTarget,
                            onOptionSelected = { selectedTarget = it },
                            modifier = Modifier.fillMaxWidth(),
                            labelProvider = { targetOption ->
                                Text(
                                    stringResource(if (targetOption == YearlyPlaybackTarget.CREATOR) R.string.yearly_playback_creator_edition else R.string.yearly_playback_fan_edition),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                        )
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "featured") {
                    FeaturedWrappedHeroCard(
                        year = featuredYear,
                        target = selectedTarget,
                        isChecking = availability.isChecking,
                        isStoryAvailable = isFeaturedStoryAvailable,
                        isPlaylistAvailable = isFeaturedPlaylistAvailable,
                        playlistUrn = featuredPlaylistUrn,
                        previewPeek = previewPeek,
                        onLaunchStory = { onLaunchStory(featuredYear, selectedTarget) },
                        onOpenPlaylist = onOpenPlaylist,
                    )
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "archives_header") {
                    Column(Modifier.padding(top = 10.dp, bottom = 2.dp)) {
                        Text(
                            text = stringResource(R.string.yearly_playback_archives_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.yearly_playback_archives_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                items(archiveYears, key = { it.year }) { item ->
                    val isEligible = item.year >= accountCreationYear
                    val isAvailable = item.hasInteractiveStory || item.hasPlaylist
                    ArchiveYearExpressiveCard(
                        item = item,
                        isEligible = isEligible,
                        isAvailable = isAvailable,
                        accountCreationYear = accountCreationYear,
                        onLaunchStory = { onLaunchStory(item.year, YearlyPlaybackTarget.FAN) },
                        onOpenPlaylist = onOpenPlaylist,
                    )
                }
            }
        }
    }
}

private fun YearlyPlaybackData.toPreviewPeek(): WrappedPreviewPeek {
    val artboards = blocks.filterIsInstance<Block.ArtBoard>()
    val tracksBoard = artboards.firstOrNull { it.artboardId.contains("topTrack", ignoreCase = true) || it.artboardId.contains("topSongsList", ignoreCase = true) }
    val artistsBoard = artboards.firstOrNull { it.artboardId.contains("topArtist", ignoreCase = true) }
    val totalsBoard = artboards.firstOrNull { it.artboardId.contains("totalPlay", ignoreCase = true) || it.artboardId.contains("ListenedTime", ignoreCase = true) }

    return WrappedPreviewPeek(
        topTrackTitle = tracksBoard?.text("track1") ?: tracksBoard?.text("trackName1"),
        topTrackArtist = tracksBoard?.text("artist1") ?: tracksBoard?.text("artistName1"),
        topTrackArt = imageUrl("topTrack01") ?: imageUrl("topSongsListImage01") ?: tracksBoard?.backgroundTrack?.sizedArtworkUrl("t500x500"),
        topArtistName = artistsBoard?.text("artist1") ?: artistsBoard?.text("artistName1"),
        topArtistArt = imageUrl("topArtistImage01") ?: imageUrl("topArtistsImage01"),
        hoursLabel = totalsBoard?.text("hours") ?: totalsBoard?.text("textMid"),
    )
}

@Composable
internal fun FeaturedWrappedHeroCard(
    year: Int,
    target: YearlyPlaybackTarget,
    isChecking: Boolean,
    isStoryAvailable: Boolean,
    isPlaylistAvailable: Boolean,
    playlistUrn: String,
    previewPeek: WrappedPreviewPeek?,
    onLaunchStory: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = if (isStoryAvailable) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        contentColor = if (isStoryAvailable) scheme.onSecondaryContainer else scheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            WrappedHeroAmbientDecor(
                accentColor = if (isStoryAvailable) scheme.secondary else scheme.onSurfaceVariant,
                burstSize = 250.dp,
                burstOffsetX = 48.dp,
                burstOffsetY = (-68).dp,
                alpha = if (isStoryAvailable) 0.13f else 0.05f,
                showSecondaryLobe = isStoryAvailable,
            )

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val heroPadding = if (maxWidth < 480.dp) 22.dp else 28.dp
                val isWide = maxWidth >= 680.dp && previewPeek != null && isStoryAvailable
                Box(Modifier.fillMaxWidth().padding(heroPadding)) {
                val mainContent: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        WrappedScallopedBadge(
                            spec = WrappedWaveSpec.Cookie12,
                            containerColor = if (isStoryAvailable) scheme.secondary else scheme.secondaryContainer,
                            modifier = Modifier.size(62.dp),
                        ) {
                            Text(
                                text = "'${year.toString().takeLast(2)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = if (isStoryAvailable) scheme.onSecondary else scheme.onSecondaryContainer,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.yearly_playback_in_prep_title, year.toString()),
                                style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = (-0.5).sp),
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                text = stringResource(
                                    if (isStoryAvailable) R.string.yearly_playback_ready_desc else R.string.yearly_playback_in_prep_desc,
                                    year.toString(),
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = (if (isStoryAvailable) scheme.onSecondaryContainer else scheme.onSurfaceVariant).copy(alpha = 0.86f),
                                modifier = Modifier.widthIn(max = 520.dp),
                            )
                        }

                        when {
                            isStoryAvailable && isPlaylistAvailable -> {
                                WrappedStoryPlaylistSplitButton(
                                    onLaunchStory = onLaunchStory,
                                    onOpenPlaylist = { onOpenPlaylist(playlistUrn) },
                                    containerColor = scheme.secondary,
                                    contentColor = scheme.onSecondary,
                                    heroSize = true,
                                )
                            }
                            isStoryAvailable -> {
                                Button(
                                    onClick = onLaunchStory,
                                    shapes = ButtonDefaults.shapesFor(50.dp),
                                    contentPadding = ButtonDefaults.contentPaddingFor(50.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.secondary,
                                        contentColor = scheme.onSecondary,
                                    ),
                                    modifier = Modifier.height(50.dp).pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.yearly_playback_launch_story), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                            isPlaylistAvailable -> {
                                FilledTonalButton(
                                    onClick = { onOpenPlaylist(playlistUrn) },
                                    shapes = ButtonDefaults.shapes(),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = scheme.secondaryContainer,
                                        contentColor = scheme.onSecondaryContainer,
                                    ),
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(Icons.Rounded.Headphones, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.yearly_playback_view_playlist), fontWeight = FontWeight.Bold)
                                }
                            }
                            else -> {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = scheme.surfaceContainerHighest,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(
                                                imageVector = if (isChecking) Icons.Rounded.AutoAwesome else Icons.Rounded.Schedule,
                                                contentDescription = null,
                                                tint = scheme.secondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = stringResource(if (isChecking) R.string.yearly_playback_checking_status else R.string.yearly_playback_in_prep_status),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = scheme.onSurfaceVariant,
                                            )
                                        }
                                        if (isChecking) {
                                            LinearWavyProgressIndicator(
                                                color = scheme.secondary,
                                                trackColor = scheme.secondary.copy(alpha = 0.24f),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        mainContent(Modifier.weight(1.08f))
                        FeaturedPreviewMosaic(
                            peek = previewPeek,
                            year = year,
                            onClick = onLaunchStory,
                            modifier = Modifier.weight(0.92f),
                        )
                    }
                } else {
                    mainContent(Modifier.fillMaxWidth())
                }
                }
            }
        }
    }
}

@Composable
private fun FeaturedPreviewMosaic(
    peek: WrappedPreviewPeek,
    year: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainer,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.28f)),
        modifier = modifier.pressScale(interaction, 0.985f).pointerHoverIcon(PointerIcon.Hand),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 8.dp, bottomEnd = 8.dp),
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.MusicNote, null, tint = scheme.onSecondaryContainer)
                        peek.topTrackArt?.let { url ->
                            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.yearly_playback_top_tracks_label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.secondary,
                        )
                        Text(
                            text = peek.topTrackTitle ?: year.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        peek.topTrackArtist?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val hasHours = peek.hoursLabel != null
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 8.dp,
                        topEnd = 8.dp,
                        bottomStart = 20.dp,
                        bottomEnd = if (hasHours) 8.dp else 20.dp,
                    ),
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurface,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(MaterialShapes.Flower.toShape())
                                .background(scheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Person, null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                            peek.topArtistArt?.let { url ->
                                AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(R.string.yearly_playback_top_artists_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = peek.topArtistName ?: "SoundCloud",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                peek.hoursLabel?.let { hrs ->
                    Surface(
                        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 20.dp),
                        color = scheme.secondary,
                        contentColor = scheme.onSecondary,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = hrs,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                            )
                            Text(
                                text = stringResource(R.string.yearly_playback_hours_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSecondary.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.WrappedHeroAmbientDecor(
    accentColor: Color,
    burstSize: androidx.compose.ui.unit.Dp,
    burstOffsetX: androidx.compose.ui.unit.Dp,
    burstOffsetY: androidx.compose.ui.unit.Dp,
    alpha: Float,
    showSecondaryLobe: Boolean = false,
) {
    val rotation = rememberInfiniteTransition(label = "wrappedDecor")
    val rot = rotation.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(36_000, easing = LinearEasing), RepeatMode.Restart),
        label = "wrappedRotation",
    )
    Box(Modifier.matchParentSize()) {
        Canvas(Modifier.matchParentSize()) {
            val radius = maxOf(size.width, size.height) * 0.65f
            val center = Offset(size.width * 0.86f, size.height * 0.18f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = alpha * 0.85f), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = burstOffsetX, y = burstOffsetY)
                .size(burstSize)
                .graphicsLayer { rotationZ = rot.value }
                .clip(MaterialShapes.SoftBurst.toShape())
                .background(accentColor.copy(alpha = alpha)),
        )
        if (showSecondaryLobe) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-42).dp, y = 46.dp)
                    .size(144.dp)
                    .graphicsLayer { rotationZ = -rot.value * 0.65f }
                    .clip(MaterialShapes.Flower.toShape())
                    .background(accentColor.copy(alpha = alpha * 0.65f)),
            )
        }
    }
}

@Composable
private fun WrappedStoryPlaylistSplitButton(
    onLaunchStory: () -> Unit,
    onOpenPlaylist: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.secondary,
    contentColor: Color = MaterialTheme.colorScheme.onSecondary,
    heroSize: Boolean = false,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val splitColors = ButtonDefaults.filledTonalButtonColors(
        containerColor = containerColor,
        contentColor = contentColor,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "splitChevron",
    )
    val targetHeight = if (heroSize) 48.dp else SplitButtonDefaults.SmallContainerHeight
    Box {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onClick = onLaunchStory,
                    shapes = SplitButtonDefaults.leadingButtonShapesFor(targetHeight),
                    contentPadding = SplitButtonDefaults.leadingButtonContentPaddingFor(targetHeight),
                    colors = splitColors,
                    modifier = Modifier.height(targetHeight).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(if (heroSize) 20.dp else 18.dp),
                    )
                    Spacer(Modifier.width(if (heroSize) 8.dp else 6.dp))
                    Text(
                        text = stringResource(R.string.yearly_playback_launch_story),
                        style = if (heroSize) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = menuExpanded,
                    onCheckedChange = { menuExpanded = it },
                    shapes = SplitButtonDefaults.trailingButtonShapesFor(targetHeight),
                    contentPadding = SplitButtonDefaults.trailingButtonContentPaddingFor(targetHeight),
                    colors = splitColors,
                    modifier = Modifier.height(targetHeight).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = stringResource(R.string.yearly_playback_view_playlist),
                        modifier = Modifier
                            .size(if (heroSize) 22.dp else 20.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            },
        )
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.yearly_playback_view_playlist)) },
                leadingIcon = { Icon(Icons.Rounded.Headphones, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary) },
                onClick = {
                    menuExpanded = false
                    onOpenPlaylist()
                },
            )
        }
    }
}

@Composable
private fun ArchiveYearExpressiveCard(
    item: ArchiveWrappedYear,
    isEligible: Boolean,
    isAvailable: Boolean,
    accountCreationYear: Int,
    onLaunchStory: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lockedText = stringResource(R.string.yearly_playback_locked_toast, accountCreationYear.toString())
    val unavailableText = stringResource(R.string.yearly_playback_unavailable_toast, item.year.toString())
    val isCardActive = isEligible && isAvailable
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> 28.dp
            hovered -> 22.dp
            else -> 18.dp
        },
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "archiveCorner",
    )
    val bg by animateColorAsState(
        targetValue = if (isCardActive) scheme.surfaceContainerHigh else scheme.surfaceContainer,
        label = "archiveBg",
    )

    val (badgeBg, badgeFg) = when {
        !isCardActive -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        item.hasInteractiveStory -> scheme.secondary to scheme.onSecondary
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }

    val shapePoly = when (item.year) {
        2026 -> MaterialShapes.Cookie12Sided
        2025 -> MaterialShapes.Cookie9Sided
        2024 -> MaterialShapes.Flower
        else -> MaterialShapes.Clover4Leaf
    }

    Surface(
        shape = RoundedCornerShape(corner),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (!isCardActive) Modifier.alpha(0.65f) else Modifier.pressScale(interaction, 0.99f).pointerHoverIcon(PointerIcon.Hand))
            .clip(RoundedCornerShape(corner))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null) {
                when {
                    !isEligible -> Toast.makeText(context, lockedText, Toast.LENGTH_SHORT).show()
                    !isAvailable -> Toast.makeText(context, unavailableText, Toast.LENGTH_SHORT).show()
                    item.hasInteractiveStory -> onLaunchStory()
                    else -> onOpenPlaylist(item.playlistUrn)
                }
            },
    ) {
        val subtitleText = when {
            !isEligible -> stringResource(R.string.yearly_playback_locked_account_desc, accountCreationYear.toString())
            !isAvailable -> stringResource(R.string.yearly_playback_unavailable_desc)
            item.subtitleUsesYear -> stringResource(item.subtitleKey, item.year)
            else -> stringResource(item.subtitleKey)
        }
        val badgeContent: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { badgeSize ->
            Box(
                modifier = Modifier
                    .size(badgeSize)
                    .clip(shapePoly.toShape())
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                if (!isEligible) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = badgeFg, modifier = Modifier.size(20.dp))
                } else {
                    Text(
                        text = "'${item.year.toString().takeLast(2)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = badgeFg,
                    )
                }
            }
        }
        val actionContent: @Composable () -> Unit = {
            when {
                !isEligible -> {
                    Surface(shape = CircleShape, color = scheme.surfaceContainerHighest) {
                        Text(
                            text = stringResource(R.string.yearly_playback_locked_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                !isAvailable -> {
                    Surface(shape = CircleShape, color = scheme.surfaceContainerHighest) {
                        Text(
                            text = stringResource(R.string.yearly_playback_unavailable_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                item.hasInteractiveStory && item.hasPlaylist -> {
                    WrappedStoryPlaylistSplitButton(
                        onLaunchStory = onLaunchStory,
                        onOpenPlaylist = { onOpenPlaylist(item.playlistUrn) },
                    )
                }
                item.hasInteractiveStory -> {
                    Button(
                        onClick = onLaunchStory,
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.secondary,
                            contentColor = scheme.onSecondary,
                        ),
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.yearly_playback_launch_story), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = { onOpenPlaylist(item.playlistUrn) },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer,
                        ),
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(Icons.Rounded.Headphones, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.yearly_playback_view_playlist), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isCompact = maxWidth < 460.dp
            if (isCompact) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        badgeContent(48.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(item.titleKey, item.year),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isCardActive) scheme.onSurface else scheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(modifier = Modifier.padding(start = 60.dp)) {
                        actionContent()
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    badgeContent(50.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(item.titleKey, item.year),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isCardActive) scheme.onSurface else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    actionContent()
                }
            }
        }
    }
}


private fun Block.ArtBoard.text(key: String): String? =
    textRuns.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.takeIf { it.isNotBlank() }

private fun YearlyPlaybackData.imageUrl(assetId: String): String? =
    imageAssets.firstOrNull { it.assetId.equals(assetId, ignoreCase = true) }?.url?.replace("{size}", "t500x500")

private fun com.alananasss.kittytune.data.yearlyplayback.ApiYearlyTrackStub.sizedArtworkUrl(size: String): String? =
    artworkUrlTemplate?.replace("{size}", size)

internal enum class WrappedWaveProfile { SINE, LOBES }

@Immutable
internal data class WrappedWaveSpec(
    val profile: WrappedWaveProfile = WrappedWaveProfile.SINE,
    val waves: Int = 12,
    val amplitude: Float = 0.065f,
) {
    companion object {
        val Cookie12 = WrappedWaveSpec(WrappedWaveProfile.SINE, waves = 12, amplitude = 0.065f)
        val Sunny8 = WrappedWaveSpec(WrappedWaveProfile.SINE, waves = 8, amplitude = 0.085f)
        val Flower6 = WrappedWaveSpec(WrappedWaveProfile.LOBES, waves = 6, amplitude = 0.105f)
        val Clover4 = WrappedWaveSpec(WrappedWaveProfile.LOBES, waves = 4, amplitude = 0.12f)
    }
}

internal fun buildWrappedWavePath(
    spec: WrappedWaveSpec,
    cx: Float,
    cy: Float,
    radius: Float,
    path: Path = Path(),
): Path {
    path.reset()
    val waves = spec.waves.coerceIn(3, 24)
    val amp = spec.amplitude.coerceIn(0f, 0.16f)
    val steps = (waves * 20).coerceIn(120, 360)
    for (i in 0 until steps) {
        val t = i.toDouble() / steps * 2.0 * PI
        val k = when (spec.profile) {
            WrappedWaveProfile.SINE -> 1f - amp + amp * cos(waves * t).toFloat()
            WrappedWaveProfile.LOBES -> 1f - amp + amp * abs(cos(waves / 2.0 * t)).toFloat()
        }
        val a = t - PI / 2.0
        val x = cx + radius * k * cos(a).toFloat()
        val y = cy + radius * k * sin(a).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

internal fun Modifier.wrappedWavyBackground(
    spec: WrappedWaveSpec,
    color: Color,
    rotationDegrees: () -> Float = { 0f },
): Modifier = drawWithCache {
    val path = buildWrappedWavePath(
        spec = spec,
        cx = size.width / 2f,
        cy = size.height / 2f,
        radius = min(size.width, size.height) / 2f,
    )
    onDrawBehind {
        rotate(rotationDegrees(), pivot = center) {
            drawPath(path = path, color = color)
        }
    }
}

@Composable
internal fun WrappedScallopedBadge(
    spec: WrappedWaveSpec = WrappedWaveSpec.Cookie12,
    containerColor: Color,
    modifier: Modifier = Modifier,
    rotateSlowly: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val rotation = if (rotateSlowly) {
        rememberInfiniteTransition(label = "wrappedBadge").animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
            label = "wrappedBadgeRotation",
        )
    } else null
    Box(
        modifier = modifier.wrappedWavyBackground(spec = spec, color = containerColor, rotationDegrees = { rotation?.value ?: 0f }),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
