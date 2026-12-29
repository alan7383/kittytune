package com.alananasss.kittytune.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.floor

/**
 * Home-screen widget showing the user's latest liked tracks (up to 10) with their profile avatar
 * and a Material 3 Expressive adaptive layout across compact, wide, portrait, and multi-row sizes.
 */
class LikesWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    data class LikedTrackItem(
        val id: Long,
        val title: String,
        val artist: String,
        val tileBitmap: Bitmap?,
        val heroBitmap: Bitmap?,
    )

    data class LikesWidgetUiState(
        val userId: Long,
        val username: String?,
        val avatarBitmap: Bitmap?,
        val totalLikedCount: Int,
        val tracks: List<LikedTrackItem>,
        val isLoggedOut: Boolean,
    )

    companion object {
        const val ACTION_KEY = "widget_action"
        const val EXTRA_TRACK_ID = "widget_track_id"
        const val EXTRA_USER_ID = "widget_user_id"

        const val ACTION_TRACK_LIKES = "TRACK_LIKES"
        const val ACTION_PROFILE = "PROFILE"
        const val ACTION_PLAY_LIKED_TRACK = "PLAY_LIKED_TRACK"

        private const val TRACK_LIMIT = 10
        private val KEY_ACTION = ActionParameters.Key<String>(ACTION_KEY)
        private val KEY_TRACK_ID = ActionParameters.Key<Long>(EXTRA_TRACK_ID)
        private val KEY_USER_ID = ActionParameters.Key<Long>(EXTRA_USER_ID)

        private val HEADER_MIN_WIDTH = 190.dp

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val updateLock = Mutex()
        private var debounceJob: Job? = null
        private val stateRevision = MutableStateFlow(0L)

        fun refresh(context: Context) {
            val appContext = context.applicationContext
            scope.launch {
                updateLock.withLock {
                    if (!hasWidgets(appContext)) return@withLock
                    stateRevision.value++
                    val ids = GlanceAppWidgetManager(appContext).getGlanceIds(LikesWidget::class.java)
                    val widget = LikesWidget()
                    ids.forEach { id -> widget.update(appContext, id) }
                }
            }
        }

        fun onLikesChanged(context: Context) {
            val appContext = context.applicationContext
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(250L)
                if (!hasWidgets(appContext)) return@launch
                updateLock.withLock {
                    stateRevision.value++
                    val ids = GlanceAppWidgetManager(appContext).getGlanceIds(LikesWidget::class.java)
                    val widget = LikesWidget()
                    ids.forEach { id -> widget.update(appContext, id) }
                }
            }
        }

        private fun hasWidgets(context: Context): Boolean = runCatching {
            val component = ComponentName(context, LikesWidgetReceiver::class.java)
            AppWidgetManager.getInstance(context).getAppWidgetIds(component).isNotEmpty()
        }.getOrDefault(false)

        /**
         * Pure sizing logic shared with unit tests: computes `(columns, rows, tileSizeDp)` for
         * landscape/square multi-tile layouts.
         */
        internal fun computeGridLayout(width: Dp, height: Dp, trackCount: Int): Triple<Int, Int, Dp> {
            val showHeader = width > HEADER_MIN_WIDTH && height >= 100.dp
            val headerReserve = if (showHeader) 58.dp else 32.dp
            val outerPad = 24.dp
            val gap = 6.dp
            val availH = (height - headerReserve - outerPad).coerceAtLeast(0.dp)
            val availW = (width - outerPad).coerceAtLeast(0.dp)

            val wantTwoRows = height >= 205.dp && trackCount >= 6 && width > HEADER_MIN_WIDTH
            val rows = if (wantTwoRows) 2 else 1
            val rawTile = if (rows == 2) ((availH - gap) / 2f) else availH
            var tileSize = rawTile.coerceIn(36.dp, 112.dp)
            var cols = floor(((availW.value + gap.value) / (tileSize.value + gap.value)).toDouble())
                .toInt()
                .coerceIn(1, TRACK_LIMIT)
            if (rows == 1 && cols < 2 && trackCount >= 2 && availW >= 80.dp) {
                tileSize = minOf(tileSize, (availW - gap) / 2f).coerceAtLeast(36.dp)
                cols = floor(((availW.value + gap.value) / (tileSize.value + gap.value)).toDouble())
                    .toInt()
                    .coerceIn(1, TRACK_LIMIT)
            }
            val finalTile = if (rows == 1) {
                val maxFit = ((availW - gap * (cols - 1).coerceAtLeast(0)) / cols.coerceAtLeast(1))
                minOf(tileSize, maxFit).coerceAtLeast(36.dp)
            } else {
                tileSize
            }
            return Triple(cols, rows, finalTile)
        }

        private suspend fun loadState(context: Context): LikesWidgetUiState = withContext(Dispatchers.IO) {
            val prefs = PlayerPreferences(context)
            val tokenManager = TokenManager(context)
            val isGuest = tokenManager.isGuestMode()
            val hasToken = !tokenManager.getAccessToken().isNullOrBlank()

            var userId = prefs.getCachedUserId()
            var username = prefs.getCachedUsername()
            var avatarUrl = prefs.getCachedAvatarUrl()

            if (!isGuest && hasToken && (userId <= 0L || avatarUrl.isNullOrBlank())) {
                try {
                    val me = RetrofitClient.create(context).getMePreferMobile()
                    userId = me.id
                    username = me.username
                    avatarUrl = me.avatarUrl
                    prefs.setCachedUserId(me.id)
                    prefs.setCachedUsername(me.username)
                    prefs.setCachedAvatarUrl(me.avatarUrl)
                } catch (_: Exception) {
                }
            }

            var allLikes = LikeRepository.awaitTracks(context)
            if (allLikes.isEmpty() && !isGuest && hasToken && userId > 0L) {
                try {
                    val page = RetrofitClient.create(context).getUserTrackLikes(userId, limit = 20)
                    val fetched = page.collection.map { item ->
                        val track = item.track
                        val ts = com.alananasss.kittytune.data.LikesDeltaSync.parseTimestamp(item.createdAt)
                        track to ts
                    }
                    if (fetched.isNotEmpty()) {
                        LikeRepository.applyRemoteLikesBatch(fetched)
                        allLikes = LikeRepository.likedTracks.value
                    }
                } catch (_: Exception) {
                }
            }
            val latestLikes = allLikes.take(TRACK_LIMIT)

            coroutineScope {
                val avatarDeferred = async {
                    if (isGuest && allLikes.isEmpty()) null
                    else WidgetArtworkLoader.loadBitmap(context, avatarUrl, maxSizePx = 128)?.let { bmp ->
                        WidgetArtworkLoader.circularAvatar(bmp, outputSizePx = 112)
                    }
                }
                val itemDeferreds = latestLikes.mapIndexed { index, track ->
                    async {
                        val raw = WidgetArtworkLoader.loadTrackBitmap(
                            context = context,
                            trackId = track.id,
                            artworkUrl = track.artworkUrl,
                            maxSizePx = if (index == 0) 240 else 160,
                        )
                        val tile = raw?.let { WidgetArtworkLoader.roundCorners(it, outputSizePx = 128, cornerRadiusFraction = 0.22f) }
                        val hero = if (index == 0) {
                            raw?.let { WidgetArtworkLoader.roundCorners(it, outputSizePx = 240, cornerRadiusFraction = 0.18f) }
                        } else null
                        LikedTrackItem(
                            id = track.id,
                            title = track.title?.ifBlank { context.getString(R.string.widget_unknown) }
                                ?: context.getString(R.string.widget_unknown),
                            artist = track.displayArtist.ifBlank {
                                track.user?.username ?: context.getString(R.string.widget_unknown)
                            },
                            tileBitmap = tile,
                            heroBitmap = hero,
                        )
                    }
                }
                LikesWidgetUiState(
                    userId = userId,
                    username = username,
                    avatarBitmap = avatarDeferred.await(),
                    totalLikedCount = allLikes.size,
                    tracks = itemDeferreds.awaitAll(),
                    isLoggedOut = isGuest && !hasToken && allLikes.isEmpty(),
                )
            }
        }

        private fun openLikesAction(): Action = actionStartActivity(
            MainActivity::class.java,
            actionParametersOf(KEY_ACTION to ACTION_TRACK_LIKES),
        )

        private fun openProfileAction(userId: Long): Action =
            if (userId > 0L) {
                actionStartActivity(
                    MainActivity::class.java,
                    actionParametersOf(
                        KEY_ACTION to ACTION_PROFILE,
                        KEY_USER_ID to userId,
                    ),
                )
            } else {
                openLikesAction()
            }

        private fun playLikedTrackAction(trackId: Long): Action = actionStartActivity(
            MainActivity::class.java,
            actionParametersOf(
                KEY_ACTION to ACTION_PLAY_LIKED_TRACK,
                KEY_TRACK_ID to trackId,
            ),
        )
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_likes_error)
        views.setTextViewText(R.id.error_text_view, throwable.message ?: context.getString(R.string.widget_liked_tracks_error))
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadState(context)
        provideContent {
            val revision by stateRevision.collectAsState()
            val state by produceState(initialValue = initial, revision) {
                if (revision > 0L) {
                    value = loadState(context)
                }
            }
            GlanceTheme {
                LikesWidgetContent(state)
            }
        }
    }

    @Composable
    private fun LikesWidgetContent(state: LikesWidgetUiState) {
        val context = LocalContext.current
        val size: DpSize = LocalSize.current
        val width = size.width
        val height = size.height

        val containerCorner = if (Build.VERSION.SDK_INT >= 31) 28.dp else 24.dp

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(containerCorner)
                .clickable(openLikesAction())
                .padding(12.dp),
        ) {
            when {
                state.tracks.isEmpty() -> EmptyLikesContent(state, width, height)
                width < height -> PortraitLikesContent(state, width, height)
                else -> LandscapeLikesContent(state, width, height)
            }
        }
    }

    @Composable
    private fun HeaderRow(
        state: LikesWidgetUiState,
        compact: Boolean,
    ) {
        val context = LocalContext.current
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Box(
                    modifier = GlanceModifier
                        .size(38.dp)
                        .cornerRadius(19.dp)
                        .background(GlanceTheme.colors.secondaryContainer)
                        .clickable(openProfileAction(state.userId)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.avatarBitmap != null) {
                        Image(
                            provider = ImageProvider(state.avatarBitmap),
                            contentDescription = context.getString(R.string.nav_profile),
                            contentScale = ContentScale.Crop,
                            modifier = GlanceModifier.fillMaxSize().cornerRadius(19.dp),
                        )
                    } else {
                        Image(
                            provider = ImageProvider(R.drawable.ic_default_user_artwork_placeholder_round),
                            contentDescription = context.getString(R.string.nav_profile),
                            modifier = GlanceModifier.size(34.dp).cornerRadius(17.dp),
                        )
                    }
                }
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = context.getString(R.string.widget_liked_tracks_name),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    if (state.totalLikedCount > 0) {
                        Spacer(GlanceModifier.height(2.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(GlanceTheme.colors.secondaryContainer)
                                .cornerRadius(10.dp)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = context.resources.getQuantityString(
                                    R.plurals.playlist_num_tracks,
                                    state.totalLikedCount,
                                    state.totalLikedCount,
                                ),
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSecondaryContainer,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(GlanceModifier.width(8.dp))
            } else {
                Text(
                    text = context.getString(R.string.widget_liked_tracks_name),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }

            // Expressive Cookie9Sided heart badge
            Box(
                modifier = GlanceModifier
                    .size(if (compact) 26.dp else 34.dp)
                    .clickable(openLikesAction()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_expressive_cookie),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primaryContainer),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_heart_white),
                    contentDescription = context.getString(R.string.widget_liked_tracks_name),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                    modifier = GlanceModifier.size(if (compact) 13.dp else 16.dp),
                )
            }
        }
    }

    @Composable
    private fun LandscapeLikesContent(
        state: LikesWidgetUiState,
        width: Dp,
        height: Dp,
    ) {
        val showFullHeader = width > HEADER_MIN_WIDTH && height >= 100.dp
        val showCompactHeader = !showFullHeader && height >= 84.dp
        val (cols, rows, tileSize) = computeGridLayout(width, height, state.tracks.size)
        val visibleTracks = state.tracks.take(cols * rows)

        Column(modifier = GlanceModifier.fillMaxSize()) {
            if (showFullHeader || showCompactHeader) {
                HeaderRow(state = state, compact = !showFullHeader)
                Spacer(GlanceModifier.height(if (showFullHeader) 10.dp else 6.dp))
            } else {
                // Ultra-short bar: keep logo mark unobtrusive on the right
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_heart_white),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                        modifier = GlanceModifier.size(14.dp),
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = LocalContext.current.getString(R.string.widget_liked_tracks_name),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
            }

            Column(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val chunked = visibleTracks.chunked(cols)
                chunked.forEachIndexed { rowIndex, rowItems ->
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.Start,
                    ) {
                        rowItems.forEachIndexed { colIndex, item ->
                            TrackTile(
                                item = item,
                                tileSize = tileSize,
                                showPlayPill = rowIndex == 0 && colIndex == 0 && tileSize >= 64.dp,
                            )
                            if (colIndex < rowItems.lastIndex) {
                                Spacer(GlanceModifier.width(6.dp))
                            }
                        }
                    }
                    if (rowIndex < chunked.lastIndex) {
                        Spacer(GlanceModifier.height(6.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun PortraitLikesContent(
        state: LikesWidgetUiState,
        width: Dp,
        height: Dp,
    ) {
        val hero = state.tracks.first()
        val showHeader = width >= 130.dp
        val showTrackText = height >= 170.dp
        val showMiniRow = height >= 225.dp && state.tracks.size > 1
        val heroSize = (width - 28.dp).coerceIn(56.dp, if (showMiniRow) 120.dp else 156.dp)

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showHeader) {
                HeaderRow(state = state, compact = width <= HEADER_MIN_WIDTH)
                Spacer(GlanceModifier.height(8.dp))
            }

            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentAlignment = Alignment.Center,
            ) {
                TrackTile(
                    item = hero,
                    tileSize = heroSize,
                    isHero = true,
                    showPlayPill = heroSize >= 64.dp,
                )
            }

            if (showTrackText) {
                Spacer(GlanceModifier.height(8.dp))
                Text(
                    text = hero.title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = hero.artist,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                )
            }

            if (showMiniRow) {
                Spacer(GlanceModifier.height(8.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val extras = state.tracks.drop(1).take(3)
                    extras.forEachIndexed { idx, extra ->
                        TrackTile(item = extra, tileSize = 40.dp, showPlayPill = false)
                        if (idx < extras.lastIndex) Spacer(GlanceModifier.width(6.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun TrackTile(
        item: LikedTrackItem,
        tileSize: Dp,
        isHero: Boolean = false,
        showPlayPill: Boolean = false,
    ) {
        val bitmap = if (isHero) (item.heroBitmap ?: item.tileBitmap) else item.tileBitmap
        val tileCorner = (tileSize * 0.20f).coerceIn(10.dp, 22.dp)

        Box(
            modifier = GlanceModifier
                .size(tileSize)
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(tileCorner)
                .clickable(playLikedTrackAction(item.id)),
            contentAlignment = Alignment.BottomEnd,
        ) {
            if (bitmap != null) {
                Image(
                    provider = ImageProvider(bitmap),
                    contentDescription = "${item.title} - ${item.artist}",
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.fillMaxSize().cornerRadius(tileCorner),
                )
            } else {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.rounded_music_note_24),
                        contentDescription = item.title,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                        modifier = GlanceModifier.size((tileSize * 0.44f).coerceIn(18.dp, 40.dp)),
                    )
                }
            }

            if (showPlayPill) {
                Box(
                    modifier = GlanceModifier.padding(5.dp),
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(26.dp)
                            .background(GlanceTheme.colors.primary)
                            .cornerRadius(13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_play_arrow),
                            contentDescription = LocalContext.current.getString(R.string.desc_play),
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                            modifier = GlanceModifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun EmptyLikesContent(
        state: LikesWidgetUiState,
        width: Dp,
        height: Dp,
    ) {
        val context = LocalContext.current
        Column(modifier = GlanceModifier.fillMaxSize()) {
            if (width > HEADER_MIN_WIDTH && height >= 110.dp) {
                HeaderRow(state = state, compact = false)
            }
            Column(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (width <= HEADER_MIN_WIDTH || height < 110.dp) {
                    Box(
                        modifier = GlanceModifier.size(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.widget_expressive_cookie),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.secondaryContainer),
                            modifier = GlanceModifier.fillMaxSize(),
                        )
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_heart_white),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                            modifier = GlanceModifier.size(18.dp),
                        )
                    }
                    Spacer(GlanceModifier.height(6.dp))
                }
                Text(
                    text = context.getString(
                        if (state.isLoggedOut) R.string.widget_sign_in_prompt
                        else R.string.widget_liked_tracks_no_tracks_available,
                    ),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 2,
                )
            }
        }
    }
}
