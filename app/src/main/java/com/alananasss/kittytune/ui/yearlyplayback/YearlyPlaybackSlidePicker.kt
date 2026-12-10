package com.alananasss.kittytune.ui.yearlyplayback

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.BottomSheetDefaults
import com.alananasss.kittytune.ui.design.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.alananasss.kittytune.ui.design.FilledIconButton
import com.alananasss.kittytune.ui.design.FilledTonalButton
import com.alananasss.kittytune.ui.design.FilledTonalIconButton
import com.alananasss.kittytune.ui.design.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import com.alananasss.kittytune.ui.design.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.yearlyplayback.ApiYearlyTrackStub
import com.alananasss.kittytune.data.yearlyplayback.Block
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet

@Immutable
data class SlideTrackItem(
    val rank: Int?,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val stub: ApiYearlyTrackStub? = null
)

@Immutable
data class SlideArtistItem(
    val rank: Int?,
    val name: String,
    val artworkUrl: String?,
    val detail: String? = null,
    val stub: ApiYearlyTrackStub? = null
)

@Immutable
data class SlideTagItem(
    val rank: Int?,
    val name: String,
    val artworkUrl: String?,
    val isScene: Boolean
)

@Immutable
data class SlidePickerUi(
    @StringRes val buttonLabelRes: Int,
    @StringRes val sheetTitleRes: Int,
    val buttonIcon: ImageVector,
    val tracks: List<SlideTrackItem> = emptyList(),
    val artists: List<SlideArtistItem> = emptyList(),
    val tags: List<SlideTagItem> = emptyList(),
    val backgroundTrackItem: SlideTrackItem? = null
)

/**
 * Extracts all interactive entities belonging to [block] so every story slide exposes
 * a bottom picker sheet asking what the user wants to open/play.
 */
fun buildSlidePickerUi(
    block: Block,
    imageAssets: Map<String, String>
): SlidePickerUi? {
    if (block is Block.SavePlaylist) return null
    if (block is Block.ArtBoard && block.playlistUrn != null) return null

    val bgTrack = block.backgroundTrack
    val bgTrackItem = bgTrack?.let { stub ->
        val title = stub.title?.takeIf { it.isNotBlank() } ?: return@let null
        val artist = stub.user?.name?.takeIf { it.isNotBlank() } ?: stub.user?.username.orEmpty()
        val art = stub.artworkUrlTemplate?.replace("{size}", "t500x500")
        SlideTrackItem(
            rank = null,
            title = title,
            artist = artist,
            artworkUrl = art,
            stub = stub
        )
    }

    if (block !is Block.ArtBoard) {
        return bgTrackItem?.let {
            SlidePickerUi(
                buttonLabelRes = R.string.yearly_playback_pick_track,
                sheetTitleRes = R.string.yearly_playback_picker_track_title,
                buttonIcon = Icons.Rounded.Headphones,
                backgroundTrackItem = it
            )
        }
    }

    val id = block.artboardId.lowercase()

    val directTracks = (1..5).mapNotNull { idx ->
        val t = block.text("track$idx") ?: block.text("trackName$idx") ?: return@mapNotNull null
        val a = block.text("artist$idx") ?: block.text("artistName$idx") ?: ""
        val art = imageAssets["topTrack0$idx"]
            ?: imageAssets["topSongsListImage0$idx"]
            ?: imageAssets["summaryTracksImage0$idx"]
            ?: if (idx == 1) bgTrack?.artworkUrlTemplate?.replace("{size}", "t500x500") else null
        SlideTrackItem(
            rank = idx,
            title = t,
            artist = a,
            artworkUrl = art,
            stub = if (idx == 1) bgTrack else null
        )
    }.ifEmpty {
        val singleTitle = block.text("title")?.takeIf { id.contains("track") || id.contains("song") }
        val singleArtist = block.text("artist").orEmpty()
        if (singleTitle != null) {
            listOf(
                SlideTrackItem(
                    rank = 1,
                    title = singleTitle,
                    artist = singleArtist,
                    artworkUrl = imageAssets["topTrack01"] ?: bgTrack?.artworkUrlTemplate?.replace("{size}", "t500x500"),
                    stub = bgTrack
                )
            )
        } else emptyList()
    }

    val summaryTracks = (1..5).mapNotNull { idx ->
        val t = block.text("topTrackTrack$idx") ?: return@mapNotNull null
        val a = block.text("topTrackArtist$idx").orEmpty()
        val art = imageAssets["summaryTracksImage0$idx"] ?: imageAssets["topTrack0$idx"]
        SlideTrackItem(rank = idx, title = t, artist = a, artworkUrl = art)
    }
    val summaryArtists = (1..5).mapNotNull { idx ->
        val name = block.text("topArtistTrack$idx") ?: return@mapNotNull null
        val mins = block.text("topArtistArtist$idx")
        val art = imageAssets["summaryArtistsImage0$idx"] ?: imageAssets["topArtistImage0$idx"]
        SlideArtistItem(rank = idx, name = name, artworkUrl = art, detail = mins)
    }

    val directArtists = if (directTracks.isEmpty()) {
        (1..5).mapNotNull { idx ->
            val name = block.text("artist$idx") ?: block.text("artistName$idx") ?: return@mapNotNull null
            val metric = block.text("time$idx") ?: block.text("plays$idx")
            val art = imageAssets["topArtistImage0$idx"]
                ?: imageAssets["topArtistsImage0$idx"]
                ?: imageAssets["summaryArtistsImage0$idx"]
            SlideArtistItem(
                rank = idx,
                name = name,
                artworkUrl = art,
                detail = metric,
                stub = if (idx == 1) bgTrack else null
            )
        }
    } else {
        emptyList()
    }

    val doppelUsername = block.text("textUsername")
    val doppelArtist = doppelUsername?.let { name ->
        SlideArtistItem(
            rank = null,
            name = name,
            artworkUrl = imageAssets["musicDoppleganger02"] ?: imageAssets["musicDoppleganger01"],
            detail = block.text("musicTaste")
        )
    }

    val genres = ((1..5).mapNotNull { block.text("genre$it") } +
        (1..5).mapNotNull { block.text("mood$it") }).distinct()
        .mapIndexed { idx, name -> SlideTagItem(rank = idx + 1, name = name, artworkUrl = null, isScene = false) }

    val scenes = ((1..5).mapNotNull { idx ->
        val sName = block.text("scene$idx") ?: return@mapNotNull null
        SlideTagItem(rank = idx, name = sName, artworkUrl = imageAssets["topScene0$idx"], isScene = true)
    }).ifEmpty {
        block.text("sceneName")?.let { singleScene ->
            listOf(SlideTagItem(rank = 1, name = singleScene, artworkUrl = imageAssets["topScene01"], isScene = true))
        }.orEmpty()
    }

    return when {
        id == "summary" || summaryTracks.isNotEmpty() || summaryArtists.isNotEmpty() -> SlidePickerUi(
            buttonLabelRes = R.string.yearly_playback_pick_item,
            sheetTitleRes = R.string.yearly_playback_picker_item_title,
            buttonIcon = Icons.Rounded.AutoAwesome,
            tracks = summaryTracks,
            artists = summaryArtists,
            tags = genres + scenes,
            backgroundTrackItem = bgTrackItem
        )
        directTracks.isNotEmpty() -> SlidePickerUi(
            buttonLabelRes = R.string.yearly_playback_pick_track,
            sheetTitleRes = R.string.yearly_playback_picker_track_title,
            buttonIcon = Icons.Rounded.MusicNote,
            tracks = directTracks,
            backgroundTrackItem = if (directTracks.none { it.title.equals(bgTrackItem?.title, ignoreCase = true) }) bgTrackItem else null
        )
        doppelArtist != null -> SlidePickerUi(
            buttonLabelRes = R.string.yearly_playback_pick_profile,
            sheetTitleRes = R.string.yearly_playback_picker_item_title,
            buttonIcon = Icons.Rounded.Person,
            artists = listOf(doppelArtist),
            backgroundTrackItem = bgTrackItem
        )
        directArtists.isNotEmpty() -> SlidePickerUi(
            buttonLabelRes = R.string.yearly_playback_pick_artist,
            sheetTitleRes = R.string.yearly_playback_picker_artist_title,
            buttonIcon = Icons.Rounded.Person,
            artists = directArtists,
            backgroundTrackItem = bgTrackItem
        )
        scenes.isNotEmpty() -> SlidePickerUi(
            buttonLabelRes = R.string.yearly_playback_pick_scene,
            sheetTitleRes = R.string.yearly_playback_picker_scene_title,
            buttonIcon = Icons.Rounded.Explore,
            tags = scenes,
            backgroundTrackItem = bgTrackItem
        )
        genres.isNotEmpty() -> SlidePickerUi(
            buttonLabelRes = R.string.yearly_playback_pick_genre,
            sheetTitleRes = R.string.yearly_playback_picker_genre_title,
            buttonIcon = Icons.Rounded.GraphicEq,
            tags = genres,
            backgroundTrackItem = bgTrackItem
        )
        bgTrackItem != null -> {
            val bgArtistItem = bgTrackItem.artist.takeIf { it.isNotBlank() }?.let { artistName ->
                SlideArtistItem(
                    rank = null,
                    name = artistName,
                    artworkUrl = bgTrack?.user?.avatarUrl,
                    stub = bgTrack
                )
            }
            SlidePickerUi(
                buttonLabelRes = R.string.yearly_playback_pick_item,
                sheetTitleRes = R.string.yearly_playback_picker_item_title,
                buttonIcon = Icons.Rounded.Headphones,
                tracks = listOf(bgTrackItem),
                artists = listOfNotNull(bgArtistItem)
            )
        }
        else -> null
    }
}

private enum class PickerSectionFilter {
    ALL, TRACKS, ARTISTS, TAGS
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun SlidePickerModalSheet(
    pickerUi: SlidePickerUi,
    onDismiss: () -> Unit,
    onPlayTrack: (title: String, artist: String, stub: ApiYearlyTrackStub?) -> Unit,
    onOpenArtist: (artistName: String, stub: ApiYearlyTrackStub?) -> Unit,
    onOpenTag: (tagName: String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val sceneTags = remember(pickerUi.tags) { pickerUi.tags.filter { it.isScene } }
    val genreTags = remember(pickerUi.tags) { pickerUi.tags.filter { !it.isScene } }

    val availableTabs = remember(pickerUi, sceneTags, genreTags) {
        buildList {
            val sectionCount = listOf(
                pickerUi.tracks.isNotEmpty(),
                pickerUi.artists.isNotEmpty(),
                sceneTags.isNotEmpty() || genreTags.isNotEmpty()
            ).count { it }
            if (sectionCount >= 2) {
                add(PickerSectionFilter.ALL to null)
                if (pickerUi.tracks.isNotEmpty()) add(PickerSectionFilter.TRACKS to R.string.yearly_playback_top_tracks_label)
                if (pickerUi.artists.isNotEmpty()) add(PickerSectionFilter.ARTISTS to R.string.yearly_playback_top_artists_label)
                if (genreTags.isNotEmpty() || sceneTags.isNotEmpty()) {
                    add(
                        PickerSectionFilter.TAGS to if (sceneTags.isNotEmpty() && genreTags.isEmpty()) {
                            R.string.yearly_playback_picker_scenes_section
                        } else {
                            R.string.yearly_playback_picker_genres_section
                        }
                    )
                }
            }
        }
    }
    var selectedTab by remember(pickerUi) { mutableStateOf(PickerSectionFilter.ALL) }

    KittyModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ExpressivePickerHeader(
                    icon = pickerUi.buttonIcon,
                    title = stringResource(pickerUi.sheetTitleRes),
                    badgeLabel = stringResource(pickerUi.buttonLabelRes),
                    onClose = onDismiss
                )
            }

            if (availableTabs.size >= 2) {
                item {
                    ConnectedPickerFilterBar(
                        tabs = availableTabs,
                        selected = selectedTab,
                        onSelect = { tab ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedTab = tab
                        }
                    )
                }
            }

            val showTracks = selectedTab == PickerSectionFilter.ALL || selectedTab == PickerSectionFilter.TRACKS
            val showArtists = selectedTab == PickerSectionFilter.ALL || selectedTab == PickerSectionFilter.ARTISTS
            val showTags = selectedTab == PickerSectionFilter.ALL || selectedTab == PickerSectionFilter.TAGS

            if (showTracks && pickerUi.tracks.isNotEmpty()) {
                item {
                    ExpressiveGroupedSection(
                        title = if (availableTabs.isNotEmpty() || pickerUi.artists.isNotEmpty() || pickerUi.tags.isNotEmpty()) {
                            stringResource(R.string.yearly_playback_top_tracks_label)
                        } else null
                    ) {
                        pickerUi.tracks.forEachIndexed { idx, track ->
                            ExpressivePickerTrackRow(
                                track = track,
                                highlighted = idx == 0 && pickerUi.tracks.size > 1,
                                onPlayClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPlayTrack(track.title, track.artist, track.stub)
                                },
                                onOpenArtistClick = if (track.artist.isNotBlank()) {
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenArtist(track.artist, track.stub)
                                    }
                                } else null
                            )
                        }
                    }
                }
            }

            if (showArtists && pickerUi.artists.isNotEmpty()) {
                item {
                    ExpressiveGroupedSection(
                        title = if (availableTabs.isNotEmpty() || pickerUi.tracks.isNotEmpty() || pickerUi.tags.isNotEmpty()) {
                            stringResource(R.string.yearly_playback_top_artists_label)
                        } else null
                    ) {
                        pickerUi.artists.forEachIndexed { idx, artist ->
                            ExpressivePickerArtistRow(
                                artist = artist,
                                highlighted = idx == 0 && pickerUi.artists.size > 1,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onOpenArtist(artist.name, artist.stub)
                                }
                            )
                        }
                    }
                }
            }

            if (showTags && sceneTags.isNotEmpty()) {
                item {
                    ExpressiveGroupedSection(
                        title = if (availableTabs.isNotEmpty() || pickerUi.tracks.isNotEmpty() || pickerUi.artists.isNotEmpty()) {
                            stringResource(R.string.yearly_playback_picker_scenes_section)
                        } else null
                    ) {
                        sceneTags.forEachIndexed { idx, scene ->
                            ExpressivePickerTagRow(
                                tag = scene,
                                highlighted = idx == 0 && sceneTags.size > 1,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onOpenTag(scene.name)
                                }
                            )
                        }
                    }
                }
            }

            if (showTags && genreTags.isNotEmpty()) {
                item {
                    ExpressiveGenreGroupCard(
                        title = if (availableTabs.isNotEmpty() || pickerUi.tracks.isNotEmpty() || pickerUi.artists.isNotEmpty() || sceneTags.isNotEmpty()) {
                            stringResource(R.string.yearly_playback_picker_genres_section)
                        } else null,
                        genres = genreTags,
                        onGenreClick = { genre ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOpenTag(genre)
                        }
                    )
                }
            }

            if (selectedTab == PickerSectionFilter.ALL && pickerUi.backgroundTrackItem != null) {
                item {
                    val bg = pickerUi.backgroundTrackItem
                    ExpressiveGroupedSection(
                        title = stringResource(R.string.yearly_playback_picker_bg_section)
                    ) {
                        ExpressivePickerTrackRow(
                            track = bg,
                            highlighted = false,
                            onPlayClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPlayTrack(bg.title, bg.artist, bg.stub)
                            },
                            onOpenArtistClick = if (bg.artist.isNotBlank()) {
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenArtist(bg.artist, bg.stub)
                                }
                            } else null
                        )
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onDismiss,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.yearly_playback_close),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive sheet header with a slowly rotating MaterialShapes badge
 * (inspired by Expressive-Keyboard Onboarding StepBadge & Essentials Hero cards).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressivePickerHeader(
    icon: ImageVector,
    title: String,
    badgeLabel: String,
    onClose: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "pickerBadgeSpin")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Restart),
        label = "pickerBadgeRot"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotation }
                    .clip(MaterialShapes.Cookie12Sided.toShape())
                    .background(scheme.primaryContainer)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(26.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.secondaryContainer.copy(alpha = 0.7f),
                contentColor = scheme.onSecondaryContainer
            ) {
                Text(
                    text = badgeLabel.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                lineHeight = 26.sp,
                color = scheme.onSurface
            )
        }

        FilledTonalIconButton(
            onClick = onClose,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.yearly_playback_close),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Connected Material 3 Expressive ToggleButton group (Essentials SegmentedPicker + Expressive-Keyboard ButtonGroup).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedPickerFilterBar(
    tabs: List<Pair<PickerSectionFilter, Int?>>,
    selected: PickerSectionFilter,
    onSelect: (PickerSectionFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        tabs.forEachIndexed { index, (tab, labelRes) ->
            val checked = tab == selected
            val weight by animateFloatAsState(
                targetValue = if (checked) 1.25f else 1f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = 460f),
                label = "filterWeight_$index"
            )
            ToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(tab) },
                modifier = Modifier
                    .weight(weight)
                    .semantics { role = Role.Tab },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    tabs.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (labelRes != null) {
                        stringResource(labelRes)
                    } else {
                        stringResource(R.string.recaps_filter_all)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (checked) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 24.dp outer corner container with 3.dp item separation (matching Essentials RoundedCardContainer).
 */
@Composable
private fun ExpressiveGroupedSection(
    title: String?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp)),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = content
        )
    }
}

/**
 * Individual row inside [ExpressiveGroupedSection]: 6.dp inner radius morphs to 22.dp with a spring when pressed.
 */
@Composable
private fun ExpressiveGroupItemCard(
    highlighted: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (isPressed) 22.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "expressiveItemCorner"
    )
    val bgColor by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(220),
        label = "expressiveItemBg"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveRankBadge(
    rank: Int,
    highlighted: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    val shape = when (rank) {
        1 -> MaterialShapes.Sunny.toShape()
        2 -> MaterialShapes.Cookie9Sided.toShape()
        else -> MaterialShapes.Cookie7Sided.toShape()
    }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .background(if (highlighted) scheme.primary else scheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Black,
            color = if (highlighted) scheme.onPrimary else scheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressivePickerTrackRow(
    track: SlideTrackItem,
    highlighted: Boolean,
    onPlayClick: () -> Unit,
    onOpenArtistClick: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveGroupItemCard(highlighted = highlighted, onClick = onPlayClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            track.rank?.let { rank ->
                ExpressiveRankBadge(rank = rank, highlighted = highlighted || rank == 1)
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHighest)
                    .then(
                        if (highlighted) {
                            Modifier.border(1.5.dp, scheme.primary.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                if (!track.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (highlighted) FontWeight.ExtraBold else FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = scheme.onSurface
                )
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (highlighted) scheme.onSecondaryContainer.copy(alpha = 0.85f) else scheme.onSurfaceVariant
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onOpenArtistClick != null) {
                    FilledTonalIconButton(
                        onClick = onOpenArtistClick,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = stringResource(R.string.recap_open_artist),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                FilledIconButton(
                    onClick = onPlayClick,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressivePickerArtistRow(
    artist: SlideArtistItem,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val avatarShape = if (highlighted) MaterialShapes.Flower.toShape() else CircleShape
    ExpressiveGroupItemCard(highlighted = highlighted, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            artist.rank?.let { rank ->
                ExpressiveRankBadge(rank = rank, highlighted = highlighted || rank == 1)
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(avatarShape)
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                if (!artist.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artist.artworkUrl,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (highlighted) FontWeight.ExtraBold else FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = scheme.onSurface
                )
                artist.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (highlighted) scheme.onSecondaryContainer.copy(alpha = 0.85f) else scheme.onSurfaceVariant
                    )
                }
            }

            FilledTonalIconButton(
                onClick = onClick,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = stringResource(R.string.recap_open_artist),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressivePickerTagRow(
    tag: SlideTagItem,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val thumbShape = if (highlighted) MaterialShapes.Clover4Leaf.toShape() else RoundedCornerShape(14.dp)
    ExpressiveGroupItemCard(highlighted = highlighted, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            tag.rank?.let { rank ->
                ExpressiveRankBadge(rank = rank, highlighted = highlighted || rank == 1)
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(thumbShape)
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (tag.isScene) Icons.Rounded.Explore else Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                if (!tag.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = tag.artworkUrl,
                        contentDescription = tag.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Text(
                text = tag.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (highlighted) FontWeight.ExtraBold else FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            FilledTonalIconButton(
                onClick = onClick,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = if (tag.isScene) Icons.Rounded.Explore else Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ExpressiveGenreGroupCard(
    title: String?,
    genres: List<SlideTagItem>,
    onGenreClick: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (genres.size in 2..3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    genres.forEachIndexed { idx, genre ->
                        val connectedShapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            genres.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                        val btnShapes = ButtonDefaults.shapes(
                            shape = connectedShapes.shape,
                            pressedShape = connectedShapes.pressedShape
                        )
                        if (idx == 0) {
                            Button(
                                onClick = { onGenreClick(genre.name) },
                                shapes = btnShapes,
                                modifier = Modifier.weight(1.15f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = genre.name,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { onGenreClick(genre.name) },
                                shapes = btnShapes,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = genre.name,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    genres.forEachIndexed { idx, genre ->
                        if (idx == 0) {
                            Button(
                                onClick = { onGenreClick(genre.name) },
                                shapes = ButtonDefaults.shapes()
                            ) {
                                Text(
                                    text = genre.name,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { onGenreClick(genre.name) },
                                shapes = ButtonDefaults.shapes()
                            ) {
                                Text(
                                    text = genre.name,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
