package com.alananasss.kittytune.ui.profile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.discord.DiscordPresenceOption
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.TrackSwipeAction
import com.alananasss.kittytune.ui.player.PlayerViewModel

@Composable
internal fun rememberSettingsSearchCatalog(
    navController: NavController,
    playerViewModel: PlayerViewModel,
    isTablet: Boolean,
    preferenceVersion: Int,
    onPreferenceChange: () -> Unit
): List<SearchSettingEntry> {
    val context = LocalContext.current
    val englishContext = remember(context) { getEnglishContext(context) }
    val prefs = remember { PlayerPreferences(context) }

    val catAppearance = stringResource(R.string.settings_cat_appearance)
    val catHome = stringResource(R.string.settings_cat_home)
    val catPlayer = stringResource(R.string.settings_cat_player)
    val catSound = stringResource(R.string.settings_cat_sound)
    val catSources = stringResource(R.string.settings_cat_sources)
    val catContent = stringResource(R.string.settings_cat_content)
    val catStorage = stringResource(R.string.pref_storage_title)
    val catSync = stringResource(R.string.sync_title)
    val catNetwork = stringResource(R.string.settings_cat_network)
    val catMisc = stringResource(R.string.settings_cat_general)

    return remember(
        preferenceVersion,
        isTablet,
        playerViewModel.isHapticsEnabled,
        playerViewModel.equalizerState.isEnabled,
        playerViewModel.effectsState.isNormalizationEnabled,
        playerViewModel.effectsState.isMonoEnabled
    ) {
        var dynamicTheme = prefs.getDynamicTheme()
        var trackDynamicTheme = prefs.getTrackDynamicTheme()
        var pureBlack = prefs.getPureBlack()
        var animatedCovers = prefs.getAnimatedCoversEnabled()
        var animatedCoversFadeUi = prefs.getAnimatedCoversFadeUiEnabled()
        var musicVideo = prefs.getMusicVideoBackgroundEnabled()
        var musicVideoBlur = prefs.getMusicVideoBlurEnabled()
        var feedOfficialOnly = prefs.getFeedOfficialOnlyEnabled()
        var feedVideoSamples = prefs.getFeedVideoSamplesEnabled()
        var animatedArtistProfiles = prefs.getAnimatedArtistProfilesEnabled()
        var lyricsUnderCover = prefs.getLyricsUnderCoverEnabled()
        var showRemainingTime = prefs.getShowRemainingTime()
        var fullPlayerSource = prefs.getFullPlayerSourceIndicatorEnabled()
        var backgroundStyle = prefs.getPlayerStyle()
        var sourceBadgeStyle = prefs.getTrackSourceBadgeStyle()
        var verticalVolume = prefs.getVerticalVolumeSlider()
        var crossfade = prefs.getCrossfadeEnabled()
        var automix = prefs.getAutomixEnabled()
        var autoplay = prefs.getAutoplayEnabled()
        var autoplayAhead = prefs.getAutoplayAheadEnabled()
        var stopOnTaskClear = prefs.getStopOnTaskClear()
        var persistentQueue = prefs.getPersistentQueueEnabled()
        var savePosition = prefs.getSavePositionEnabled()
        var youtubeFallback = prefs.getYouTubeFallbackEnabled()
        var hideYoutubeVideos = prefs.getHideYoutubeVideos()
        var skipSilence = prefs.getSkipSilence()
        var usbBitPerfect = prefs.getUsbBitPerfect()
        var downloadDrm = prefs.getDownloadDrmStreamsEnabled()
        var discordRpc = prefs.getDiscordRpcEnabled()
        var discordListenAlong = prefs.getDiscordListenAlongEnabled()
        var discordAutoLive = prefs.getDiscordAutoLiveEnabled()
        var dataSaver = prefs.getDataSaverEnabled()
        var dataSaverLyricsRestrict = prefs.getDataSaverLyricsRestrictEnabled()
        var achievementPopups = prefs.getAchievementPopupsEnabled()
        var autoUpdate = prefs.getAutoUpdateEnabled()
        var betaUpdates = prefs.getBetaUpdatesEnabled()
        var rememberSearchFilter = prefs.getRememberSearchFilter()
        var verifiedFilterEnabled = prefs.getVerifiedFilterEnabled()
        var showPlaylistTotalDuration = prefs.getShowPlaylistTotalDuration()
        var trackRemovalMethod = prefs.getTrackRemovalMethod()
        var trackSwipeAction = prefs.getTrackSwipeAction()
        var customFontEnabled = prefs.getCustomFontEnabled()
        var showHomeListeningStats = prefs.getShowHomeListeningStats()
        var showHomeYourMix = prefs.getShowHomeYourMix()
        var showHomeMyWave = prefs.getShowHomeMyWave()
        var showHomeCharts = prefs.getShowHomeCharts()

        val staticItems = listOfNotNull(
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_covers,
                subtitleRes = R.string.settings_page_covers_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.Animation,
                route = "covers_settings",
                keywords = listOf("covers", "artwork", "animation", "pochettes")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_home,
                subtitleRes = R.string.settings_page_home_sub,
                categoryName = catHome,
                icon = Icons.Rounded.Home,
                route = "home_screen_settings",
                keywords = listOf("home", "feed", "accueil")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.nav_library,
                subtitleRes = R.string.settings_page_library_sub,
                categoryName = catHome,
                icon = Icons.Rounded.LibraryMusic,
                route = "library_settings",
                keywords = listOf("library", "playlist", "album", "bibliothèque")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_results,
                subtitleRes = R.string.settings_page_results_sub,
                categoryName = catContent,
                icon = Icons.Rounded.Search,
                route = "search_results_settings",
                keywords = listOf("search", "results", "shorts", "recherche")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_history,
                subtitleRes = R.string.settings_page_history_sub,
                categoryName = catContent,
                icon = Icons.Rounded.History,
                route = "history_settings",
                keywords = listOf("history", "privacy", "historique")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_keep_screen_on,
                subtitleRes = R.string.pref_keep_screen_on_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.LightMode,
                route = "player_design_settings",
                highlightKey = "pref_keep_screen_on",
                keywords = listOf("screen", "awake", "sleep", "écran")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_themes,
                subtitleRes = R.string.settings_page_themes_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.ColorLens,
                route = "color_palette",
                keywordsRes = R.string.keywords_themes,
                keywords = listOf("amoled", "oled", "palette", "accent", "tint", "material you", "expressive", "dracula", "nord", "catppuccin")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.wallpaper_title,
                subtitleRes = R.string.settings_page_wallpaper_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.Wallpaper,
                route = "wallpaper_settings",
                keywords = listOf("background", "image", "photo", "blur")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.my_themes_title,
                subtitleRes = R.string.my_themes_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.Style,
                route = "my_themes",
                keywords = listOf("kittytheme", "import", "export", "share", "preset")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_display,
                subtitleRes = R.string.settings_page_display_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.TextFields,
                route = "appearance_settings",
                keywords = listOf("appearance", "font")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_widgets_title,
                subtitleRes = R.string.settings_widgets_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.Widgets,
                route = "widget_settings",
                keywords = listOf("widget", "widgets", "home screen", "écran d'accueil", "likes", "community", "communauté", "pin", "épingler")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_player_design,
                subtitleRes = R.string.settings_page_player_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.PlayCircle,
                route = "player_design_settings",
                keywordsRes = R.string.keywords_player,
                keywords = listOf("wavy", "slim", "squiggly", "dj flow")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.share_card_code_title,
                subtitleRes = R.string.share_card_code_subtitle,
                categoryName = catPlayer,
                icon = Icons.Rounded.QrCode2,
                route = "player_design_settings",
                highlightKey = "share_card_code",
                keywords = listOf("share", "partage", "qr", "code", "card", "carte", "cover")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_bottom_menu_title,
                subtitleRes = R.string.pref_bottom_menu_subtitle,
                categoryName = catHome,
                icon = Icons.AutoMirrored.Rounded.ViewSidebar,
                route = "bottom_bar_settings",
                keywordsRes = R.string.keywords_navigation_bar,
                keywords = listOf("fab", "tabs")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_bottom_menu_fab,
                subtitleRes = R.string.pref_bottom_menu_subtitle,
                categoryName = catHome,
                icon = Icons.Rounded.Add,
                route = "fab_settings",
                keywordsRes = R.string.keywords_fab,
                keywords = listOf("fab")
            ),
            if (isTablet) createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_tablet_interface,
                subtitleRes = R.string.pref_tablet_interface_sub,
                categoryName = catHome,
                icon = Icons.Rounded.TabletMac,
                route = "tablet_interface_settings",
                keywords = listOf("tablet", "navigation", "rail", "left", "classic", "dock", "tablette")
            ) else null,
            if (isTablet) createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_tablet_side_player,
                subtitleRes = R.string.pref_tablet_side_player_sub,
                categoryName = catHome,
                icon = Icons.Rounded.TabletMac,
                route = "tablet_interface_settings",
                highlightKey = "pref_tablet_side_player",
                keywords = listOf("tablet", "right", "side panel", "now playing", "tablette")
            ) else null,
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_nav_hide_labels,
                subtitleRes = R.string.pref_nav_hide_labels_sub,
                categoryName = catHome,
                icon = Icons.Rounded.Label,
                route = "bottom_bar_settings",
                highlightKey = "pref_nav_hide_labels",
                keywords = listOf("labels", "icons", "navigation", "text", "classic", "modern", "dock", "hide")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_mini_player_style,
                subtitleRes = R.string.pref_mini_player_width,
                categoryName = catPlayer,
                icon = Icons.Rounded.MusicNote,
                route = "mini_player_settings",
                highlightKey = "pref_mini_player_style",
                keywords = listOf("mini", "player", "pill", "modern", "width", "narrow", "swipe", "background", "glow", "mesh")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_landscape_mini_lyrics,
                subtitleRes = R.string.pref_landscape_mini_lyrics_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Lyrics,
                route = "lyrics_settings",
                highlightKey = "pref_landscape_mini_lyrics",
                keywords = listOf("mini", "landscape", "lyrics", "left", "tablet", "position")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_show_codec_on_player,
                subtitleRes = R.string.pref_show_codec_on_player_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.GraphicEq,
                route = "player_design_settings",
                highlightKey = "pref_show_codec_on_player",
                keywords = listOf("codec", "bitrate", "opus", "flac", "aac", "player", "badge")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_album_release_date,
                subtitleRes = R.string.pref_album_release_date_sub,
                categoryName = catHome,
                icon = Icons.Rounded.Event,
                route = "library_settings",
                highlightKey = "pref_album_release_date",
                keywords = listOf("album", "release", "date", "year", "library")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_playlist_overflow_parts,
                subtitleRes = R.string.settings_experimental_title,
                categoryName = catMisc,
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                route = PLAYLIST_OVERFLOW_SETTINGS_ROUTE,
                highlightKey = PLAYLIST_OVERFLOW_HIGHLIGHT_KEY,
                keywords = listOf("playlist", "500", "limit", "full", "overflow", "experimental", "parts")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_settings_title,
                subtitleRes = R.string.translation_settings_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                keywords = listOf("translation", "translate", "traduction", "deepl", "google", "openrouter", "ai", "api key")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_smart,
                subtitleRes = R.string.translation_smart_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                highlightKey = "translation_smart",
                keywords = listOf("translation", "traduction", "automatic", "fallback", "order", "deepl", "google")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_provider,
                subtitleRes = null,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                highlightKey = "translation_provider",
                keywords = listOf("deepl", "google", "openai", "claude", "gemini", "mistral", "openrouter", "provider")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_test,
                subtitleRes = R.string.translation_test_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                highlightKey = "translation_test",
                keywords = listOf("translation", "test")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_language,
                subtitleRes = null,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                highlightKey = "translation_language",
                keywords = listOf("translation", "language", "langue")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_auto,
                subtitleRes = R.string.translation_auto_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                highlightKey = "translation_auto",
                keywords = listOf("translation", "automatic", "manual")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.translation_prefer_source,
                subtitleRes = R.string.translation_prefer_source_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Translate,
                route = "translation_settings",
                highlightKey = "translation_prefer_source",
                keywords = listOf("translation", "musixmatch", "source")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_lyrics_title,
                subtitleRes = R.string.settings_page_lyrics_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Lyrics,
                route = "lyrics_settings",
                keywordsRes = R.string.keywords_lyrics,
                keywords = listOf("karaoke", "synchro")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_app_icon_title,
                subtitleRes = R.string.pref_app_icon_subtitle,
                categoryName = catAppearance,
                icon = Icons.Rounded.Apps,
                route = "app_icon_settings",
                keywordsRes = R.string.keywords_app_icon
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_theme_dynamic,
                subtitleRes = R.string.pref_theme_dynamic_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.AutoAwesome,
                route = "color_palette",
                highlightKey = "theme_source_title",
                keywordsRes = R.string.keywords_dynamic_colors,
                keywords = listOf("monet", "material you"),
                hasSwitch = true,
                switchState = dynamicTheme,
                onSwitchChange = {
                    dynamicTheme = it
                    prefs.setDynamicTheme(it)
                    if (it) {
                        if (trackDynamicTheme) {
                            trackDynamicTheme = false
                            prefs.setTrackDynamicTheme(false)
                        }
                    } else if (prefs.getKeyColor() == 0) {
                        prefs.setKeyColor(0xFF1565C0.toInt())
                    }
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_theme_track_dynamic,
                subtitleRes = R.string.pref_theme_track_dynamic_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.Album,
                route = "color_palette",
                highlightKey = "theme_source_title",
                keywordsRes = R.string.keywords_track_dynamic,
                hasSwitch = true,
                switchState = trackDynamicTheme,
                onSwitchChange = {
                    trackDynamicTheme = it
                    prefs.setTrackDynamicTheme(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_theme_pure_black,
                subtitleRes = R.string.pref_theme_pure_black_sub,
                categoryName = catAppearance,
                icon = Icons.Rounded.Contrast,
                route = "color_palette",
                highlightKey = "theme_mode_title",
                keywordsRes = R.string.keywords_pure_black,
                keywords = listOf("amoled", "oled"),
                hasSwitch = true,
                switchState = pureBlack,
                onSwitchChange = {
                    pureBlack = it
                    prefs.setPureBlack(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_show_remaining_time,
                subtitleRes = R.string.pref_show_remaining_time_desc,
                categoryName = catPlayer,
                icon = Icons.Rounded.Timer,
                route = "player_design_settings",
                highlightKey = "pref_show_remaining_time",
                keywordsRes = R.string.keywords_remaining_time,
                hasSwitch = true,
                switchState = showRemainingTime,
                onSwitchChange = {
                    showRemainingTime = it
                    prefs.setShowRemainingTime(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_full_player_source_title,
                subtitleRes = R.string.pref_full_player_source_desc,
                categoryName = catPlayer,
                icon = Icons.Rounded.GraphicEq,
                route = "player_design_settings",
                highlightKey = "pref_full_player_source",
                keywords = listOf("source", "youtube", "soundcloud", "badge", "provider"),
                hasSwitch = true,
                switchState = fullPlayerSource,
                onSwitchChange = {
                    fullPlayerSource = it
                    prefs.setFullPlayerSourceIndicatorEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_player_style,
                subtitleRes = when (backgroundStyle) {
                    com.alananasss.kittytune.data.local.PlayerBackgroundStyle.THEME -> R.string.style_theme
                    com.alananasss.kittytune.data.local.PlayerBackgroundStyle.GRADIENT -> R.string.style_gradient
                    com.alananasss.kittytune.data.local.PlayerBackgroundStyle.BLUR -> R.string.style_blur
                    com.alananasss.kittytune.data.local.PlayerBackgroundStyle.APPLE_MUSIC -> R.string.style_apple_music
                    com.alananasss.kittytune.data.local.PlayerBackgroundStyle.LIVE_MESH -> R.string.style_live_mesh
                },
                categoryName = catPlayer,
                icon = Icons.Rounded.Style,
                route = "player_design_settings",
                highlightKey = "pref_player_style",
                keywords = listOf("background", "style", "theme", "gradient", "blur", "fond", "arrière-plan")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_track_source_badge_title,
                subtitleRes = R.string.pref_track_source_badge_desc,
                categoryName = catPlayer,
                icon = Icons.Rounded.Badge,
                route = "player_design_settings",
                highlightKey = "pref_track_source_badge",
                keywords = listOf("source", "badge", "provider", "icon", "logo", "plateforme")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_volume_slider_title,
                subtitleRes = R.string.volume_vertical,
                categoryName = catPlayer,
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                keywordsRes = R.string.keywords_volume_slider,
                hasSwitch = true,
                switchState = verticalVolume,
                onSwitchChange = {
                    verticalVolume = it
                    prefs.setVerticalVolumeSlider(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_animated_covers,
                subtitleRes = R.string.pref_animated_covers_desc,
                categoryName = catAppearance,
                icon = Icons.Rounded.PlayCircle,
                route = "covers_settings",
                highlightKey = "pref_animated_covers",
                keywordsRes = R.string.keywords_animated_covers,
                hasSwitch = true,
                switchState = animatedCovers,
                onSwitchChange = {
                    animatedCovers = it
                    prefs.setAnimatedCoversEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_gyroscope_covers,
                subtitleRes = R.string.pref_gyroscope_covers_desc,
                categoryName = catAppearance,
                icon = Icons.Rounded.Layers,
                route = "covers_settings",
                highlightKey = "pref_gyroscope_covers"
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_animated_covers_fade_ui,
                subtitleRes = R.string.pref_animated_covers_fade_ui_desc,
                categoryName = catAppearance,
                icon = Icons.Rounded.Opacity,
                route = "covers_settings",
                highlightKey = "pref_animated_covers_fade_ui",
                keywords = listOf("fade ui", "fondu"),
                hasSwitch = true,
                switchState = animatedCoversFadeUi,
                onSwitchChange = {
                    animatedCoversFadeUi = it
                    prefs.setAnimatedCoversFadeUiEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_music_video_background,
                subtitleRes = R.string.pref_music_video_background_desc,
                categoryName = catAppearance,
                icon = Icons.Rounded.Movie,
                route = "covers_settings",
                highlightKey = "pref_music_video_background",
                keywords = listOf("music video", "clip", "clip vidéo", "youtube", "background", "fond", "клип"),
                hasSwitch = true,
                switchState = musicVideo,
                onSwitchChange = {
                    musicVideo = it
                    prefs.setMusicVideoBackgroundEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_music_video_blur,
                subtitleRes = R.string.pref_music_video_blur_desc,
                categoryName = catAppearance,
                icon = Icons.Rounded.BlurOn,
                route = "covers_settings",
                highlightKey = if (musicVideo) "pref_music_video_blur" else "pref_music_video_background",
                keywords = listOf("blur", "flou", "clip"),
                hasSwitch = true,
                switchState = musicVideoBlur,
                onSwitchChange = {
                    musicVideoBlur = it
                    prefs.setMusicVideoBlurEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_animated_artist_profiles,
                subtitleRes = R.string.pref_animated_artist_profiles_desc,
                categoryName = catAppearance,
                icon = Icons.Rounded.AccountCircle,
                route = "covers_settings",
                highlightKey = "pref_animated_artist_profiles",
                keywordsRes = R.string.keywords_animated_artist_profiles,
                hasSwitch = true,
                switchState = animatedArtistProfiles,
                onSwitchChange = {
                    animatedArtistProfiles = it
                    prefs.setAnimatedArtistProfilesEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_lyrics_under_cover,
                subtitleRes = R.string.pref_lyrics_under_cover_sub,
                categoryName = catPlayer,
                icon = Icons.Rounded.Lyrics,
                route = "lyrics_settings",
                highlightKey = "pref_lyrics_under_cover",
                keywordsRes = R.string.keywords_lyrics,
                hasSwitch = true,
                switchState = lyricsUnderCover,
                onSwitchChange = {
                    lyricsUnderCover = it
                    prefs.setLyricsUnderCoverEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_font_custom_title,
                subtitleRes = R.string.pref_font_custom_subtitle,
                categoryName = catAppearance,
                icon = Icons.Rounded.TextFields,
                route = "appearance_settings",
                highlightKey = "pref_font_custom",
                keywordsRes = R.string.keywords_font,
                hasSwitch = true,
                switchState = customFontEnabled,
                onSwitchChange = {
                    customFontEnabled = it
                    prefs.setCustomFontEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_font_variations_title,
                subtitleRes = R.string.pref_font_variations_subtitle,
                categoryName = catAppearance,
                icon = Icons.Rounded.Tune,
                route = "appearance_settings",
                highlightKey = "pref_font_variations",
                keywordsRes = R.string.keywords_font,
                keywords = listOf("weight", "slant", "round")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_library_category_layout_title,
                subtitleRes = R.string.pref_library_category_layout_subtitle,
                categoryName = catHome,
                icon = Icons.Rounded.FilterList,
                route = "library_settings",
                highlightKey = "pref_library_category_layout",
                keywordsRes = R.string.keywords_library_layout
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_track_swipe_action_title,
                subtitleRes = R.string.pref_track_swipe_action_subtitle,
                categoryName = catHome,
                icon = Icons.Rounded.SwipeRight,
                route = "library_settings",
                highlightKey = "pref_track_swipe_action",
                keywords = listOf("swipe", "glisser", "play next", "lire ensuite", "queue", "next", "remove", "playlist", "track", "titre"),
                hasSwitch = true,
                switchState = trackSwipeAction == TrackSwipeAction.PLAY_NEXT,
                onSwitchChange = { enabled ->
                    val nextAction = if (enabled) TrackSwipeAction.PLAY_NEXT else TrackSwipeAction.REMOVE
                    trackSwipeAction = nextAction
                    prefs.setTrackSwipeAction(nextAction)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_track_removal_title,
                subtitleRes = R.string.pref_track_removal_subtitle,
                categoryName = catHome,
                icon = Icons.Rounded.DeleteSweep,
                route = "library_settings",
                highlightKey = "pref_track_removal",
                keywords = listOf("remove", "delete", "supprimer", "retirer", "swipe", "glisser", "playlist", "track", "titre", "menu", "toggle", "disable", "off", "lock", "désactiver", "verrouiller"),
                hasSwitch = true,
                switchState = trackRemovalMethod.isRemovalAllowed,
                onSwitchChange = {
                    prefs.setTrackRemovalEnabled(it)
                    trackRemovalMethod = prefs.getTrackRemovalMethod()
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_feed_official_only,
                subtitleRes = R.string.pref_feed_official_only_desc,
                categoryName = catHome,
                icon = Icons.Rounded.Verified,
                route = "home_screen_settings",
                highlightKey = "pref_feed_official_only",
                keywords = listOf("feed", "лента", "official", "официальные", "verified", "верифицированные", "pro", "isrc", "артисты", "артисты"),
                hasSwitch = true,
                switchState = feedOfficialOnly,
                onSwitchChange = {
                    feedOfficialOnly = it
                    prefs.setFeedOfficialOnlyEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_feed_video_samples,
                subtitleRes = R.string.pref_feed_video_samples_desc,
                categoryName = catHome,
                icon = Icons.Rounded.PlayArrow,
                route = "home_screen_settings",
                highlightKey = "pref_feed_video_samples",
                keywords = listOf("feed", "youtube", "video", "samples"),
                hasSwitch = true,
                switchState = feedVideoSamples,
                onSwitchChange = {
                    feedVideoSamples = it
                    prefs.setFeedVideoSamplesEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_achievement_popups,
                subtitleRes = R.string.pref_achievement_popups_sub,
                categoryName = catMisc,
                icon = Icons.Rounded.EmojiEvents,
                route = "misc_general_settings",
                highlightKey = "pref_achievement_popups",
                keywordsRes = R.string.keywords_achievements,
                hasSwitch = true,
                switchState = achievementPopups,
                onSwitchChange = {
                    achievementPopups = it
                    prefs.setAchievementPopupsEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.achievements_title,
                subtitleRes = R.string.achievements_subtitle,
                categoryName = catMisc,
                icon = Icons.Rounded.EmojiEvents,
                route = "achievements",
                keywordsRes = R.string.keywords_achievements
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.listening_stats_title,
                subtitleRes = R.string.listening_stats_subtitle,
                categoryName = catMisc,
                icon = Icons.Rounded.Insights,
                route = "listening_stats",
                keywordsRes = R.string.keywords_stats,
                keywords = listOf("wrapped", "recap")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.listening_stats_title,
                subtitleRes = R.string.pref_home_listening_stats_desc,
                categoryName = catHome,
                icon = Icons.Rounded.Analytics,
                route = "home_design_settings",
                highlightKey = "pref_home_listening_stats",
                keywordsRes = R.string.keywords_stats,
                hasSwitch = true,
                switchState = showHomeListeningStats,
                onSwitchChange = {
                    showHomeListeningStats = it
                    prefs.setShowHomeListeningStats(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.mix_title,
                subtitleRes = R.string.pref_home_your_mix_desc,
                categoryName = catHome,
                icon = Icons.Rounded.AutoMode,
                route = "home_design_settings",
                highlightKey = "pref_home_your_mix",
                keywordsRes = R.string.keywords_your_mix,
                keywords = listOf("vibe", "mix"),
                hasSwitch = true,
                switchState = showHomeYourMix,
                onSwitchChange = {
                    showHomeYourMix = it
                    prefs.setShowHomeYourMix(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.home_customizer_title,
                subtitleRes = R.string.home_customizer_settings_desc,
                categoryName = catHome,
                icon = Icons.Rounded.DashboardCustomize,
                route = "home_screen_settings",
                highlightKey = "pref_home_header",
                keywords = listOf(
                    "home", "header", "hero", "greeting", "banner", "bento", "shapes", "editorial", "avatar", "customize",
                    "layout", "order", "reorder", "hide", "sections", "shelves", "density",
                    "accueil", "en-tête", "bannière", "bonjour", "personnaliser", "formes", "style", "disposition", "ordre", "masquer",
                ),
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.wave_title,
                subtitleRes = R.string.pref_home_my_wave_desc,
                categoryName = catHome,
                icon = Icons.Rounded.Waves,
                route = "home_design_settings",
                highlightKey = "pref_home_my_wave",
                keywordsRes = R.string.keywords_my_wave,
                keywords = listOf("mywave", "wave", "radio"),
                hasSwitch = true,
                switchState = showHomeMyWave,
                onSwitchChange = {
                    showHomeMyWave = it
                    prefs.setShowHomeMyWave(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.chart_section_title,
                subtitleRes = R.string.pref_home_charts_desc,
                categoryName = catHome,
                icon = Icons.Rounded.TrendingUp,
                route = "home_design_settings",
                highlightKey = "pref_home_charts",
                keywordsRes = R.string.keywords_charts,
                keywords = listOf("charts", "ranking", "top"),
                hasSwitch = true,
                switchState = showHomeCharts,
                onSwitchChange = {
                    showHomeCharts = it
                    prefs.setShowHomeCharts(it)
                    onPreferenceChange()
                }
            ),

            // AUDIO
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_cat_sound,
                subtitleRes = R.string.pref_audio_subtitle,
                categoryName = catSound,
                icon = Icons.Rounded.GraphicEq,
                route = "audio_settings",
                keywordsRes = R.string.keywords_audio,
                keywords = listOf("bitrate", "gain")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.equalizer_title,
                subtitleRes = R.string.equalizer_subtitle,
                categoryName = catSound,
                icon = Icons.Rounded.Tune,
                route = "equalizer",
                highlightKey = "equalizer",
                keywordsRes = R.string.keywords_equalizer,
                keywords = listOf("eq", "bass", "treble")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_norm_title,
                subtitleRes = R.string.pref_norm_sub,
                categoryName = catSound,
                icon = Icons.Rounded.VolumeUp,
                route = "audio_quality_settings",
                highlightKey = "pref_norm",
                keywordsRes = R.string.keywords_volume_normalization,
                keywords = listOf("replaygain", "lufs")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_audio_mono,
                subtitleRes = R.string.pref_audio_mono_sub,
                categoryName = catSound,
                icon = Icons.Rounded.Headphones,
                route = "audio_quality_settings",
                highlightKey = "pref_audio_mono",
                keywordsRes = R.string.keywords_audio_mono
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_haptics_title,
                subtitleRes = R.string.pref_haptics_subtitle,
                categoryName = catSound,
                icon = Icons.Rounded.Vibration,
                route = "haptic_settings",
                keywordsRes = R.string.keywords_haptics
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_haptics_enable,
                subtitleRes = R.string.pref_haptics_enable_sub,
                categoryName = catSound,
                icon = Icons.Rounded.Vibration,
                route = "haptic_settings",
                highlightKey = "pref_haptics",
                keywordsRes = R.string.keywords_haptics,
                hasSwitch = true,
                switchState = playerViewModel.isHapticsEnabled,
                onSwitchChange = { playerViewModel.toggleHaptics(it) }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_crossfade_title,
                subtitleRes = R.string.pref_crossfade_sub,
                categoryName = catSound,
                icon = Icons.Rounded.LinearScale,
                route = "audio_transitions_settings",
                highlightKey = "pref_crossfade",
                keywordsRes = R.string.keywords_crossfade,
                hasSwitch = true,
                switchState = crossfade,
                onSwitchChange = {
                    crossfade = it
                    prefs.setCrossfadeEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_autoplay,
                subtitleRes = R.string.pref_autoplay_sub,
                categoryName = catSound,
                icon = Icons.Rounded.PlayArrow,
                route = "audio_playback_settings",
                highlightKey = "pref_autoplay",
                keywordsRes = R.string.keywords_autoplay,
                hasSwitch = true,
                switchState = autoplay,
                onSwitchChange = {
                    autoplay = it
                    prefs.setAutoplayEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_autoplay_ahead,
                subtitleRes = R.string.pref_autoplay_ahead_sub,
                categoryName = catSound,
                icon = Icons.Rounded.PlayArrow,
                route = "audio_playback_settings",
                highlightKey = "pref_autoplay_ahead",
                keywordsRes = R.string.keywords_autoplay,
                hasSwitch = true,
                switchState = autoplayAhead,
                onSwitchChange = {
                    autoplayAhead = it
                    prefs.setAutoplayAheadEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.automix,
                subtitleRes = R.string.automix_desc,
                categoryName = catSound,
                icon = Icons.Rounded.AutoMode,
                route = "audio_transitions_settings",
                highlightKey = "pref_automix",
                keywordsRes = R.string.keywords_automix,
                keywords = listOf("dj", "dj flow"),
                hasSwitch = true,
                switchState = automix,
                onSwitchChange = {
                    automix = it
                    prefs.setAutomixEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_stop_on_task_clear,
                subtitleRes = null,
                categoryName = catSound,
                icon = Icons.Rounded.Cancel,
                route = "audio_playback_settings",
                highlightKey = "pref_stop_on_task_clear",
                keywordsRes = R.string.keywords_stop_on_task_clear,
                hasSwitch = true,
                switchState = stopOnTaskClear,
                onSwitchChange = {
                    stopOnTaskClear = it
                    prefs.setStopOnTaskClear(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_persist_queue,
                subtitleRes = R.string.pref_persist_queue_sub,
                categoryName = catSound,
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                route = "audio_playback_settings",
                highlightKey = "pref_persist_queue",
                keywordsRes = R.string.keywords_persist_queue,
                hasSwitch = true,
                switchState = persistentQueue,
                onSwitchChange = {
                    persistentQueue = it
                    prefs.setPersistentQueueEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_queue_preserve_upcoming,
                subtitleRes = R.string.pref_queue_preserve_upcoming_sub,
                categoryName = catSound,
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                route = "audio_playback_settings",
                highlightKey = "pref_queue_preserve_upcoming",
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_keep_played_tracks_visible,
                subtitleRes = R.string.pref_keep_played_tracks_visible_sub,
                categoryName = catSound,
                icon = Icons.Rounded.History,
                route = "audio_playback_settings",
                highlightKey = "pref_keep_played_tracks_visible",
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_save_position,
                subtitleRes = R.string.pref_save_position_sub,
                categoryName = catSound,
                icon = Icons.Rounded.Restore,
                route = "audio_playback_settings",
                highlightKey = "pref_save_position",
                keywordsRes = R.string.keywords_save_position,
                hasSwitch = true,
                switchState = savePosition,
                onSwitchChange = {
                    savePosition = it
                    prefs.setSavePositionEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.sleep_timer_fade_title,
                subtitleRes = null,
                categoryName = catSound,
                icon = Icons.Rounded.Bedtime,
                route = "audio_sleep_settings",
                highlightKey = "sleep_timer_fade",
                keywordsRes = R.string.keywords_sleep_timer
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_download_drm,
                subtitleRes = R.string.pref_download_drm_sub,
                categoryName = catSound,
                icon = Icons.Rounded.EnhancedEncryption,
                route = "audio_quality_settings",
                highlightKey = "pref_download_drm",
                keywords = listOf("drm", "download", "télécharger", "telecharger", "widevine", "encrypted", "mp3", "youtube fallback"),
                hasSwitch = true,
                switchState = downloadDrm,
                onSwitchChange = {
                    downloadDrm = it
                    prefs.setDownloadDrmStreamsEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_precise_speed,
                subtitleRes = R.string.pref_precise_speed_sub,
                categoryName = catSound,
                icon = Icons.Rounded.Speed,
                route = "audio_playback_settings",
                highlightKey = "pref_precise_speed",
                keywords = listOf("speed", "vitesse", "playback speed", "tempo", "pitch"),
                hasSwitch = true,
                switchState = playerViewModel.isPreciseSpeedEnabled,
                onSwitchChange = { playerViewModel.togglePreciseSpeedEnabled(it) }
            ),

            // SOURCES
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_accounts_title,
                subtitleRes = R.string.pref_accounts_subtitle,
                categoryName = catSources,
                icon = Icons.Rounded.ImportExport,
                route = "accounts_settings",
                keywordsRes = R.string.keywords_accounts,
                keywords = listOf("spotify", "soundcloud", "vk", "tidal", "deezer", "qobuz")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_account_soundcloud_title,
                subtitleRes = null,
                categoryName = catSources,
                iconRes = R.drawable.ic_soundcloud,
                route = "accounts_settings",
                highlightKey = "pref_account_soundcloud",
                keywords = listOf("soundcloud", "sc", "login")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_account_vk_title,
                subtitleRes = null,
                categoryName = catSources,
                iconRes = R.drawable.ic_vk,
                route = "accounts_settings",
                highlightKey = "pref_account_vk",
                keywords = listOf("vk", "vkontakte", "vk music", "login")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_discord_title,
                subtitleRes = null,
                categoryName = catSources,
                iconRes = R.drawable.ic_discord,
                route = "accounts_settings",
                highlightKey = "pref_discord",
                keywords = listOf("discord", "rpc", "presence")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.qobuz_integration,
                subtitleRes = null,
                categoryName = catSources,
                iconRes = R.drawable.ic_logo_qobuz,
                route = "accounts_settings",
                highlightKey = "pref_qobuz",
                keywords = listOf("qobuz", "flac", "hi-res")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.tidal_integration,
                subtitleRes = null,
                categoryName = catSources,
                iconRes = R.drawable.ic_logo_tidal,
                route = "accounts_settings",
                highlightKey = "pref_tidal",
                keywords = listOf("tidal", "hifi", "lossless", "master")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.deezer_integration,
                subtitleRes = null,
                categoryName = catSources,
                iconRes = R.drawable.ic_logo_deezer,
                route = "accounts_settings",
                highlightKey = "pref_deezer",
                keywords = listOf("deezer", "mp3", "flac")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.provider_order,
                subtitleRes = R.string.pref_accounts_subtitle,
                categoryName = catSources,
                icon = Icons.Rounded.Tune,
                route = "accounts_settings",
                highlightKey = "pref_provider_order",
                keywordsRes = R.string.keywords_accounts
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_youtube_fallback,
                subtitleRes = R.string.pref_youtube_fallback_sub,
                categoryName = catSources,
                icon = Icons.Rounded.SmartDisplay,
                route = "accounts_settings",
                highlightKey = "pref_youtube_fallback",
                keywords = listOf("youtube", "youtube music", "fallback"),
                hasSwitch = true,
                switchState = youtubeFallback,
                onSwitchChange = {
                    youtubeFallback = it
                    prefs.setYouTubeFallbackEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_hide_video_songs,
                subtitleRes = R.string.pref_hide_video_songs_sub,
                categoryName = catContent,
                icon = Icons.Rounded.SmartDisplay,
                route = "search_results_settings",
                highlightKey = "pref_hide_video_songs",
                keywords = listOf("youtube", "videos", "songs"),
                hasSwitch = true,
                switchState = hideYoutubeVideos,
                onSwitchChange = {
                    hideYoutubeVideos = it
                    prefs.setHideVideoSongs(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_hide_youtube_shorts,
                subtitleRes = R.string.pref_hide_youtube_shorts_sub,
                categoryName = catContent,
                icon = Icons.Rounded.SmartDisplay,
                route = "search_results_settings",
                highlightKey = "pref_hide_youtube_shorts",
                keywords = listOf("youtube", "shorts"),
                hasSwitch = true,
                switchState = prefs.getHideYoutubeShorts(),
                onSwitchChange = {
                    prefs.setHideYoutubeShorts(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_skip_silence,
                subtitleRes = R.string.pref_skip_silence_sub,
                categoryName = catSound,
                icon = Icons.Rounded.GraphicEq,
                route = "audio_playback_settings",
                highlightKey = "pref_skip_silence",
                keywords = listOf("silence", "skip", "quiet"),
                hasSwitch = true,
                switchState = skipSilence,
                onSwitchChange = {
                    skipSilence = it
                    prefs.setSkipSilence(it)
                    com.alananasss.kittytune.data.MusicManager.applySkipSilenceSettings()
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.diag_hero_title,
                categoryName = catSound,
                icon = Icons.Rounded.GraphicEq,
                route = "audio_quality_settings",
                highlightKey = "diag_hero_title",
                keywords = listOf("audio path", "codec", "bitrate", "resampling")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_instant_skip_silence,
                subtitleRes = R.string.pref_instant_skip_silence_sub,
                categoryName = catSound,
                icon = Icons.Rounded.GraphicEq,
                route = "audio_playback_settings",
                highlightKey = if (skipSilence) "pref_instant_skip_silence" else "pref_skip_silence",
                keywords = listOf("silence", "instant")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_pause_on_audio_focus_loss,
                subtitleRes = R.string.pref_pause_on_audio_focus_loss_sub,
                categoryName = catSound,
                icon = Icons.Rounded.PauseCircle,
                route = "audio_playback_settings",
                highlightKey = "pref_pause_on_audio_focus_loss",
                keywords = listOf("audio focus", "audio mixing", "tiktok"),
                hasSwitch = true,
                switchState = prefs.getPauseOnAudioFocusLoss(),
                onSwitchChange = {
                    prefs.setPauseOnAudioFocusLoss(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_pause_listen_history,
                subtitleRes = R.string.pref_pause_listen_history_sub,
                categoryName = catContent,
                icon = Icons.Rounded.GraphicEq,
                route = "history_settings",
                highlightKey = "pref_pause_listen_history",
                keywords = listOf("listening history", "privacy")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_pause_search_history,
                subtitleRes = R.string.pref_pause_search_history_sub,
                categoryName = catContent,
                icon = Icons.Rounded.GraphicEq,
                route = "history_settings",
                highlightKey = "pref_pause_search_history",
                keywords = listOf("search history", "privacy")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_usb_bit_perfect,
                subtitleRes = R.string.pref_usb_bit_perfect_sub,
                categoryName = catSound,
                icon = Icons.Rounded.Usb,
                route = "audio_quality_settings",
                highlightKey = "pref_usb_bit_perfect",
                keywords = listOf("usb", "dac", "bit", "perfect", "audiophile"),
                hasSwitch = true,
                switchState = usbBitPerfect,
                onSwitchChange = {
                    usbBitPerfect = it
                    prefs.setUsbBitPerfect(it)
                    com.alananasss.kittytune.audio.usb.UsbAudioManager.onSettingsChanged()
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.discord_rpc_title,
                subtitleRes = R.string.discord_enable_rpc_desc,
                categoryName = catSources,
                icon = Icons.AutoMirrored.Rounded.Chat,
                route = "discord_settings",
                keywords = listOf("discord", "rpc", "presence"),
                hasSwitch = true,
                switchState = discordRpc,
                onSwitchChange = {
                    discordRpc = it
                    prefs.setDiscordRpcEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.discord_listen_along_title,
                subtitleRes = R.string.discord_listen_along_desc,
                categoryName = catSources,
                icon = Icons.Rounded.Headphones,
                route = "discord_settings",
                keywords = listOf("discord", "rpc", "presence", "listen along", "together", "live", "écouter ensemble", "lien", "link"),
                hasSwitch = true,
                switchState = discordListenAlong,
                onSwitchChange = {
                    discordListenAlong = it
                    prefs.setDiscordListenAlongEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.discord_auto_live_title,
                subtitleRes = R.string.discord_auto_live_desc,
                categoryName = catSources,
                icon = Icons.Rounded.Podcasts,
                route = "discord_settings",
                keywords = listOf("discord", "rpc", "presence", "listen along", "together", "live", "broadcast", "strangers", "direct"),
                hasSwitch = true,
                switchState = discordAutoLive,
                onSwitchChange = {
                    discordAutoLive = it
                    prefs.setDiscordAutoLiveEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.data_saver_title,
                subtitleRes = R.string.data_saver_sub,
                categoryName = catSound,
                icon = Icons.Rounded.DataSaverOn,
                route = "audio_quality_settings",
                highlightKey = "pref_data_saver",
                keywordsRes = R.string.keywords_data_saver,
                keywords = listOf("eco", "data", "saver", "traffic", "metered"),
                hasSwitch = true,
                switchState = dataSaver,
                onSwitchChange = {
                    dataSaver = it
                    prefs.setDataSaverEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.data_saver_lyrics_restrict_title,
                subtitleRes = R.string.data_saver_lyrics_restrict_sub,
                categoryName = catSound,
                icon = Icons.Rounded.Lyrics,
                route = "audio_quality_settings",
                highlightKey = "pref_data_saver_lyrics",
                keywordsRes = R.string.keywords_data_saver_lyrics,
                keywords = listOf("lyrics", "providers", "sources", "musixmatch", "lrclib", "data saver"),
                hasSwitch = true,
                switchState = dataSaverLyricsRestrict,
                onSwitchChange = {
                    dataSaverLyricsRestrict = it
                    prefs.setDataSaverLyricsRestrictEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_quality,
                subtitleRes = R.string.quality_high_sub,
                categoryName = catSound,
                icon = Icons.Rounded.HighQuality,
                route = "audio_quality_settings",
                highlightKey = "pref_quality",
                keywordsRes = R.string.keywords_audio,
                keywords = listOf("bitrate", "flac", "stream", "quality")
            ),

            // STORAGE
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_storage_title,
                subtitleRes = R.string.pref_storage_subtitle,
                categoryName = catStorage,
                icon = Icons.Rounded.Storage,
                route = "storage",
                keywordsRes = R.string.keywords_storage
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_local_title,
                subtitleRes = R.string.pref_local_subtitle,
                categoryName = catStorage,
                icon = Icons.Rounded.SdStorage,
                route = "local_media_settings",
                keywordsRes = R.string.keywords_local_media,
                keywords = listOf("mp3", "sd card")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_backup_title,
                subtitleRes = R.string.pref_backup_subtitle,
                categoryName = catStorage,
                icon = Icons.Rounded.Backup,
                route = "backup_restore",
                keywordsRes = R.string.keywords_backup
            ),

            // SYNC
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.sync_title,
                subtitleRes = R.string.sync_intro,
                categoryName = catSync,
                icon = Icons.Rounded.Devices,
                route = "sync_settings",
                keywordsRes = R.string.keywords_sync,
                keywords = listOf("qr code")
            ),

            // PRIVACY
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.scacc_title,
                subtitleRes = R.string.scacc_sub,
                categoryName = catContent,
                icon = Icons.Rounded.ManageAccounts,
                route = "soundcloud_account_settings",
                keywords = listOf("soundcloud", "privacy", "confidentialité", "security", "sécurité", "account", "compte", "top fans", "email", "delete account")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.sc_telemetry_plays_title,
                subtitleRes = R.string.sc_telemetry_plays_sub,
                categoryName = catContent,
                icon = Icons.Rounded.Sync,
                route = "telemetry_settings",
                highlightKey = "pref_sc_sync",
                keywords = listOf("soundcloud", "history", "sync", "historique", "scrobble", "wrapped")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.sc_telemetry_title,
                subtitleRes = R.string.sc_telemetry_entry_sub,
                categoryName = catContent,
                icon = Icons.Rounded.Sync,
                route = "telemetry_settings",
                keywords = listOf("soundcloud", "wrapped", "telemetry", "télémétrie", "privacy", "confidentialité", "stats", "plays", "écoutes")
            ),

            // NETWORK
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_proxy_title,
                subtitleRes = R.string.pref_proxy_subtitle,
                categoryName = catNetwork,
                icon = Icons.Rounded.Dns,
                route = "proxy_settings",
                keywordsRes = R.string.keywords_proxy,
                keywords = listOf("ip", "port", "socks", "http", "dns", "vpn")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.zapret_title,
                subtitleRes = R.string.network_zapret_sub,
                categoryName = catNetwork,
                icon = Icons.Rounded.Security,
                route = "zapret_settings",
                keywordsRes = R.string.keywords_zapret,
                keywords = listOf("dpi", "bypass", "desync", "sni", "censorship", "запрет", "обход")
            ),

            // MISC
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.settings_page_general,
                subtitleRes = R.string.settings_page_general_sub,
                categoryName = catMisc,
                icon = Icons.Rounded.Tune,
                route = "misc_general_settings",
                keywordsRes = R.string.keywords_language
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_language,
                subtitleRes = null,
                categoryName = catMisc,
                icon = Icons.Rounded.Translate,
                route = "misc_general_settings",
                highlightKey = "pref_language",
                keywordsRes = R.string.keywords_language
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_start_screen,
                subtitleRes = null,
                categoryName = catHome,
                icon = Icons.Rounded.Home,
                route = "home_screen_settings",
                highlightKey = "pref_start_screen",
                keywordsRes = R.string.keywords_start_screen
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_open_soundcloud_links,
                subtitleRes = R.string.pref_open_soundcloud_links_sub,
                categoryName = catContent,
                icon = Icons.Rounded.Link,
                route = "sharing_settings",
                highlightKey = "pref_open_soundcloud_links",
                keywordsRes = null
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.share_link_shorten,
                subtitleRes = R.string.share_link_shorten_desc,
                categoryName = catContent,
                icon = Icons.Rounded.Link,
                route = "sharing_settings",
                highlightKey = "share_link_shorten",
                keywords = listOf("on.soundcloud.com", "short link", "lien court"),
                hasSwitch = true,
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.share_link_attach_name,
                subtitleRes = null,
                categoryName = catContent,
                icon = Icons.Rounded.Badge,
                route = "sharing_settings",
                highlightKey = "share_link_attach_name",
                keywords = listOf("shared by", "partagé par", "username", "pseudo"),
                hasSwitch = true,
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.share_link_with_text,
                subtitleRes = R.string.share_link_with_text_desc,
                categoryName = catContent,
                icon = Icons.Rounded.TouchApp,
                route = "sharing_settings",
                highlightKey = "share_link_with_text",
                hasSwitch = true,
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.share_link_ask,
                subtitleRes = R.string.share_link_ask_desc,
                categoryName = catContent,
                icon = Icons.Rounded.TouchApp,
                route = "sharing_settings",
                highlightKey = "share_link_ask",
                hasSwitch = true,
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_auto_update,
                subtitleRes = R.string.pref_auto_update_sub,
                categoryName = catMisc,
                icon = Icons.Rounded.SystemUpdate,
                route = "misc_general_settings",
                highlightKey = "pref_auto_update",
                keywordsRes = R.string.keywords_auto_update,
                hasSwitch = true,
                switchState = autoUpdate,
                onSwitchChange = {
                    autoUpdate = it
                    prefs.setAutoUpdateEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.beta_updates_title,
                subtitleRes = R.string.beta_updates_subtitle,
                categoryName = catMisc,
                icon = Icons.Rounded.Science,
                route = "misc_general_settings",
                highlightKey = "pref_beta_updates",
                keywords = listOf("beta", "bêta", "pre-release", "prerelease", "test", "preview"),
                hasSwitch = true,
                switchState = betaUpdates,
                onSwitchChange = {
                    betaUpdates = it
                    prefs.setBetaUpdatesEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_remember_search_filter,
                subtitleRes = R.string.pref_remember_search_filter_sub,
                categoryName = catContent,
                icon = Icons.Rounded.FilterList,
                route = "search_results_settings",
                highlightKey = "pref_remember_search_filter",
                keywords = listOf("filter", "filtre"),
                hasSwitch = true,
                switchState = rememberSearchFilter,
                onSwitchChange = {
                    rememberSearchFilter = it
                    prefs.setRememberSearchFilter(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_verified_filter,
                subtitleRes = R.string.pref_verified_filter_sub,
                categoryName = catContent,
                icon = Icons.Rounded.Verified,
                route = "search_results_settings",
                highlightKey = "pref_verified_filter",
                keywords = listOf(
                    "verified", "verification", "reupload", "official", "cover",
                    "vérifié", "officiel", "reupload", "проверено", "официальный",
                ),
                hasSwitch = true,
                switchState = verifiedFilterEnabled,
                onSwitchChange = {
                    verifiedFilterEnabled = it
                    prefs.setVerifiedFilterEnabled(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_show_playlist_total_duration,
                subtitleRes = R.string.pref_show_playlist_total_duration_sub,
                categoryName = catHome,
                icon = Icons.Rounded.Schedule,
                route = "library_settings",
                highlightKey = "pref_show_playlist_total_duration",
                keywords = listOf("duration", "playtime", "playlist", "duree", "temps"),
                hasSwitch = true,
                switchState = showPlaylistTotalDuration,
                onSwitchChange = {
                    showPlaylistTotalDuration = it
                    prefs.setShowPlaylistTotalDuration(it)
                    onPreferenceChange()
                }
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_about_title,
                subtitleRes = R.string.pref_about_subtitle,
                categoryName = catMisc,
                icon = Icons.Rounded.Info,
                route = "about",
                keywords = listOf("github", "about", "version")
            ),
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = R.string.pref_developer_options_title,
                subtitleRes = R.string.pref_developer_options_subtitle,
                categoryName = catMisc,
                icon = Icons.Rounded.Code,
                route = "developer_options",
                keywords = listOf("developer", "debug", "logs", "overlay", "automix", "cache", "dev")
            )
        )

        val dynamicItems = SettingsRegistry.allDefinitions.map { def ->
            def.toSearchSettingEntry(context, prefs, navController, englishContext) {
                onPreferenceChange()
            }
        }
        val presenceItems = if (!prefs.getDiscordToken().isNullOrBlank() && discordRpc) {
            val isAnonymous = prefs.getDiscordPresenceOption(DiscordPresenceOption.ANONYMOUS)
            val statusEntry = if (!isAnonymous) {
                listOf(
                    createSearchEntry(
                        context = context,
                        englishContext = englishContext,
                        titleRes = R.string.pref_discord_status_display,
                        subtitleRes = R.string.discord_options_header,
                        categoryName = catSources,
                        icon = Icons.AutoMirrored.Rounded.Chat,
                        route = "discord_settings",
                        highlightKey = "pref_discord_status_display",
                        keywords = listOf("discord", "rich presence", "status", "display", "artist", "song", "soundcloud"),
                    )
                )
            } else emptyList()
            val optionItems = DiscordPresenceOption.entries
                .filter { option ->
                    !isAnonymous ||
                        option == DiscordPresenceOption.ANONYMOUS ||
                        option == DiscordPresenceOption.TRACK ||
                        option == DiscordPresenceOption.BROWSING ||
                        option == DiscordPresenceOption.HIDE_PAUSED ||
                        option == DiscordPresenceOption.TIMESTAMPS
                }
                .map { option ->
                    createSearchEntry(
                        context = context,
                        englishContext = englishContext,
                        titleRes = option.title,
                        subtitleRes = option.description,
                        categoryName = catSources,
                        icon = Icons.AutoMirrored.Rounded.Chat,
                        route = "discord_settings",
                        highlightKey = option.preferenceKey,
                        keywords = listOf("discord", "rich presence") + option.keywords,
                        hasSwitch = true,
                        switchState = prefs.getDiscordPresenceOption(option),
                        onSwitchChange = {
                            prefs.setDiscordPresenceOption(option, it)
                            onPreferenceChange()
                        },
                    )
                }
            statusEntry + optionItems
        } else emptyList()
        val lyricControls = lyricsSearchControls.map { control ->
            createSearchEntry(
                context = context,
                englishContext = englishContext,
                titleRes = control.title,
                subtitleRes = control.description,
                categoryName = catPlayer,
                icon = Icons.Rounded.Lyrics,
                route = "lyrics_settings",
                highlightKey = control.key,
                keywords = listOf("lyrics", "paroles") + control.keywords,
            )
        }
        staticItems + dynamicItems + presenceItems + lyricControls
    }
}
