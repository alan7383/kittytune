@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.upload.PAGE_BOTTOM
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.studio.Amplify
import com.alananasss.kittytune.data.studio.StudioAccess
import com.alananasss.kittytune.data.studio.StudioFan
import com.alananasss.kittytune.data.studio.StudioMetric
import com.alananasss.kittytune.data.studio.StudioPlan
import com.alananasss.kittytune.data.studio.StudioTotals
import com.alananasss.kittytune.data.studio.StudioTrack
import com.alananasss.kittytune.data.studio.StudioWindow
import com.alananasss.kittytune.data.upload.SavedTrack
import com.alananasss.kittytune.data.upload.TrackNotes
import com.alananasss.kittytune.ui.common.AppSearchField
import com.alananasss.kittytune.ui.common.ShimmerBox
import com.alananasss.kittytune.ui.common.ShimmerHost
import com.alananasss.kittytune.ui.common.Tip
import com.alananasss.kittytune.ui.messages.MessageAvatar
import com.alananasss.kittytune.ui.home.shelfAccent
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.agoLabel
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.profile.compactCount
import com.alananasss.kittytune.ui.upload.UploadViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val StudioMetric.icon: ImageVector
    get() = when (this) {
        StudioMetric.PLAYS -> Icons.Rounded.PlayArrow
        StudioMetric.LIKES -> Icons.Rounded.Favorite
        StudioMetric.COMMENTS -> Icons.AutoMirrored.Rounded.Comment
        StudioMetric.REPOSTS -> Icons.Rounded.Repeat
        StudioMetric.DOWNLOADS -> Icons.Rounded.Download
    }

@Composable
internal fun StudioMetric.label(): String = when (this) {
    StudioMetric.PLAYS -> str("studio_plays")
    StudioMetric.LIKES -> str("studio_likes")
    StudioMetric.COMMENTS -> str("studio_comments")
    StudioMetric.REPOSTS -> str("studio_reposts")
    StudioMetric.DOWNLOADS -> str("studio_downloads")
}

internal val StudioAccess.icon: ImageVector
    get() = when (this) {
        StudioAccess.PUBLIC -> Icons.Rounded.Public
        StudioAccess.PRIVATE -> Icons.Rounded.Lock
        StudioAccess.PRIVATE_FOLLOWS -> Icons.Rounded.Star
    }

@Composable
internal fun StudioAccess.label(): String = when (this) {
    StudioAccess.PUBLIC -> str("upload_visibility_public")
    StudioAccess.PRIVATE -> str("upload_visibility_private")
    StudioAccess.PRIVATE_FOLLOWS -> str("upload_visibility_followers")
}

/**
 * SoundCloud's Artist Studio: what the last week brought, the newest uploads and what can be done with them, who
 * listens the most, and the ways to the rest of an artist's tools.
 */
@Composable
fun ArtistStudioScreen(studio: ArtistStudio, links: StudioLinks) {
    LaunchedEffect(studio) { studio.loadHome() }
    val home = studio.home
    val changes = rememberTrackChanges(studio)
    var amplifying by remember { mutableStateOf<StudioTrack?>(null) }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(), contentPadding = PaddingValues(start = artistGutter(), end = artistGutter(), top = 12.dp, bottom = PAGE_BOTTOM)) {
        item(key = "header") {
            StudioPageHeader(str("studio_title"), str("studio_updates"), Icons.Rounded.BarChart, links.back) { CreateMenu(home?.plan, links) }
        }
        when {
            home == null && studio.homeLoading -> item(key = "loading") { StudioSkeleton() }
            home == null -> item(key = "failed") {
                Spacer(Modifier.height(24.dp))
                StudioNotice(Icons.Rounded.CloudOff, str("studio_section_error"), null, str("studio_retry"), studio::loadHome)
            }
            else -> {
                item(key = "insights") {
                    StudioSectionTitle(str("studio_insights"), Icons.Rounded.BarChart, 0, str("studio_last_7_days"), str("btn_see_all")) {
                        links.insights(StudioMetric.PLAYS, StudioWindow.ALL_TIME, 0L, "")
                    }
                    if (home.week == null && home.allTime == null) SectionFailed(studio) else StatTiles(home.week, home.allTime) { links.insights(it, StudioWindow.DAYS_7, 0L, "") }
                }
                item(key = "uploads") {
                    StudioSectionTitle(str("studio_latest_uploads"), Icons.Rounded.LibraryMusic, 1, null, str("btn_see_all")) { links.tracks(null) }
                    val tracks = home.tracks
                    when {
                        tracks == null -> SectionFailed(studio)
                        tracks.isEmpty() -> StudioNotice(Icons.Rounded.CloudUpload, str("studio_no_uploads"), str("studio_no_uploads_desc"), str("upload_screen_title"), links.upload)
                        else -> Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                            tracks.forEachIndexed { index, track ->
                                StudioTrackRow(track, home.plan, artistGroupShape(index, tracks.size, outer = 24.dp), links, { changes.ask(listOf(track), it) }) { amplifying = track }
                            }
                        }
                    }
                }
                item(key = "fans") {
                    StudioSectionTitle(str("studio_top_listeners"), Icons.Rounded.Group, 2, str("studio_last_7_days"), str("btn_see_all")) {
                        links.insights(StudioMetric.PLAYS, StudioWindow.ALL_TIME, 0L, "")
                    }
                    val fans = home.fans
                    when {
                        fans == null -> SectionFailed(studio)
                        fans.isEmpty() -> StudioNotice(Icons.Rounded.Group, str("studio_no_listeners"), str("studio_no_listeners_desc"))
                        else -> FanRows(fans, StudioMetric.PLAYS, studio, links)
                    }
                    studio.showsFans?.let { shown ->
                        Spacer(Modifier.height(12.dp))
                        StudioSwitch(RoundedCornerShape(24.dp), str("studio_show_fans"), str("studio_show_fans_desc"), shown, studio::showFans, Icons.Rounded.Star)
                    }
                }
                item(key = "links") {
                    StudioSectionTitle(str("studio_quick_links"), Icons.Rounded.Link, 3)
                    val pro = if (home.plan == StudioPlan.PRO) null else "PRO"
                    StudioTiles(4) { index, modifier, shape ->
                        when (index) {
                            0 -> StudioLinkTile(Icons.Rounded.LibraryMusic, str("studio_uploads"), 4, shape, modifier) { links.tracks(null) }
                            1 -> StudioLinkTile(Icons.Rounded.Lock, str("studio_private_tracks"), 5, shape, modifier) { links.tracks(StudioAccess.PRIVATE) }
                            2 -> StudioLinkTile(Icons.Rounded.RocketLaunch, str("studio_distribution"), 6, shape, modifier, pro) { links.web(DISTRIBUTION_URL) }
                            else -> StudioLinkTile(Icons.Rounded.Payments, str("studio_earnings"), 7, shape, modifier) { links.web(EARNINGS_URL) }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
    amplifying?.let { TrackAmplify(it, home?.plan ?: StudioPlan.FREE, studio, links) { amplifying = null } }
}

@Composable
private fun SectionFailed(studio: ArtistStudio) = StudioNotice(Icons.Rounded.CloudOff, str("studio_section_error"), null, str("studio_retry"), studio::loadHome)

@Composable
internal fun TrackAmplify(track: StudioTrack, plan: StudioPlan, studio: ArtistStudio, links: StudioLinks, onClose: () -> Unit) {
    LaunchedEffect(Unit) { studio.loadCredits() }
    AmplifyDialog(
        state = track.amplify, leftMs = track.amplifyLeftMs, plan = plan, credits = studio.credits, busy = studio.amplifying,
        onAmplify = { studio.amplify(track, onClose) }, onPlans = { links.web(AMPLIFY_PLANS_URL); onClose() }, onClose = onClose,
    )
}

@Composable
private fun CreateMenu(plan: StudioPlan?, links: StudioLinks) {
    var open by remember { mutableStateOf(false) }
    Box {
        Button(onClick = hapticAction(HapticKind.UI) { open = true }, shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 20.dp), modifier = Modifier.height(56.dp)) {
            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(str("studio_create"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(20.dp)) {
            fun choose(action: () -> Unit) { open = false; action() }
            DropdownMenuItem(text = { Text(str("upload_screen_title")) }, leadingIcon = { Icon(Icons.Rounded.CloudUpload, null) }, onClick = hapticAction(HapticKind.UI) { choose(links.upload) })
            DropdownMenuItem(
                text = { Text(str("studio_distribute_track")) },
                leadingIcon = { Icon(Icons.Rounded.RocketLaunch, null) },
                trailingIcon = if (plan != StudioPlan.PRO) { { StudioBadge("PRO") } } else null,
                onClick = hapticAction(HapticKind.UI) { choose { links.web(DISTRIBUTION_URL) } },
            )
            DropdownMenuItem(text = { Text(str("studio_new_playlist")) }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) }, onClick = hapticAction(HapticKind.UI) { choose(links.newPlaylist) })
            DropdownMenuItem(text = { Text(str("studio_new_message")) }, leadingIcon = { Icon(Icons.Rounded.Forum, null) }, onClick = hapticAction(HapticKind.UI) { choose(links.messages) })
        }
    }
}

/** The week's gain in large, and what it adds up to since the first upload. */
@Composable
private fun StatTiles(week: StudioTotals?, allTime: StudioTotals?, onMetric: (StudioMetric) -> Unit) {
    val metrics = listOf(StudioMetric.PLAYS, StudioMetric.LIKES, StudioMetric.COMMENTS, StudioMetric.REPOSTS)
    StudioTiles(metrics.size) { index, modifier, shape ->
        val metric = metrics[index]
        val look = shelfAccent(index)
        StudioBlock(shape, modifier, onClick = hapticAction(HapticKind.UI) { onMetric(metric) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(look.shape).background(look.container), contentAlignment = Alignment.Center) {
                    Icon(metric.icon, null, tint = look.onContainer, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(metric.label(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                week?.of(metric)?.let { if (it > 0) "+${compactCount(it)}" else "0" } ?: "–",
                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, maxLines = 1,
            )
            Text(
                allTime?.let { str("studio_all_time_count", compactCount(it.of(metric))) }.orEmpty(),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** An upload, its numbers, and what can be done with it: to the right when there is room, under it when there is not. */
@Composable
internal fun StudioTrackRow(
    track: StudioTrack, plan: StudioPlan, shape: Shape, links: StudioLinks, onChange: (TrackChange) -> Unit,
    /** Whether it is picked, or null while nothing is being picked. */
    picked: Boolean? = null,
    onPick: (() -> Unit)? = null, onAmplify: () -> Unit,
) {
    BoxWithConstraints {
        val wide = maxWidth >= STUDIO_WIDE
        StudioBlock(
            shape, if (picked != null) Modifier.semantics { selected = picked } else Modifier, padding = 12.dp,
            color = if (picked == true) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f).compositeOver(MaterialTheme.colorScheme.surfaceContainer) else MaterialTheme.colorScheme.surfaceContainer,
            onClick = hapticAction(HapticKind.UI) { if (picked != null) onPick?.invoke() else links.track(track.id) }, onLongClick = onPick,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    StudioCover(track.artworkUrl, 64.dp)
                    if (picked != null) PickMark(picked)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(track.access.icon, track.access.label(), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            listOfNotNull(track.access.label(), agoLabel(track.createdAtMs)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (metric in listOf(StudioMetric.PLAYS, StudioMetric.LIKES, StudioMetric.COMMENTS, StudioMetric.REPOSTS)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(metric.icon, metric.label(), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(compactCount(track.counts.of(metric)), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                if (picked == null) {
                    if (wide) TrackActions(track, links, true, onAmplify)
                    TrackMenu(track, plan, links, !wide, onChange, onPick)
                }
            }
            if (!wide && picked == null) Row(Modifier.padding(top = 8.dp)) { TrackActions(track, links, false, onAmplify) }
        }
    }
}

/** [distribute] is left to the menu where the row is narrow. The rest goes to a second line when a label is long. */
@Composable
private fun TrackActions(track: StudioTrack, links: StudioLinks, distribute: Boolean, onAmplify: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (track.amplify != Amplify.NONE) {
            val on = track.amplify == Amplify.ACTIVE || track.amplify == Amplify.AVAILABLE
            AssistChip(
                onClick = hapticAction(HapticKind.UI, onAmplify),
                label = { Text(track.amplify.label(), fontWeight = FontWeight.SemiBold, maxLines = 1) },
                leadingIcon = { Icon(track.amplify.icon, null, modifier = Modifier.size(18.dp)) },
                shape = CircleShape,
                border = null,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    labelColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    leadingIconContentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
        RowButton(Icons.Rounded.PlayArrow, str("studio_play")) { links.play(track.id) }
        RowButton(Icons.Rounded.BarChart, str("studio_insights")) { links.insights(StudioMetric.PLAYS, StudioWindow.ALL_TIME, track.id, track.title) }
        RowButton(Icons.Rounded.Edit, str("studio_edit")) { links.edit(track.id) }
        RowButton(Icons.Rounded.Share, str("studio_share")) { links.share(track.id) }
        if (distribute) RowButton(Icons.Rounded.RocketLaunch, str("studio_distribute")) { links.web(DISTRIBUTION_URL) }
    }
}

/** Everything a track can be asked. [all] is for a narrow row, which has no room for some of its buttons. */
@Composable
private fun TrackMenu(track: StudioTrack, plan: StudioPlan, links: StudioLinks, all: Boolean, onChange: (TrackChange) -> Unit, onPick: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = hapticAction(HapticKind.UI) { open = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.MoreVert, str("artist_more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(20.dp)) {
            fun choose(action: () -> Unit) { open = false; action() }
            if (all) {
                DropdownMenuItem(text = { Text(str("studio_edit")) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = hapticAction(HapticKind.UI) { choose { links.edit(track.id) } })
                DropdownMenuItem(text = { Text(str("studio_share")) }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = hapticAction(HapticKind.UI) { choose { links.share(track.id) } })
                DropdownMenuItem(
                    text = { Text(str("studio_distribute")) }, leadingIcon = { Icon(Icons.Rounded.RocketLaunch, null) },
                    trailingIcon = if (plan != StudioPlan.PRO) { { StudioBadge("PRO") } } else null, onClick = hapticAction(HapticKind.UI) { choose { links.web(DISTRIBUTION_URL) } },
                )
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
            AccessItems(track.access) { choose { onChange(TrackChange.Access(it)) } }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            if (onPick != null) DropdownMenuItem(text = { Text(str("studio_select")) }, leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) }, onClick = hapticAction(HapticKind.UI) { choose(onPick) })
            DropdownMenuItem(
                text = { Text(str("btn_delete")) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = hapticAction(HapticKind.UI) { choose { onChange(TrackChange.Delete) } },
                colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error, leadingIconColor = MaterialTheme.colorScheme.error),
            )
        }
    }
}

@Composable
private fun RowButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Tip(label) {
        FilledTonalIconButton(onClick = hapticAction(HapticKind.UI, onClick), shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        }
    }
}

/** The listeners who did the most of [metric], each with a way to follow them back and to thank them. */
@Composable
internal fun FanRows(fans: List<StudioFan>, metric: StudioMetric, studio: ArtistStudio, links: StudioLinks) {
    Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        fans.forEachIndexed { index, fan ->
            StudioBlock(artistGroupShape(index, fans.size, outer = 24.dp), padding = 12.dp, onClick = hapticAction(HapticKind.UI) { links.user(fan.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                    MessageAvatar(fan.avatarUrl, 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fan.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${metric.label()} · ${compactCount(fan.count)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (com.alananasss.kittytune.data.AccountBlocks.isBlocked(fan.id)) {
                        Text(str("blocked_label"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    } else {
                        val follows = studio.follows(fan)
                        RowButton(if (follows) Icons.Rounded.Check else Icons.Rounded.PersonAdd, if (follows) str("studio_following") else str("studio_follow")) { studio.toggleFollow(fan) }
                        Spacer(Modifier.width(6.dp))
                        RowButton(Icons.Rounded.Forum, str("studio_message")) { links.message(fan.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSkeleton() {
    ShimmerHost(Modifier.fillMaxWidth()) {
        Column {
            Spacer(Modifier.height(80.dp))
            StudioTiles(4) { _, modifier, shape -> ShimmerBox(modifier.height(140.dp), shape) }
            for (section in 0..1) {
                Spacer(Modifier.height(80.dp))
                Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                    repeat(3) { ShimmerBox(Modifier.fillMaxWidth().height(88.dp), artistGroupShape(it, 3, outer = 24.dp)) }
                }
            }
        }
    }
}

/** The newest upload, for the home: how it is doing, and what can be done with it. */
@Composable
internal fun LatestUpload(studio: ArtistStudio, links: StudioLinks) {
    val home = studio.home ?: return
    val track = home.tracks?.firstOrNull() ?: return
    var amplifying by remember { mutableStateOf(false) }
    val changes = rememberTrackChanges(studio)
    StudioTrackRow(track, home.plan, RoundedCornerShape(24.dp), links, { changes.ask(listOf(track), it) }) { amplifying = true }
    if (amplifying) TrackAmplify(track, home.plan, studio, links) { amplifying = false }
}

/** Every upload, the private ones too, to search, sort and act on. */
@Composable
fun StudioTracksScreen(studio: ArtistStudio, links: StudioLinks, initialAccess: StudioAccess?) {
    LaunchedEffect(studio) {
        studio.loadTracks()
        studio.loadAllowance()
        if (studio.home == null) studio.loadHome()
    }
    var access by remember { mutableStateOf(initialAccess) }
    var sort by remember { mutableStateOf(StudioSort.RECENT) }
    var query by remember { mutableStateOf("") }
    var amplifying by remember { mutableStateOf<StudioTrack?>(null) }
    val plan = studio.home?.plan ?: StudioPlan.FREE
    val shown = remember(studio.tracks, access, sort, query) { studio.tracks.shown(access, query, sort) }
    val changes = rememberTrackChanges(studio)
    // Picking belongs to this page, and what a filter hides is not picked: nothing unseen can be deleted.
    DisposableEffect(studio) { onDispose { studio.stopSelecting() } }
    var deleted by remember { mutableStateOf<List<SavedTrack>>(emptyList()) }
    var showingDeleted by remember { mutableStateOf(false) }
    // Read again after each change, which may have deleted some.
    LaunchedEffect(studio.changing == null) { deleted = withContext(Dispatchers.IO) { TrackNotes.here.deleted() } }
    val picked = studio.selection?.let { ids -> shown.filter { it.id in ids } }
    BackHandler(enabled = picked != null) { studio.stopSelecting() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        if (picked != null) SelectionBar(picked, shown.size, studio, changes) { studio.select(shown.map { it.id }) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = artistGutter(), end = artistGutter(), top = 12.dp, bottom = PAGE_BOTTOM),
            verticalArrangement = Arrangement.spacedBy(GROUP_GAP),
        ) {
            item(key = "header") {
                StudioPageHeader(str("studio_uploads"), if (studio.tracks.isEmpty()) null else str("studio_tracks_count", studio.tracks.size), Icons.Rounded.LibraryMusic, links.back) {
                    if (deleted.isNotEmpty() && picked == null) {
                        Tip(str("studio_deleted_title")) {
                            FilledTonalIconButton(onClick = hapticAction(HapticKind.UI) { showingDeleted = true }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.RestoreFromTrash, str("studio_deleted_title"))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (shown.isNotEmpty() && picked == null) {
                        Tip(str("studio_select")) {
                            FilledTonalIconButton(onClick = hapticAction(HapticKind.UI) { studio.select() }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Checklist, str("studio_select"))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Tip(str("upload_screen_title")) {
                        FilledTonalIconButton(onClick = hapticAction(HapticKind.UI, links.upload), shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.CloudUpload, str("upload_screen_title"))
                        }
                    }
                }
                val quota = studio.quota
                val credits = studio.credits
                if (quota != null || credits != null) {
                    Spacer(Modifier.height(16.dp))
                    StudioGroup(listOfNotNull(
                        quota?.let { left -> { shape -> StudioBlock(shape) { StudioQuota(left) } } },
                        credits?.let { left -> { shape -> StudioBlock(shape) { Text("Amplify · ${creditsLabel(left)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) } } },
                    ))
                }
                if (shown.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = hapticAction(HapticKind.UI) { links.playAll(shown.map { it.id }, false) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(str("studio_play"), fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(onClick = hapticAction(HapticKind.UI) { links.playAll(shown.map { it.id }, true) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(str("btn_shuffle"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                AppSearchField(query, { query = it }, str("studio_search_tracks"), Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf<StudioAccess?>(null) + StudioAccess.entries).forEach { choice ->
                        StudioChip(access == choice, choice?.label() ?: str("studio_filter_all")) { access = choice }
                    }
                    Spacer(Modifier.width(12.dp))
                    StudioSort.entries.forEach { choice ->
                        StudioChip(
                            sort == choice,
                            when (choice) {
                                StudioSort.RECENT -> str("studio_sort_recent")
                                StudioSort.OLDEST -> str("studio_sort_oldest")
                                StudioSort.TITLE -> str("studio_sort_title")
                                StudioSort.PLAYS -> str("studio_plays")
                                StudioSort.LIKES -> str("studio_likes")
                                StudioSort.COMMENTS -> str("studio_comments")
                            },
                        ) { sort = choice }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            itemsIndexed(shown, key = { _, track -> track.id }) { index, track ->
                StudioTrackRow(
                    track, plan, artistGroupShape(index, shown.size, outer = 24.dp), links, { changes.ask(listOf(track), it) },
                    picked = studio.selection?.contains(track.id), onPick = { studio.toggle(track.id) },
                ) { amplifying = track }
            }
            item(key = "end") {
                when {
                    studio.tracksFailed -> StudioNotice(Icons.Rounded.CloudOff, str("studio_section_error"), null, str("studio_retry"), studio::loadTracks)
                    studio.tracksLoading && studio.tracks.isEmpty() -> ShimmerHost(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) { repeat(6) { ShimmerBox(Modifier.fillMaxWidth().height(88.dp), artistGroupShape(it, 6, outer = 24.dp)) } }
                    }
                    shown.isNotEmpty() || studio.tracksLoading -> Spacer(Modifier.height(24.dp))
                    studio.tracks.isEmpty() -> StudioNotice(Icons.Rounded.CloudUpload, str("studio_no_uploads"), str("studio_no_uploads_desc"), str("upload_screen_title"), links.upload)
                    query.isBlank() && access == StudioAccess.PRIVATE -> StudioNotice(Icons.Rounded.Lock, str("studio_no_private"), str("studio_no_private_desc"), str("upload_screen_title"), links.upload)
                    query.isBlank() && access == StudioAccess.PUBLIC -> StudioNotice(Icons.Rounded.Public, str("studio_no_public"), str("studio_no_public_desc"), str("upload_screen_title"), links.upload)
                    else -> StudioNotice(Icons.Rounded.Audiotrack, str("studio_nothing_matches"), null)
                }
            }
        }
    }
    amplifying?.let { TrackAmplify(it, plan, studio, links) { amplifying = null } }
    if (showingDeleted && deleted.isNotEmpty()) {
        DeletedTracksPanel(
            deleted, { TrackNotes.here.artworkOf(it)?.path },
            onReuse = { saved -> if (UploadViewModel.current().reuse(saved, TrackNotes.here.artworkOf(saved.id))) { showingDeleted = false; links.upload() } },
            onForget = { saved -> TrackNotes.here.forget(saved.id); deleted = deleted - saved },
        ) { showingDeleted = false }
    }
}

@Composable
internal fun StudioChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = hapticAction(HapticKind.UI, onClick),
        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        leadingIcon = if (selected) { { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)) } } else null,
        shape = if (selected) RoundedCornerShape(12.dp) else CircleShape,
    )
}
