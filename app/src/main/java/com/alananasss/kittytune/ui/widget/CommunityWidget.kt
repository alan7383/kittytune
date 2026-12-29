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
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Home-screen Community discovery widget ("Communauté" / "Community") backed by SoundCloud's
 * Hot For You, Liked by Your Crew, and Trending by Genre sections, featuring interactive cycling
 * (`NextCommunityTrackAction`), Material 3 Expressive category pills, and a vinyl sleeve view.
 */
class CommunityWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    companion object {
        const val ACTION_PLAY_COMMUNITY_TRACK = "PLAY_COMMUNITY_TRACK"

        private val KEY_ACTION = ActionParameters.Key<String>(LikesWidget.ACTION_KEY)
        private val KEY_TRACK_ID = ActionParameters.Key<Long>(LikesWidget.EXTRA_TRACK_ID)

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val refreshLock = Mutex()
        private val stateRevision = MutableStateFlow(0L)

        fun bumpRevision() {
            stateRevision.value++
        }

        fun refresh(context: Context, force: Boolean = false) {
            val appContext = context.applicationContext
            scope.launch {
                refreshLock.withLock {
                    if (!hasWidgets(appContext)) return@withLock
                    CommunityWidgetRepo.refreshIfNeeded(appContext, force = force)
                    updateAllInstances(appContext)
                }
            }
        }

        suspend fun updateAllInstances(context: Context) {
            bumpRevision()
            val appContext = context.applicationContext
            val ids = GlanceAppWidgetManager(appContext).getGlanceIds(CommunityWidget::class.java)
            val widget = CommunityWidget()
            ids.forEach { id -> widget.update(appContext, id) }
        }

        private data class CommunitySnapshot(
            val state: CommunityWidgetRepo.State,
            val squareArtwork: Bitmap?,
            val vinylSleeve: Bitmap?,
        )

        private suspend fun loadSnapshot(context: Context, forceRefresh: Boolean = false): CommunitySnapshot {
            val state = CommunityWidgetRepo.refreshIfNeeded(context, force = forceRefresh)
            val rawArtwork: Bitmap? = if (state is CommunityWidgetRepo.State.Content) {
                WidgetArtworkLoader.loadTrackBitmap(
                    context = context,
                    trackId = state.track.trackId,
                    artworkUrl = state.track.artworkUrl,
                    maxSizePx = 280,
                )
            } else null

            val squareBitmap = rawArtwork?.let {
                WidgetArtworkLoader.roundCorners(it, outputSizePx = 220, cornerRadiusFraction = 0.18f)
            }
            val vinylBitmap = if (state is CommunityWidgetRepo.State.Content) {
                val labelTint = when (state.track.source) {
                    CommunityWidgetRepo.Source.HOT_FOR_YOU -> 0xFFFF6D3A.toInt()
                    CommunityWidgetRepo.Source.LIKED_BY_CREW -> 0xFF7C4DFF.toInt()
                    CommunityWidgetRepo.Source.TRENDING_BY_GENRE -> 0xFF00BFA5.toInt()
                }
                WidgetArtworkLoader.composeVinylSleeve(
                    artwork = rawArtwork,
                    sleeveSizePx = 220,
                    labelColorArgb = labelTint,
                )
            } else null

            return CommunitySnapshot(state, squareBitmap, vinylBitmap)
        }

        private fun hasWidgets(context: Context): Boolean = runCatching {
            val component = ComponentName(context, CommunityWidgetReceiver::class.java)
            AppWidgetManager.getInstance(context).getAppWidgetIds(component).isNotEmpty()
        }.getOrDefault(false)

        private fun openAppAction(): Action = actionRunCallback<OpenAppAction>()

        private fun playCommunityTrackAction(trackId: Long): Action = actionStartActivity(
            MainActivity::class.java,
            actionParametersOf(
                KEY_ACTION to ACTION_PLAY_COMMUNITY_TRACK,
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
        val views = RemoteViews(context.packageName, R.layout.widget_community_error)
        views.setTextViewText(R.id.error_text_view, throwable.message ?: context.getString(R.string.widget_community_error))
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context, forceRefresh = false)

        provideContent {
            val revision by stateRevision.collectAsState()
            val snapshot by produceState(initialValue = initial, revision) {
                if (revision > 0L) {
                    value = loadSnapshot(context, forceRefresh = false)
                }
            }
            GlanceTheme {
                CommunityWidgetContent(
                    state = snapshot.state,
                    squareArtwork = snapshot.squareArtwork,
                    vinylSleeve = snapshot.vinylSleeve,
                )
            }
        }
    }

    @Composable
    private fun CommunityWidgetContent(
        state: CommunityWidgetRepo.State,
        squareArtwork: Bitmap?,
        vinylSleeve: Bitmap?,
    ) {
        val size: DpSize = LocalSize.current
        val width = size.width
        val height = size.height
        val containerCorner = if (Build.VERSION.SDK_INT >= 31) 28.dp else 24.dp

        when (state) {
            is CommunityWidgetRepo.State.NotLoggedIn,
            is CommunityWidgetRepo.State.Empty -> {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.surface)
                        .cornerRadius(containerCorner)
                        .clickable(openAppAction())
                        .padding(14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyCommunityContent(
                        isNotLoggedIn = state is CommunityWidgetRepo.State.NotLoggedIn,
                        compact = height < 100.dp,
                    )
                }
            }
            is CommunityWidgetRepo.State.Content -> {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.surface)
                        .cornerRadius(containerCorner)
                        .clickable(playCommunityTrackAction(state.track.trackId))
                        .padding(if (height < 96.dp) 10.dp else 14.dp),
                ) {
                    when {
                        width > height && height < 96.dp -> CompactBarContent(state, squareArtwork, width, height)
                        width > height -> LandscapeContent(state, squareArtwork, vinylSleeve, width, height)
                        else -> PortraitContent(state, vinylSleeve, width, height)
                    }
                }
            }
        }
    }

    @Composable
    private fun SourcePill(
        track: CommunityWidgetRepo.CommunityWidgetTrack,
        compact: Boolean = false,
    ) {
        val bg = when (track.source) {
            CommunityWidgetRepo.Source.HOT_FOR_YOU -> GlanceTheme.colors.tertiaryContainer
            CommunityWidgetRepo.Source.LIKED_BY_CREW -> GlanceTheme.colors.primaryContainer
            CommunityWidgetRepo.Source.TRENDING_BY_GENRE -> GlanceTheme.colors.secondaryContainer
        }
        val fg = when (track.source) {
            CommunityWidgetRepo.Source.HOT_FOR_YOU -> GlanceTheme.colors.onTertiaryContainer
            CommunityWidgetRepo.Source.LIKED_BY_CREW -> GlanceTheme.colors.onPrimaryContainer
            CommunityWidgetRepo.Source.TRENDING_BY_GENRE -> GlanceTheme.colors.onSecondaryContainer
        }
        val iconRes = when (track.source) {
            CommunityWidgetRepo.Source.HOT_FOR_YOU -> R.drawable.ic_widget_sparkle_filled
            CommunityWidgetRepo.Source.LIKED_BY_CREW -> R.drawable.ic_widget_people
            CommunityWidgetRepo.Source.TRENDING_BY_GENRE -> R.drawable.ic_widget_trending
        }

        Box(
            modifier = GlanceModifier
                .background(bg)
                .cornerRadius(100.dp)
                .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 3.dp else 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(fg),
                    modifier = GlanceModifier.size(if (compact) 11.dp else 13.dp),
                )
                Spacer(GlanceModifier.width(4.dp))
                Text(
                    text = track.sectionSubtitle,
                    style = TextStyle(
                        color = fg,
                        fontSize = if (compact) 10.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun NextButton(size: Dp = 36.dp) {
        val context = LocalContext.current
        Box(
            modifier = GlanceModifier
                .size(size)
                .background(GlanceTheme.colors.secondaryContainer)
                .cornerRadius(size / 2.4f)
                .clickable(actionRunCallback<NextCommunityTrackAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_arrow_forward),
                contentDescription = context.getString(R.string.widget_community_next_track),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                modifier = GlanceModifier.size(size * 0.52f),
            )
        }
    }

    @Composable
    private fun CompactBarContent(
        state: CommunityWidgetRepo.State.Content,
        squareArtwork: Bitmap?,
        width: Dp,
        height: Dp,
    ) {
        val artSize = (height - 20.dp).coerceIn(40.dp, 64.dp)
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkBox(bitmap = squareArtwork, size = artSize, title = state.track.title, showPlayPill = false)
            Spacer(GlanceModifier.width(10.dp))
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (width >= 240.dp) {
                    SourcePill(track = state.track, compact = true)
                    Spacer(GlanceModifier.height(3.dp))
                }
                Text(
                    text = state.track.title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = state.track.artistName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            NextButton(size = 34.dp)
        }
    }

    @Composable
    private fun LandscapeContent(
        state: CommunityWidgetRepo.State.Content,
        squareArtwork: Bitmap?,
        vinylSleeve: Bitmap?,
        width: Dp,
        height: Dp,
    ) {
        val context = LocalContext.current
        if (height >= 160.dp) {
            val sleeveHeight = (height - 76.dp).coerceIn(72.dp, 106.dp)
            val sleeveWidth = sleeveHeight * 1.44f
            val showContextLine = state.track.contextText.isNotBlank() &&
                !state.track.contextText.equals(state.track.sectionSubtitle, ignoreCase = true)

            Column(
                modifier = GlanceModifier.fillMaxSize(),
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = GlanceModifier.size(28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.widget_expressive_cookie),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                            modifier = GlanceModifier.fillMaxSize(),
                        )
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_heart_white),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                            modifier = GlanceModifier.size(13.dp),
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        text = context.getString(R.string.widget_community_header),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    SourcePill(track = state.track, compact = width < 280.dp)
                    if (state.totalTracks > 1) {
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "${state.currentIndex}/${state.totalTracks}",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(GlanceModifier.defaultWeight())

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (vinylSleeve != null) {
                        Image(
                            provider = ImageProvider(vinylSleeve),
                            contentDescription = state.track.title,
                            contentScale = ContentScale.Fit,
                            modifier = GlanceModifier.size(width = sleeveWidth, height = sleeveHeight),
                        )
                    } else {
                        ArtworkBox(
                            bitmap = squareArtwork,
                            size = sleeveHeight,
                            title = state.track.title,
                            showPlayPill = true,
                        )
                    }
                    Spacer(GlanceModifier.width(12.dp))
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.track.title,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        Text(
                            text = state.track.artistName,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 13.sp,
                            ),
                            maxLines = 1,
                        )
                        if (showContextLine) {
                            Spacer(GlanceModifier.height(4.dp))
                            Text(
                                text = state.track.contextText,
                                style = TextStyle(
                                    color = GlanceTheme.colors.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NextButton(size = 40.dp)
                        Spacer(GlanceModifier.height(6.dp))
                        Image(
                            provider = ImageProvider(R.drawable.ic_kittytune_logo_tight),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                            modifier = GlanceModifier.size(width = 18.dp, height = 12.dp),
                        )
                    }
                }

                Spacer(GlanceModifier.defaultWeight())
            }
            return
        }

        val artSize = (height - 28.dp).coerceIn(52.dp, 92.dp)
        val showContextLine = height >= 122.dp && state.track.contextText.isNotBlank() &&
            !state.track.contextText.equals(state.track.sectionSubtitle, ignoreCase = true)

        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkBox(
                bitmap = squareArtwork,
                size = artSize,
                title = state.track.title,
                showPlayPill = artSize >= 64.dp,
            )
            Spacer(GlanceModifier.width(12.dp))
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SourcePill(track = state.track, compact = width < 260.dp)
                    if (width >= 270.dp && state.totalTracks > 1) {
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "${state.currentIndex}/${state.totalTracks}",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    text = state.track.title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = state.track.artistName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 13.sp,
                    ),
                    maxLines = 1,
                )
                if (showContextLine) {
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        text = state.track.contextText,
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_kittytune_logo_tight),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(width = 20.dp, height = 14.dp),
                )
                Spacer(GlanceModifier.height(10.dp))
                NextButton(size = 38.dp)
            }
        }
    }

    @Composable
    private fun PortraitContent(
        state: CommunityWidgetRepo.State.Content,
        vinylSleeve: Bitmap?,
        width: Dp,
        height: Dp,
    ) {
        val sleeveHeight = (minOf(width * 0.56f, height * 0.44f)).coerceIn(56.dp, 108.dp)
        val sleeveWidth = sleeveHeight * 1.44f
        val showContext = height >= 176.dp && state.track.contextText.isNotBlank() &&
            !state.track.contextText.equals(state.track.sectionSubtitle, ignoreCase = true)

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                    SourcePill(track = state.track, compact = width < 185.dp)
                }
                Spacer(GlanceModifier.width(6.dp))
                NextButton(size = 30.dp)
            }

            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentAlignment = Alignment.Center,
            ) {
                if (vinylSleeve != null) {
                    Image(
                        provider = ImageProvider(vinylSleeve),
                        contentDescription = "${state.track.title} - ${state.track.artistName}",
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(width = sleeveWidth, height = sleeveHeight),
                    )
                }
            }

            Column(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = state.track.title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = state.track.artistName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                )
                if (showContext) {
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = state.track.contextText,
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun ArtworkBox(
        bitmap: Bitmap?,
        size: Dp,
        title: String,
        showPlayPill: Boolean,
    ) {
        val corner = (size * 0.20f).coerceIn(10.dp, 20.dp)
        Box(
            modifier = GlanceModifier
                .size(size)
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(corner),
            contentAlignment = Alignment.BottomEnd,
        ) {
            if (bitmap != null) {
                Image(
                    provider = ImageProvider(bitmap),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.fillMaxSize().cornerRadius(corner),
                )
            } else {
                Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(
                        provider = ImageProvider(R.drawable.rounded_music_note_24),
                        contentDescription = title,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                        modifier = GlanceModifier.size((size * 0.44f).coerceIn(18.dp, 36.dp)),
                    )
                }
            }

            if (showPlayPill) {
                Box(modifier = GlanceModifier.padding(5.dp)) {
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
    private fun EmptyCommunityContent(isNotLoggedIn: Boolean, compact: Boolean) {
        val context = LocalContext.current
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!compact) {
                Box(modifier = GlanceModifier.size(42.dp), contentAlignment = Alignment.Center) {
                    Image(
                        provider = ImageProvider(R.drawable.widget_expressive_cookie),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.tertiaryContainer),
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_sparkle_filled),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onTertiaryContainer),
                        modifier = GlanceModifier.size(18.dp),
                    )
                }
                Spacer(GlanceModifier.height(8.dp))
            }
            Text(
                text = context.getString(R.string.widget_community_header),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = context.getString(
                    if (isNotLoggedIn) R.string.widget_sign_in_prompt
                    else R.string.widget_community_empty,
                ),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 2,
            )
        }
    }
}

/**
 * Cycles to the next track in the Community widget right on the home screen without opening the app.
 */
class NextCommunityTrackAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val cached = CommunityWidgetRepo.loadCachedTracks(context)
        if (cached.isEmpty()) {
            CommunityWidgetRepo.refreshIfNeeded(context, force = true)
        } else {
            CommunityWidgetRepo.cycleNextTrack(context)
        }
        CommunityWidget.bumpRevision()
        CommunityWidget.updateAllInstances(context)
    }
}
