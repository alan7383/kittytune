package com.alananasss.kittytune.ui.profile

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.LikesDeltaSync
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.theme.GoogleSansRounded
import com.alananasss.kittytune.ui.widget.CommunityWidget
import com.alananasss.kittytune.ui.widget.CommunityWidgetReceiver
import com.alananasss.kittytune.ui.widget.CommunityWidgetRepo
import com.alananasss.kittytune.ui.widget.LikesWidgetReceiver
import com.alananasss.kittytune.ui.widget.MiniMusicWidgetReceiver
import com.alananasss.kittytune.ui.widget.MusicWidget
import com.alananasss.kittytune.ui.widget.MusicWidgetReceiver
import com.alananasss.kittytune.ui.widget.PetWidgetReceiver
import com.alananasss.kittytune.ui.widget.SearchWidgetReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings screen showcasing all home-screen widgets in Material 3 Expressive style,
 * mirroring SoundCloud's widget gallery with live interactive previews and one-tap launcher
 * pinning via `AppWidgetManager.requestPinAppWidget`.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WidgetSettingsScreen(
    onNavigateToWidgetConfig: () -> Unit,
    onNavigateToPetSettings: () -> Unit,
    onBackClick: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val likedTracks by LikeRepository.likedTracks.collectAsState()
    val currentTrack by MusicManager.currentTrackFlow.collectAsState()
    var playerDefaults by remember { mutableStateOf(MusicWidget.loadDefaults(context)) }
    var communityState by remember { mutableStateOf<CommunityWidgetRepo.State>(CommunityWidgetRepo.getState(context)) }
    var isRefreshing by remember { mutableStateOf(false) }
    var animKey by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                playerDefaults = MusicWidget.loadDefaults(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            LikeRepository.awaitReady()
            if (LikeRepository.likedTracks.value.isEmpty()) {
                val tm = TokenManager(context)
                if (!tm.isGuestMode() && !tm.getAccessToken().isNullOrBlank()) {
                    try {
                        val api = RetrofitClient.create(context)
                        val prefs = PlayerPreferences(context)
                        var uid = prefs.getCachedUserId()
                        if (uid <= 0L) {
                            val me = api.getMePreferMobile()
                            uid = me.id
                            prefs.setCachedUserId(me.id)
                            prefs.setCachedUsername(me.username)
                            prefs.setCachedAvatarUrl(me.avatarUrl)
                        }
                        val page = api.getUserTrackLikes(uid, limit = 20)
                        val fetched = page.collection.map { item ->
                            item.track to LikesDeltaSync.parseTimestamp(item.createdAt)
                        }
                        if (fetched.isNotEmpty()) {
                            LikeRepository.applyRemoteLikesBatch(fetched)
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            val refreshed = CommunityWidgetRepo.refreshIfNeeded(context, force = false)
            withContext(Dispatchers.Main) {
                communityState = refreshed
            }
        }
    }

    fun refreshCommunity(force: Boolean) {
        if (isRefreshing) return
        scope.launch {
            isRefreshing = true
            val state = withContext(Dispatchers.IO) {
                val res = CommunityWidgetRepo.refreshIfNeeded(context, force = force)
                CommunityWidget.updateAllInstances(context)
                res
            }
            communityState = state
            animKey++
            isRefreshing = false
        }
    }

    fun cycleCommunityPreview() {
        scope.launch {
            withContext(Dispatchers.IO) {
                CommunityWidgetRepo.cycleNextTrack(context)
                CommunityWidget.updateAllInstances(context)
            }
            communityState = CommunityWidgetRepo.getState(context)
            animKey++
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.settings_widgets_title),
        onBackClick = onBackClick,
        actions = {
            IconButton(
                onClick = hapticAction(HapticKind.UI) { refreshCommunity(force = true) },
                enabled = !isRefreshing,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_settings_refresh_btn),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "hero") {
                    WidgetsHeroCard()
                }

                item(key = "section_sc") {
                    WidgetSectionHeader(
                        title = stringResource(R.string.widget_settings_section_soundcloud),
                    )
                }

                item(key = "card_likes") {
                    LikesWidgetShowcaseCard(
                        likedTracks = likedTracks,
                        onAddClick = hapticAction(HapticKind.UI) {
                            requestPinWidget(
                                context = context,
                                receiverClass = LikesWidgetReceiver::class.java,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        },
                    )
                }

                item(key = "card_community") {
                    CommunityWidgetShowcaseCard(
                        state = communityState,
                        animKey = animKey,
                        onCycleNext = hapticAction(HapticKind.UI) { cycleCommunityPreview() },
                        onAddClick = hapticAction(HapticKind.UI) {
                            requestPinWidget(
                                context = context,
                                receiverClass = CommunityWidgetReceiver::class.java,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        },
                    )
                }

                item(key = "section_player") {
                    WidgetSectionHeader(
                        title = stringResource(R.string.widget_settings_section_player),
                    )
                }

                item(key = "card_full_player") {
                    FullPlayerWidgetShowcaseCard(
                        track = currentTrack,
                        defaults = playerDefaults,
                        onCustomize = hapticAction(HapticKind.UI) { onNavigateToWidgetConfig() },
                        onAddClick = hapticAction(HapticKind.UI) {
                            requestPinWidget(
                                context = context,
                                receiverClass = MusicWidgetReceiver::class.java,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        },
                    )
                }

                item(key = "card_mini_player") {
                    MiniPlayerWidgetShowcaseCard(
                        track = currentTrack,
                        onAddClick = hapticAction(HapticKind.UI) {
                            requestPinWidget(
                                context = context,
                                receiverClass = MiniMusicWidgetReceiver::class.java,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        },
                    )
                }

                item(key = "card_search") {
                    SearchWidgetShowcaseCard(
                        onAddClick = hapticAction(HapticKind.UI) {
                            requestPinWidget(
                                context = context,
                                receiverClass = SearchWidgetReceiver::class.java,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        },
                    )
                }

                item(key = "section_pet") {
                    WidgetSectionHeader(
                        title = stringResource(R.string.widget_settings_section_companion),
                    )
                }

                item(key = "card_pet") {
                    CompactWidgetShowcaseCard(
                        title = stringResource(R.string.widget_pet_label),
                        subtitle = stringResource(R.string.widget_pet_desc),
                        icon = Icons.Rounded.Pets,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        onContainerColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                        secondaryActionLabel = stringResource(R.string.widget_settings_customize_btn),
                        onSecondaryAction = hapticAction(HapticKind.UI) { onNavigateToPetSettings() },
                        onAddClick = hapticAction(HapticKind.UI) {
                            requestPinWidget(
                                context = context,
                                receiverClass = PetWidgetReceiver::class.java,
                                snackbarHostState = snackbarHostState,
                                scope = scope,
                            )
                        },
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 96.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WidgetsHeroCard() {
    val scheme = MaterialTheme.colorScheme
    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = scheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(scheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = scheme.onTertiaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialShapes.Sunny.toShape())
                        .background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = stringResource(R.string.widget_settings_hero_title),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = GoogleSansRounded,
                    fontWeight = FontWeight.Bold,
                ),
                color = scheme.onSurface,
            )

            Text(
                text = stringResource(R.string.widget_settings_hero_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainerHighest,
            ) {
                Text(
                    text = stringResource(R.string.widget_settings_pin_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun WidgetSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(
            fontFamily = GoogleSansRounded,
            fontWeight = FontWeight.Bold,
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LikesWidgetShowcaseCard(
    likedTracks: List<Track>,
    onAddClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val displayTracks = remember(likedTracks) { likedTracks.take(10) }

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = scheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(26.dp),
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(scheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = scheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Spacer(Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.widget_liked_tracks_name),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = GoogleSansRounded,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (likedTracks.isNotEmpty()) {
                                    stringResource(R.string.widget_settings_preview_liked_count, likedTracks.size)
                                } else {
                                    stringResource(R.string.widget_liked_tracks_preview_sub)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = scheme.primaryContainer,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (rowIndex in 0..1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (colIndex in 0..4) {
                                    val idx = rowIndex * 5 + colIndex
                                    val track = displayTracks.getOrNull(idx)
                                    val tileColor = when (idx % 3) {
                                        0 -> scheme.primaryContainer
                                        1 -> scheme.secondaryContainer
                                        else -> scheme.tertiaryContainer
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(tileColor),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (track != null && !track.artworkUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = track.artworkUrl,
                                                contentDescription = track.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.widget_liked_tracks_name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.widget_liked_tracks_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }

                Button(
                    onClick = onAddClick,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.widget_settings_add_btn))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CommunityWidgetShowcaseCard(
    state: CommunityWidgetRepo.State,
    animKey: Int,
    onCycleNext: () -> Unit,
    onAddClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val contentState = state as? CommunityWidgetRepo.State.Content
    val liveTrack = contentState?.track

    val activeSource = liveTrack?.source ?: CommunityWidgetRepo.Source.LIKED_BY_CREW
    val pillContainer: Color
    val pillOnContainer: Color
    val pillIcon: ImageVector
    when (activeSource) {
        CommunityWidgetRepo.Source.HOT_FOR_YOU -> {
            pillContainer = scheme.tertiaryContainer
            pillOnContainer = scheme.onTertiaryContainer
            pillIcon = Icons.Rounded.AutoAwesome
        }
        CommunityWidgetRepo.Source.LIKED_BY_CREW -> {
            pillContainer = scheme.primaryContainer
            pillOnContainer = scheme.onPrimaryContainer
            pillIcon = Icons.Rounded.People
        }
        CommunityWidgetRepo.Source.TRENDING_BY_GENRE -> {
            pillContainer = scheme.secondaryContainer
            pillOnContainer = scheme.onSecondaryContainer
            pillIcon = Icons.AutoMirrored.Rounded.TrendingUp
        }
    }

    val trackTitle = liveTrack?.title ?: stringResource(R.string.widget_settings_preview_sample_track)
    val trackArtist = liveTrack?.artistName ?: stringResource(R.string.widget_settings_preview_sample_artist)
    val contextLabel = liveTrack?.contextText ?: stringResource(activeSource.contextRes)
    val pillLabel = liveTrack?.sectionSubtitle ?: stringResource(activeSource.pillRes)

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = scheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(26.dp),
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(scheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = scheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        Text(
                            text = stringResource(R.string.widget_community_header),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = GoogleSansRounded,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = scheme.onSurface,
                        )

                        Spacer(Modifier.weight(1f))

                        Surface(
                            shape = RoundedCornerShape(50.dp),
                            color = pillContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = pillIcon,
                                    contentDescription = null,
                                    tint = pillOnContainer,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = pillLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = pillOnContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = animKey to trackTitle,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "communityPreview",
                    ) { _ ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveVinylSleevePreview(
                                artworkUrl = liveTrack?.artworkUrl,
                                title = trackTitle,
                                labelColor = scheme.primary,
                            )

                            Spacer(Modifier.width(12.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = trackTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = trackArtist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = scheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = contextLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }

                            if ((contentState?.totalTracks ?: 0) > 1) {
                                Spacer(Modifier.width(6.dp))
                                FilledTonalIconButton(
                                    onClick = onCycleNext,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = scheme.surfaceContainerHighest,
                                        contentColor = scheme.onSurface,
                                    ),
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = stringResource(R.string.widget_community_next_track),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.widget_community_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.widget_community_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if ((contentState?.totalTracks ?: 0) > 1) {
                        FilledTonalButton(
                            onClick = onCycleNext,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.widget_settings_next_btn))
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Button(
                        onClick = onAddClick,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.widget_settings_add_btn))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExpressiveVinylSleevePreview(
    artworkUrl: String?,
    title: String,
    labelColor: Color,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.width(102.dp).height(76.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(
            modifier = Modifier
                .size(66.dp)
                .offset(x = 34.dp),
        ) {
            val r = size.minDimension / 2f
            drawCircle(color = Color(0xFF19191E), radius = r)
            drawCircle(
                color = Color(0x30FFFFFF),
                radius = r * 0.72f,
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = Color(0x24FFFFFF),
                radius = r * 0.54f,
                style = Stroke(width = 1.5f),
            )
            drawCircle(color = labelColor, radius = r * 0.30f)
            drawCircle(color = Color(0xFF19191E), radius = r * 0.10f)
        }

        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.secondaryContainer)
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.16f),
                    RoundedCornerShape(16.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FullPlayerWidgetShowcaseCard(
    track: Track?,
    defaults: MusicWidget.MusicWidgetDefaults,
    onCustomize: () -> Unit,
    onAddClick: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val trackTitle = track?.title?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.widget_settings_preview_sample_track)
    val trackArtist = track?.displayArtist?.ifBlank { track.user?.username ?: "" }?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.widget_settings_preview_sample_artist)
    val speedOptions = remember(defaults.customSpeedsRaw) {
        MusicWidget.parseSpeedOptions(defaults.customSpeedsRaw)
    }

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = scheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(26.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveVinylSleevePreview(
                        artworkUrl = track?.artworkUrl,
                        title = trackTitle,
                        labelColor = scheme.primary,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = trackTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = trackArtist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(MaterialShapes.Cookie9Sided.toShape())
                                    .background(scheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Favorite, null, tint = scheme.onPrimary, modifier = Modifier.size(14.dp))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_kittytune_logo_tight),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(width = 18.dp, height = 12.dp),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.SkipPrevious, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = scheme.primary,
                                    modifier = Modifier.size(width = 46.dp, height = 36.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Pause, null, tint = scheme.onPrimary, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.SkipNext, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                        }

                        val activeChips = buildList {
                            if (defaults.showBass) add(context.getString(R.string.effect_bass_boost).take(4))
                            if (defaults.show8D) add("8D")
                            if (defaults.showMuffled) add(context.getString(R.string.effect_muffled).take(4))
                            if (defaults.showReverb) add("Verb")
                            if (defaults.showPitch) add("Pitch")
                            speedOptions.take(2).forEach { add(it.label) }
                        }
                        if (activeChips.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                activeChips.take(4).forEach { label ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = scheme.secondaryContainer,
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = scheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.widget_player_desc),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.widget_config_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onCustomize,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.widget_settings_customize_btn))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onAddClick,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.widget_settings_add_btn))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniPlayerWidgetShowcaseCard(
    track: Track?,
    onAddClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val trackTitle = track?.title?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.widget_settings_preview_sample_track)
    val trackArtist = track?.displayArtist?.ifBlank { track.user?.username ?: "" }?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.widget_settings_preview_sample_artist)

    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = scheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(30.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!track?.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = track.artworkUrl,
                                contentDescription = trackTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(MaterialShapes.Cookie9Sided.toShape())
                                    .background(scheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.MusicNote, null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = trackTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = trackArtist,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.surfaceContainerHigh,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SkipPrevious, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.primary,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = scheme.onPrimary, modifier = Modifier.size(21.dp))
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.surfaceContainerHigh,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SkipNext, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.widget_mini_player_desc),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.widget_default_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onAddClick,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.widget_settings_add_btn))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchWidgetShowcaseCard(
    onAddClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    ElevatedCard(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = scheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(30.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = scheme.secondaryContainer,
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = scheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.widget_search_hint),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.tertiaryContainer,
                        modifier = Modifier.size(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = scheme.onTertiaryContainer,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(scheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_kittytune_logo_tight),
                            contentDescription = null,
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(width = 22.dp, height = 15.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.widget_search_desc),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.widget_search_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onAddClick,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.widget_settings_add_btn))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CompactWidgetShowcaseCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    onContainerColor: Color,
    badgeShape: androidx.compose.ui.graphics.Shape,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    onAddClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    ElevatedCard(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = scheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(badgeShape)
                        .background(containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = onContainerColor,
                        modifier = Modifier.size(26.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = onSecondaryAction,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(secondaryActionLabel)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Button(
                    onClick = onAddClick,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.widget_settings_add_btn))
                }
            }
        }
    }
}

private fun requestPinWidget(
    context: Context,
    receiverClass: Class<*>,
    snackbarHostState: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val manager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, receiverClass)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported) {
        val requested = manager.requestPinAppWidget(provider, null, null)
        scope.launch {
            snackbarHostState.showSnackbar(
                context.getString(
                    if (requested) R.string.widget_settings_added_msg else R.string.widget_settings_manual_msg,
                ),
            )
        }
    } else {
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.widget_settings_manual_msg))
        }
    }
}
