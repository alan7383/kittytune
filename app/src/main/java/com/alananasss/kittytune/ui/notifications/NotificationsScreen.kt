@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.alananasss.kittytune.ui.notifications

import com.alananasss.kittytune.data.AccountBlocks
import com.alananasss.kittytune.data.followed
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.alananasss.kittytune.ui.common.ShimmerBox
import com.alananasss.kittytune.ui.common.ShimmerHost
import com.alananasss.kittytune.ui.common.ShimmerLine
import com.alananasss.kittytune.ui.common.ShimmerPill
import com.alananasss.kittytune.ui.common.ShimmerShape
import com.alananasss.kittytune.ui.common.ShimmerTone
import com.alananasss.kittytune.ui.common.shimmerGroupShape
import com.alananasss.kittytune.ui.common.shimmerTitleFraction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.data.notifications.Activity
import com.alananasss.kittytune.data.notifications.ActivityFilter
import com.alananasss.kittytune.data.notifications.ActivityKind
import com.alananasss.kittytune.data.notifications.ActivityNotifier
import com.alananasss.kittytune.data.notifications.NotificationsRepository
import com.alananasss.kittytune.data.notifications.filter
import com.alananasss.kittytune.data.notifications.reactionEmoji
import com.alananasss.kittytune.data.notifications.sentence
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.messages.MessageAvatar
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.agoLabel
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.profile.decodeHtmlEntities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

private enum class DayGroup(@StringRes val labelRes: Int) {
    TODAY(R.string.messages_today),
    YESTERDAY(R.string.messages_yesterday),
    WEEK(R.string.notifications_this_week),
    MONTH(R.string.notifications_this_month),
    OLDER(R.string.notifications_older),
}

private fun dayGroup(ms: Long): DayGroup {
    val start = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val day = 86_400_000L
    return when {
        ms >= start -> DayGroup.TODAY
        ms >= start - day -> DayGroup.YESTERDAY
        ms >= start - 7 * day -> DayGroup.WEEK
        ms >= start - 30 * day -> DayGroup.MONTH
        else -> DayGroup.OLDER
    }
}

private sealed interface FeedEntry {
    val key: String
    data class Header(val group: DayGroup) : FeedEntry { override val key get() = "h:${group.name}" }
    data class Row(val activity: Activity, val index: Int, val count: Int) : FeedEntry { override val key get() = activity.key }
}

@StringRes
private fun ActivityFilter.labelRes(): Int = when (this) {
    ActivityFilter.ALL -> R.string.messages_filter_all
    ActivityFilter.LIKE -> R.string.notifications_filter_likes
    ActivityFilter.REPOST -> R.string.notifications_filter_reposts
    ActivityFilter.FOLLOW -> R.string.notifications_filter_follows
    ActivityFilter.COMMENT -> R.string.notifications_filter_comments
    ActivityFilter.REACTION -> R.string.notifications_filter_reactions
}

@Composable
private fun ActivityKind.look(): Triple<ImageVector, Color, Color> {
    val s = MaterialTheme.colorScheme
    return when (filter()) {
        ActivityFilter.LIKE -> Triple(Icons.Rounded.Favorite, s.primary, s.onPrimary)
        ActivityFilter.REPOST -> Triple(Icons.Rounded.Repeat, s.tertiary, s.onTertiary)
        ActivityFilter.FOLLOW -> Triple(Icons.Rounded.PersonAdd, s.secondary, s.onSecondary)
        ActivityFilter.COMMENT -> Triple(
            if (this == ActivityKind.MENTION) Icons.Rounded.AlternateEmail else Icons.AutoMirrored.Rounded.Comment,
            s.primaryContainer,
            s.onPrimaryContainer,
        )
        else -> Triple(Icons.Rounded.EmojiEmotions, s.tertiaryContainer, s.onTertiaryContainer)
    }
}

@Composable
fun NotificationsScreen(
    onBackClick: () -> Unit,
    onNavigate: (String) -> Unit,
    playerViewModel: PlayerViewModel,
) {
    val context = LocalContext.current
    val myId = playerViewModel.currentUserId
    if (!messagingAvailable(myId)) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI, onBackClick),
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyFeed(stringResource(R.string.notifications_signed_out), stringResource(R.string.notifications_signed_out_sub))
            }
        }
        return
    }
    val api = remember(context) { RetrofitClient.create(context) }
    val prefs = remember(context) { PlayerPreferences(context) }
    val seenBefore = remember { prefs.getActivitiesSeenAt().takeIf { it > 0 } ?: (System.currentTimeMillis() - 7 * 86_400_000L) }
    var filter by remember { mutableStateOf(ActivityFilter.ALL) }
    val items = remember { mutableStateListOf<Activity>() }
    var next by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val followedBack = remember { mutableStateMapOf<Long, Boolean>() }
    val scope = rememberCoroutineScope()
    val gutter = artistGutter()
    val isTablet = rememberWindowSizeInfo().isTablet

    DisposableEffect(Unit) {
        ActivityNotifier.feedOpen.value = true
        onDispose { ActivityNotifier.feedOpen.value = false }
    }

    suspend fun load() {
        loading = true
        runCatching { NotificationsRepository.page(filter) }
            .onSuccess { page ->
                items.clear()
                items.addAll(page.items)
                next = page.endCursor.takeIf { page.hasNext }
                failed = false
                if (filter == ActivityFilter.ALL) {
                    NotificationsRepository.markSeen(page.startCursor, page.items.maxOfOrNull { it.createdAtMs } ?: 0L)
                }
            }
            .onFailure { failed = true }
        loading = false
    }
    LaunchedEffect(filter) { load() }

    val entries by remember {
        derivedStateOf {
            val out = ArrayList<FeedEntry>()
            items.filterNot { AccountBlocks.isBlocked(it.actor.id) }.groupBy { dayGroup(it.createdAtMs) }.forEach { (group, list) ->
                out += FeedEntry.Header(group)
                list.forEachIndexed { i, a -> out += FeedEntry.Row(a, i, list.size) }
            }
            out
        }
    }
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 4 } == true
        }
    }
    LaunchedEffect(nearEnd, next) {
        val after = next
        if (nearEnd && after != null && !loadingMore && !loading) {
            loadingMore = true
            runCatching { NotificationsRepository.page(filter, after) }.onSuccess { page ->
                val known = items.mapTo(HashSet()) { it.key }
                items.addAll(page.items.filter { it.key !in known })
                next = page.endCursor.takeIf { page.hasNext }
            }
            loadingMore = false
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 180.dp),
            modifier = (if (isTablet) Modifier.widthIn(max = 900.dp).fillMaxSize() else Modifier.fillMaxSize()).statusBarsPadding(),
        ) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = hapticAction(HapticKind.UI, onBackClick),
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier.size(48.dp).clip(MaterialShapes.Sunny.toShape()).background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Notifications, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.notifications_title),
                                style = if (isTablet) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val fresh = items.count { it.createdAtMs > seenBefore }
                            Text(
                                if (fresh > 0) pluralStringResource(R.plurals.notifications_new_count, fresh, fresh)
                                else stringResource(R.string.notifications_all_seen),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (fresh > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (fresh > 0) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                        FilledTonalIconButton(
                            onClick = hapticAction(HapticKind.UI) { scope.launch { load() } },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.messages_refresh))
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledTonalIconToggleButton(
                            checked = showSettings,
                            onCheckedChange = { showSettings = it },
                            shapes = IconButtonDefaults.toggleableShapes(),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.notifications_settings))
                        }
                    }
                    AnimatedVisibility(visible = showSettings) {
                        NotificationsSettings(Modifier.padding(top = 8.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(ActivityFilter.entries, key = { it.name }) { f ->
                            val selected = filter == f
                            FilterChip(
                                selected = selected,
                                onClick = hapticAction(HapticKind.UI) { filter = f },
                                label = { Text(stringResource(f.labelRes()), fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                                } else null,
                                shape = if (selected) RoundedCornerShape(12.dp) else CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            when {
                loading -> item(key = "loading") {
                    ShimmerHost(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val avatarShape = MaterialShapes.Cookie9Sided.toShape()
                            val badgeShape = MaterialShapes.Cookie6Sided.toShape()
                            val groups = listOf(84.dp to 3, 112.dp to 5)
                            var runningIndex = 0
                            groups.forEach { (headerWidth, count) ->
                                ShimmerLine(
                                    modifier = Modifier
                                        .padding(horizontal = gutter + 6.dp)
                                        .padding(top = 18.dp, bottom = 8.dp)
                                        .width(headerWidth)
                                        .height(16.dp),
                                    tone = ShimmerTone.Accent,
                                )
                                repeat(count) { index ->
                                    val rowIdx = runningIndex++
                                    Surface(
                                        shape = shimmerGroupShape(index, count),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = gutter)
                                            .padding(bottom = GROUP_GAP),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(modifier = Modifier.size(54.dp)) {
                                                ShimmerShape(
                                                    shape = avatarShape,
                                                    modifier = Modifier
                                                        .size(50.dp)
                                                        .align(Alignment.TopStart),
                                                    tone = ShimmerTone.OnContainer,
                                                )
                                                ShimmerShape(
                                                    shape = badgeShape,
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .align(Alignment.BottomEnd),
                                                    tone = ShimmerTone.Accent,
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(7.dp),
                                            ) {
                                                ShimmerLine(
                                                    Modifier.fillMaxWidth(shimmerTitleFraction(rowIdx).coerceAtLeast(0.62f)).height(14.dp),
                                                    tone = ShimmerTone.OnContainer,
                                                )
                                                if (rowIdx % 2 == 0) {
                                                    ShimmerLine(
                                                        Modifier.fillMaxWidth(0.58f).height(13.dp),
                                                        tone = ShimmerTone.OnContainer,
                                                    )
                                                }
                                                ShimmerLine(
                                                    Modifier.width(46.dp).height(11.dp),
                                                    tone = ShimmerTone.OnContainer,
                                                )
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            if (rowIdx % 3 == 1) {
                                                ShimmerPill(width = 88.dp, height = 38.dp, tone = ShimmerTone.OnContainer)
                                            } else {
                                                ShimmerBox(
                                                    modifier = Modifier.size(52.dp),
                                                    shape = RoundedCornerShape(if (rowIdx % 4 == 0) 10.dp else 14.dp),
                                                    tone = ShimmerTone.OnContainer,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                failed && items.isEmpty() -> item(key = "failed") {
                    EmptyFeed(stringResource(R.string.notifications_load_failed), stringResource(R.string.messages_load_failed_sub))
                }
                items.isEmpty() -> item(key = "empty") {
                    EmptyFeed(stringResource(R.string.notifications_empty), stringResource(R.string.notifications_empty_sub))
                }
                else -> items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is FeedEntry.Header -> Text(
                            stringResource(entry.group.labelRes),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = gutter + 6.dp).padding(top = 18.dp, bottom = 8.dp),
                        )
                        is FeedEntry.Row -> ActivityRow(
                            activity = entry.activity,
                            fresh = entry.activity.createdAtMs > seenBefore,
                            followed = followedBack[entry.activity.actor.id] ?: entry.activity.actor.followed,
                            shape = artistGroupShape(entry.index, entry.count),
                            playerViewModel = playerViewModel,
                            onNavigate = onNavigate,
                            onFollowBack = {
                                val id = entry.activity.actor.id
                                followedBack[id] = true
                                scope.launch {
                                    val ok = runCatching { api.followUser(id).followed(entry.activity.actor.username) }.getOrDefault(false)
                                    if (!ok) followedBack[id] = false
                                }
                            },
                            modifier = Modifier.padding(horizontal = gutter).padding(bottom = GROUP_GAP),
                        )
                    }
                }
            }
            if (loadingMore) item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(36.dp)) }
            }
        }
    }
}

private fun openActivity(
    a: Activity,
    playerViewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
    api: com.alananasss.kittytune.data.network.SoundCloudApi,
    scope: CoroutineScope,
) {
    val t = a.target
    when {
        t == null -> onNavigate("profile:${a.actor.id}")
        t.isPlaylist -> t.id?.let { onNavigate(it.toString()) }
        else -> t.id?.let { id ->
            scope.launch {
                val track = runCatching { api.fetchTrackByIdMobile(id) }.getOrNull() ?: return@launch
                val at = a.comment?.trackTimeMs
                if (at != null && at > 0) playerViewModel.playTrackAtPosition(track, at) else playerViewModel.playPlaylist(listOf(track), 0)
                // To answer it from there.
                if (a.comment != null) playerViewModel.openComments(track)
            }
        }
    }
}

@Composable
private fun ActivityRow(
    activity: Activity,
    fresh: Boolean,
    followed: Boolean,
    shape: Shape,
    playerViewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
    onFollowBack: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val api = remember(context) { RetrofitClient.create(context) }
    val scope = rememberCoroutineScope()
    val bg = if (fresh) scheme.surfaceContainerHigh else scheme.surfaceContainer
    val (kindIcon, badgeBg, badgeFg) = activity.kind.look()

    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .clickable(onClick = hapticAction(HapticKind.UI) { openActivity(activity, playerViewModel, onNavigate, api, scope) })
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(54.dp)) {
            Box(
                Modifier.clip(MaterialShapes.Cookie9Sided.toShape())
                    .clickable(onClick = hapticAction(HapticKind.UI) { onNavigate("profile:${activity.actor.id}") }),
            ) {
                MessageAvatar(activity.actor.avatarUrl, 50.dp)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(24.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(bg).padding(2.dp)
                    .clip(MaterialShapes.Cookie6Sided.toShape()).background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                if (activity.kind == ActivityKind.REACTION) Text(reactionEmoji(activity.reaction), style = MaterialTheme.typography.labelSmall)
                else Icon(kindIcon, null, tint = badgeFg, modifier = Modifier.size(12.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(activity.actor.username) }
                    if (activity.actor.verified) append(" ✓")
                    append(" ")
                    append(activity.sentence(context))
                    if (activity.kind == ActivityKind.REACTION && activity.reactionCount > 1) {
                        append(" · ")
                        append(context.resources.getQuantityString(R.plurals.notifications_reaction_count, activity.reactionCount, activity.reactionCount))
                    }
                },
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fresh) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(scheme.primary))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    agoLabel(activity.createdAtMs).orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (fresh) scheme.primary else scheme.onSurfaceVariant,
                    fontWeight = if (fresh) FontWeight.Bold else FontWeight.Normal,
                )
            }
            activity.comment?.takeIf { it.body.isNotBlank() }?.let { c ->
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        decodeHtmlEntities(c.body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSecondaryContainer,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp))
                            .background(scheme.secondaryContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    c.trackTimeMs?.takeIf { it > 0 }?.let { ms ->
                        Spacer(Modifier.width(8.dp))
                        Row(Modifier.clip(CircleShape).background(scheme.surfaceContainerHighest).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Schedule, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            val s = ms / 1000
                            Text(String.format(Locale.US, "%d:%02d", s / 60, s % 60), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        val target = activity.target
        when {
            activity.kind == ActivityKind.FOLLOW && !followed -> FilledTonalButton(
                onClick = hapticAction(HapticKind.UI, onFollowBack),
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(38.dp),
            ) {
                Icon(Icons.Rounded.PersonAdd, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.notifications_follow_back), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            activity.kind == ActivityKind.FOLLOW -> Row(
                Modifier.clip(CircleShape).background(scheme.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Check, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.artist_following), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            target != null -> Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(if (target.isPlaylist) 10.dp else 14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = target.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().background(scheme.surfaceContainerHighest),
                )
                if (!target.isPlaylist && playerViewModel.isPlaying && playerViewModel.uiCurrentTrack?.id == target.id) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFeed(title: String, subtitle: String?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(104.dp).clip(MaterialShapes.Sunny.toShape()).background(MaterialTheme.colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Notifications, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        }
    }
}
