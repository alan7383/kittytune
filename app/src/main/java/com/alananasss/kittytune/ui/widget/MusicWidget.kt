package com.alananasss.kittytune.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.ComponentName
import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import android.graphics.Bitmap
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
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
import androidx.glance.text.TextStyle
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.AudioEffectsState
import com.alananasss.kittytune.utils.PlayerArtworkCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WidgetSpeedOption(val label: String, val value: Float)

/**
 * Full player home-screen widget designed in Material 3 Expressive with adaptive sizing,
 * Cookie9Sided like badge, morphing Play/Pause pill, vinyl sleeve composition, and quick
 * audio FX / custom speed shortcuts.
 */
class MusicWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    companion object {
        val KEY_TITLE = stringPreferencesKey("title")
        val KEY_ARTIST = stringPreferencesKey("artist")
        val KEY_COVER_PATH = stringPreferencesKey("cover_path")
        val KEY_IS_PLAYING = booleanPreferencesKey("is_playing")
        val KEY_IS_LIKED = booleanPreferencesKey("is_liked")

        // Configuration keys
        val KEY_SHOW_BASS = booleanPreferencesKey("show_bass")
        val KEY_SHOW_8D = booleanPreferencesKey("show_8d")
        val KEY_SHOW_MUFFLED = booleanPreferencesKey("show_muffled")
        val KEY_SHOW_REVERB = booleanPreferencesKey("show_reverb")
        val KEY_SHOW_PITCH = booleanPreferencesKey("show_pitch")
        val KEY_CUSTOM_SPEEDS = stringPreferencesKey("custom_speeds_str")

        // State keys
        val KEY_CURRENT_SPEED = stringPreferencesKey("curr_speed")
        val KEY_BASS_ACTIVE = booleanPreferencesKey("bass_active")
        val KEY_8D_ACTIVE = booleanPreferencesKey("8d_active")
        val KEY_MUFFLED_ACTIVE = booleanPreferencesKey("muffled_active")
        val KEY_REVERB_ACTIVE = booleanPreferencesKey("reverb_active")
        val KEY_PITCH_ACTIVE = booleanPreferencesKey("pitch_active")

        private const val DEFAULTS_PREF = "music_widget_defaults"
        private const val DEF_BASS = "show_bass"
        private const val DEF_8D = "show_8d"
        private const val DEF_MUFFLED = "show_muffled"
        private const val DEF_REVERB = "show_reverb"
        private const val DEF_PITCH = "show_pitch"
        private const val DEF_SPEEDS = "custom_speeds_str"

        private val widgetUpdateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private var lastUpdateSignature: String? = null
        private var lastUpdateAt = 0L

        private var effectsCache: AudioEffectsState? = null
        private var effectsCacheReadAt = 0L
        private const val EFFECTS_CACHE_TTL_MS = 10_000L

        fun invalidateEffectsCache() {
            effectsCacheReadAt = 0L
            lastUpdateSignature = null
        }

        fun loadDefaults(context: Context): MusicWidgetDefaults {
            val sp = context.applicationContext.getSharedPreferences(DEFAULTS_PREF, Context.MODE_PRIVATE)
            return MusicWidgetDefaults(
                showBass = sp.getBoolean(DEF_BASS, false),
                show8D = sp.getBoolean(DEF_8D, false),
                showMuffled = sp.getBoolean(DEF_MUFFLED, false),
                showReverb = sp.getBoolean(DEF_REVERB, false),
                showPitch = sp.getBoolean(DEF_PITCH, false),
                customSpeedsRaw = sp.getString(DEF_SPEEDS, "").orEmpty(),
            )
        }

        fun saveDefaults(context: Context, defaults: MusicWidgetDefaults) {
            context.applicationContext.getSharedPreferences(DEFAULTS_PREF, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(DEF_BASS, defaults.showBass)
                .putBoolean(DEF_8D, defaults.show8D)
                .putBoolean(DEF_MUFFLED, defaults.showMuffled)
                .putBoolean(DEF_REVERB, defaults.showReverb)
                .putBoolean(DEF_PITCH, defaults.showPitch)
                .putString(DEF_SPEEDS, defaults.customSpeedsRaw)
                .apply()
        }

        private suspend fun getEffectsCached(context: Context): AudioEffectsState {
            val cached = effectsCache
            if (cached != null && System.currentTimeMillis() - effectsCacheReadAt < EFFECTS_CACHE_TTL_MS) {
                return cached
            }
            val fresh = withContext(Dispatchers.IO) { PlayerPreferences(context).getLastEffects() }
            effectsCache = fresh
            effectsCacheReadAt = System.currentTimeMillis()
            return fresh
        }

        private var artworkJob: Job? = null
        private var artworkKey: Pair<Long, String>? = null

        // The player notification uses separate artwork. Only home-screen widgets
        // consume the JPEG, so check for a receiver before touching Coil or disk.
        internal fun ensureArtwork(context: Context, track: Track) {
            val app = context.applicationContext
            widgetUpdateScope.launch {
                val url = track.fullResArtwork
                val key = track.id to url
                if (artworkKey == key && artworkJob?.isActive == true) return@launch
                artworkJob?.cancel()
                artworkKey = key
                if (url.isBlank() || url.contains("picsum.photos")) return@launch
                artworkJob = widgetUpdateScope.launch load@{
                    val stored = try {
                        withContext(Dispatchers.IO) {
                            val manager = AppWidgetManager.getInstance(app)
                            if (manager.getAppWidgetIds(ComponentName(app, MusicWidgetReceiver::class.java)).isEmpty() &&
                                manager.getAppWidgetIds(ComponentName(app, MiniMusicWidgetReceiver::class.java)).isEmpty()
                            ) return@withContext false
                            if (PlayerArtworkCache.pathOrNull(app, track.id) != null) return@withContext false
                            val request = ImageRequest.Builder(app).data(url).size(800, 800)
                                .precision(Precision.INEXACT).allowHardware(false).build()
                            val drawable = (app.imageLoader.execute(request) as? SuccessResult)?.drawable
                            val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: return@withContext false
                            PlayerArtworkCache.store(app, track.id, bitmap)
                            PlayerArtworkCache.pathOrNull(app, track.id) != null
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("MusicWidget", "Could not cache player cover", e)
                        return@load
                    }
                    if (stored && MusicManager.currentTrack?.id == track.id) {
                        lastUpdateSignature = null
                        update(app)
                    }
                }
            }
        }

        fun update(context: Context, force: Boolean = false) {
            widgetUpdateScope.launch {
                val track = MusicManager.currentTrack
                val isPlaying = try {
                    MusicManager.player.isPlaying || (MusicManager.isLoadingTrack && MusicManager.playWhenReadyRequested)
                } catch (_: Exception) {
                    false
                }
                val isLiked = if (track != null) LikeRepository.isTrackLiked(track.id) else false

                // Keep the home-screen kitty reactive on playback changes without altering PetWidget itself.
                PetWidget.onPlaybackChanged(context)

                val manager = GlanceAppWidgetManager(context)
                val mainIds = manager.getGlanceIds(MusicWidget::class.java)
                val miniIds = manager.getGlanceIds(MiniMusicWidget::class.java)

                if (mainIds.isEmpty() && miniIds.isEmpty()) return@launch
                if (force && track != null) ensureArtwork(context, track)
                val signature = "${track?.id}|$isPlaying|$isLiked|${mainIds.size}|${miniIds.size}"
                if (!force && signature == lastUpdateSignature && System.currentTimeMillis() - lastUpdateAt < 10_000L) return@launch
                lastUpdateSignature = signature
                lastUpdateAt = System.currentTimeMillis()

                if (mainIds.isNotEmpty()) {
                    val effects = getEffectsCached(context)
                    val defaults = withContext(Dispatchers.IO) { loadDefaults(context) }

                    val mainWidget = MusicWidget()
                    mainIds.forEach { glanceId ->
                        updateAppWidgetState(context, glanceId) { prefs ->
                            updateCommonState(context, prefs, track, isPlaying, isLiked)
                            if (!prefs.contains(KEY_SHOW_BASS)) {
                                applyDefaultsToPrefs(prefs, defaults)
                            }
                            prefs[KEY_CURRENT_SPEED] = effects.speed.toString()
                            prefs[KEY_BASS_ACTIVE] = effects.isBassBoostEnabled
                            prefs[KEY_8D_ACTIVE] = effects.is8DEnabled
                            prefs[KEY_MUFFLED_ACTIVE] = effects.isMuffledEnabled
                            prefs[KEY_REVERB_ACTIVE] = effects.isReverbEnabled
                            prefs[KEY_PITCH_ACTIVE] = effects.isPitchEnabled
                        }
                        mainWidget.update(context, glanceId)
                    }
                }

                val miniWidget = MiniMusicWidget()
                miniIds.forEach { glanceId ->
                    updateAppWidgetState(context, glanceId) { prefs ->
                        updateCommonState(context, prefs, track, isPlaying, isLiked)
                    }
                    miniWidget.update(context, glanceId)
                }
            }
        }

        fun applyDefaultsToPrefs(prefs: MutablePreferences, defaults: MusicWidgetDefaults) {
            prefs[KEY_SHOW_BASS] = defaults.showBass
            prefs[KEY_SHOW_8D] = defaults.show8D
            prefs[KEY_SHOW_MUFFLED] = defaults.showMuffled
            prefs[KEY_SHOW_REVERB] = defaults.showReverb
            prefs[KEY_SHOW_PITCH] = defaults.showPitch
            prefs[KEY_CUSTOM_SPEEDS] = defaults.customSpeedsRaw
        }

        private fun getCachedArtworkPath(context: Context, trackId: Long): String? =
            PlayerArtworkCache.pathOrNull(context, trackId)

        private fun updateCommonState(
            context: Context,
            prefs: MutablePreferences,
            track: Track?,
            isPlaying: Boolean,
            isLiked: Boolean,
        ) {
            if (track != null) {
                prefs[KEY_TITLE] = track.title ?: context.getString(R.string.widget_unknown)
                prefs[KEY_ARTIST] = track.displayArtist.ifBlank {
                    track.user?.username ?: context.getString(R.string.widget_unknown)
                }
                prefs[KEY_COVER_PATH] = getCachedArtworkPath(context, track.id) ?: ""
            } else {
                prefs[KEY_TITLE] = context.getString(R.string.widget_default_title)
                prefs[KEY_ARTIST] = context.getString(R.string.widget_default_artist)
                prefs[KEY_COVER_PATH] = ""
            }
            prefs[KEY_IS_PLAYING] = isPlaying
            prefs[KEY_IS_LIKED] = isLiked
        }

        internal fun parseSpeedOptions(raw: String): List<WidgetSpeedOption> {
            if (raw.isBlank()) return emptyList()
            return raw.split("|").mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size == 2) {
                    val label = parts[0].trim()
                    val value = parts[1].toFloatOrNull()
                    if (label.isNotEmpty() && value != null) WidgetSpeedOption(label, value) else null
                } else null
            }
        }
    }

    data class MusicWidgetDefaults(
        val showBass: Boolean = false,
        val show8D: Boolean = false,
        val showMuffled: Boolean = false,
        val showReverb: Boolean = false,
        val showPitch: Boolean = false,
        val customSpeedsRaw: String = "",
    )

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
                WidgetContent()
            }
        }
    }

    @Composable
    fun WidgetContent() {
        val context = LocalContext.current
        val size: DpSize = LocalSize.current
        val width = size.width
        val height = size.height
        val prefs = currentState<Preferences>()
        val liveTrack = MusicManager.currentTrack
        val defaultTitle = context.getString(R.string.widget_default_title)
        val storedTitle = prefs[KEY_TITLE]
        val useLiveFallback = (storedTitle.isNullOrBlank() || storedTitle == defaultTitle) && liveTrack != null

        val title = if (useLiveFallback) {
            liveTrack.title ?: defaultTitle
        } else {
            storedTitle ?: defaultTitle
        }
        val artist = if (useLiveFallback) {
            liveTrack.displayArtist.ifBlank { liveTrack.user?.username ?: context.getString(R.string.widget_select_track) }
        } else {
            prefs[KEY_ARTIST] ?: context.getString(R.string.widget_select_track)
        }
        val coverPath = if (useLiveFallback) {
            PlayerArtworkCache.pathOrNull(context, liveTrack.id) ?: ""
        } else {
            prefs[KEY_COVER_PATH] ?: ""
        }
        val isPlaying = if (useLiveFallback) {
            try {
                MusicManager.player.isPlaying
            } catch (_: Exception) {
                false
            }
        } else {
            prefs[KEY_IS_PLAYING] ?: false
        }
        val isLiked = if (useLiveFallback) {
            LikeRepository.isTrackLiked(liveTrack.id)
        } else {
            prefs[KEY_IS_LIKED] ?: false
        }

        val defaults = loadDefaults(context)
        val showBass = prefs[KEY_SHOW_BASS] ?: defaults.showBass
        val show8D = prefs[KEY_SHOW_8D] ?: defaults.show8D
        val showMuffled = prefs[KEY_SHOW_MUFFLED] ?: defaults.showMuffled
        val showReverb = prefs[KEY_SHOW_REVERB] ?: defaults.showReverb
        val showPitch = prefs[KEY_SHOW_PITCH] ?: defaults.showPitch
        val customSpeedsRaw = prefs[KEY_CUSTOM_SPEEDS] ?: defaults.customSpeedsRaw

        val customSpeedsList = parseSpeedOptions(customSpeedsRaw)
        val currentSpeedVal = (prefs[KEY_CURRENT_SPEED] ?: "1.0").toFloatOrNull() ?: 1.0f
        val isBassActive = prefs[KEY_BASS_ACTIVE] ?: false
        val is8DActive = prefs[KEY_8D_ACTIVE] ?: false
        val isMuffledActive = prefs[KEY_MUFFLED_ACTIVE] ?: false
        val isReverbActive = prefs[KEY_REVERB_ACTIVE] ?: false
        val isPitchActive = prefs[KEY_PITCH_ACTIVE] ?: false

        val hasEffects = showBass || show8D || showMuffled || showReverb || showPitch || customSpeedsList.isNotEmpty()
        val containerCorner = if (Build.VERSION.SDK_INT >= 31) 28.dp else 24.dp

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(containerCorner)
                .clickable(actionRunCallback<OpenAppAction>())
                .padding(14.dp),
        ) {
            if (width < height || width < 250.dp) {
                PortraitPlayerContent(
                    title = title,
                    artist = artist,
                    coverPath = coverPath,
                    isPlaying = isPlaying,
                    isLiked = isLiked,
                    width = width,
                    height = height,
                    hasEffects = hasEffects,
                    showBass = showBass,
                    show8D = show8D,
                    showMuffled = showMuffled,
                    showReverb = showReverb,
                    showPitch = showPitch,
                    isBassActive = isBassActive,
                    is8DActive = is8DActive,
                    isMuffledActive = isMuffledActive,
                    isReverbActive = isReverbActive,
                    isPitchActive = isPitchActive,
                    customSpeedsList = customSpeedsList,
                    currentSpeedVal = currentSpeedVal,
                )
            } else {
                LandscapePlayerContent(
                    title = title,
                    artist = artist,
                    coverPath = coverPath,
                    isPlaying = isPlaying,
                    isLiked = isLiked,
                    width = width,
                    height = height,
                    hasEffects = hasEffects,
                    showBass = showBass,
                    show8D = show8D,
                    showMuffled = showMuffled,
                    showReverb = showReverb,
                    showPitch = showPitch,
                    isBassActive = isBassActive,
                    is8DActive = is8DActive,
                    isMuffledActive = isMuffledActive,
                    isReverbActive = isReverbActive,
                    isPitchActive = isPitchActive,
                    customSpeedsList = customSpeedsList,
                    currentSpeedVal = currentSpeedVal,
                )
            }
        }
    }

    @Composable
    private fun LandscapePlayerContent(
        title: String,
        artist: String,
        coverPath: String,
        isPlaying: Boolean,
        isLiked: Boolean,
        width: Dp,
        height: Dp,
        hasEffects: Boolean,
        showBass: Boolean,
        show8D: Boolean,
        showMuffled: Boolean,
        showReverb: Boolean,
        showPitch: Boolean,
        isBassActive: Boolean,
        is8DActive: Boolean,
        isMuffledActive: Boolean,
        isReverbActive: Boolean,
        isPitchActive: Boolean,
        customSpeedsList: List<WidgetSpeedOption>,
        currentSpeedVal: Float,
    ) {
        val showVinyl = width >= 340.dp && height >= 132.dp && coverPath.isNotEmpty()
        val maxArtByWidth = if (showVinyl) (width * 0.25f) else (width * 0.34f)
        val artSize = minOf(height - 32.dp, maxArtByWidth).coerceIn(72.dp, 98.dp)
        val vinylWidth = artSize * 1.44f

        val roundedBitmap: Bitmap? = if (!showVinyl) {
            WidgetArtworkLoader.loadLocalCoverRounded(coverPath, outputSizePx = 220, cornerRadiusFraction = 0.22f)
        } else null
        val vinylBitmap: Bitmap? = if (showVinyl) {
            val labelTint = if (isPlaying) 0xFFFF5500.toInt() else 0xFF6B6574.toInt()
            WidgetArtworkLoader.loadLocalVinylSleeve(coverPath, sleeveSizePx = 220, labelColorArgb = labelTint)
        } else null

        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                horizontalAlignment = Alignment.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (vinylBitmap != null) {
                    Image(
                        provider = ImageProvider(vinylBitmap),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(width = vinylWidth, height = artSize),
                    )
                } else {
                    PlayerArtworkTile(
                        bitmap = roundedBitmap,
                        size = artSize,
                        contentDescription = title,
                    )
                }
                if (height >= 156.dp) {
                    Spacer(GlanceModifier.height(6.dp))
                    Image(
                        provider = ImageProvider(R.drawable.ic_kittytune_logo_tight),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                        modifier = GlanceModifier.size(width = 20.dp, height = 14.dp),
                    )
                }
            }

            Spacer(GlanceModifier.width(12.dp))

            Column(
                modifier = GlanceModifier.fillMaxHeight().defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                            ),
                            maxLines = 1,
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    ExpressiveLikeBadge(isLiked = isLiked, size = 34.dp)
                }

                Spacer(GlanceModifier.defaultWeight())

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveTransportCluster(
                        isPlaying = isPlaying,
                        compact = height < 120.dp || width < 380.dp,
                    )
                }

                if (hasEffects && height >= 132.dp) {
                    Spacer(GlanceModifier.height(8.dp))
                    EffectsStrip(
                        showBass = showBass,
                        show8D = show8D,
                        showMuffled = showMuffled,
                        showReverb = showReverb,
                        showPitch = showPitch,
                        isBassActive = isBassActive,
                        is8DActive = is8DActive,
                        isMuffledActive = isMuffledActive,
                        isReverbActive = isReverbActive,
                        isPitchActive = isPitchActive,
                        customSpeedsList = customSpeedsList,
                        currentSpeedVal = currentSpeedVal,
                        maxItems = if (width >= 350.dp) 5 else 3,
                    )
                }
            }
        }
    }

    @Composable
    private fun PortraitPlayerContent(
        title: String,
        artist: String,
        coverPath: String,
        isPlaying: Boolean,
        isLiked: Boolean,
        width: Dp,
        height: Dp,
        hasEffects: Boolean,
        showBass: Boolean,
        show8D: Boolean,
        showMuffled: Boolean,
        showReverb: Boolean,
        showPitch: Boolean,
        isBassActive: Boolean,
        is8DActive: Boolean,
        isMuffledActive: Boolean,
        isReverbActive: Boolean,
        isPitchActive: Boolean,
        customSpeedsList: List<WidgetSpeedOption>,
        currentSpeedVal: Float,
    ) {
        val showVinyl = height >= 176.dp && width >= 180.dp && coverPath.isNotEmpty()
        val artHeight = (minOf(width * 0.50f, height * 0.42f)).coerceIn(54.dp, 108.dp)
        val roundedBitmap = if (!showVinyl) {
            WidgetArtworkLoader.loadLocalCoverRounded(coverPath, outputSizePx = 200, cornerRadiusFraction = 0.22f)
        } else null
        val vinylBitmap = if (showVinyl) {
            val labelTint = if (isPlaying) 0xFFFF5500.toInt() else 0xFF6B6574.toInt()
            WidgetArtworkLoader.loadLocalVinylSleeve(coverPath, sleeveSizePx = 200, labelColorArgb = labelTint)
        } else null

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_kittytune_logo_tight),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(width = 18.dp, height = 12.dp),
                )
                Spacer(GlanceModifier.defaultWeight())
                ExpressiveLikeBadge(isLiked = isLiked, size = 30.dp)
            }

            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                contentAlignment = Alignment.Center,
            ) {
                if (vinylBitmap != null) {
                    Image(
                        provider = ImageProvider(vinylBitmap),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(width = artHeight * 1.44f, height = artHeight),
                    )
                } else {
                    PlayerArtworkTile(
                        bitmap = roundedBitmap,
                        size = artHeight,
                        contentDescription = title,
                    )
                }
            }

            Text(
                text = title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = artist,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(8.dp))
            ExpressiveTransportCluster(
                isPlaying = isPlaying,
                compact = width < 190.dp || height < 180.dp,
            )
            if (hasEffects && height >= 230.dp) {
                Spacer(GlanceModifier.height(6.dp))
                EffectsStrip(
                    showBass = showBass,
                    show8D = show8D,
                    showMuffled = showMuffled,
                    showReverb = showReverb,
                    showPitch = showPitch,
                    isBassActive = isBassActive,
                    is8DActive = is8DActive,
                    isMuffledActive = isMuffledActive,
                    isReverbActive = isReverbActive,
                    isPitchActive = isPitchActive,
                    customSpeedsList = customSpeedsList,
                    currentSpeedVal = currentSpeedVal,
                    maxItems = 3,
                )
            }
        }
    }

    @Composable
    private fun PlayerArtworkTile(
        bitmap: Bitmap?,
        size: Dp,
        contentDescription: String,
    ) {
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(size).cornerRadius(20.dp),
            )
        } else {
            Box(
                modifier = GlanceModifier
                    .size(size)
                    .background(GlanceTheme.colors.secondaryContainer)
                    .cornerRadius(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier.size(size * 0.56f),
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
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                        modifier = GlanceModifier.size(size * 0.28f),
                    )
                }
            }
        }
    }

    @Composable
    private fun ExpressiveLikeBadge(isLiked: Boolean, size: Dp) {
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
                        modifier = GlanceModifier.size(size * 0.50f),
                    )
                }
            }
        }
    }

    @Composable
    private fun ExpressiveTransportCluster(
        isPlaying: Boolean,
        compact: Boolean,
    ) {
        val context = LocalContext.current
        val skipSize = if (compact) 34.dp else 40.dp
        val playW = if (compact) 48.dp else 56.dp
        val playH = if (compact) 38.dp else 44.dp
        // Material 3 Expressive morph: round pill when paused -> soft squircle when playing
        val playCorner = if (isPlaying) 14.dp else (playH / 2f)
        val playBg = if (isPlaying) GlanceTheme.colors.primary else GlanceTheme.colors.primaryContainer
        val playTint = if (isPlaying) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onPrimaryContainer

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = GlanceModifier
                    .size(skipSize)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(12.dp)
                    .clickable(actionRunCallback<SkipPrevAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_skip_previous),
                    contentDescription = context.getString(R.string.desc_previous),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(if (compact) 18.dp else 22.dp),
                )
            }

            Spacer(GlanceModifier.width(if (compact) 6.dp else 8.dp))

            Box(
                modifier = GlanceModifier
                    .size(width = playW, height = playH)
                    .background(playBg)
                    .cornerRadius(playCorner)
                    .clickable(actionRunCallback<PlayPauseAction>()),
                contentAlignment = Alignment.Center,
            ) {
                val iconId = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                val descId = if (isPlaying) R.string.desc_pause else R.string.desc_play
                Image(
                    provider = ImageProvider(iconId),
                    contentDescription = context.getString(descId),
                    colorFilter = ColorFilter.tint(playTint),
                    modifier = GlanceModifier.size(if (compact) 22.dp else 26.dp),
                )
            }

            Spacer(GlanceModifier.width(if (compact) 6.dp else 8.dp))

            Box(
                modifier = GlanceModifier
                    .size(skipSize)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(12.dp)
                    .clickable(actionRunCallback<SkipNextAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_skip_next),
                    contentDescription = context.getString(R.string.desc_next),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(if (compact) 18.dp else 22.dp),
                )
            }
        }
    }

    @Composable
    private fun EffectsStrip(
        showBass: Boolean,
        show8D: Boolean,
        showMuffled: Boolean,
        showReverb: Boolean,
        showPitch: Boolean,
        isBassActive: Boolean,
        is8DActive: Boolean,
        isMuffledActive: Boolean,
        isReverbActive: Boolean,
        isPitchActive: Boolean,
        customSpeedsList: List<WidgetSpeedOption>,
        currentSpeedVal: Float,
        maxItems: Int,
    ) {
        val context = LocalContext.current
        val effectItems = buildList {
            if (showBass) add(Triple(context.getString(R.string.effect_bass_boost).take(4), isBassActive, "BASS"))
            if (show8D) add(Triple("8D", is8DActive, "8D"))
            if (showMuffled) add(Triple(context.getString(R.string.effect_muffled).take(4), isMuffledActive, "MUFFLED"))
            if (showReverb) add(Triple("Verb", isReverbActive, "REVERB"))
            if (showPitch) add(Triple("Pitch", isPitchActive, "PITCH"))
        }

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            var remaining = maxItems
            for ((label, active, key) in effectItems) {
                if (remaining <= 0) break
                ActionPillButton(
                    text = label,
                    isActive = active,
                    isSpeed = false,
                    params = actionParametersOf(ActionEffectKey to key),
                )
                Spacer(GlanceModifier.width(5.dp))
                remaining--
            }
            for (option in customSpeedsList) {
                if (remaining <= 0) break
                ActionPillButton(
                    text = option.label,
                    isActive = option.value == currentSpeedVal,
                    isSpeed = true,
                    params = actionParametersOf(ActionSpeedKey to option.value),
                )
                Spacer(GlanceModifier.width(5.dp))
                remaining--
            }
        }
    }

    @Composable
    private fun ActionPillButton(
        text: String,
        isActive: Boolean,
        isSpeed: Boolean,
        params: ActionParameters,
    ) {
        val bgColor = when {
            isActive && isSpeed -> GlanceTheme.colors.tertiary
            isActive -> GlanceTheme.colors.primary
            else -> GlanceTheme.colors.surfaceVariant
        }
        val contentColor = when {
            isActive && isSpeed -> GlanceTheme.colors.onTertiary
            isActive -> GlanceTheme.colors.onPrimary
            else -> GlanceTheme.colors.onSurfaceVariant
        }

        val clickAction = if (isSpeed) {
            actionRunCallback<SetSpecificSpeedAction>(params)
        } else {
            actionRunCallback<ToggleSpecificEffectAction>(params)
        }

        Box(
            modifier = GlanceModifier
                .background(bgColor)
                .cornerRadius(12.dp)
                .clickable(clickAction)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = TextStyle(
                    color = contentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}
