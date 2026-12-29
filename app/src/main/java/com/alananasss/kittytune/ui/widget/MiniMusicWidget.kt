package com.alananasss.kittytune.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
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
import androidx.glance.text.TextStyle
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.utils.PlayerArtworkCache

/**
 * Compact player home-screen widget designed in Material 3 Expressive:
 * sleek single-row pill layout for 4x1 bars and responsive two-row expressive layout when
 * resized taller on launcher grids, with morphing Play/Pause squircle and live track sync.
 */
class MiniMusicWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_player_error)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                MiniPillContent()
            }
        }
    }

    @Composable
    fun MiniPillContent() {
        val context = LocalContext.current
        val size: DpSize = LocalSize.current
        val width = size.width
        val height = size.height
        val prefs = currentState<Preferences>()

        val liveTrack = MusicManager.currentTrack
        val defaultTitle = context.getString(R.string.widget_default_title)
        val storedTitle = prefs[MusicWidget.KEY_TITLE]
        val useLiveFallback = (storedTitle.isNullOrBlank() || storedTitle == defaultTitle) && liveTrack != null

        val title = if (useLiveFallback) liveTrack.title ?: defaultTitle else storedTitle ?: defaultTitle
        val artist = if (useLiveFallback) {
            liveTrack.displayArtist.ifBlank { liveTrack.user?.username ?: context.getString(R.string.widget_default_artist) }
        } else {
            prefs[MusicWidget.KEY_ARTIST] ?: context.getString(R.string.widget_default_artist)
        }
        val coverPath = if (useLiveFallback) {
            PlayerArtworkCache.pathOrNull(context, liveTrack.id) ?: ""
        } else {
            prefs[MusicWidget.KEY_COVER_PATH] ?: ""
        }
        val isPlaying = if (useLiveFallback) {
            try {
                MusicManager.player.isPlaying
            } catch (_: Exception) {
                false
            }
        } else {
            prefs[MusicWidget.KEY_IS_PLAYING] ?: false
        }
        val isLiked = if (useLiveFallback) {
            LikeRepository.isTrackLiked(liveTrack.id)
        } else {
            prefs[MusicWidget.KEY_IS_LIKED] ?: false
        }

        val isTallMode = height >= 120.dp
        val containerCorner = if (Build.VERSION.SDK_INT >= 31) {
            if (isTallMode) 28.dp else minOf(32.dp, height / 2f)
        } else 24.dp

        val artSize = if (isTallMode) (height * 0.36f).coerceIn(58.dp, 76.dp) else (height - 18.dp).coerceIn(42.dp, 54.dp)
        val artRadiusFrac = if (isPlaying) 0.28f else 0.50f
        val bitmap = WidgetArtworkLoader.loadLocalCoverRounded(
            path = coverPath,
            outputSizePx = 160,
            cornerRadiusFraction = artRadiusFrac,
        )

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(containerCorner)
                .clickable(actionRunCallback<OpenAppAction>())
                .padding(horizontal = if (isTallMode) 14.dp else 10.dp, vertical = if (isTallMode) 12.dp else 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isTallMode) {
                TallCompactPlayerContent(
                    title = title,
                    artist = artist,
                    bitmap = bitmap,
                    artSize = artSize,
                    isPlaying = isPlaying,
                    isLiked = isLiked,
                )
            } else {
                val showPrev = width >= 290.dp
                val showNext = width >= 210.dp
                val showLike = width >= 355.dp

                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactArtwork(bitmap = bitmap, size = artSize, isPlaying = isPlaying)
                    Spacer(GlanceModifier.width(12.dp))
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = artist,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showLike) {
                            MiniLikeBadge(isLiked = isLiked, size = 32.dp)
                            Spacer(GlanceModifier.width(6.dp))
                        }
                        if (showPrev) {
                            MiniTransportButton(
                                iconRes = R.drawable.ic_skip_previous,
                                descRes = R.string.desc_previous,
                                size = 34.dp,
                                onClick = actionRunCallback<SkipPrevAction>(),
                            )
                            Spacer(GlanceModifier.width(5.dp))
                        }
                        MorphingPlayPauseButton(isPlaying = isPlaying, size = 44.dp)
                        if (showNext) {
                            Spacer(GlanceModifier.width(5.dp))
                            MiniTransportButton(
                                iconRes = R.drawable.ic_skip_next,
                                descRes = R.string.desc_next,
                                size = 34.dp,
                                onClick = actionRunCallback<SkipNextAction>(),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun TallCompactPlayerContent(
        title: String,
        artist: String,
        bitmap: Bitmap?,
        artSize: Dp,
        isPlaying: Boolean,
        isLiked: Boolean,
    ) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompactArtwork(bitmap = bitmap, size = artSize, isPlaying = isPlaying)
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = artist,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.width(8.dp))
                MiniLikeBadge(isLiked = isLiked, size = 34.dp)
            }

            Spacer(GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_kittytune_logo_tight),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(width = 20.dp, height = 14.dp),
                )
                Spacer(GlanceModifier.defaultWeight())
                MiniTransportButton(
                    iconRes = R.drawable.ic_skip_previous,
                    descRes = R.string.desc_previous,
                    size = 38.dp,
                    onClick = actionRunCallback<SkipPrevAction>(),
                )
                Spacer(GlanceModifier.width(8.dp))
                MorphingPlayPauseButton(isPlaying = isPlaying, size = 48.dp)
                Spacer(GlanceModifier.width(8.dp))
                MiniTransportButton(
                    iconRes = R.drawable.ic_skip_next,
                    descRes = R.string.desc_next,
                    size = 38.dp,
                    onClick = actionRunCallback<SkipNextAction>(),
                )
            }
        }
    }

    @Composable
    private fun CompactArtwork(bitmap: Bitmap?, size: Dp, isPlaying: Boolean) {
        val context = LocalContext.current
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = context.getString(R.string.desc_artwork),
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(size)
                    .cornerRadius(if (isPlaying) size * 0.28f else size / 2f),
            )
        } else {
            Box(
                modifier = GlanceModifier.size(size),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_expressive_cookie),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(R.drawable.ic_notification),
                    contentDescription = context.getString(R.string.desc_artwork),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                    modifier = GlanceModifier.size(size * 0.46f),
                )
            }
        }
    }

    @Composable
    private fun MorphingPlayPauseButton(isPlaying: Boolean, size: Dp) {
        val context = LocalContext.current
        val playBg = if (isPlaying) GlanceTheme.colors.primary else GlanceTheme.colors.primaryContainer
        val playTint = if (isPlaying) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onPrimaryContainer
        Box(
            modifier = GlanceModifier
                .size(size)
                .background(playBg)
                .cornerRadius(if (isPlaying) 14.dp else (size / 2f))
                .clickable(actionRunCallback<PlayPauseAction>()),
            contentAlignment = Alignment.Center,
        ) {
            val iconId = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
            val descId = if (isPlaying) R.string.desc_pause else R.string.desc_play
            Image(
                provider = ImageProvider(iconId),
                contentDescription = context.getString(descId),
                colorFilter = ColorFilter.tint(playTint),
                modifier = GlanceModifier.size(size * 0.54f),
            )
        }
    }

    @Composable
    private fun MiniTransportButton(
        iconRes: Int,
        descRes: Int,
        size: Dp,
        onClick: Action,
    ) {
        val context = LocalContext.current
        Box(
            modifier = GlanceModifier
                .size(size)
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .clickable(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = context.getString(descRes),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(size * 0.52f),
            )
        }
    }

    @Composable
    private fun MiniLikeBadge(isLiked: Boolean, size: Dp) {
        val context = LocalContext.current
        Box(
            modifier = GlanceModifier
                .size(size)
                .clickable(actionRunCallback<ToggleLikeAction>()),
            contentAlignment = Alignment.Center,
        ) {
            if (isLiked) {
                Image(
                    provider = ImageProvider(R.drawable.widget_expressive_cookie),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_heart_white),
                    contentDescription = context.getString(R.string.desc_like),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                    modifier = GlanceModifier.size(size * 0.46f),
                )
            } else {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.surfaceVariant)
                        .cornerRadius(size / 2f),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_heart_outline),
                        contentDescription = context.getString(R.string.desc_like),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                        modifier = GlanceModifier.size(size * 0.5f),
                    )
                }
            }
        }
    }
}
