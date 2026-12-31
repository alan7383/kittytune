/**
 * Developed by Jason-Marshall Fastner, Germany <jasonfastner@protonmail.com>
 * Questions, feedback, or beat-matching debates? Feel free to reach out via email!
 * 
 * Note: Cats always land on their feet, and with this engine, your transitions will too.
 */
package com.alananasss.kittytune.data.local

import com.alananasss.kittytune.data.sameQueueEntries
import com.alananasss.kittytune.data.writeQueueAtomically
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.AudioEffectsState
import com.alananasss.kittytune.ui.player.AudioFxPreset
import com.alananasss.kittytune.ui.player.AudioFxPresetActivation
import com.alananasss.kittytune.ui.player.EqualizerState
import com.alananasss.kittytune.data.audio.SavedEqProfile
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.RepeatMode
import com.alananasss.kittytune.ui.player.NormalizationLevel
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import java.io.File
import com.alananasss.kittytune.data.discord.DiscordPresenceOption
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider
import com.alananasss.kittytune.data.lyrics.providers.DefaultDataSaverLyricsProviders
import com.alananasss.kittytune.data.lyrics.providers.DefaultLyricsProviderOrder
import com.alananasss.kittytune.data.lyrics.providers.deserializeLyricsProviderOrder
import com.alananasss.kittytune.data.lyrics.providers.serializeLyricsProviderOrder
import com.alananasss.kittytune.data.lyrics.clients.PaxsenixClient

import androidx.annotation.StringRes
import com.alananasss.kittytune.R

enum class AppThemeMode { SYSTEM, LIGHT, DARK }
enum class PlayerBackgroundStyle { THEME, GRADIENT, BLUR, APPLE_MUSIC, LIVE_MESH }
enum class StartDestination { HOME, LIBRARY }
enum class LyricsAlignment { LEFT, CENTER, RIGHT }
/** Which lyrics presentation surface is being configured. */
enum class LyricsSurfaceMode(val keyPrefix: String) {
    CENTRAL("lyrics_"),
    FULLSCREEN("lyrics_fullscreen_"),
    SIDEBAR("lyrics_sidebar_"),
}

/** How the lyrics on the player screen behave. */
enum class LyricsUiStyle {
    ENHANCED,
    CLASSIC;

    companion object {
        // Any former style entry silently migrates to ENHANCED: the style
        // selector no longer offers it, the wipe fill is a plain on/off toggle now
        fun fromString(name: String?): LyricsUiStyle = when (name) {
            "CLASSIC" -> CLASSIC
            else -> ENHANCED
        }
    }
}
enum class LyricsDisplayStyle {
    STANDARD,
    SCALE,
    FOCUS,
    SCALE_FOCUS;

    companion object {
        fun fromString(name: String?): LyricsDisplayStyle = when (name) {
            "SCALE" -> SCALE
            "FOCUS" -> FOCUS
            "SCALE_FOCUS" -> SCALE_FOCUS
            else -> STANDARD
        }
    }
}

enum class FullPlayerBgStyle { APPLE_MUSIC, BLUR, GRADIENT, PURE_BLACK, LIVE_MESH }
enum class FullPlayerLayout { LYRICS_RIGHT, LYRICS_LEFT, LYRICS_CENTRED, COVER_AND_LINE }
enum class FullPlayerInfoAlign { START, CENTER, END }
enum class FullPlayerHeartSide { START, END }

enum class LyricsFont { APPLE, APP_DEFAULT }
enum class DiscordStatusDisplay { ACTIVITY, SOUNDCLOUD, ARTIST, SONG }

enum class PlayerProgressMode { SOUNDCLOUD, HYBRID_WAVEFORM, CLASSIC_BAR }
enum class PlayerSliderStyle { BAR, WAVY, SLIM, SQUIGGLY, EXPRESSIVE }
enum class PlayerDesign { PIXEL_PLAYER, SOUNDCLOUD, MODERN, CLASSIC, APPLE_MUSIC, IPAD }

 // iPad player (the separate "iPad" design): how the cover art is shown in
 // landscape — centered (as in Apple Music on iPad) or full screen
 
enum class AppleTabletCoverMode { CENTERED, FULL_SCREEN }

enum class AppleMusicControlsAlign { RIGHT, CENTER_LOW }

// Apple Music player: how the artwork is presented in portrait.

enum class AppleMusicPortraitArt { FULL_BLEED, SQUARE, NO_ARTWORK }

// Mini player look: the mini-style pill (modern) or the previous KittyTune strip (classic). */
enum class MiniPlayerStyle {
    CLASSIC,
    MODERN;

    companion object {
        fun fromString(name: String?): MiniPlayerStyle = when (name) {
            "MODERN" -> MODERN
            else -> CLASSIC
        }
    }
}

// background painted inside the modern mini player pill. Liquid glass intentionally excluded
enum class MiniPlayerBackgroundStyle {
    SOLID,
    GRADIENT,
    BLUR,
    GLOW,
    LIVE_MESH;

    companion object {
        fun fromString(name: String?): MiniPlayerBackgroundStyle = when (name) {
            "GRADIENT" -> GRADIENT
            "BLUR" -> BLUR
            "GLOW" -> GLOW
            "LIVE_MESH" -> LIVE_MESH
            else -> SOLID
        }
    }
}

// where the navigation bar lives on tablets in landscape
enum class TabletNavPlacement { BOTTOM, LEFT, CLASSIC_DOCK }

 // one switch for both navigation styles: when on the bar shows icons only - no text under
 // the classic bar's icons and no expanding label next to the selected modern dock pill
 
enum class NavLabelsMode { LABELS, ICONS_ONLY;
    companion object {
        fun fromBoolean(show: Boolean) = if (show) LABELS else ICONS_ONLY
    }
}

// Modern mini player: horizontal swipe switches tracks (on) or is disabled (off)
enum class MiniPlayerSwipeTrack { ON, OFF;
    companion object {
        fun fromBoolean(on: Boolean) = if (on) ON else OFF
    }
}

// Modern mini player: show the previous / next track buttons next to play/pause
enum class MiniPlayerTrackButtons { ON, OFF;
    companion object {
        fun fromBoolean(on: Boolean) = if (on) ON else OFF
    }
}

// Modern mini player width: full-width pill or the narrower centered mini pill
enum class MiniPlayerWidth { WIDE, NARROW;
    companion object {
        fun fromString(name: String?): MiniPlayerWidth = when (name) {
            "NARROW" -> NARROW
            else -> WIDE
        }
    }
}

// Line-by-line lyrics: how the current line "fills in" as it is sung
enum class LyricsLineAnimation { FADE, SWEEP }

// What to show over long instrumental gaps in line-by-line lyrics
enum class InstrumentalIndicatorStyle {
    DOTS,
    CIRCLE,
    NOTE_WAVE,
    OFF;

    companion object {
        fun fromString(name: String?): InstrumentalIndicatorStyle = when (name) {
            "CIRCLE" -> CIRCLE
            "NOTE_WAVE" -> NOTE_WAVE
            "OFF" -> OFF
            else -> DOTS
        }
    }
}

// Album cards: how much of the release date to show
enum class ReleaseDateDisplay { OFF, SHORT, FULL }

enum class MiniPlayerSwipeAction {
    CHANGE_TRACK,
    DISMISS;

    companion object {
        fun fromString(name: String?): MiniPlayerSwipeAction = when (name) {
            "DISMISS" -> DISMISS
            else -> CHANGE_TRACK
        }
    }
}

// how far a vertical swipe on the mini player must travel before it counts as "close"
enum class MiniPlayerVerticalGesture { OFF, CLOSE }

enum class TrackSourceBadgeStyle(
    @StringRes val titleRes: Int
) {
    ICON_AND_TEXT(R.string.pref_track_source_badge_both),
    ICON_ONLY(R.string.pref_track_source_badge_icon),
    TEXT_ONLY(R.string.pref_track_source_badge_text),
    HIDDEN(R.string.pref_track_source_badge_hidden);

    companion object {
        fun fromString(name: String?): TrackSourceBadgeStyle = when (name) {
            "ICON_AND_TEXT" -> ICON_AND_TEXT
            "TEXT_ONLY" -> TEXT_ONLY
            "HIDDEN" -> HIDDEN
            else -> ICON_ONLY
        }
    }
}

enum class LibraryCategoryLayout(
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int
) {
    CONNECTED(
        R.string.pref_library_category_layout_connected,
        R.string.pref_library_category_layout_connected_desc
    ),
    DESKTOP_DROPDOWN(
        R.string.pref_library_category_layout_dropdown,
        R.string.pref_library_category_layout_dropdown_desc
    );

    companion object {
        fun fromString(name: String?): LibraryCategoryLayout = when (name) {
            "DESKTOP_DROPDOWN" -> DESKTOP_DROPDOWN
            "CONNECTED" -> CONNECTED
            else -> CONNECTED
        }
    }
}

enum class LyricsUnderCoverPlacement { REPLACE_TITLE_ARTIST, ABOVE_TITLE_ARTIST }
enum class LyricsDisplayState { OFF, UNDER_COVER, COVER_REPLACED }
enum class WaveformColorMode { SOUNDCLOUD, COVER_ART, APP_THEME, CUSTOM }

 // Where the inline lyrics open in the two-pane landscape layouts of the classic,
 // KittyTune modern and pixel players: RIGHT swaps the controls pane for the lyrics
 // (cover stays), LEFT swaps the cover for the lyrics (controls stay)
 
enum class InlineLyricsSide { LEFT, RIGHT }

// What the waveform does while playback is paused
enum class WaveformPauseMode { KEEP_AS_IS, COLLAPSE_TO_LINE, SOLID_LINE }

enum class PlayerActionButtonSlot(@StringRes val titleRes: Int) {
    LIKE(R.string.slot_like),
    COMMENTS(R.string.slot_comments),
    SHARE(R.string.slot_share),
    QUEUE(R.string.slot_queue),
    AUDIO_FX(R.string.slot_audio_fx),
    SHUFFLE(R.string.slot_shuffle),
    REPEAT(R.string.slot_repeat),
    LYRICS(R.string.slot_lyrics),
    FULLSCREEN_LYRICS(R.string.slot_fullscreen_lyrics),
    SLEEP_TIMER(R.string.slot_sleep_timer),
    HAPTICS(R.string.slot_haptics),
    CONNECT(R.string.slot_connect),
    MORE(R.string.slot_more),
    @Deprecated("Use CONNECT instead")
    DEVICES(R.string.slot_connect),
    NONE(R.string.slot_none)
}

enum class NotificationExtraButton(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int
) {
    DISLIKE("dislike", R.string.notif_btn_dislike, R.string.notif_btn_dislike_sub),
    SHUFFLE("shuffle", R.string.notif_btn_shuffle, R.string.notif_btn_shuffle_sub),
    REPEAT("repeat", R.string.notif_btn_repeat, R.string.notif_btn_repeat_sub),
    ADD_TO_LAST_PLAYLIST("add_to_playlist", R.string.notif_btn_add_playlist, R.string.notif_btn_add_playlist_sub),
    HAPTICS("haptics", R.string.notif_btn_haptics, R.string.notif_btn_haptics_sub),
    SHARE("share", R.string.notif_btn_share, R.string.notif_btn_share_sub),
    DOWNLOAD("download", R.string.notif_btn_download, R.string.notif_btn_download_sub),
    OFF("off", R.string.notif_btn_off, R.string.notif_btn_off_sub);

    companion object {
        fun fromId(id: String?): NotificationExtraButton {
            return entries.firstOrNull { it.id == id } ?: OFF
        }
    }
}

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    FRENCH("fr"),
    ENGLISH("en"),
    GERMAN("de"),
    HUNGARIAN("hu"),
    RUSSIAN("ru"),
    VIETNAMESE("vi"),
    TURKISH("tr"),
    BRAZILIAN_PORTUGUESE("pt-BR")
}

enum class TrackSwipeAction(
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
) {
    REMOVE(
        titleRes = R.string.track_swipe_action_remove,
        descRes = R.string.track_swipe_action_remove_desc,
    ),
    PLAY_NEXT(
        titleRes = R.string.track_swipe_action_play_next,
        descRes = R.string.track_swipe_action_play_next_desc,
    );
}

enum class TrackRemovalMethod(
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int
) {
    SWIPE_AND_MENU(
        titleRes = R.string.track_removal_swipe_and_menu,
        descRes = R.string.track_removal_swipe_and_menu_desc
    ),
    MENU_ONLY(
        titleRes = R.string.track_removal_menu_only,
        descRes = R.string.track_removal_menu_only_desc
    ),
    DISABLED(
        titleRes = R.string.track_removal_disabled,
        descRes = R.string.track_removal_disabled_desc
    );

    val isSwipeEnabled: Boolean get() = this == SWIPE_AND_MENU
    val isRemovalAllowed: Boolean get() = this != DISABLED
}

enum class PlayerBarStyle { DEFAULT, ROUNDED, FLOATING }

enum class AiDetectionWindow(
    val id: String,
    val seconds: Int,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int
) {
    ACCURATE(
        id = "4s",
        seconds = 4,
        titleRes = R.string.block_ai_window_4s_title,
        descRes = R.string.block_ai_window_4s_desc
    ),
    FAST(
        id = "1s",
        seconds = 1,
        titleRes = R.string.block_ai_window_1s_title,
        descRes = R.string.block_ai_window_1s_desc
    );

    companion object {
        fun fromId(id: String?): AiDetectionWindow =
            entries.firstOrNull { it.id == id } ?: ACCURATE
    }
}

data class FloatingBarLook(
    @SerializedName("cornerDp") val cornerDp: Int,
    @SerializedName("widthPercent") val widthPercent: Int,
    @SerializedName("marginDp") val marginDp: Int,
    @SerializedName("isTranslucent") val isTranslucent: Boolean
) {
    companion object {
        val DEFAULT = FloatingBarLook(cornerDp = 20, widthPercent = 94, marginDp = 12, isTranslucent = true)
    }
}

class PlayerPreferences(context: Context) {
    constructor() : this(com.alananasss.kittytune.KittyTuneApp.instance)

    private val context: Context = context
    private val prefs: SharedPreferences = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
    private val gson = com.alananasss.kittytune.utils.AppUtils.gson
    private val queueFile = File(context.filesDir, "queue_cache.json")
    private var lastWrittenQueue: List<Track>? = null
    private var writtenVersion = -1L

    companion object {
        private val queueLock = Any()
        private var queueVersion = 0L

        const val MENU_TRACK = "track"
        const val MENU_PLAYLIST = "playlist"
        val likedSpotifyArtistsVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
        val DEFAULT_ACTIVE_TRACK_TILES = setOf(
            "like",
            "shuffle",
            "repeat",
            "play_next",
            "add_queue",
            "comments",
            "repost",
            "details",
            "lyrics",
            "add_playlist",
            "go_album",
            "go_artist",
            "edit_track",
            "track_insights",
            "track_radio",
            "share",
            "listen_together",
            "remove_from_playlist",
            "sleep_timer",
            "download"
        )
        val DEFAULT_HIDDEN_TRACK_TILES = setOf(
            "trim",
            "duet_lyrics_blacklist",
            "share_card",
            "dj_flow",
            "report",
        )
        private const val KEY_REPORT_TILE_CHOSEN = "menu_tiles_report_chosen"
        fun defaultHiddenMenuTiles(menu: String): Set<String> =
            if (menu == MENU_TRACK) DEFAULT_HIDDEN_TRACK_TILES else emptySet()
        const val KEY_SHOW_REMAINING_TIME = "show_remaining_time"
        const val KEY_VERTICAL_VOLUME_SLIDER = "vertical_volume_slider"
        const val KEY_VOLUME_SLIDER_STYLE = "volume_slider_style"
        const val KEY_PLAYER_BAR_BUTTONS = "player_bar_buttons"
        const val KEY_PLAYER_BAR_STYLE = "player_bar_style"
        const val KEY_FLOATING_BAR_LOOK = "floating_bar_look"
        const val KEY_SEEK_WHEEL_SECONDS = "seek_wheel_seconds"
        const val KEY_MIX_DISLIKED_TRACK_IDS = "mix_disliked_track_ids"
        const val KEY_MIX_PRIORITIZE_TRUSTED = "mix_prioritize_trusted"
        const val KEY_SHOW_HOME_LISTENING_STATS = "show_home_listening_stats"
        const val KEY_SHOW_HOME_YOUR_MIX = "show_home_your_mix"
        const val KEY_SHOW_DEVICES_BUTTON_TOP_BAR = "show_devices_button_top_bar"
        const val KEY_SHOW_DEVICES_BUTTON_MINI_PLAYER = "show_devices_button_mini_player"
        const val KEY_SHOW_DEVICES_BUTTON_BOTTOM_BAR = "show_devices_button_bottom_bar"
        const val KEY_SHOW_HOME_MY_WAVE = "show_home_my_wave"
        private const val KEY_HOME_MY_WAVE_FORCE_DISABLED = "home_my_wave_force_disabled"
        const val KEY_SHOW_HOME_CHARTS = "show_home_charts"
        private const val KEY_HOME_CHARTS_FORCE_DISABLED = "home_charts_force_disabled"

        const val KEY_HOME_HERO_STYLE = "home_hero_style"
        const val KEY_HOME_HERO_AVATAR_SHAPE = "home_hero_avatar_shape"
        const val KEY_HOME_HERO_ACCENT = "home_hero_accent"
        const val KEY_HOME_HERO_SHORTCUT_STYLE = "home_hero_shortcut_style"
        const val KEY_HOME_HERO_SHOW_AVATAR = "home_hero_show_avatar"
        const val KEY_HOME_HERO_SHOW_DATE = "home_hero_show_date"
        const val KEY_HOME_HERO_SHOW_CLOCK = "home_hero_show_clock"
        const val KEY_HOME_HERO_SHOW_GREETING = "home_hero_show_greeting"
        const val KEY_HOME_HERO_SHOW_WEEK_STRIP = "home_hero_show_week_strip"
        const val KEY_HOME_HERO_SHOW_ORNAMENT = "home_hero_show_ornament"
        const val KEY_HOME_HERO_CUSTOM_GREETING = "home_hero_custom_greeting"

        const val KEY_HOME_LAYOUT_ORDER = "home_layout_order"
        const val KEY_HOME_LAYOUT_HIDDEN = "home_layout_hidden"
        const val KEY_HOME_LAYOUT_LABELS = "home_layout_labels"
        const val KEY_HOME_LAYOUT_SHOW_SUBTITLES = "home_layout_show_subtitles"
        const val KEY_HOME_LAYOUT_SHOW_BADGES = "home_layout_show_badges"
        const val KEY_HOME_LAYOUT_DENSITY = "home_layout_density"
        const val KEY_HOME_LAYOUT_NEW_PLACEMENT = "home_layout_new_placement"
        const val KEY_HOME_LAYOUT_SHOW_SC_SHELVES = "home_layout_show_sc_shelves"

        const val PLAYER_BAR_BUTTON_LIKE = "like"
        const val PLAYER_BAR_BUTTON_LYRICS = "lyrics"
        const val PLAYER_BAR_BUTTON_MINIPLAYER = "miniplayer"
        const val PLAYER_BAR_BUTTON_PANEL = "panel"
        const val PLAYER_BAR_BUTTON_QUEUE = "queue"
        const val PLAYER_BAR_BUTTON_SHUFFLE = "shuffle"
        const val PLAYER_BAR_BUTTON_REPEAT = "repeat"

        val DEFAULT_PLAYER_BAR_BUTTONS = setOf(
            PLAYER_BAR_BUTTON_LIKE,
            PLAYER_BAR_BUTTON_LYRICS,
            PLAYER_BAR_BUTTON_MINIPLAYER,
            PLAYER_BAR_BUTTON_PANEL,
            PLAYER_BAR_BUTTON_QUEUE,
            PLAYER_BAR_BUTTON_SHUFFLE,
            PLAYER_BAR_BUTTON_REPEAT
        )

        const val KEY_PLAYER_PROGRESS_MODE = "player_progress_mode"
        const val KEY_PLAYER_SLIDER_STYLE = "player_slider_style"
        const val KEY_WAVEFORM_COMMENTS_POPUP = "waveform_comments_popup_enabled"
        const val KEY_WAVEFORM_COLOR_MODE = "waveform_color_mode"
        const val KEY_WAVEFORM_CUSTOM_COLOR = "waveform_custom_color"
        const val KEY_WAVEFORM_PAUSE_MODE = "waveform_pause_mode"
        const val KEY_SOUNDCLOUD_REACTIONS_BAR = "soundcloud_reactions_bar_enabled"
        const val KEY_PANEL_TOP_FANS = "panel_top_fans_shown"
        const val KEY_PANEL_BADGES = "panel_badges_shown"
        const val KEY_PANEL_SUPPORT = "panel_support_shown"
        const val KEY_PENDING_PURCHASE = "pending_track_purchase"
        const val KEY_FREE_SUPPORT = "send_support_emoji_unpaid"
        const val KEY_PENDING_SUPPORT = "pending_artist_support"
        const val KEY_SOUNDCLOUD_PARALLAX = "soundcloud_parallax_enabled"
        const val KEY_SOUNDCLOUD_SLOT_PREFIX = "soundcloud_slot_"
        const val KEY_CLASSIC_SLOT_PREFIX = "classic_slot_"
        const val KEY_PIXEL_SLOT_PREFIX = "pixel_slot_"
        const val KEY_LISTENING_STATS_ENABLED = "listening_stats_enabled"
        const val KEY_STATS_STYLE = "listening_stats_style"
        private const val KEY_TRACK_JSON = "last_track_json"
        private const val KEY_POSITION = "last_position"
        private const val KEY_EFFECTS = "audio_effects"
        private const val KEY_AUDIO_FX_PRESETS = "audio_fx_presets"
        private const val KEY_AUDIO_FX_PRESET_ACTIVATION = "audio_fx_preset_activation"
        private const val KEY_CONTEXT_JSON = "last_context_json"
        private const val KEY_SHUFFLE_MODE = "shuffle_mode_enabled"
        private const val KEY_REPEAT_MODE = "repeat_mode_state"
        private const val KEY_DOWNLOAD_DIR = "download_directory_uri"
        private const val KEY_DOWNLOAD_COUNT = "download_songs_per_click"
        private const val KEY_AUTOPLAY_STATION = "autoplay_station_enabled"
        private const val KEY_AUTOPLAY_AHEAD = "autoplay_ahead_enabled"
        private const val KEY_AUTOPLAY_ADDED = "autoplay_added_ids"
        private const val KEY_AUDIO_QUALITY = "audio_quality_pref"
        private const val KEY_PERSISTENT_QUEUE = "persistent_queue_enabled"
        private const val KEY_QUEUE_PRESERVE_UPCOMING_ON_JUMP = "queue_preserve_upcoming_on_jump"
        private const val KEY_KEEP_PLAYED_TRACKS_VISIBLE = "keep_played_tracks_visible"
        private const val KEY_QUEUE_AUTO_ARCHIVE = "queue_auto_archive"
        private const val KEY_START_DESTINATION = "start_destination_pref"
        const val KEY_DYNAMIC_THEME = "dynamic_theme_enabled"
        const val KEY_TRACK_DYNAMIC_THEME = "track_dynamic_theme_enabled"
        const val KEY_THEME_MODE = "app_theme_mode"
        const val KEY_PURE_BLACK = "pure_black_enabled"
        const val KEY_PLAYER_STYLE = "player_background_style"
        private const val KEY_LOCAL_MEDIA_ENABLED = "local_media_enabled"
        private const val KEY_LOCAL_MEDIA_URIS_SET = "local_media_uris_set_v2"
        private const val KEY_LYRICS_PREFER_LOCAL = "lyrics_prefer_local"
        private const val KEY_LYRICS_ALIGNMENT = "lyrics_alignment"
        private const val KEY_LYRICS_FONT_SIZE = "lyrics_font_size"
        private const val KEY_APP_LANGUAGE = "app_language_code"
        private const val KEY_APP_ICON = "app_icon_id"
        private const val KEY_ACHIEVEMENT_POPUPS = "achievement_popups_enabled"
        private const val KEY_PRECISE_SPEED = "precise_speed_enabled"
        private const val KEY_AUTO_UPDATE = "auto_update_enabled"
        private const val KEY_REMEMBER_SEARCH_FILTER = "remember_search_filter"
        private const val KEY_LAST_SEARCH_FILTER = "last_search_filter"
        private const val KEY_VERIFIED_FILTER_ENABLED = "verified_filter_enabled"
        private const val KEY_RECOGNITION_AUDIO_SOURCE = "recognition_audio_source"
        private const val KEY_YOUTUBE_FALLBACK = "youtube_fallback_enabled"
        private const val KEY_HIDE_YOUTUBE_VIDEOS = "hide_youtube_videos_and_shorts"
        private const val KEY_SC_GO_PLUS = "soundcloud_go_plus_active"
        private const val KEY_SHARE_CARD_CODE = "share_card_code_mode"
        private const val KEY_DOWNLOAD_DRM_STREAMS = "download_drm_streams_enabled"
        private const val KEY_SHOW_LYRICS_BUTTON = "show_lyrics_button_enabled"
        private const val KEY_INLINE_LYRICS = "inline_lyrics_enabled"
        private const val KEY_LYRICS_UNDER_COVER_ENABLED = "lyrics_under_cover_enabled"
        private const val KEY_LYRICS_MULTI_STATE_TOGGLE = "lyrics_multi_state_toggle"
        const val KEY_LYRICS_UNDER_COVER_PLACEMENT = "lyrics_under_cover_placement"
        const val KEY_INLINE_LYRICS_SIDE = "inline_lyrics_side"
        private const val KEY_LYRICS_UNDER_COVER_ALWAYS_VISIBLE = "lyrics_under_cover_always_visible"
        private const val KEY_DISCORD_TOKEN = "discord_token"
        private const val KEY_DISCORD_USERNAME = "discord_username"
        const val KEY_DISCORD_AVATAR_URL = "discord_avatar_url"
        private const val KEY_DISCORD_ENABLED = "discord_rpc_enabled"
        private const val KEY_PRECISE_LYRICS_SEARCH = "precise_lyrics_search_enabled"
        private const val KEY_EARRAPE_WARNING = "has_seen_earrape_warning"
        private const val KEY_SAVE_POSITION = "save_position_enabled"
        private const val KEY_SOUNDCLOUD_HISTORY_SYNC = "soundcloud_history_sync_enabled"
        private const val KEY_LEGACY_PINNED_AUDIO_FX = "pinned_audio_fx_list"
        private const val KEY_PINNED_AUDIO_FX = "pinned_audio_fx_list_v2"
        val DEFAULT_PINNED_AUDIO_FX = listOf("bass_boost", "earrape", "eight_d", "muffled", "reverb", "rain")
        private const val KEY_ANDROID_AUTO_SYNCED_LYRICS = "android_auto_synced_lyrics"
        const val KEY_ANIMATED_COVERS_ENABLED = "animated_covers_enabled"
        const val KEY_ANIMATED_COVERS_FADE_UI = "animated_covers_fade_ui"
        private const val KEY_MUSIC_VIDEO_BACKGROUND = "music_video_background_enabled"
        private const val KEY_MUSIC_VIDEO_BLUR = "music_video_blur_enabled"
        const val KEY_FEED_OFFICIAL_ONLY_ENABLED = "feed_official_only_enabled"
        const val KEY_GYROSCOPE_COVERS_ENABLED = "gyroscope_covers_enabled"
        const val KEY_GYROSCOPE_FLAT_COVER = "gyroscope_flat_cover"
        const val KEY_ANIMATED_ARTIST_PROFILES_ENABLED = "animated_artist_profiles_enabled"

        private const val KEY_LYRICS_PROVIDER = "lyrics_provider"
        private const val KEY_LYRICS_PROVIDER_ORDER = "lyrics_provider_order"
        private const val KEY_PAXSENIX_API_KEY = "paxsenix_api_key"
        private const val KEY_ENABLE_PROVIDER_PREFIX = "enable_lyrics_provider_"
        private const val KEY_LYRICS_TRANSLATION = "lyrics_translation_enabled"
        private const val KEY_LYRICS_TRANSLATION_LANG = "lyrics_translation_lang"
        private const val KEY_LYRICS_ROMANIZATION = "lyrics_romanization_enabled"
        private const val KEY_LYRICS_WORD_SYNC = "lyrics_word_sync_enabled"
        private const val KEY_LYRICS_APPLE_EFFECT = "lyrics_apple_effect_enabled"
        private const val KEY_LYRICS_UI_STYLE = "lyrics_ui_style"
        private const val KEY_LYRICS_LINE_BLUR = "lyrics_line_blur_enabled"
        private const val KEY_LYRICS_LRC_BOUNCE_ENABLED = "lyrics_lrc_bounce_enabled"
        private const val KEY_LYRICS_BOUNCE_FACTOR = "lyrics_bounce_factor"
        private const val KEY_LYRICS_GLOW_FACTOR = "lyrics_glow_factor"
        private const val KEY_LYRICS_FILL_TRANSITION_WIDTH = "lyrics_fill_transition_width"
        private const val KEY_LYRICS_LINE_SPACING = "lyrics_line_spacing"
        private const val KEY_LYRICS_FONT = "lyrics_font"
        private const val KEY_LYRICS_DUET_VIEW = "lyrics_duet_view"
        private const val KEY_LYRICS_SPLIT_BACKING_VOCALS = "lyrics_split_backing_vocals"
        private const val KEY_LYRICS_REVEAL_WORDS = "lyrics_reveal_words"
        private const val KEY_LYRICS_DUET_BLACKLIST = "lyrics_duet_blacklist"
        private const val KEY_REPORTED_COMMENTS = "reported_comments"
        private const val KEY_WAVE_MODE = "wave_mode"
        private const val KEY_ONE_LINE_LYRICS = "one_line_lyrics"
        private const val KEY_ONE_LINE_IDLE_NOTE = "one_line_idle_note_enabled"
        private const val KEY_HIDE_PLAIN_SECTION_TAGS = "hide_plain_section_tags"
        private const val KEY_FULL_PLAYER_COVER_FEATHER = "full_player_cover_feather"
        private const val KEY_FULL_PLAYER_COVER_FEATHER_AMOUNT = "full_player_cover_feather_amount"
        private const val KEY_FULL_PLAYER_COVER_SCALE = "full_player_cover_scale"
        const val KEY_FULL_PLAYER_BG_STYLE = "full_player_bg_style"
        private const val KEY_FULL_PLAYER_LAYOUT = "full_player_layout"
        private const val KEY_FULL_PLAYER_INFO_ALIGN = "full_player_info_align"
        private const val KEY_FULL_PLAYER_HEART_SIDE = "full_player_heart_side"
        private const val KEY_LYRICS_DISPLAY_STYLE = "lyrics_display_style"
        private const val KEY_LYRICS_HORIZONTAL_MARGIN = "lyrics_horizontal_margin"
        private const val KEY_LYRICS_VERTICAL_OFFSET = "lyrics_vertical_offset"
        private const val KEY_LYRICS_ACTIVE_SCALE = "lyrics_active_scale"
        private const val KEY_LYRICS_WHEEL_LINES = "lyrics_wheel_lines"
        private const val KEY_QUICK_LYRICS_TAB = "quick_lyrics_tab"

        private const val KEY_DISCORD_ASSET_LOGO = "discord_asset_logo"
        private const val KEY_DISCORD_STATUS_DISPLAY = "discord_status_display"
        private const val KEY_DISCORD_LISTEN_ALONG = "discord_listen_along_enabled"
        private const val KEY_DISCORD_AUTO_LIVE = "discord_auto_live_enabled"
        private const val KEY_CUSTOM_FONT_ENABLED = "custom_font_enabled"
        private const val KEY_FONT_WGHT = "font_wght"
        private const val KEY_FONT_WDTH = "font_wdth"
        private const val KEY_FONT_SLNT = "font_slnt"
        private const val KEY_FONT_ROND = "font_rond"
        private const val KEY_FONT_GRAD = "font_grad"
        private const val KEY_FONT_OPSZ = "font_opsz"
        private const val KEY_SYNC_DISCLAIMER_DISMISSED = "sync_disclaimer_dismissed"
        private const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        private const val KEY_CROSSFADE_DURATION = "crossfade_duration"
        private const val KEY_CROSSFADE_GAPLESS = "crossfade_gapless"
        const val KEY_CROSSFADE_INDICATOR = "crossfade_indicator"
        const val KEY_AUTOMIX_ENABLED = "automix_enabled"
        const val KEY_AUTOMIX_INDICATOR = "automix_indicator"
        const val KEY_AUTOMIX_DEBUG_OVERLAY = "automix_debug_overlay"
        private const val KEY_AUTOMIX_TEMPO_MATCH = "automix_tempo_match"
        private const val KEY_AUTOMIX_HARMONIC_MIX = "automix_harmonic_mix"
        private const val KEY_AUTOMIX_DYNAMIC_MIX_POINTS = "automix_dynamic_mix_points"
        private const val KEY_AUTOMIX_BASS_DUCKING = "automix_bass_ducking"
        const val AUTOMIX_OVERLAP_AUTO = 0
        const val AUTOMIX_OVERLAP_2BARS = 1
        const val AUTOMIX_OVERLAP_4BARS = 2
        const val AUTOMIX_OVERLAP_8BARS = 3
        const val AUTOMIX_OVERLAP_CUSTOM = 4
        private const val KEY_AUTOMIX_OVERLAP_MODE = "automix_overlap_mode"
        private const val KEY_AUTOMIX_OVERLAP_CUSTOM_SEC = "automix_overlap_custom_sec"
        private const val KEY_DJ_FLOW_ENABLED = "dj_flow_enabled"
        private const val KEY_DJ_FLOW_ENERGY_MODE = "dj_flow_energy_mode"
        private const val KEY_DJ_FLOW_AUTONOMOUS_ENABLED = "dj_flow_autonomous_enabled"
        private const val KEY_DJ_FLOW_CONSTANT_ENERGY = "dj_flow_constant_energy"
        private const val KEY_DJ_FLOW_AUTO_REORDER = "dj_flow_auto_reorder"
        private const val KEY_NOTIF_EXTRA_BUTTON = "notification_extra_button_action"
        private const val KEY_LAST_USED_PLAYLIST_ID = "last_used_playlist_id"
        private const val KEY_LAST_USED_PLAYLIST_TITLE = "last_used_playlist_title"
        private const val KEY_DJ_FLOW_LOOP_EXTENSION = "dj_flow_loop_extension"
        private const val KEY_DJ_FLOW_LOOP_BEATS = "dj_flow_loop_beats"
        private const val KEY_DJ_FLOW_INFINITE_STREAM = "dj_flow_infinite_stream"
        private const val KEY_DJ_FLOW_CATEGORY = "dj_flow_category"
        private const val KEY_DJ_FLOW_AUTO_STEM_CUT = "dj_flow_auto_stem_cut"
        // Spotify-Mix transition presets (Mix panel): which style and how long.
        // Style stores the enum name of MixTransitionPresets.MixTransitionStyle, or "AUTO";
        // beats stores 0 (follow the automix overlap setting) or one of 4/8/16/32.
        private const val KEY_MIX_TRANSITION_STYLE = "mix_transition_style"
        private const val KEY_MIX_TRANSITION_BEATS = "mix_transition_beats"
        const val AUTOMIX_START_OFFSET_AUTO = 0
        const val AUTOMIX_START_OFFSET_BEGINNING = 1
        const val AUTOMIX_START_OFFSET_CUSTOM = 2
        private const val KEY_AUTOMIX_START_OFFSET_MODE = "automix_start_offset_mode"
        private const val KEY_AUTOMIX_START_OFFSET_CUSTOM_SEC = "automix_start_offset_custom_sec"
        private const val KEY_CACHED_USER_ID = "cached_user_id"
        private const val KEY_CACHED_USERNAME = "cached_username"
        private const val KEY_CACHED_AVATAR_URL = "cached_avatar_url"
        const val KEY_KEY_COLOR = "key_color"
        const val KEY_THEME_PALETTE = "theme_palette"
        const val KEY_THEME_COLORS_DARK = "theme_colors_dark"
        const val KEY_THEME_COLORS_LIGHT = "theme_colors_light"
        const val KEY_WALLPAPER_FILE = "wallpaper_file"
        const val KEY_WALLPAPER_BLUR = "wallpaper_blur"
        const val KEY_WALLPAPER_DIM = "wallpaper_dim"
        const val KEY_WALLPAPER_PANELS = "wallpaper_panels"
        const val KEY_COLOR_STYLE = "color_style"
        const val KEY_COLOR_SPEC = "color_spec"
        private const val KEY_SYNC_LIKES = "sync_likes_enabled"
        private const val KEY_BETA_UPDATES_ENABLED = "beta_updates_enabled"
        private const val KEY_SLEEP_TIMER_FADE_DURATION = "sleep_timer_fade_duration"
        private const val KEY_ACTIVITIES_SEEN_CURSOR = "activities_seen_cursor"
        private const val KEY_ACTIVITIES_SEEN_AT = "activities_seen_at"
        private const val KEY_ACTIVITY_NOTIFICATIONS = "activity_notifications"
        private const val KEY_ACTIVITY_NOTIFICATION_KINDS = "activity_notification_kinds"
        private const val KEY_RELEASE_NOTIFICATIONS = "release_notifications"
        private const val KEY_RELEASES_SEEN = "releases_seen"
        private const val KEY_MESSAGE_NOTIFICATIONS = "message_notifications"
        private const val KEY_MESSAGE_NOTIFICATION_PREVIEW = "message_notification_preview"
        private const val KEY_SLEEP_TIMER_FADE_ENABLED = "sleep_timer_fade_enabled"
        const val KEY_EQUALIZER_STATE = "equalizer_state_json"
        private const val KEY_EQ_AUTO_APPLY = "eq_auto_apply"
        private const val KEY_EQ_DEVICE_PROFILES = "eq_device_profiles"

        const val KEY_PROXY_ENABLED = "proxy_enabled"
        const val KEY_PROXY_TYPE = "proxy_type"
        const val KEY_PROXY_HOST = "proxy_host"
        const val KEY_PROXY_PORT = "proxy_port"
        const val KEY_PROXY_AUTH_ENABLED = "proxy_auth_enabled"
        const val KEY_PROXY_USERNAME = "proxy_username"
        const val KEY_PROXY_PASSWORD = "proxy_password"
        const val KEY_PROXY_PROFILES = "saved_proxy_profiles_json"
        const val KEY_SELECTED_PROXY_PROFILE_ID = "selected_proxy_profile_id"

        // Zapret: in-app DPI bypass (no folder, no VPN, no proxy)
        const val KEY_ZAPRET_ENABLED = "zapret_enabled"
        const val KEY_ZAPRET_STRATEGY = "zapret_strategy"
        const val KEY_ZAPRET_DOMAINS = "zapret_domains_csv"
        const val KEY_ZAPRET_AUTO_CHECKED = "zapret_auto_checked"

        const val SLEEP_TIMER_FADE_DURATION_MIN = 0
        const val SLEEP_TIMER_FADE_DURATION_MAX = 30
        const val SLEEP_TIMER_FADE_DURATION_DEFAULT = 30
        const val SLEEP_TIMER_FADE_UPDATE_INTERVAL_MS = 50L

        private const val KEY_BOTTOM_MENU_STYLE = "bottom_menu_style"
        private const val KEY_BOTTOM_MENU_ITEMS = "bottom_menu_items_csv"
        const val DEFAULT_BOTTOM_MENU_ITEMS = "home,search,genres,library"
        private const val KEY_BOTTOM_MENU_ORDER = "bottom_menu_order_csv"
        private const val KEY_FEED_DEFAULT_OFF_CLEANUP = "feed_default_off_cleanup"
        private const val KEY_BOTTOM_MENU_FAB = "bottom_menu_fab"
        private const val KEY_BOTTOM_MENU_BLUR = "bottom_menu_blur_enabled"
        const val KEY_MINI_PLAYER_SWIPE_ACTION = "mini_player_swipe_action"
        private const val KEY_STOP_ON_TASK_CLEAR = "stop_on_task_clear"
        private const val KEY_NEW_PLAYER_DESIGN = "new_player_design_enabled"
        const val KEY_PLAYER_DESIGN = "player_design"
        private const val KEY_WAVEFORM_COMMENTS = "waveform_comments_enabled"
        private const val KEY_TRACK_REMOVAL_METHOD = "track_removal_method"
        private const val KEY_LAST_ACTIVE_TRACK_REMOVAL_METHOD = "last_active_track_removal_method"
        private const val KEY_TRACK_SWIPE_ACTION = "track_swipe_action"

        const val KEY_APP_HAPTIC_MODE = "app_haptics_mode"
        const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        const val KEY_HAPTICS_CONTRAST = "haptics_contrast"
        const val KEY_HAPTICS_STRENGTH = "haptics_strength"
        const val KEY_HAPTICS_PLAY_PAUSE = "haptics_play_pause"
        const val KEY_HAPTICS_SEEK = "haptics_seek"
        const val KEY_HAPTICS_LIKE = "haptics_like"
        const val KEY_HAPTICS_QUEUE = "haptics_queue"
        const val KEY_HAPTICS_BUTTONS = "haptics_buttons"
        const val KEY_HAPTICS_SLIDERS = "haptics_sliders"

        const val KEY_AUDIO_PROVIDER_ORDER = "audio_provider_order"
        const val KEY_DISABLED_AUDIO_PROVIDERS = "disabled_audio_providers"
        const val KEY_DISABLE_PROVIDERS_ON_METERED = "disable_providers_on_metered"
        const val KEY_DATA_SAVER = "data_saver_enabled"
        const val KEY_DATA_SAVER_METERED_ONLY = "data_saver_metered_only"
        const val KEY_DATA_SAVER_LYRICS_RESTRICT = "data_saver_lyrics_restrict"
        const val KEY_DATA_SAVER_LYRICS_PROVIDERS = "data_saver_lyrics_providers"
        const val KEY_QOBUZ_COUNTRY = "qobuz_country"
        const val KEY_QOBUZ_CUSTOM_INSTANCES = "qobuz_custom_instances"
        const val KEY_QOBUZ_USER_AUTH_TOKEN = "qobuz_user_auth_token"
        const val KEY_QOBUZ_GOOGLE_CLIENT_ID = "qobuz_google_client_id"
        const val KEY_QOBUZ_GOOGLE_REDIRECT = "qobuz_google_redirect"
        const val KEY_QOBUZ_FACEBOOK_CLIENT_ID = "qobuz_facebook_client_id"
        const val KEY_QOBUZ_FACEBOOK_REDIRECT = "qobuz_facebook_redirect"
        const val KEY_QOBUZ_QUALITY = "qobuz_quality"
        const val KEY_TIDAL_RESOLVER_ENDPOINTS = "tidal_resolver_endpoints"
        const val KEY_TIDAL_AUDIO_QUALITY = "tidal_audio_quality"
        const val KEY_TIDAL_COOKIE = "tidal_cookie"
        const val KEY_DEEZER_RESOLVER_URL = "deezer_resolver_url"
        const val KEY_DEEZER_AUDIO_QUALITY = "deezer_audio_quality"
        const val KEY_DEEZER_FAST_MODE = "deezer_fast_mode"
        const val KEY_DEEZER_PROXY_MODE = "deezer_proxy_mode"
        const val KEY_DEEZER_PROXY_URL = "deezer_proxy_url"
        const val KEY_DEEZER_COOKIE = "deezer_cookie"
        const val KEY_DEEZER_USE_ACCOUNT = "deezer_use_account"
        const val KEY_EXPLORER_GRID_LAYOUT = "explorer_grid_layout"
        const val KEY_LIBRARY_CATEGORY_LAYOUT = "library_category_layout"

        // AI music detection
        private const val KEY_AI_AUTO_SKIP = "ai_auto_skip_enabled"
        private const val KEY_AI_AUTO_BLOCK = "ai_auto_block_enabled"
        private const val KEY_AI_SPARE_FAVORITES = "ai_spare_favorites"
        const val KEY_AI_SCORE_THRESHOLD = "ai_score_threshold"
        private const val KEY_AI_DETECTION_WINDOW = "ai_detection_window"
        const val KEY_AI_SHOW_BADGE = "ai_show_badge"
        const val KEY_AI_SHOW_HUMAN_BADGE = "ai_show_human_badge"

        // Settings search history
        private const val KEY_SETTINGS_RECENT_SEARCHES = "settings_recent_searches_json"
        const val SETTINGS_RECENT_SEARCHES_MAX = 10

        const val KEY_SHOW_PLAYLIST_TOTAL_DURATION = "show_playlist_total_duration"
        /** Experimental (issue #128): past SoundCloud's 500, an add goes to a linked part playlist. */
        const val KEY_PLAYLIST_OVERFLOW_PARTS = "experimental_playlist_overflow_parts"
        const val KEY_FULL_PLAYER_SOURCE_INDICATOR_ENABLED = "full_player_source_indicator_enabled"
        const val KEY_TRACK_SOURCE_BADGE_STYLE = "track_source_badge_style"
        private const val KEY_PIXEL_THEME = "pixel_theme_enabled"

        // ── Ported feature keys ──
        // Use a new key so choices saved before this reset fall back to FADE.
        const val KEY_LYRICS_LINE_ANIMATION = "lyrics_line_animation_v2"
        private const val KEY_LYRICS_LINE_ANIMATION_FORCE_DISABLED = "lyrics_line_animation_force_disabled"
        const val KEY_INSTRUMENTAL_INDICATOR = "instrumental_indicator_style"
        const val KEY_TABLET_NAV_PLACEMENT = "tablet_nav_placement"
        const val KEY_TABLET_SIDE_PLAYER = "tablet_side_player"
        const val KEY_NAV_HIDE_LABELS = "nav_labels_hidden"
        const val KEY_MINI_PLAYER_STYLE = "mini_player_style"
        const val KEY_MINI_PLAYER_BACKGROUND = "mini_player_background_style"
        const val KEY_MINI_PLAYER_VERTICAL_GESTURE = "mini_player_vertical_gesture"
        const val KEY_MINI_PLAYER_SWIPE_TRACK = "mini_player_swipe_track"
        const val KEY_MINI_PLAYER_SHOW_TRACK_BUTTONS = "mini_player_show_track_buttons"
        const val KEY_MINI_PLAYER_WIDTH = "mini_player_width"
        const val KEY_WAVY_PLAY_PAUSE = "wavy_play_pause_button"
        const val KEY_MINI_PLAYER_CLASSIC_SHOW_COVER = "mini_player_classic_show_cover"
        const val KEY_MINI_PLAYER_CLASSIC_COVER_AS_BACKGROUND = "mini_player_classic_cover_as_background"
        const val KEY_MINI_PLAYER_CLASSIC_PROGRESS_FILL = "mini_player_classic_progress_fill"
        private const val KEY_MINI_PLAYER_CLASSIC_MIGRATED = "mini_player_classic_look_migrated"
        // Legacy keys of the older selector builds (one fixed mode, then three three-choice
        // settings); read once by migrateLegacyClassicLook() and dropped.
        private const val LEGACY_KEY_MINI_PLAYER_CLASSIC_MODE = "mini_player_classic_mode"
        private const val LEGACY_KEY_MINI_PLAYER_CLASSIC_COVER = "mini_player_classic_cover"
        private const val LEGACY_KEY_MINI_PLAYER_CLASSIC_PROGRESS = "mini_player_classic_progress"
        const val KEY_SHOW_CODEC_ON_PLAYER = "show_codec_on_player"
        const val KEY_SKIP_SILENCE = "skip_silence"
        const val KEY_INSTANT_SKIP_SILENCE = "instant_skip_silence"
        const val KEY_RESUME_ON_BLUETOOTH = "resume_on_bluetooth_connect"
        const val KEY_PAUSE_ON_MUTE = "pause_on_mute"
        const val KEY_RESUME_ON_UNMUTE = "resume_on_unmute"
        const val KEY_PAUSE_ON_AUDIO_FOCUS_LOSS = "pause_on_audio_focus_loss"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on_player"
        const val KEY_PAUSE_LISTEN_HISTORY = "pause_listen_history"
        const val KEY_PAUSE_SEARCH_HISTORY = "pause_search_history"
        const val KEY_ALBUM_RELEASE_DATE = "album_release_date_display"
        const val KEY_HIDE_VIDEO_SONGS = "hide_video_songs"
        const val KEY_HIDE_YOUTUBE_SHORTS = "hide_youtube_shorts"
        const val KEY_APPLE_MUSIC_INSPIRED = "apple_music_inspired"
        const val KEY_HIDE_VOLUME_SLIDER = "hide_volume_slider"
        const val KEY_APPLE_MUSIC_CONTROLS_ALIGN = "apple_music_controls_align"
        const val KEY_APPLE_TABLET_LANDSCAPE_LAYOUT = "apple_tablet_landscape_layout"
        const val KEY_APPLE_TABLET_COVER_MODE = "apple_tablet_cover_mode"
        const val KEY_APPLE_MUSIC_PORTRAIT_ART = "apple_music_portrait_art"
        const val KEY_APPLE_MUSIC_SLOT_PREFIX = "applemusic_slot_"
        const val KEY_LANDSCAPE_MINI_LYRICS = "landscape_mini_lyrics"

        // USB DAC / bit-perfect audio
        const val KEY_USB_BIT_PERFECT = "usb_bit_perfect_enabled"
        const val KEY_USB_ROUTE_ALL_AUDIO = "usb_route_all_audio"
        /** STREAM_MUSIC volume saved BEFORE forcing the maximum in bit-perfect mode (-1 = not forced). */
        const val KEY_USB_SAVED_VOLUME_INDEX = "usb_saved_volume_index"
        const val KEY_USB_FORCE_MAX_VOLUME = "usb_force_max_volume"
        const val KEY_USB_SHOW_STATUS = "usb_show_status_badge"
        const val KEY_DAP_AAUDIO_EXCLUSIVE = "dap_aaudio_exclusive"
        const val KEY_USB_DSD_OVER_PCM = "usb_dsd_over_pcm"
    }

    private fun getSafeFloat(key: String, default: Float): Float {
        return try {
            prefs.getFloat(key, default)
        } catch (_: ClassCastException) {
            try {
                val fallback = prefs.getInt(key, default.toInt()).toFloat()
                prefs.edit { putFloat(key, fallback) }
                fallback
            } catch (_: Exception) {
                default
            }
        }
    }

    fun isSyncDisclaimerDismissed(): Boolean = prefs.getBoolean(KEY_SYNC_DISCLAIMER_DISMISSED, false)
    fun setSyncDisclaimerDismissed(dismissed: Boolean) = prefs.edit { putBoolean(KEY_SYNC_DISCLAIMER_DISMISSED, dismissed) }

    /** Whether the playlists the user made are shared with paired devices. */
    fun getSyncPlaylistsEnabled(): Boolean = prefs.getBoolean("sync_playlists_enabled", true)
    fun setSyncPlaylistsEnabled(enabled: Boolean) = prefs.edit { putBoolean("sync_playlists_enabled", enabled) }

    fun getSyncLikesEnabled(): Boolean = prefs.getBoolean(KEY_SYNC_LIKES, true)
    fun setSyncLikesEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_SYNC_LIKES, enabled) }

    fun getBetaUpdatesEnabled(): Boolean = prefs.getBoolean(KEY_BETA_UPDATES_ENABLED, false)
    fun setBetaUpdatesEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_BETA_UPDATES_ENABLED, enabled) }

    fun getCrossfadeEnabled(): Boolean = prefs.getBoolean(KEY_CROSSFADE_ENABLED, false) || getAutomixEnabled()
    fun setCrossfadeEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_CROSSFADE_ENABLED, enabled) }

    fun getExplorerGridLayout(): Boolean = prefs.getBoolean(KEY_EXPLORER_GRID_LAYOUT, true)
    fun setExplorerGridLayout(enabled: Boolean) = prefs.edit { putBoolean(KEY_EXPLORER_GRID_LAYOUT, enabled) }

    fun getLibraryCategoryLayout(): LibraryCategoryLayout {
        val raw = prefs.getString(KEY_LIBRARY_CATEGORY_LAYOUT, null)
        return LibraryCategoryLayout.fromString(raw)
    }

    fun setLibraryCategoryLayout(layout: LibraryCategoryLayout) {
        prefs.edit { putString(KEY_LIBRARY_CATEGORY_LAYOUT, layout.name) }
    }

    fun libraryCategoryLayoutFlow(): Flow<LibraryCategoryLayout> = callbackFlow {
        trySend(getLibraryCategoryLayout())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LIBRARY_CATEGORY_LAYOUT) {
                trySend(getLibraryCategoryLayout())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // ─── AI music detection prefs ─────────────────────────────────────────────

    /** Auto-skip tracks detected as AI-generated (P(AI) ≥ threshold). Default: off. */
    var aiAutoSkip: Boolean
        get() = prefs.getBoolean(KEY_AI_AUTO_SKIP, false)
        set(value) = prefs.edit { putBoolean(KEY_AI_AUTO_SKIP, value) }

    /**
     * When [aiAutoSkip] is true, also add the track to the block list so it
     * never reappears in queues or recommendations. Default: false.
     */
    var aiAutoBlock: Boolean
        get() = prefs.getBoolean(KEY_AI_AUTO_BLOCK, false)
        set(value) = prefs.edit { putBoolean(KEY_AI_AUTO_BLOCK, value) }

    /** Never auto-skip tracks that the user has liked / saved to favorites. Default: true. */
    var aiSpareFavorites: Boolean
        get() = prefs.getBoolean(KEY_AI_SPARE_FAVORITES, true)
        set(value) = prefs.edit { putBoolean(KEY_AI_SPARE_FAVORITES, value) }

    /** P(AI) threshold above which a track is considered AI-generated. Range [0.5, 0.95]. Default: 0.85 (85% Strict). */
    var aiScoreThreshold: Float
        get() = getSafeFloat(KEY_AI_SCORE_THRESHOLD, 0.85f).coerceIn(0.5f, 0.95f)
        set(value) = prefs.edit { putFloat(KEY_AI_SCORE_THRESHOLD, value.coerceIn(0.5f, 0.95f)) }

    /** Show AI detection badge in the player during playback. Default: false. */
    var aiShowBadge: Boolean
        get() = prefs.getBoolean(KEY_AI_SHOW_BADGE, false)
        set(value) = prefs.edit { putBoolean(KEY_AI_SHOW_BADGE, value) }

    /** Also show the badge when track is classified as human music. Default: true. */
    var aiShowHumanBadge: Boolean
        get() = prefs.getBoolean(KEY_AI_SHOW_HUMAN_BADGE, true)
        set(value) = prefs.edit { putBoolean(KEY_AI_SHOW_HUMAN_BADGE, value) }

    /** Audio duration analyzed before classifying AI music (1s or 4s). Default: ACCURATE (4s). */
    var aiDetectionWindow: AiDetectionWindow
        get() = AiDetectionWindow.fromId(prefs.getString(KEY_AI_DETECTION_WINDOW, AiDetectionWindow.ACCURATE.id))
        set(value) = prefs.edit { putString(KEY_AI_DETECTION_WINDOW, value.id) }

    fun getCrossfadeDuration(): Int = prefs.getInt(KEY_CROSSFADE_DURATION, 5)
    fun setCrossfadeDuration(seconds: Int) = prefs.edit { putInt(KEY_CROSSFADE_DURATION, seconds.coerceIn(1, 12)) }

    fun getCrossfadeGapless(): Boolean = prefs.getBoolean(KEY_CROSSFADE_GAPLESS, true)
    fun setCrossfadeGapless(enabled: Boolean) = prefs.edit { putBoolean(KEY_CROSSFADE_GAPLESS, enabled) }

    fun getCrossfadeIndicatorEnabled(): Boolean = prefs.getBoolean(KEY_CROSSFADE_INDICATOR, false)
    fun setCrossfadeIndicatorEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_CROSSFADE_INDICATOR, enabled) }

    fun getAutomixEnabled(): Boolean = prefs.getBoolean(KEY_AUTOMIX_ENABLED, false)
    fun setAutomixEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_AUTOMIX_ENABLED, enabled)
            if (enabled) {
                putBoolean(KEY_CROSSFADE_ENABLED, true)
            } else {
                putBoolean(KEY_AUTOMIX_DEBUG_OVERLAY, false)
            }
        }
    }

    fun getAutomixDebugOverlayEnabled(): Boolean =
        getAutomixEnabled() && prefs.getBoolean(KEY_AUTOMIX_DEBUG_OVERLAY, false)
    fun setAutomixDebugOverlayEnabled(enabled: Boolean) =
        prefs.edit { putBoolean(KEY_AUTOMIX_DEBUG_OVERLAY, enabled && getAutomixEnabled()) }

    fun getAutomixTempoMatchEnabled(): Boolean = prefs.getBoolean(KEY_AUTOMIX_TEMPO_MATCH, true)
    fun setAutomixTempoMatchEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOMIX_TEMPO_MATCH, enabled) }

    fun getAutomixHarmonicMixEnabled(): Boolean = prefs.getBoolean(KEY_AUTOMIX_HARMONIC_MIX, true)
    fun setAutomixHarmonicMixEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOMIX_HARMONIC_MIX, enabled) }

    fun getAutomixDynamicMixPointsEnabled(): Boolean = prefs.getBoolean(KEY_AUTOMIX_DYNAMIC_MIX_POINTS, true)
    fun setAutomixDynamicMixPointsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOMIX_DYNAMIC_MIX_POINTS, enabled) }

    fun getAutomixBassDuckingEnabled(): Boolean = prefs.getBoolean(KEY_AUTOMIX_BASS_DUCKING, true)
    fun setAutomixBassDuckingEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOMIX_BASS_DUCKING, enabled) }

    fun getAutomixOverlapMode(): Int = prefs.getInt(KEY_AUTOMIX_OVERLAP_MODE, AUTOMIX_OVERLAP_AUTO)
    fun setAutomixOverlapMode(mode: Int) = prefs.edit { putInt(KEY_AUTOMIX_OVERLAP_MODE, mode) }

    fun getAutomixOverlapCustomSec(): Int = prefs.getInt(KEY_AUTOMIX_OVERLAP_CUSTOM_SEC, 8)
    fun setAutomixOverlapCustomSec(seconds: Int) = prefs.edit { putInt(KEY_AUTOMIX_OVERLAP_CUSTOM_SEC, seconds.coerceIn(1, 30)) }

    fun getAutomixStartOffsetMode(): Int = prefs.getInt(KEY_AUTOMIX_START_OFFSET_MODE, AUTOMIX_START_OFFSET_AUTO)
    fun setAutomixStartOffsetMode(mode: Int) = prefs.edit { putInt(KEY_AUTOMIX_START_OFFSET_MODE, mode) }

    fun getAutomixStartOffsetCustomSec(): Int = prefs.getInt(KEY_AUTOMIX_START_OFFSET_CUSTOM_SEC, 10)
    fun setAutomixStartOffsetCustomSec(seconds: Int) = prefs.edit { putInt(KEY_AUTOMIX_START_OFFSET_CUSTOM_SEC, seconds.coerceIn(0, 60)) }

    fun getAutomixIndicatorEnabled(): Boolean = prefs.getBoolean(KEY_AUTOMIX_INDICATOR, false)
    fun setAutomixIndicatorEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOMIX_INDICATOR, enabled) }

    fun getDjFlowEnabled(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_ENABLED, false)
    fun setDjFlowEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_ENABLED, enabled) }

    fun getDjFlowEnergyMode(): String = prefs.getString(KEY_DJ_FLOW_ENERGY_MODE, "HOLD") ?: "HOLD"
    fun setDjFlowEnergyMode(mode: String) = prefs.edit { putString(KEY_DJ_FLOW_ENERGY_MODE, mode) }

    fun getDjFlowAutonomousEnabled(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_AUTONOMOUS_ENABLED, true)
    fun setDjFlowAutonomousEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_AUTONOMOUS_ENABLED, enabled) }

    fun getDjFlowConstantEnergy(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_CONSTANT_ENERGY, true)
    fun setDjFlowConstantEnergy(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_CONSTANT_ENERGY, enabled) }

    fun getDjFlowAutoReorder(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_AUTO_REORDER, true)
    fun setDjFlowAutoReorder(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_AUTO_REORDER, enabled) }

    fun getDjFlowLoopExtension(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_LOOP_EXTENSION, false)
    fun setDjFlowLoopExtension(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_LOOP_EXTENSION, enabled) }

    fun getDjFlowLoopBeats(): Int = prefs.getInt(KEY_DJ_FLOW_LOOP_BEATS, 8)
    fun setDjFlowLoopBeats(beats: Int) = prefs.edit { putInt(KEY_DJ_FLOW_LOOP_BEATS, beats) }

    fun getDjFlowInfiniteStream(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_INFINITE_STREAM, true)
    fun setDjFlowInfiniteStream(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_INFINITE_STREAM, enabled) }

    fun getDjFlowCategory(): String = prefs.getString(KEY_DJ_FLOW_CATEGORY, "Meine Likes") ?: "Meine Likes"
    fun setDjFlowCategory(category: String) = prefs.edit { putString(KEY_DJ_FLOW_CATEGORY, category) }

    fun getDjFlowAutoStemCut(): Boolean = prefs.getBoolean(KEY_DJ_FLOW_AUTO_STEM_CUT, true)
    fun setDjFlowAutoStemCut(enabled: Boolean) = prefs.edit { putBoolean(KEY_DJ_FLOW_AUTO_STEM_CUT, enabled) }

    /**
     * The Mix panel's transition preset: the [com.alananasss.kittytune.audio.automix.MixTransitionPresets.MixTransitionStyle]
     * enum name, or "AUTO" (the default) to let the engine decide per pair.
     */
    fun getMixTransitionStyle(): String = prefs.getString(KEY_MIX_TRANSITION_STYLE, "AUTO") ?: "AUTO"
    fun setMixTransitionStyle(style: String) = prefs.edit { putString(KEY_MIX_TRANSITION_STYLE, style) }

    /** The Mix panel's transition length in beats: 0 (follow the automix setting) or 4/8/16/32. */
    fun getMixTransitionBeats(): Int = prefs.getInt(KEY_MIX_TRANSITION_BEATS, 0)
    fun setMixTransitionBeats(beats: Int) = prefs.edit { putInt(KEY_MIX_TRANSITION_BEATS, beats) }

    fun getCustomFontEnabled() = prefs.getBoolean(KEY_CUSTOM_FONT_ENABLED, true)
    fun setCustomFontEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_CUSTOM_FONT_ENABLED, enabled) }

    fun getFontWght() = prefs.getInt(KEY_FONT_WGHT, 400)
    fun setFontWght(value: Int) = prefs.edit { putInt(KEY_FONT_WGHT, value) }

    fun getFontWdth() = getSafeFloat(KEY_FONT_WDTH, 100f)
    fun setFontWdth(value: Float) = prefs.edit { putFloat(KEY_FONT_WDTH, value) }

    fun getFontSlnt() = getSafeFloat(KEY_FONT_SLNT, 0f)
    fun setFontSlnt(value: Float) = prefs.edit { putFloat(KEY_FONT_SLNT, value) }

    fun getFontRond() = getSafeFloat(KEY_FONT_ROND, 0f)
    fun setFontRond(value: Float) = prefs.edit { putFloat(KEY_FONT_ROND, value) }

    fun getFontGrad() = getSafeFloat(KEY_FONT_GRAD, 0f)
    fun setFontGrad(value: Float) = prefs.edit { putFloat(KEY_FONT_GRAD, value) }

    fun getFontOpsz() = getSafeFloat(KEY_FONT_OPSZ, 14f)
    fun setFontOpsz(value: Float) = prefs.edit { putFloat(KEY_FONT_OPSZ, value) }

    fun getDiscordStatusDisplay(): DiscordStatusDisplay {
        val name = prefs.getString(KEY_DISCORD_STATUS_DISPLAY, DiscordStatusDisplay.ACTIVITY.name)
        return try {
            DiscordStatusDisplay.valueOf(name!!)
        } catch (_: Exception) {
            DiscordStatusDisplay.ACTIVITY
        }
    }

    fun setDiscordStatusDisplay(display: DiscordStatusDisplay) {
        prefs.edit { putString(KEY_DISCORD_STATUS_DISPLAY, display.name) }
    }

    fun getDiscordToken(): String? = prefs.getString(KEY_DISCORD_TOKEN, null)
    fun setDiscordToken(token: String?) {
        prefs.edit { putString(KEY_DISCORD_TOKEN, token) }
    }

    fun getDiscordUsername(): String? = prefs.getString(KEY_DISCORD_USERNAME, null)
    fun setDiscordUsername(username: String?) {
        prefs.edit { putString(KEY_DISCORD_USERNAME, username) }
    }

    fun getDiscordAvatarUrl(): String? = prefs.getString(KEY_DISCORD_AVATAR_URL, null)
    fun setDiscordAvatarUrl(avatarUrl: String?) {
        prefs.edit {
            if (!avatarUrl.isNullOrBlank()) putString(KEY_DISCORD_AVATAR_URL, avatarUrl)
            else remove(KEY_DISCORD_AVATAR_URL)
        }
    }

    fun getDiscordRpcEnabled(): Boolean = prefs.getBoolean(KEY_DISCORD_ENABLED, true)
    fun setDiscordRpcEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DISCORD_ENABLED, enabled) }

    fun getDiscordListenAlongEnabled(): Boolean = prefs.getBoolean(KEY_DISCORD_LISTEN_ALONG, true)
    fun setDiscordListenAlongEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DISCORD_LISTEN_ALONG, enabled) }

    fun getDiscordAutoLiveEnabled(): Boolean = prefs.getBoolean(KEY_DISCORD_AUTO_LIVE, false)
    fun setDiscordAutoLiveEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DISCORD_AUTO_LIVE, enabled) }

    internal fun getDiscordPresenceOption(option: DiscordPresenceOption): Boolean =
        prefs.getBoolean(option.preferenceKey, option.default)

    internal fun setDiscordPresenceOption(option: DiscordPresenceOption, enabled: Boolean) =
        prefs.edit { putBoolean(option.preferenceKey, enabled) }

    internal fun discordPresenceChanges(): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("discord_") ||
                getDiscordPresenceOption(DiscordPresenceOption.EFFECTS) && (key == KEY_EFFECTS || key == KEY_EQUALIZER_STATE)
            ) {
                trySend(Unit)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getDiscordAssetLogo(): String? = prefs.getString(KEY_DISCORD_ASSET_LOGO, null)
    fun setDiscordAssetLogo(assetId: String?) {
        prefs.edit { putString(KEY_DISCORD_ASSET_LOGO, assetId) }
    }

    fun getInlineLyricsEnabled(): Boolean = prefs.getBoolean(KEY_INLINE_LYRICS, false)
    fun setInlineLyricsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_INLINE_LYRICS, enabled) }

    fun getLyricsUnderCoverEnabled(): Boolean = prefs.getBoolean(KEY_LYRICS_UNDER_COVER_ENABLED, true)
    fun setLyricsUnderCoverEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_LYRICS_UNDER_COVER_ENABLED, enabled) }

    fun getLyricsMultiStateToggle(): Boolean = prefs.getBoolean(KEY_LYRICS_MULTI_STATE_TOGGLE, true)
    fun setLyricsMultiStateToggle(enabled: Boolean) = prefs.edit { putBoolean(KEY_LYRICS_MULTI_STATE_TOGGLE, enabled) }

    fun getLyricsUnderCoverPlacement(): LyricsUnderCoverPlacement {
        val name = prefs.getString(KEY_LYRICS_UNDER_COVER_PLACEMENT, LyricsUnderCoverPlacement.REPLACE_TITLE_ARTIST.name)
        return runCatching { LyricsUnderCoverPlacement.valueOf(name ?: "") }.getOrDefault(LyricsUnderCoverPlacement.REPLACE_TITLE_ARTIST)
    }
    fun setLyricsUnderCoverPlacement(placement: LyricsUnderCoverPlacement) =
        prefs.edit { putString(KEY_LYRICS_UNDER_COVER_PLACEMENT, placement.name) }

    fun getInlineLyricsSide(): InlineLyricsSide {
        val name = prefs.getString(KEY_INLINE_LYRICS_SIDE, InlineLyricsSide.RIGHT.name)
        return runCatching { InlineLyricsSide.valueOf(name ?: "") }.getOrDefault(InlineLyricsSide.RIGHT)
    }
    fun setInlineLyricsSide(side: InlineLyricsSide) =
        prefs.edit { putString(KEY_INLINE_LYRICS_SIDE, side.name) }

    fun getLyricsUnderCoverAlwaysVisible(): Boolean = prefs.getBoolean(KEY_LYRICS_UNDER_COVER_ALWAYS_VISIBLE, false)
    fun setLyricsUnderCoverAlwaysVisible(enabled: Boolean) = prefs.edit { putBoolean(KEY_LYRICS_UNDER_COVER_ALWAYS_VISIBLE, enabled) }

    fun getShowLyricsButtonEnabled(): Boolean = prefs.getBoolean(KEY_SHOW_LYRICS_BUTTON, true)
    fun setShowLyricsButtonEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_LYRICS_BUTTON, enabled) }

    /**
     * Which code style the share card uses: 0 automatic, 1 solid, 2 halftone.
     *
     * Automatic is the default because the choice turns on something the listener cannot see -
     * whether the artwork has room for a forced dot in both directions - but it stays a choice,
     * since someone sharing a code they will scan themselves values the robust style, and
     * someone posting a picture values the cover.
     */
    fun getShareCardCodeMode(): Int = prefs.getInt(KEY_SHARE_CARD_CODE, 0)
    fun setShareCardCodeMode(mode: Int) = prefs.edit { putInt(KEY_SHARE_CARD_CODE, mode) }

    fun getYouTubeFallbackEnabled(): Boolean = prefs.getBoolean(KEY_YOUTUBE_FALLBACK, true)
    fun setYouTubeFallbackEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_YOUTUBE_FALLBACK, enabled) }

    fun getHideYoutubeVideos(): Boolean = prefs.getBoolean(KEY_HIDE_YOUTUBE_VIDEOS, true)
    fun setHideYoutubeVideos(enabled: Boolean) = prefs.edit { putBoolean(KEY_HIDE_YOUTUBE_VIDEOS, enabled) }

    // ── YouTube content filters, split from the old combined switch ──
    /** Legacy migration: the old single switch hid both at once, so it seeds both new keys. */
    private fun youtubeSplitSeeded(): Boolean = prefs.contains(KEY_HIDE_VIDEO_SONGS) || prefs.contains(KEY_HIDE_YOUTUBE_SHORTS)

    fun getHideVideoSongs(): Boolean {
        if (youtubeSplitSeeded()) return prefs.getBoolean(KEY_HIDE_VIDEO_SONGS, true)
        return getHideYoutubeVideos()
    }

    fun setHideVideoSongs(enabled: Boolean) = prefs.edit { putBoolean(KEY_HIDE_VIDEO_SONGS, enabled) }

    fun getHideYoutubeShorts(): Boolean {
        if (youtubeSplitSeeded()) return prefs.getBoolean(KEY_HIDE_YOUTUBE_SHORTS, true)
        return getHideYoutubeVideos()
    }

    fun setHideYoutubeShorts(enabled: Boolean) = prefs.edit { putBoolean(KEY_HIDE_YOUTUBE_SHORTS, enabled) }

    // ── Ported feature accessors ──────────────────────────────────────────────────

    fun getLyricsLineAnimation(): LyricsLineAnimation {
        if (!prefs.getBoolean(KEY_LYRICS_LINE_ANIMATION_FORCE_DISABLED, false)) {
            prefs.edit {
                putString(KEY_LYRICS_LINE_ANIMATION, LyricsLineAnimation.FADE.name)
                putBoolean(KEY_LYRICS_LINE_ANIMATION_FORCE_DISABLED, true)
            }
            return LyricsLineAnimation.FADE
        }
        val name = prefs.getString(KEY_LYRICS_LINE_ANIMATION, LyricsLineAnimation.FADE.name)
        return runCatching { LyricsLineAnimation.valueOf(name!!) }.getOrDefault(LyricsLineAnimation.FADE)
    }

    fun setLyricsLineAnimation(style: LyricsLineAnimation) = prefs.edit { putString(KEY_LYRICS_LINE_ANIMATION, style.name) }

    /** The line-by-line fill (wipe) as a plain on/off toggle: on = wipe, off = plain line swap. */
    fun getLyricsSweepEnabled(): Boolean = getLyricsLineAnimation() == LyricsLineAnimation.SWEEP

    fun setLyricsSweepEnabled(enabled: Boolean) = setLyricsLineAnimation(if (enabled) LyricsLineAnimation.SWEEP else LyricsLineAnimation.FADE)

    fun getInstrumentalIndicatorStyle(): InstrumentalIndicatorStyle {
        return InstrumentalIndicatorStyle.fromString(prefs.getString(KEY_INSTRUMENTAL_INDICATOR, InstrumentalIndicatorStyle.DOTS.name))
    }

    fun setInstrumentalIndicatorStyle(style: InstrumentalIndicatorStyle) = prefs.edit { putString(KEY_INSTRUMENTAL_INDICATOR, style.name) }

    fun getTabletNavPlacement(): TabletNavPlacement {
        val name = prefs.getString(KEY_TABLET_NAV_PLACEMENT, null)
        return TabletNavPlacement.entries.firstOrNull { it.name == name } ?: TabletNavPlacement.CLASSIC_DOCK
    }

    fun setTabletNavPlacement(placement: TabletNavPlacement) {
        val sidePlayerEnabled = getTabletSidePlayerEnabled()
        prefs.edit {
            putString(KEY_TABLET_NAV_PLACEMENT, placement.name)
            putBoolean(KEY_TABLET_SIDE_PLAYER, sidePlayerEnabled)
        }
    }

    fun getTabletSidePlayerEnabled(): Boolean =
        prefs.getBoolean(KEY_TABLET_SIDE_PLAYER, getTabletNavPlacement() == TabletNavPlacement.CLASSIC_DOCK)

    fun setTabletSidePlayerEnabled(enabled: Boolean) =
        prefs.edit { putBoolean(KEY_TABLET_SIDE_PLAYER, enabled) }

    fun tabletSidePlayerFlow(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TABLET_SIDE_PLAYER || key == KEY_TABLET_NAV_PLACEMENT) {
                trySend(getTabletSidePlayerEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getTabletSidePlayerEnabled())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun tabletNavPlacementFlow(): Flow<TabletNavPlacement> = callbackFlow {
        trySend(getTabletNavPlacement())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TABLET_NAV_PLACEMENT) trySend(getTabletNavPlacement())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** True = icons only (no labels in either bar style). */
    fun getNavHideLabels(): Boolean = prefs.getBoolean(KEY_NAV_HIDE_LABELS, false)
    fun setNavHideLabels(hidden: Boolean) = prefs.edit { putBoolean(KEY_NAV_HIDE_LABELS, hidden) }

    fun navHideLabelsFlow(): Flow<Boolean> = callbackFlow {
        trySend(getNavHideLabels())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_NAV_HIDE_LABELS) trySend(getNavHideLabels())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getMiniPlayerStyle(): MiniPlayerStyle = MiniPlayerStyle.fromString(prefs.getString(KEY_MINI_PLAYER_STYLE, MiniPlayerStyle.CLASSIC.name))
    fun setMiniPlayerStyle(style: MiniPlayerStyle) = prefs.edit { putString(KEY_MINI_PLAYER_STYLE, style.name) }

    fun miniPlayerStyleFlow(): Flow<MiniPlayerStyle> = callbackFlow {
        trySend(getMiniPlayerStyle())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_STYLE) trySend(getMiniPlayerStyle())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /**
     * The two previous builds stored the classic look as choices instead of toggles: the oldest as
     * ONE of three fixed modes, the last one as three three-choice settings. The first read after an
     * upgrade maps whatever is stored onto the three toggles, drops the stale keys and never runs
     * again: COVER_LEFT -> cover shown, COVER_BACKGROUND -> cover as background, PROGRESS_FILL ->
     * hidden cover + fill; the intermediate choices map directly (hidden artwork -> off, fill -> on).
     */
    private fun migrateLegacyClassicLook() = synchronized(prefs) {
        if (prefs.getBoolean(KEY_MINI_PLAYER_CLASSIC_MIGRATED, false)) return@synchronized
        val legacyMode = prefs.getString(LEGACY_KEY_MINI_PLAYER_CLASSIC_MODE, null)
        val legacyCover = prefs.getString(LEGACY_KEY_MINI_PLAYER_CLASSIC_COVER, null)
        val legacyProgress = prefs.getString(LEGACY_KEY_MINI_PLAYER_CLASSIC_PROGRESS, null)
        val (showCover, background, fill) = when (legacyMode) {
            "COVER_BACKGROUND" -> Triple(true, true, false)
            "PROGRESS_FILL" -> Triple(false, false, true)
            "COVER_LEFT" -> Triple(true, false, false)
            else -> Triple(
                legacyCover != "HIDDEN",
                legacyCover == "BACKGROUND",
                legacyProgress == "FILL",
            )
        }
        prefs.edit {
            if (!prefs.contains(KEY_MINI_PLAYER_CLASSIC_SHOW_COVER)) {
                putBoolean(KEY_MINI_PLAYER_CLASSIC_SHOW_COVER, showCover)
            }
            if (!prefs.contains(KEY_MINI_PLAYER_CLASSIC_COVER_AS_BACKGROUND)) {
                putBoolean(KEY_MINI_PLAYER_CLASSIC_COVER_AS_BACKGROUND, background)
            }
            if (!prefs.contains(KEY_MINI_PLAYER_CLASSIC_PROGRESS_FILL)) {
                putBoolean(KEY_MINI_PLAYER_CLASSIC_PROGRESS_FILL, fill)
            }
            remove(LEGACY_KEY_MINI_PLAYER_CLASSIC_MODE)
            remove(LEGACY_KEY_MINI_PLAYER_CLASSIC_COVER)
            remove(LEGACY_KEY_MINI_PLAYER_CLASSIC_PROGRESS)
            putBoolean(KEY_MINI_PLAYER_CLASSIC_MIGRATED, true)
        }
    }

    /** A small artwork sits on the left of the strip; off, the title takes the full width. */
    fun getMiniPlayerClassicShowCover(): Boolean {
        migrateLegacyClassicLook()
        return prefs.getBoolean(KEY_MINI_PLAYER_CLASSIC_SHOW_COVER, true)
    }

    fun setMiniPlayerClassicShowCover(value: Boolean) = prefs.edit { putBoolean(KEY_MINI_PLAYER_CLASSIC_SHOW_COVER, value) }

    fun miniPlayerClassicShowCoverFlow(): Flow<Boolean> = callbackFlow {
        trySend(getMiniPlayerClassicShowCover())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_CLASSIC_SHOW_COVER) trySend(getMiniPlayerClassicShowCover())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** The artwork stretches across the whole strip behind the title, white text over a scrim. */
    fun getMiniPlayerClassicCoverAsBackground(): Boolean {
        migrateLegacyClassicLook()
        return prefs.getBoolean(KEY_MINI_PLAYER_CLASSIC_COVER_AS_BACKGROUND, false)
    }

    fun setMiniPlayerClassicCoverAsBackground(value: Boolean) = prefs.edit { putBoolean(KEY_MINI_PLAYER_CLASSIC_COVER_AS_BACKGROUND, value) }

    fun miniPlayerClassicCoverAsBackgroundFlow(): Flow<Boolean> = callbackFlow {
        trySend(getMiniPlayerClassicCoverAsBackground())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_CLASSIC_COVER_AS_BACKGROUND) trySend(getMiniPlayerClassicCoverAsBackground())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** The song time as a fill sweeping across the strip; off, the familiar 2 dp progress line. */
    fun getMiniPlayerClassicProgressFill(): Boolean {
        migrateLegacyClassicLook()
        return prefs.getBoolean(KEY_MINI_PLAYER_CLASSIC_PROGRESS_FILL, false)
    }

    fun setMiniPlayerClassicProgressFill(value: Boolean) = prefs.edit { putBoolean(KEY_MINI_PLAYER_CLASSIC_PROGRESS_FILL, value) }

    fun miniPlayerClassicProgressFillFlow(): Flow<Boolean> = callbackFlow {
        trySend(getMiniPlayerClassicProgressFill())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_CLASSIC_PROGRESS_FILL) trySend(getMiniPlayerClassicProgressFill())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getMiniPlayerBackgroundStyle(): MiniPlayerBackgroundStyle =
        MiniPlayerBackgroundStyle.fromString(prefs.getString(KEY_MINI_PLAYER_BACKGROUND, MiniPlayerBackgroundStyle.SOLID.name))

    fun setMiniPlayerBackgroundStyle(style: MiniPlayerBackgroundStyle) = prefs.edit { putString(KEY_MINI_PLAYER_BACKGROUND, style.name) }

    fun miniPlayerBackgroundStyleFlow(): Flow<MiniPlayerBackgroundStyle> = callbackFlow {
        trySend(getMiniPlayerBackgroundStyle())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_BACKGROUND) trySend(getMiniPlayerBackgroundStyle())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getMiniPlayerVerticalGesture(): MiniPlayerVerticalGesture {
        val name = prefs.getString(KEY_MINI_PLAYER_VERTICAL_GESTURE, MiniPlayerVerticalGesture.CLOSE.name)
        return runCatching { MiniPlayerVerticalGesture.valueOf(name!!) }.getOrDefault(MiniPlayerVerticalGesture.CLOSE)
    }

    fun setMiniPlayerVerticalGesture(mode: MiniPlayerVerticalGesture) = prefs.edit { putString(KEY_MINI_PLAYER_VERTICAL_GESTURE, mode.name) }

    fun miniPlayerVerticalGestureFlow(): Flow<MiniPlayerVerticalGesture> = callbackFlow {
        trySend(getMiniPlayerVerticalGesture())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_VERTICAL_GESTURE) trySend(getMiniPlayerVerticalGesture())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** Modern mini player only: horizontal swipe switches tracks. */
    fun getMiniPlayerSwipeTrack(): Boolean = prefs.getBoolean(KEY_MINI_PLAYER_SWIPE_TRACK, true)
    fun setMiniPlayerSwipeTrack(on: Boolean) = prefs.edit { putBoolean(KEY_MINI_PLAYER_SWIPE_TRACK, on) }

    fun miniPlayerSwipeTrackFlow(): Flow<Boolean> = callbackFlow {
        trySend(getMiniPlayerSwipeTrack())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_SWIPE_TRACK) trySend(getMiniPlayerSwipeTrack())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** Modern mini player only: previous / next buttons around play/pause. */
    fun getMiniPlayerShowTrackButtons(): Boolean = prefs.getBoolean(KEY_MINI_PLAYER_SHOW_TRACK_BUTTONS, true)
    fun setMiniPlayerShowTrackButtons(on: Boolean) = prefs.edit { putBoolean(KEY_MINI_PLAYER_SHOW_TRACK_BUTTONS, on) }

    fun miniPlayerShowTrackButtonsFlow(): Flow<Boolean> = callbackFlow {
        trySend(getMiniPlayerShowTrackButtons())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_SHOW_TRACK_BUTTONS) trySend(getMiniPlayerShowTrackButtons())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** Modern mini player only: WIDE pill or the narrower centered mini pill. */
    fun getMiniPlayerWidth(): MiniPlayerWidth = MiniPlayerWidth.fromString(prefs.getString(KEY_MINI_PLAYER_WIDTH, MiniPlayerWidth.WIDE.name))
    fun setMiniPlayerWidth(width: MiniPlayerWidth) = prefs.edit { putString(KEY_MINI_PLAYER_WIDTH, width.name) }

    fun miniPlayerWidthFlow(): Flow<MiniPlayerWidth> = callbackFlow {
        trySend(getMiniPlayerWidth())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_WIDTH) trySend(getMiniPlayerWidth())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getWavyPlayPauseButton(): Boolean = prefs.getBoolean(KEY_WAVY_PLAY_PAUSE, true)
    fun setWavyPlayPauseButton(enabled: Boolean) = prefs.edit { putBoolean(KEY_WAVY_PLAY_PAUSE, enabled) }

    fun wavyPlayPauseFlow(): Flow<Boolean> = callbackFlow {
        trySend(getWavyPlayPauseButton())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_WAVY_PLAY_PAUSE) trySend(getWavyPlayPauseButton())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getShowCodecOnPlayer(): Boolean = prefs.getBoolean(KEY_SHOW_CODEC_ON_PLAYER, false)
    fun showCodecOnPlayerFlow(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_CODEC_ON_PLAYER) trySend(getShowCodecOnPlayer())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getShowCodecOnPlayer())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun setShowCodecOnPlayer(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_CODEC_ON_PLAYER, enabled) }

    fun getSkipSilence(): Boolean = prefs.getBoolean(KEY_SKIP_SILENCE, false)
    fun setSkipSilence(enabled: Boolean) = prefs.edit { putBoolean(KEY_SKIP_SILENCE, enabled) }

    fun getInstantSkipSilence(): Boolean = prefs.getBoolean(KEY_INSTANT_SKIP_SILENCE, false)
    fun setInstantSkipSilence(enabled: Boolean) = prefs.edit { putBoolean(KEY_INSTANT_SKIP_SILENCE, enabled) }

    fun getResumeOnBluetoothConnect(): Boolean = prefs.getBoolean(KEY_RESUME_ON_BLUETOOTH, false)
    fun setResumeOnBluetoothConnect(enabled: Boolean) = prefs.edit { putBoolean(KEY_RESUME_ON_BLUETOOTH, enabled) }

    fun getPauseOnMute(): Boolean = prefs.getBoolean(KEY_PAUSE_ON_MUTE, false)
    fun setPauseOnMute(enabled: Boolean) = prefs.edit { putBoolean(KEY_PAUSE_ON_MUTE, enabled) }

    fun getResumeOnUnmute(): Boolean = prefs.getBoolean(KEY_RESUME_ON_UNMUTE, true)
    fun setResumeOnUnmute(enabled: Boolean) = prefs.edit { putBoolean(KEY_RESUME_ON_UNMUTE, enabled) }

    fun getPauseOnAudioFocusLoss(): Boolean = prefs.getBoolean(KEY_PAUSE_ON_AUDIO_FOCUS_LOSS, true)
    fun setPauseOnAudioFocusLoss(enabled: Boolean) = prefs.edit { putBoolean(KEY_PAUSE_ON_AUDIO_FOCUS_LOSS, enabled) }

    fun pauseOnAudioFocusLossFlow(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_PAUSE_ON_AUDIO_FOCUS_LOSS || key == null) trySend(getPauseOnAudioFocusLoss())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getPauseOnAudioFocusLoss())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getKeepScreenOn(): Boolean = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
    fun setKeepScreenOn(enabled: Boolean) = prefs.edit { putBoolean(KEY_KEEP_SCREEN_ON, enabled) }

    fun getPauseListenHistory(): Boolean = prefs.getBoolean(KEY_PAUSE_LISTEN_HISTORY, false)
    fun setPauseListenHistory(enabled: Boolean) = prefs.edit { putBoolean(KEY_PAUSE_LISTEN_HISTORY, enabled) }

    fun pauseListenHistoryFlow(): Flow<Boolean> = callbackFlow {
        trySend(getPauseListenHistory())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_PAUSE_LISTEN_HISTORY) trySend(getPauseListenHistory())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getPauseSearchHistory(): Boolean = prefs.getBoolean(KEY_PAUSE_SEARCH_HISTORY, false)
    fun setPauseSearchHistory(enabled: Boolean) = prefs.edit { putBoolean(KEY_PAUSE_SEARCH_HISTORY, enabled) }

    fun getAlbumReleaseDateDisplay(): ReleaseDateDisplay {
        val name = prefs.getString(KEY_ALBUM_RELEASE_DATE, ReleaseDateDisplay.SHORT.name)
        return runCatching { ReleaseDateDisplay.valueOf(name!!) }.getOrDefault(ReleaseDateDisplay.SHORT)
    }

    fun setAlbumReleaseDateDisplay(display: ReleaseDateDisplay) = prefs.edit { putString(KEY_ALBUM_RELEASE_DATE, display.name) }

    fun getAppleMusicInspired(): Boolean = prefs.getBoolean(KEY_APPLE_MUSIC_INSPIRED, true)
    fun setAppleMusicInspired(enabled: Boolean) = prefs.edit { putBoolean(KEY_APPLE_MUSIC_INSPIRED, enabled) }

    fun getHideVolumeSlider(): Boolean = prefs.getBoolean(KEY_HIDE_VOLUME_SLIDER, false)
    fun setHideVolumeSlider(enabled: Boolean) = prefs.edit { putBoolean(KEY_HIDE_VOLUME_SLIDER, enabled) }

     // Apple Music iPad player design (tablet only + landscape mode only).
     // Off by default and toggled with a switch in the player's top-right
     // corner rather than automatically by orientation
     
    fun getAppleMusicTabletLandscapeLayout(): Boolean = prefs.getBoolean(KEY_APPLE_TABLET_LANDSCAPE_LAYOUT, false)
    fun setAppleMusicTabletLandscapeLayout(enabled: Boolean) = prefs.edit { putBoolean(KEY_APPLE_TABLET_LANDSCAPE_LAYOUT, enabled) }

    fun getAppleMusicControlsAlign(): AppleMusicControlsAlign {
        val name = prefs.getString(KEY_APPLE_MUSIC_CONTROLS_ALIGN, AppleMusicControlsAlign.RIGHT.name)
        if (name == "CENTER") return AppleMusicControlsAlign.CENTER_LOW
        return runCatching { AppleMusicControlsAlign.valueOf(name!!) }.getOrDefault(AppleMusicControlsAlign.RIGHT)
    }

    fun setAppleMusicControlsAlign(align: AppleMusicControlsAlign) = prefs.edit { putString(KEY_APPLE_MUSIC_CONTROLS_ALIGN, align.name) }

    fun getAppleMusicPortraitArt(): AppleMusicPortraitArt {
        val name = prefs.getString(KEY_APPLE_MUSIC_PORTRAIT_ART, AppleMusicPortraitArt.FULL_BLEED.name)
        return runCatching { AppleMusicPortraitArt.valueOf(name!!) }.getOrDefault(AppleMusicPortraitArt.FULL_BLEED)
    }

    fun setAppleMusicPortraitArt(style: AppleMusicPortraitArt) = prefs.edit { putString(KEY_APPLE_MUSIC_PORTRAIT_ART, style.name) }

    /**
     * iPad player: cover art in landscape is either "centered" (classic
     * iPad) or "full screen" (the cover fills the entire background). The
     * setting lives in the player personalization's "iPad" design section
     * and applies both there and when the iPad layout is enabled via the
     * tablet icon inside Apple Music.
     */
    fun getAppleTabletCoverMode(): AppleTabletCoverMode {
        val name = prefs.getString(KEY_APPLE_TABLET_COVER_MODE, AppleTabletCoverMode.CENTERED.name)
        return runCatching { AppleTabletCoverMode.valueOf(name!!) }.getOrDefault(AppleTabletCoverMode.CENTERED)
    }

    fun setAppleTabletCoverMode(mode: AppleTabletCoverMode) = prefs.edit { putString(KEY_APPLE_TABLET_COVER_MODE, mode.name) }

    fun getAppleMusicSlot(index: Int): PlayerActionButtonSlot {
        if (index == 0) return PlayerActionButtonSlot.QUEUE
        if (index == 1) return PlayerActionButtonSlot.LYRICS
        val fallback = when (index) {
            2 -> PlayerActionButtonSlot.CONNECT
            3 -> PlayerActionButtonSlot.SLEEP_TIMER
            else -> PlayerActionButtonSlot.NONE
        }
        val name = prefs.getString(KEY_APPLE_MUSIC_SLOT_PREFIX + index, fallback.name)
        return runCatching { PlayerActionButtonSlot.valueOf(name!!) }.getOrDefault(fallback)
    }

    fun setAppleMusicSlot(index: Int, slot: PlayerActionButtonSlot) =
        prefs.edit { putString(KEY_APPLE_MUSIC_SLOT_PREFIX + index, slot.name) }

    fun getLandscapeMiniLyrics(): Boolean = prefs.getBoolean(KEY_LANDSCAPE_MINI_LYRICS, true)
    fun setLandscapeMiniLyrics(enabled: Boolean) = prefs.edit { putBoolean(KEY_LANDSCAPE_MINI_LYRICS, enabled) }

    // ===USB DAC / bit-perfect 
    fun getUsbBitPerfect(): Boolean = prefs.getBoolean(KEY_USB_BIT_PERFECT, false)
    fun setUsbBitPerfect(enabled: Boolean) = prefs.edit { putBoolean(KEY_USB_BIT_PERFECT, enabled) }

    // Persistent copy of the volume: survives swipe-away/LMK/crash while the maximum is forced
    // commit() instead of apply(): the value must land on disk BEFORE the volume is raised
    fun getUsbSavedVolumeIndex(): Int = prefs.getInt(KEY_USB_SAVED_VOLUME_INDEX, -1)
    fun setUsbSavedVolumeIndex(index: Int) {
        prefs.edit(commit = true) { putInt(KEY_USB_SAVED_VOLUME_INDEX, index) }
    }
    fun clearUsbSavedVolumeIndex() {
        prefs.edit(commit = true) { remove(KEY_USB_SAVED_VOLUME_INDEX) }
    }

    fun getUsbForceMaxVolume(): Boolean = prefs.getBoolean(KEY_USB_FORCE_MAX_VOLUME, false)
    fun setUsbForceMaxVolume(enabled: Boolean) = prefs.edit { putBoolean(KEY_USB_FORCE_MAX_VOLUME, enabled) }

    fun getUsbRouteAllAudio(): Boolean = prefs.getBoolean(KEY_USB_ROUTE_ALL_AUDIO, false)
    fun setUsbRouteAllAudio(enabled: Boolean) = prefs.edit { putBoolean(KEY_USB_ROUTE_ALL_AUDIO, enabled) }

    fun getUsbShowStatus(): Boolean = prefs.getBoolean(KEY_USB_SHOW_STATUS, true)
    fun setUsbShowStatus(enabled: Boolean) = prefs.edit { putBoolean(KEY_USB_SHOW_STATUS, enabled) }

    fun getDapAaudioExclusive(): Boolean = prefs.getBoolean(KEY_DAP_AAUDIO_EXCLUSIVE, false)
    fun setDapAaudioExclusive(enabled: Boolean) = prefs.edit { putBoolean(KEY_DAP_AAUDIO_EXCLUSIVE, enabled) }

    fun getUsbDsdOverPcm(): Boolean = prefs.getBoolean(KEY_USB_DSD_OVER_PCM, false)
    fun setUsbDsdOverPcm(enabled: Boolean) = prefs.edit { putBoolean(KEY_USB_DSD_OVER_PCM, enabled) }

    /**
     * Whether the signed-in SoundCloud account holds a Go+ subscription.
     *
     * Cached from `/me` so the stream resolver can tell a track this account is entitled to from
     * one it is not, without a network round trip on every resolve. Absent until the account has
     * been fetched once, which reads as no subscription - the safe direction, since it only means
     * the fallback is preferred over a stream that would have failed anyway.
     */
    fun getSoundCloudGoPlus(): Boolean = prefs.getBoolean(KEY_SC_GO_PLUS, false)
    fun setSoundCloudGoPlus(active: Boolean) = prefs.edit { putBoolean(KEY_SC_GO_PLUS, active) }

    /**
     * Records the tier from a freshly fetched account.
     *
     * Called wherever `/me` is already being loaded, so the resolver knows the tier after
     * ordinary use of the app rather than only once the account screen has been opened. It
     * reads a response that is already in hand and makes no request of its own, and keeping
     * the comparison here means the tier is recognised the same way at every call site.
     */
    fun rememberSoundCloudTier(user: com.alananasss.kittytune.domain.User) {
        setSoundCloudGoPlus(user.consumerPlanTitle == "SoundCloud Go+")
    }

    fun getDownloadDrmStreamsEnabled(): Boolean = prefs.getBoolean(KEY_DOWNLOAD_DRM_STREAMS, true)
    fun setDownloadDrmStreamsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DOWNLOAD_DRM_STREAMS, enabled) }

    fun getAppHapticMode(): com.alananasss.kittytune.audio.haptics.AppHapticMode {
        val raw = prefs.getString(KEY_APP_HAPTIC_MODE, null)
        if (raw != null) return runCatching { com.alananasss.kittytune.audio.haptics.AppHapticMode.valueOf(raw) }.getOrDefault(com.alananasss.kittytune.audio.haptics.AppHapticMode.ENABLED)
        return com.alananasss.kittytune.audio.haptics.AppHapticMode.ENABLED
    }
    fun setAppHapticMode(mode: com.alananasss.kittytune.audio.haptics.AppHapticMode) = prefs.edit { putString(KEY_APP_HAPTIC_MODE, mode.name) }

    fun getHapticsButtons(): Boolean = prefs.getBoolean(KEY_HAPTICS_BUTTONS, true)
    fun setHapticsButtons(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_BUTTONS, enabled) }

    fun getHapticsSliders(): Boolean = prefs.getBoolean(KEY_HAPTICS_SLIDERS, true)
    fun setHapticsSliders(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_SLIDERS, enabled) }

    fun getHapticsEnabled(): Boolean = prefs.getBoolean(KEY_HAPTICS_ENABLED, false)
    fun setHapticsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_ENABLED, enabled) }

    fun getHapticsStrength(): Float = getSafeFloat(KEY_HAPTICS_STRENGTH, 80f)
    fun setHapticsStrength(strength: Float) = prefs.edit { putFloat(KEY_HAPTICS_STRENGTH, strength.coerceIn(0f, 100f)) }

    fun getHapticsPlayPause(): Boolean = prefs.getBoolean(KEY_HAPTICS_PLAY_PAUSE, true)
    fun setHapticsPlayPause(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_PLAY_PAUSE, enabled) }

    fun getHapticsSeek(): Boolean = prefs.getBoolean(KEY_HAPTICS_SEEK, true)
    fun setHapticsSeek(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_SEEK, enabled) }

    fun getHapticsLike(): Boolean = prefs.getBoolean(KEY_HAPTICS_LIKE, true)
    fun setHapticsLike(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_LIKE, enabled) }

    fun getHapticsQueue(): Boolean = prefs.getBoolean(KEY_HAPTICS_QUEUE, true)
    fun setHapticsQueue(enabled: Boolean) = prefs.edit { putBoolean(KEY_HAPTICS_QUEUE, enabled) }

    fun getAutoUpdateEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_UPDATE, true)
    fun setAutoUpdateEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTO_UPDATE, enabled) }

    fun getAchievementPopupsEnabled(): Boolean = prefs.getBoolean(KEY_ACHIEVEMENT_POPUPS, false)
    fun setAchievementPopupsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ACHIEVEMENT_POPUPS, enabled) }

    fun getPreciseSpeedEnabled(): Boolean = prefs.getBoolean(KEY_PRECISE_SPEED, false)
    fun getSpeedDivisions(): Int = when {
        !getPreciseSpeedEnabled() -> 10
        prefs.getBoolean("speed_step_025", false) -> 40
        else -> 20
    }

    fun setSpeedDivisions(divisions: Int) = prefs.edit {
        putBoolean(KEY_PRECISE_SPEED, divisions != 10)
        putBoolean("speed_step_025", divisions == 40)
    }

    fun setPreciseSpeedEnabled(enabled: Boolean) = setSpeedDivisions(if (enabled) 20 else 10)

    fun getRememberSearchFilter(): Boolean = prefs.getBoolean(KEY_REMEMBER_SEARCH_FILTER, false)
    fun setRememberSearchFilter(enabled: Boolean) = prefs.edit { putBoolean(KEY_REMEMBER_SEARCH_FILTER, enabled) }

    fun getLastSearchFilter(): String = prefs.getString(KEY_LAST_SEARCH_FILTER, "ALL") ?: "ALL"
    fun setLastSearchFilter(filterName: String) = prefs.edit { putString(KEY_LAST_SEARCH_FILTER, filterName) }

    fun getVerifiedFilterEnabled(): Boolean = prefs.getBoolean(KEY_VERIFIED_FILTER_ENABLED, false)
    fun setVerifiedFilterEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_VERIFIED_FILTER_ENABLED, enabled) }

    fun verifiedFilterEnabledFlow(): Flow<Boolean> = callbackFlow {
        trySend(getVerifiedFilterEnabled())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_VERIFIED_FILTER_ENABLED) {
                trySend(getVerifiedFilterEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getRecognitionAudioSource(): String = prefs.getString(KEY_RECOGNITION_AUDIO_SOURCE, "MIC") ?: "MIC"
    fun setRecognitionAudioSource(source: String) = prefs.edit { putString(KEY_RECOGNITION_AUDIO_SOURCE, source) }

    fun getAppLanguage(): AppLanguage {
        val code = prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.code)
        return AppLanguage.entries.find { it.code == code } ?: AppLanguage.SYSTEM
    }

    fun setAppLanguage(language: AppLanguage) {
        prefs.edit { putString(KEY_APP_LANGUAGE, language.code) }
    }

    fun getAppIconId(): String = prefs.getString(KEY_APP_ICON, "default") ?: "default"

    fun setAppIconId(id: String) {
        prefs.edit { putString(KEY_APP_ICON, id) }
    }

    fun getLyricsPreferLocal(): Boolean = prefs.getBoolean(KEY_LYRICS_PREFER_LOCAL, false)
    fun setLyricsPreferLocal(enabled: Boolean) = prefs.edit { putBoolean(KEY_LYRICS_PREFER_LOCAL, enabled) }

    fun getPreciseLyricsSearchEnabled(): Boolean = prefs.getBoolean(KEY_PRECISE_LYRICS_SEARCH, true)
    fun setPreciseLyricsSearchEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_PRECISE_LYRICS_SEARCH, enabled) }

    fun getAndroidAutoSyncedLyricsEnabled(): Boolean = prefs.getBoolean(KEY_ANDROID_AUTO_SYNCED_LYRICS, true)
    fun setAndroidAutoSyncedLyricsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ANDROID_AUTO_SYNCED_LYRICS, enabled) }

    fun getAndroidAutoSyncedLyricsFlow(): Flow<Boolean> = callbackFlow {
        trySend(getAndroidAutoSyncedLyricsEnabled())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ANDROID_AUTO_SYNCED_LYRICS) {
                trySend(getAndroidAutoSyncedLyricsEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getAnimatedCoversEnabled(): Boolean = prefs.getBoolean(KEY_ANIMATED_COVERS_ENABLED, true)
    fun setAnimatedCoversEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ANIMATED_COVERS_ENABLED, enabled) }

    fun getAnimatedCoversFlow(): Flow<Boolean> = callbackFlow {
        trySend(getAnimatedCoversEnabled())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ANIMATED_COVERS_ENABLED) {
                trySend(getAnimatedCoversEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** The playing song's music video, without its sound, behind the player. */
    fun getMusicVideoBackgroundEnabled(): Boolean = prefs.getBoolean(KEY_MUSIC_VIDEO_BACKGROUND, false)
    fun setMusicVideoBackgroundEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_MUSIC_VIDEO_BACKGROUND, enabled) }
    fun getMusicVideoBackgroundFlow(): Flow<Boolean> = switchFlow(KEY_MUSIC_VIDEO_BACKGROUND)
    fun getMusicVideoBlurEnabled(): Boolean = prefs.getBoolean(KEY_MUSIC_VIDEO_BLUR, false)
    fun setMusicVideoBlurEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_MUSIC_VIDEO_BLUR, enabled) }
    fun getMusicVideoBlurFlow(): Flow<Boolean> = switchFlow(KEY_MUSIC_VIDEO_BLUR)

    /** A switch that is off until turned on, as it changes. */
    private fun switchFlow(switch: String): Flow<Boolean> = callbackFlow {
        trySend(prefs.getBoolean(switch, false))
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == switch) trySend(prefs.getBoolean(switch, false))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getClipMaxHeight(): Int = prefs.getInt("clip_max_height", 720)
    fun setClipMaxHeight(height: Int) = prefs.edit { putInt("clip_max_height", height) }

    fun getAnimatedCoversFadeUiEnabled(): Boolean = prefs.getBoolean(KEY_ANIMATED_COVERS_FADE_UI, false)
    fun setAnimatedCoversFadeUiEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ANIMATED_COVERS_FADE_UI, enabled) }

    /** When on, the feed shows only tracks from official artists (verified / Pro / ISRC release). */
    fun getFeedVideoSamplesEnabled(): Boolean = prefs.getBoolean("feed_video_samples_enabled", false)
    fun setFeedVideoSamplesEnabled(enabled: Boolean) =
        prefs.edit { putBoolean("feed_video_samples_enabled", enabled) }

    fun getFeedOfficialOnlyEnabled(): Boolean = prefs.getBoolean(KEY_FEED_OFFICIAL_ONLY_ENABLED, false)
    fun setFeedOfficialOnlyEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_FEED_OFFICIAL_ONLY_ENABLED, enabled) }

    fun getGyroscopeCoversEnabled(): Boolean = prefs.getBoolean(KEY_GYROSCOPE_COVERS_ENABLED, false)
    fun setGyroscopeCoversEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_GYROSCOPE_COVERS_ENABLED, enabled) }

    fun getGyroscopeCoversFlow(): Flow<Boolean> = callbackFlow {
        trySend(getGyroscopeCoversEnabled())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_GYROSCOPE_COVERS_ENABLED) {
                trySend(getGyroscopeCoversEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /**
     * 3D gyro covers: "no overlay" mode. The layered shadowbox (blurred backdrop plate,
     * midground, cast shadow, specular glint) is replaced by one clean artwork that is
     * slightly enlarged and simply rotates with the gyroscope - toggled by the button on
     * the cover itself in the player.
     */
    fun getGyroscopeFlatCover(): Boolean = prefs.getBoolean(KEY_GYROSCOPE_FLAT_COVER, false)
    fun setGyroscopeFlatCover(enabled: Boolean) = prefs.edit { putBoolean(KEY_GYROSCOPE_FLAT_COVER, enabled) }

    fun getGyroscopeFlatCoverFlow(): Flow<Boolean> = callbackFlow {
        trySend(getGyroscopeFlatCover())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_GYROSCOPE_FLAT_COVER) {
                trySend(getGyroscopeFlatCover())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getAnimatedCoversFadeUiFlow(): Flow<Boolean> = callbackFlow {
        trySend(getAnimatedCoversFadeUiEnabled())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ANIMATED_COVERS_FADE_UI) {
                trySend(getAnimatedCoversFadeUiEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getAnimatedArtistProfilesEnabled(): Boolean = prefs.getBoolean(KEY_ANIMATED_ARTIST_PROFILES_ENABLED, true)
    fun setAnimatedArtistProfilesEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ANIMATED_ARTIST_PROFILES_ENABLED, enabled) }

    fun getAnimatedArtistProfilesFlow(): Flow<Boolean> = callbackFlow {
        trySend(getAnimatedArtistProfilesEnabled())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ANIMATED_ARTIST_PROFILES_ENABLED) {
                trySend(getAnimatedArtistProfilesEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun hasSeenEarrapeWarning(): Boolean = prefs.getBoolean(KEY_EARRAPE_WARNING, false)
    fun setHasSeenEarrapeWarning(seen: Boolean) = prefs.edit { putBoolean(KEY_EARRAPE_WARNING, seen) }

    fun getLyricsAlignment(mode: LyricsSurfaceMode = LyricsSurfaceMode.CENTRAL): LyricsAlignment {
        val name = prefs.getString("${mode.keyPrefix}alignment", LyricsAlignment.CENTER.name)
        return try {
            LyricsAlignment.valueOf(name!!)
        } catch (_: Exception) {
            LyricsAlignment.CENTER
        }
    }

    fun setLyricsAlignment(mode: LyricsSurfaceMode, align: LyricsAlignment) =
        prefs.edit { putString("${mode.keyPrefix}alignment", align.name) }

    fun getLyricsAlignment(): LyricsAlignment = getLyricsAlignment(LyricsSurfaceMode.CENTRAL)
    fun setLyricsAlignment(align: LyricsAlignment) = setLyricsAlignment(LyricsSurfaceMode.CENTRAL, align)

    fun getLyricsFontSize(mode: LyricsSurfaceMode = LyricsSurfaceMode.CENTRAL): Float {
        val defaultSize = when (mode) {
            LyricsSurfaceMode.FULLSCREEN -> 42f
            LyricsSurfaceMode.SIDEBAR -> 22f
            LyricsSurfaceMode.CENTRAL -> 26f
        }
        return getSafeFloat("${mode.keyPrefix}font_size", defaultSize)
    }

    fun setLyricsFontSize(mode: LyricsSurfaceMode, size: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}font_size", size) }

    fun getLyricsFontSize(): Float = getLyricsFontSize(LyricsSurfaceMode.CENTRAL)
    fun setLyricsFontSize(size: Float) = setLyricsFontSize(LyricsSurfaceMode.CENTRAL, size)

    fun getLyricsProvider(): com.alananasss.kittytune.ui.player.LyricsProvider {
        val name =
            prefs.getString(KEY_LYRICS_PROVIDER, com.alananasss.kittytune.ui.player.LyricsProvider.MAX_QUALITY.name)
        return try {
            com.alananasss.kittytune.ui.player.LyricsProvider.valueOf(name!!)
        } catch (_: Exception) {
            com.alananasss.kittytune.ui.player.LyricsProvider.MAX_QUALITY
        }
    }

    fun setLyricsProvider(provider: com.alananasss.kittytune.ui.player.LyricsProvider) =
        prefs.edit { putString(KEY_LYRICS_PROVIDER, provider.name) }

    fun getLyricsProviderOrder(): List<PreferredLyricsProvider> {
        val raw = prefs.getString(KEY_LYRICS_PROVIDER_ORDER, null)
        return deserializeLyricsProviderOrder(raw)
    }

    fun setLyricsProviderOrder(order: List<PreferredLyricsProvider>) {
        prefs.edit { putString(KEY_LYRICS_PROVIDER_ORDER, serializeLyricsProviderOrder(order)) }
    }

    fun getLyricsProviderEnabled(provider: PreferredLyricsProvider): Boolean {
        return prefs.getBoolean(KEY_ENABLE_PROVIDER_PREFIX + provider.name.lowercase(), true)
    }

    fun setLyricsProviderEnabled(provider: PreferredLyricsProvider, enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ENABLE_PROVIDER_PREFIX + provider.name.lowercase(), enabled) }
    }

    fun getPaxsenixApiKey(): String {
        val key = prefs.getString(KEY_PAXSENIX_API_KEY, "") ?: ""
        PaxsenixClient.setApiKey(key)
        return key
    }

    fun setPaxsenixApiKey(key: String) {
        PaxsenixClient.setApiKey(key)
        prefs.edit { putString(KEY_PAXSENIX_API_KEY, key) }
    }


    /**
     * How much the beat haptics follow contrast rather than absolute loudness, 0..1.
     *
     * At 0 the motor tracks level, which means a build-up buzzes as hard as the drop it leads
     * into. Higher values keep sustained passages light so the drop has somewhere to go.
     */
    fun getHapticContrast(): Float =
        prefs.getFloat(KEY_HAPTICS_CONTRAST, com.alananasss.kittytune.audio.haptics.HapticDynamics.DEFAULT_CONTRAST)

    fun setHapticContrast(value: Float) {
        prefs.edit { putFloat(KEY_HAPTICS_CONTRAST, value.coerceIn(0f, 1f)) }
    }

    fun getLyricsTranslationEnabled(mode: LyricsSurfaceMode = LyricsSurfaceMode.CENTRAL): Boolean =
        prefs.getBoolean("${mode.keyPrefix}translation_enabled", false)

    fun setLyricsTranslationEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}translation_enabled", enabled) }

    fun getLyricsTranslationEnabled(): Boolean = getLyricsTranslationEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsTranslationEnabled(enabled: Boolean) = setLyricsTranslationEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsTranslationLang(): String {
        val code = prefs.getString(KEY_LYRICS_TRANSLATION_LANG, null)
        if (code != null) return code
        val appLang = getAppLanguage()
        if (appLang != AppLanguage.SYSTEM) return appLang.code
        return com.alananasss.kittytune.utils.LocaleUtils.getLocale(context).language.take(2).lowercase()
    }

    fun setLyricsTranslationLang(lang: String) = prefs.edit { putString(KEY_LYRICS_TRANSLATION_LANG, lang) }

    fun getLyricsRomanizationEnabled(mode: LyricsSurfaceMode = LyricsSurfaceMode.CENTRAL): Boolean =
        prefs.getBoolean("${mode.keyPrefix}romanization_enabled", false)

    fun setLyricsRomanizationEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}romanization_enabled", enabled) }

    fun getLyricsRomanizationEnabled(): Boolean = getLyricsRomanizationEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsRomanizationEnabled(enabled: Boolean) = setLyricsRomanizationEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsWordSyncEnabled(mode: LyricsSurfaceMode = LyricsSurfaceMode.CENTRAL): Boolean =
        prefs.getBoolean("${mode.keyPrefix}word_sync_enabled", true)

    fun setLyricsWordSyncEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}word_sync_enabled", enabled) }

    fun getLyricsWordSyncEnabled(): Boolean = getLyricsWordSyncEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsWordSyncEnabled(enabled: Boolean) = setLyricsWordSyncEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsAppleEffectEnabled(mode: LyricsSurfaceMode = LyricsSurfaceMode.CENTRAL): Boolean =
        prefs.getBoolean("${mode.keyPrefix}apple_effect_enabled", true)

    fun setLyricsAppleEffectEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}apple_effect_enabled", enabled) }

    fun getLyricsAppleEffectEnabled(): Boolean = getLyricsAppleEffectEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsAppleEffectEnabled(enabled: Boolean) = setLyricsAppleEffectEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsFont(mode: LyricsSurfaceMode): LyricsFont {
        val name = prefs.getString("${mode.keyPrefix}font", LyricsFont.APPLE.name)
        return try {
            LyricsFont.valueOf(name ?: LyricsFont.APPLE.name)
        } catch (_: Exception) {
            LyricsFont.APPLE
        }
    }

    fun setLyricsFont(mode: LyricsSurfaceMode, font: LyricsFont) =
        prefs.edit { putString("${mode.keyPrefix}font", font.name) }

    fun getLyricsLineBlurEnabled(mode: LyricsSurfaceMode): Boolean =
        prefs.getBoolean("${mode.keyPrefix}line_blur_enabled", true)

    fun setLyricsLineBlurEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}line_blur_enabled", enabled) }

    fun getLyricsLrcBounceEnabled(mode: LyricsSurfaceMode): Boolean =
        prefs.getBoolean("${mode.keyPrefix}lrc_bounce_enabled", true)

    fun setLyricsLrcBounceEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}lrc_bounce_enabled", enabled) }

    fun getLyricsBounceFactor(mode: LyricsSurfaceMode): Float =
        getSafeFloat("${mode.keyPrefix}bounce_factor", 1.0f)

    fun setLyricsBounceFactor(mode: LyricsSurfaceMode, factor: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}bounce_factor", factor) }

    fun getLyricsGlowFactor(mode: LyricsSurfaceMode): Float =
        getSafeFloat("${mode.keyPrefix}glow_factor", 1.0f)

    fun setLyricsGlowFactor(mode: LyricsSurfaceMode, factor: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}glow_factor", factor) }

    fun getLyricsFillTransitionWidth(mode: LyricsSurfaceMode): Float =
        getSafeFloat("${mode.keyPrefix}fill_transition_width", 8.0f)

    fun setLyricsFillTransitionWidth(mode: LyricsSurfaceMode, width: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}fill_transition_width", width) }

    fun getLyricsLineSpacing(mode: LyricsSurfaceMode): Float =
        when (mode) {
            LyricsSurfaceMode.CENTRAL -> getSafeFloat(KEY_LYRICS_LINE_SPACING, 1.3f)
            LyricsSurfaceMode.FULLSCREEN -> getSafeFloat("${mode.keyPrefix}line_spacing", 0f)
            LyricsSurfaceMode.SIDEBAR -> getSafeFloat("${mode.keyPrefix}line_spacing", 0f)
        }

    fun setLyricsLineSpacing(mode: LyricsSurfaceMode, spacing: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}line_spacing", spacing) }

    fun getLyricsHorizontalMargin(mode: LyricsSurfaceMode): Float =
        getSafeFloat("${mode.keyPrefix}horizontal_margin", 0f)

    fun setLyricsHorizontalMargin(mode: LyricsSurfaceMode, margin: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}horizontal_margin", margin) }

    fun getLyricsVerticalOffset(mode: LyricsSurfaceMode): Float =
        getSafeFloat("${mode.keyPrefix}vertical_offset", if (mode == LyricsSurfaceMode.SIDEBAR) 0.36f else 0.38f)

    fun setLyricsVerticalOffset(mode: LyricsSurfaceMode, offset: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}vertical_offset", offset) }

    fun getLyricsActiveScale(mode: LyricsSurfaceMode): Float =
        getSafeFloat("${mode.keyPrefix}active_scale", 1f)

    fun setLyricsActiveScale(mode: LyricsSurfaceMode, scale: Float) =
        prefs.edit { putFloat("${mode.keyPrefix}active_scale", scale) }

    fun getLyricsDuetViewEnabled(mode: LyricsSurfaceMode): Boolean =
        prefs.getBoolean("${mode.keyPrefix}duet_view", true)

    fun setLyricsDuetViewEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}duet_view", enabled) }

    fun getLyricsSplitBackingVocalsEnabled(mode: LyricsSurfaceMode): Boolean =
        prefs.getBoolean("${mode.keyPrefix}split_backing_vocals", true)

    fun setLyricsSplitBackingVocalsEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}split_backing_vocals", enabled) }

    fun getLyricsRevealWordsEnabled(mode: LyricsSurfaceMode): Boolean =
        prefs.getBoolean("${mode.keyPrefix}reveal_words", false)

    fun setLyricsRevealWordsEnabled(mode: LyricsSurfaceMode, enabled: Boolean) =
        prefs.edit { putBoolean("${mode.keyPrefix}reveal_words", enabled) }

    fun getLyricsSweepEnabled(mode: LyricsSurfaceMode): Boolean =
        when (mode) {
            LyricsSurfaceMode.CENTRAL -> getLyricsSweepEnabled()
            else -> prefs.getString("${mode.keyPrefix}line_animation_v2", LyricsLineAnimation.FADE.name) == LyricsLineAnimation.SWEEP.name
        }

    fun setLyricsSweepEnabled(mode: LyricsSurfaceMode, enabled: Boolean) {
        when (mode) {
            LyricsSurfaceMode.CENTRAL -> setLyricsSweepEnabled(enabled)
            else -> prefs.edit {
                putString(
                    "${mode.keyPrefix}line_animation_v2",
                    if (enabled) LyricsLineAnimation.SWEEP.name else LyricsLineAnimation.FADE.name,
                )
            }
        }
    }

    fun getInstrumentalIndicatorStyle(mode: LyricsSurfaceMode): InstrumentalIndicatorStyle =
        when (mode) {
            LyricsSurfaceMode.CENTRAL -> getInstrumentalIndicatorStyle()
            else -> InstrumentalIndicatorStyle.fromString(
                prefs.getString("${mode.keyPrefix}instrumental_indicator_style", InstrumentalIndicatorStyle.DOTS.name)
            )
        }

    fun setInstrumentalIndicatorStyle(mode: LyricsSurfaceMode, style: InstrumentalIndicatorStyle) {
        when (mode) {
            LyricsSurfaceMode.CENTRAL -> setInstrumentalIndicatorStyle(style)
            else -> prefs.edit { putString("${mode.keyPrefix}instrumental_indicator_style", style.name) }
        }
    }

    fun getLyricsUiStyle(): LyricsUiStyle = LyricsUiStyle.ENHANCED
    fun setLyricsUiStyle(style: LyricsUiStyle) = prefs.edit { putString(KEY_LYRICS_UI_STYLE, LyricsUiStyle.ENHANCED.name) }

    fun getLyricsLineBlurEnabled(): Boolean = getLyricsLineBlurEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsLineBlurEnabled(enabled: Boolean) = setLyricsLineBlurEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsLrcBounceEnabled(): Boolean = getLyricsLrcBounceEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsLrcBounceEnabled(enabled: Boolean) = setLyricsLrcBounceEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsBounceFactor(): Float = getLyricsBounceFactor(LyricsSurfaceMode.CENTRAL)
    fun setLyricsBounceFactor(factor: Float) = setLyricsBounceFactor(LyricsSurfaceMode.CENTRAL, factor)

    fun getLyricsGlowFactor(): Float = getLyricsGlowFactor(LyricsSurfaceMode.CENTRAL)
    fun setLyricsGlowFactor(factor: Float) = setLyricsGlowFactor(LyricsSurfaceMode.CENTRAL, factor)

    fun getLyricsFillTransitionWidth(): Float = getLyricsFillTransitionWidth(LyricsSurfaceMode.CENTRAL)
    fun setLyricsFillTransitionWidth(width: Float) = setLyricsFillTransitionWidth(LyricsSurfaceMode.CENTRAL, width)

    fun getLyricsLineSpacing(): Float = getLyricsLineSpacing(LyricsSurfaceMode.CENTRAL)
    fun setLyricsLineSpacing(spacing: Float) = setLyricsLineSpacing(LyricsSurfaceMode.CENTRAL, spacing)

    fun getLyricsFont(): LyricsFont = getLyricsFont(LyricsSurfaceMode.CENTRAL)
    fun setLyricsFont(font: LyricsFont) = setLyricsFont(LyricsSurfaceMode.CENTRAL, font)

    fun getLyricsDuetViewEnabled(): Boolean = getLyricsDuetViewEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsDuetViewEnabled(enabled: Boolean) = setLyricsDuetViewEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsSplitBackingVocalsEnabled(): Boolean = getLyricsSplitBackingVocalsEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsSplitBackingVocalsEnabled(enabled: Boolean) = setLyricsSplitBackingVocalsEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getLyricsRevealWordsEnabled(): Boolean = getLyricsRevealWordsEnabled(LyricsSurfaceMode.CENTRAL)
    fun setLyricsRevealWordsEnabled(enabled: Boolean) = setLyricsRevealWordsEnabled(LyricsSurfaceMode.CENTRAL, enabled)

    fun getWaveMode(): com.alananasss.kittytune.data.wave.MyWave.WaveMode =
        prefs.getString(KEY_WAVE_MODE, null)
            ?.let { mode -> com.alananasss.kittytune.data.wave.MyWave.WaveMode.entries.find { it.name == mode } }
            ?: com.alananasss.kittytune.data.wave.MyWave.WaveMode.BALANCED

    fun setWaveMode(mode: com.alananasss.kittytune.data.wave.MyWave.WaveMode) =
        prefs.edit { putString(KEY_WAVE_MODE, mode.name) }

    fun getLyricsDuetBlacklist(): Set<String> = prefs.getStringSet(KEY_LYRICS_DUET_BLACKLIST, emptySet()) ?: emptySet()
    fun setLyricsDuetBlacklist(blacklist: Set<String>) = prefs.edit { putStringSet(KEY_LYRICS_DUET_BLACKLIST, blacklist) }

    /** Comments the user reported: SoundCloud keeps serving them, so the app remembers to fold them away. */
    fun getReportedComments(): Set<String> = prefs.getStringSet(KEY_REPORTED_COMMENTS, emptySet())?.toSet().orEmpty()
    fun setReportedComments(ids: Set<String>) = prefs.edit { putStringSet(KEY_REPORTED_COMMENTS, ids) }
    fun isTrackDuetBlacklisted(trackId: Long): Boolean = getLyricsDuetBlacklist().contains(trackId.toString())
    fun setTrackDuetBlacklisted(trackId: Long, blacklisted: Boolean) {
        val current = getLyricsDuetBlacklist().toMutableSet()
        if (blacklisted) {
            current.add(trackId.toString())
        } else {
            current.remove(trackId.toString())
        }
        setLyricsDuetBlacklist(current)
    }

    fun getOneLineLyricsEnabled(): Boolean = prefs.getBoolean(KEY_ONE_LINE_LYRICS, false)
    fun setOneLineLyricsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ONE_LINE_LYRICS, enabled) }

    fun getOneLineIdleNote(): Boolean = prefs.getBoolean(KEY_ONE_LINE_IDLE_NOTE, true)
    fun setOneLineIdleNote(enabled: Boolean) = prefs.edit { putBoolean(KEY_ONE_LINE_IDLE_NOTE, enabled) }

    fun getHidePlainSectionTags(): Boolean = prefs.getBoolean(KEY_HIDE_PLAIN_SECTION_TAGS, true)
    fun setHidePlainSectionTags(enabled: Boolean) = prefs.edit { putBoolean(KEY_HIDE_PLAIN_SECTION_TAGS, enabled) }

    fun getFullPlayerCoverFeather(): Boolean = prefs.getBoolean(KEY_FULL_PLAYER_COVER_FEATHER, false)
    fun setFullPlayerCoverFeather(enabled: Boolean) = prefs.edit { putBoolean(KEY_FULL_PLAYER_COVER_FEATHER, enabled) }

    fun getFullPlayerCoverFeatherAmount(): Float = getSafeFloat(KEY_FULL_PLAYER_COVER_FEATHER_AMOUNT, 0.6f).coerceIn(0f, 1f)
    fun setFullPlayerCoverFeatherAmount(amount: Float) = prefs.edit { putFloat(KEY_FULL_PLAYER_COVER_FEATHER_AMOUNT, amount.coerceIn(0f, 1f)) }

    fun getFullPlayerCoverScale(): Float = getSafeFloat(KEY_FULL_PLAYER_COVER_SCALE, 1f).coerceIn(0.9f, 2.0f)
    fun setFullPlayerCoverScale(scale: Float) = prefs.edit { putFloat(KEY_FULL_PLAYER_COVER_SCALE, scale.coerceIn(0.9f, 2.0f)) }

    fun getFullPlayerBgStyle(): FullPlayerBgStyle {
        val name = prefs.getString(KEY_FULL_PLAYER_BG_STYLE, null)
        if (name != null) {
            return runCatching { FullPlayerBgStyle.valueOf(name) }.getOrDefault(FullPlayerBgStyle.APPLE_MUSIC)
        }
        return when (getPlayerStyle()) {
            PlayerBackgroundStyle.APPLE_MUSIC -> FullPlayerBgStyle.APPLE_MUSIC
            PlayerBackgroundStyle.BLUR -> FullPlayerBgStyle.BLUR
            PlayerBackgroundStyle.GRADIENT -> FullPlayerBgStyle.GRADIENT
            PlayerBackgroundStyle.LIVE_MESH -> FullPlayerBgStyle.LIVE_MESH
            PlayerBackgroundStyle.THEME -> FullPlayerBgStyle.PURE_BLACK
        }
    }
    fun setFullPlayerBgStyle(style: FullPlayerBgStyle) {
        prefs.edit {
            putString(KEY_FULL_PLAYER_BG_STYLE, style.name)
            when (style) {
                FullPlayerBgStyle.APPLE_MUSIC -> putString(KEY_PLAYER_STYLE, PlayerBackgroundStyle.APPLE_MUSIC.name)
                FullPlayerBgStyle.BLUR -> putString(KEY_PLAYER_STYLE, PlayerBackgroundStyle.BLUR.name)
                FullPlayerBgStyle.GRADIENT -> putString(KEY_PLAYER_STYLE, PlayerBackgroundStyle.GRADIENT.name)
                FullPlayerBgStyle.LIVE_MESH -> putString(KEY_PLAYER_STYLE, PlayerBackgroundStyle.LIVE_MESH.name)
                FullPlayerBgStyle.PURE_BLACK -> putString(KEY_PLAYER_STYLE, PlayerBackgroundStyle.THEME.name)
            }
        }
    }

    fun getFullPlayerLayout(): FullPlayerLayout {
        val name = prefs.getString(KEY_FULL_PLAYER_LAYOUT, FullPlayerLayout.LYRICS_RIGHT.name)
        return runCatching { FullPlayerLayout.valueOf(name!!) }.getOrDefault(FullPlayerLayout.LYRICS_RIGHT)
    }
    fun setFullPlayerLayout(layout: FullPlayerLayout) = prefs.edit { putString(KEY_FULL_PLAYER_LAYOUT, layout.name) }

    fun getFullPlayerInfoAlign(): FullPlayerInfoAlign {
        val name = prefs.getString(KEY_FULL_PLAYER_INFO_ALIGN, FullPlayerInfoAlign.START.name)
        return runCatching { FullPlayerInfoAlign.valueOf(name!!) }.getOrDefault(FullPlayerInfoAlign.START)
    }
    fun setFullPlayerInfoAlign(align: FullPlayerInfoAlign) = prefs.edit { putString(KEY_FULL_PLAYER_INFO_ALIGN, align.name) }

    fun getFullPlayerHeartSide(): FullPlayerHeartSide {
        val name = prefs.getString(KEY_FULL_PLAYER_HEART_SIDE, FullPlayerHeartSide.START.name)
        return runCatching { FullPlayerHeartSide.valueOf(name!!) }.getOrDefault(FullPlayerHeartSide.START)
    }
    fun setFullPlayerHeartSide(side: FullPlayerHeartSide) = prefs.edit { putString(KEY_FULL_PLAYER_HEART_SIDE, side.name) }

    fun getLyricsDisplayStyle(): LyricsDisplayStyle {
        val name = prefs.getString(KEY_LYRICS_DISPLAY_STYLE, LyricsDisplayStyle.STANDARD.name)
        return LyricsDisplayStyle.fromString(name)
    }
    fun setLyricsDisplayStyle(style: LyricsDisplayStyle) = prefs.edit { putString(KEY_LYRICS_DISPLAY_STYLE, style.name) }

    fun getLyricsHorizontalMargin(): Float = getLyricsHorizontalMargin(LyricsSurfaceMode.CENTRAL)
    fun setLyricsHorizontalMargin(margin: Float) = setLyricsHorizontalMargin(LyricsSurfaceMode.CENTRAL, margin)

    fun getLyricsVerticalOffset(): Float = getLyricsVerticalOffset(LyricsSurfaceMode.CENTRAL)
    fun setLyricsVerticalOffset(offset: Float) = setLyricsVerticalOffset(LyricsSurfaceMode.CENTRAL, offset)

    fun getLyricsActiveScale(): Float = getLyricsActiveScale(LyricsSurfaceMode.CENTRAL)
    fun setLyricsActiveScale(scale: Float) = setLyricsActiveScale(LyricsSurfaceMode.CENTRAL, scale)

    fun getLyricsWheelLines(): Float = getSafeFloat(KEY_LYRICS_WHEEL_LINES, 3f)
    fun setLyricsWheelLines(lines: Float) = prefs.edit { putFloat(KEY_LYRICS_WHEEL_LINES, lines) }

    fun getQuickLyricsTab(): Int = prefs.getInt(KEY_QUICK_LYRICS_TAB, 0)
    fun setQuickLyricsTab(index: Int) = prefs.edit { putInt(KEY_QUICK_LYRICS_TAB, index) }

    fun getLocalMediaEnabled(): Boolean = prefs.getBoolean(KEY_LOCAL_MEDIA_ENABLED, false)
    fun setLocalMediaEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_LOCAL_MEDIA_ENABLED, enabled) }
    fun getLocalMediaUris(): Set<String> = prefs.getStringSet(KEY_LOCAL_MEDIA_URIS_SET, emptySet()) ?: emptySet()
    fun addLocalMediaUri(uri: String) {
        val c = getLocalMediaUris().toMutableSet(); c.add(uri); prefs.edit { putStringSet(KEY_LOCAL_MEDIA_URIS_SET, c) }
    }

    fun removeLocalMediaUri(uri: String) {
        val c = getLocalMediaUris().toMutableSet(); c.remove(uri); prefs.edit {
            putStringSet(
                KEY_LOCAL_MEDIA_URIS_SET,
                c
            )
        }
    }

    fun getStartDestination(): StartDestination {
        val n = prefs.getString(KEY_START_DESTINATION, StartDestination.HOME.name); return try {
            StartDestination.valueOf(n!!)
        } catch (_: Exception) {
            StartDestination.HOME
        }
    }

    fun setStartDestination(dest: StartDestination) = prefs.edit { putString(KEY_START_DESTINATION, dest.name) }
    fun getDynamicTheme(): Boolean = prefs.getBoolean(KEY_DYNAMIC_THEME, true)
    fun setDynamicTheme(enabled: Boolean) = prefs.edit { putBoolean(KEY_DYNAMIC_THEME, enabled) }
    fun getTrackDynamicTheme(): Boolean = prefs.getBoolean(KEY_TRACK_DYNAMIC_THEME, false)
    fun setTrackDynamicTheme(enabled: Boolean) = prefs.edit { putBoolean(KEY_TRACK_DYNAMIC_THEME, enabled) }
    fun getThemeMode(): AppThemeMode {
        val n = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name); return try {
            AppThemeMode.valueOf(n!!)
        } catch (_: Exception) {
            AppThemeMode.SYSTEM
        }
    }

    fun setThemeMode(mode: AppThemeMode) = prefs.edit { putString(KEY_THEME_MODE, mode.name) }
    fun getPureBlack(): Boolean = prefs.getBoolean(KEY_PURE_BLACK, false)
    fun setPureBlack(enabled: Boolean) = prefs.edit { putBoolean(KEY_PURE_BLACK, enabled) }
    fun getPixelTheme(): Boolean = prefs.getBoolean(KEY_PIXEL_THEME, false)
    fun setPixelTheme(enabled: Boolean) = prefs.edit { putBoolean(KEY_PIXEL_THEME, enabled) }
    fun getPlayerStyle(): PlayerBackgroundStyle {
        val n = prefs.getString(KEY_PLAYER_STYLE, PlayerBackgroundStyle.APPLE_MUSIC.name); return try {
            PlayerBackgroundStyle.valueOf(n!!)
        } catch (_: Exception) {
            PlayerBackgroundStyle.APPLE_MUSIC
        }
    }

    fun setPlayerStyle(style: PlayerBackgroundStyle) {
        prefs.edit {
            putString(KEY_PLAYER_STYLE, style.name)
            when (style) {
                PlayerBackgroundStyle.APPLE_MUSIC -> putString(KEY_FULL_PLAYER_BG_STYLE, FullPlayerBgStyle.APPLE_MUSIC.name)
                PlayerBackgroundStyle.BLUR -> putString(KEY_FULL_PLAYER_BG_STYLE, FullPlayerBgStyle.BLUR.name)
                PlayerBackgroundStyle.GRADIENT -> putString(KEY_FULL_PLAYER_BG_STYLE, FullPlayerBgStyle.GRADIENT.name)
                PlayerBackgroundStyle.LIVE_MESH -> putString(KEY_FULL_PLAYER_BG_STYLE, FullPlayerBgStyle.LIVE_MESH.name)
                PlayerBackgroundStyle.THEME -> putString(KEY_FULL_PLAYER_BG_STYLE, FullPlayerBgStyle.PURE_BLACK.name)
            }
        }
    }
    fun getAutoplayEnabled(): Boolean = prefs.getBoolean(KEY_AUTOPLAY_STATION, true)
    fun setAutoplayEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOPLAY_STATION, enabled) }

    /** Similar songs are already in the queue before it runs out, instead of only once it has. */
    fun getAutoplayAheadEnabled(): Boolean = prefs.getBoolean(KEY_AUTOPLAY_AHEAD, false)
    fun setAutoplayAheadEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_AUTOPLAY_AHEAD, enabled) }

    /** Which songs of the saved queue autoplay put there. */
    fun getAutoplayAddedIds(): Set<Long> = prefs.getString(KEY_AUTOPLAY_ADDED, null).orEmpty().split(",").mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() }
    fun setAutoplayAddedIds(ids: Set<Long>) = prefs.edit { putString(KEY_AUTOPLAY_ADDED, ids.joinToString(",")) }
    fun getListeningStatsEnabled(): Boolean = prefs.getBoolean(KEY_LISTENING_STATS_ENABLED, true)
    fun setListeningStatsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_LISTENING_STATS_ENABLED, enabled) }
    fun getListeningStatsStyle(): String = prefs.getString(KEY_STATS_STYLE, "OVERVIEW") ?: "OVERVIEW"
    fun setListeningStatsStyle(style: String) = prefs.edit { putString(KEY_STATS_STYLE, style) }
    fun getAudioQuality(): String = prefs.getString(KEY_AUDIO_QUALITY, "HIGH") ?: "HIGH"
    fun setAudioQuality(quality: String) = prefs.edit { putString(KEY_AUDIO_QUALITY, quality) }
    fun getPersistentQueueEnabled(): Boolean = prefs.getBoolean(KEY_PERSISTENT_QUEUE, true)
    fun setPersistentQueueEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_PERSISTENT_QUEUE, enabled) }

    fun getQueueAutoArchiveEnabled(): Boolean = prefs.getBoolean(KEY_QUEUE_AUTO_ARCHIVE, false)
    fun setQueueAutoArchiveEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_QUEUE_AUTO_ARCHIVE, enabled) }
    fun getQueuePreserveUpcomingOnJump(): Boolean = prefs.getBoolean(KEY_QUEUE_PRESERVE_UPCOMING_ON_JUMP, true)
    fun setQueuePreserveUpcomingOnJump(enabled: Boolean) = prefs.edit { putBoolean(KEY_QUEUE_PRESERVE_UPCOMING_ON_JUMP, enabled) }

    fun getKeepPlayedTracksVisible(): Boolean = prefs.getBoolean(KEY_KEEP_PLAYED_TRACKS_VISIBLE, false)
    fun setKeepPlayedTracksVisible(enabled: Boolean) = prefs.edit { putBoolean(KEY_KEEP_PLAYED_TRACKS_VISIBLE, enabled) }

    fun keepPlayedTracksVisibleFlow(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_KEEP_PLAYED_TRACKS_VISIBLE || key == null) trySend(getKeepPlayedTracksVisible())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getKeepPlayedTracksVisible())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getKeyColor(): Int = prefs.getInt(KEY_KEY_COLOR, 0)

    /** A key colour replaces whatever ready-made palette or hand-set colours were on. */
    fun setKeyColor(color: Int) = prefs.edit {
        clearOwnColors()
        putInt(KEY_KEY_COLOR, color)
    }

    private fun SharedPreferences.Editor.clearOwnColors() {
        remove(KEY_THEME_PALETTE)
        remove(KEY_THEME_COLORS_DARK)
        remove(KEY_THEME_COLORS_LIGHT)
    }

    /** Follows the system's colours, letting go of the palette and the hand-set ones. */
    fun useSystemColors() = prefs.edit {
        clearOwnColors()
        putBoolean(KEY_DYNAMIC_THEME, true)
        putBoolean(KEY_TRACK_DYNAMIC_THEME, false)
    }

    /** The id of the ready-made palette in use, or null when the colours are generated. */
    fun getThemePalette(): String? = prefs.getString(KEY_THEME_PALETTE, null)?.takeIf { it.isNotBlank() }

    /** Also stores [seed], so a version or an app that does not know the palette still lands close to it. */
    fun setThemePalette(id: String, seed: Int) = prefs.edit {
        clearOwnColors()
        putInt(KEY_KEY_COLOR, seed)
        putString(KEY_COLOR_STYLE, "TonalSpot")
        putString(KEY_THEME_PALETTE, id)
    }

    /** The colours set one by one, as `ThemeColors.encode` writes them; each brightness has its own. */
    fun getThemeColors(isDark: Boolean): String =
        prefs.getString(if (isDark) KEY_THEME_COLORS_DARK else KEY_THEME_COLORS_LIGHT, null).orEmpty()
    fun setThemeColors(isDark: Boolean, encoded: String) = prefs.edit {
        putString(if (isDark) KEY_THEME_COLORS_DARK else KEY_THEME_COLORS_LIGHT, encoded.ifBlank { null })
    }

    /** The wallpaper's file name inside the app's wallpapers folder, or null for none. */
    fun getWallpaperFile(): String? = prefs.getString(KEY_WALLPAPER_FILE, null)?.takeIf { it.isNotBlank() }
    fun setWallpaperFile(name: String?) = prefs.edit { putString(KEY_WALLPAPER_FILE, name) }

    /** All three in percent. */
    fun getWallpaperBlur(): Int = prefs.getInt(KEY_WALLPAPER_BLUR, 15).coerceIn(0, 100)
    fun setWallpaperBlur(value: Int) = prefs.edit { putInt(KEY_WALLPAPER_BLUR, value) }
    fun getWallpaperDim(): Int = prefs.getInt(KEY_WALLPAPER_DIM, 25).coerceIn(0, 90)
    fun setWallpaperDim(value: Int) = prefs.edit { putInt(KEY_WALLPAPER_DIM, value) }
    fun getWallpaperPanels(): Int = prefs.getInt(KEY_WALLPAPER_PANELS, 70).coerceIn(20, 100)
    fun setWallpaperPanels(value: Int) = prefs.edit { putInt(KEY_WALLPAPER_PANELS, value) }

    fun getColorStyle(): String = prefs.getString(KEY_COLOR_STYLE, "System") ?: "System"
    /** Only means something for generated colours, so it lets go of a ready-made palette. */
    fun setColorStyle(style: String) = prefs.edit {
        remove(KEY_THEME_PALETTE)
        putString(KEY_COLOR_STYLE, style)
    }

    fun getColorSpec(): String = prefs.getString(KEY_COLOR_SPEC, "SPEC_2025") ?: "SPEC_2025"
    fun setColorSpec(spec: String) = prefs.edit { putString(KEY_COLOR_SPEC, spec) }

    fun getSleepTimerFadeEnabled(): Boolean = prefs.getBoolean(KEY_SLEEP_TIMER_FADE_ENABLED, false)
    fun setSleepTimerFadeEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_SLEEP_TIMER_FADE_ENABLED, enabled) }

    fun getSleepTimerFadeDuration(): Int =
        prefs.getInt(KEY_SLEEP_TIMER_FADE_DURATION, SLEEP_TIMER_FADE_DURATION_DEFAULT)

    fun setSleepTimerFadeDuration(seconds: Int) =
        prefs.edit {
            putInt(
                KEY_SLEEP_TIMER_FADE_DURATION,
                seconds.coerceIn(
                    SLEEP_TIMER_FADE_DURATION_MIN,
                    SLEEP_TIMER_FADE_DURATION_MAX,
                ),
            )
        }

    fun getBottomMenuStyle(): String = prefs.getString(KEY_BOTTOM_MENU_STYLE, "modern") ?: "modern"
    fun setBottomMenuStyle(style: String) = prefs.edit { putString(KEY_BOTTOM_MENU_STYLE, style) }
    fun bottomMenuStyleFlow(): kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_BOTTOM_MENU_STYLE) trySend(getBottomMenuStyle())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getBottomMenuStyle())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getMiniPlayerSwipeAction(): MiniPlayerSwipeAction =
        MiniPlayerSwipeAction.fromString(prefs.getString(KEY_MINI_PLAYER_SWIPE_ACTION, MiniPlayerSwipeAction.CHANGE_TRACK.name))

    fun setMiniPlayerSwipeAction(action: MiniPlayerSwipeAction) =
        prefs.edit { putString(KEY_MINI_PLAYER_SWIPE_ACTION, action.name) }

    fun miniPlayerSwipeActionFlow(): kotlinx.coroutines.flow.Flow<MiniPlayerSwipeAction> = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MINI_PLAYER_SWIPE_ACTION) trySend(getMiniPlayerSwipeAction())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getMiniPlayerSwipeAction())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getBottomMenuItems(): List<String> {
        val csv = prefs.getString(KEY_BOTTOM_MENU_ITEMS, DEFAULT_BOTTOM_MENU_ITEMS) ?: DEFAULT_BOTTOM_MENU_ITEMS
        var items = csv.split(",").filter { it.isNotBlank() }
        // The feed tab is disabled by default. If any previous installation received "feed"
        // enabled automatically via the previous migration or default, clean it up once so it
        // stays off unless explicitly enabled by the user in settings.
        if (!prefs.getBoolean(KEY_FEED_DEFAULT_OFF_CLEANUP, false)) {
            if ("feed" in items && (csv == "home,feed,search,genres,library" || prefs.getBoolean("feed_tab_migrated", false))) {
                items = items.filter { it != "feed" }
                prefs.edit {
                    putString(KEY_BOTTOM_MENU_ITEMS, items.joinToString(","))
                }
            }
            prefs.edit {
                putBoolean(KEY_FEED_DEFAULT_OFF_CLEANUP, true)
                remove("feed_tab_migrated")
            }
        }
        return items
    }

    fun setBottomMenuItems(items: List<String>) =
        prefs.edit { putString(KEY_BOTTOM_MENU_ITEMS, items.joinToString(",")) }

    fun bottomMenuItemsFlow(): kotlinx.coroutines.flow.Flow<List<String>> = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_BOTTOM_MENU_ITEMS) trySend(getBottomMenuItems())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getBottomMenuItems())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getBottomMenuOrder(): List<String> {
        val allTabKeys = listOf("home", "feed", "search", "genres", "library", "queue")
        val csv = prefs.getString(KEY_BOTTOM_MENU_ORDER, null)
        if (csv.isNullOrBlank()) {
            val currentItems = getBottomMenuItems()
            return if (currentItems.size == allTabKeys.size) {
                (currentItems.filter { it in allTabKeys } + allTabKeys.filter { it !in currentItems }).distinct()
            } else {
                allTabKeys
            }
        }
        val stored = csv.split(",").map { it.trim() }.filter { it.isNotBlank() && it in allTabKeys }
        return (stored + allTabKeys.filter { it !in stored }).distinct()
    }

    fun setBottomMenuOrder(order: List<String>) =
        prefs.edit { putString(KEY_BOTTOM_MENU_ORDER, order.joinToString(",")) }

    fun bottomMenuOrderFlow(): kotlinx.coroutines.flow.Flow<List<String>> = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_BOTTOM_MENU_ORDER) trySend(getBottomMenuOrder())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getBottomMenuOrder())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getBottomMenuFab(): String = prefs.getString(KEY_BOTTOM_MENU_FAB, "settings") ?: "settings"
    fun setBottomMenuFab(fab: String) = prefs.edit { putString(KEY_BOTTOM_MENU_FAB, fab) }
    fun bottomMenuFabFlow(): kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_BOTTOM_MENU_FAB) trySend(getBottomMenuFab())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getBottomMenuFab())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getBottomMenuBlurEnabled(): Boolean = prefs.getBoolean(KEY_BOTTOM_MENU_BLUR, true)
    fun setBottomMenuBlurEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_BOTTOM_MENU_BLUR, enabled) }

    fun getStopOnTaskClear(): Boolean = prefs.getBoolean(KEY_STOP_ON_TASK_CLEAR, true)
    fun setStopOnTaskClear(enabled: Boolean) = prefs.edit { putBoolean(KEY_STOP_ON_TASK_CLEAR, enabled) }
    fun getNewPlayerDesignEnabled(): Boolean = prefs.getBoolean(KEY_NEW_PLAYER_DESIGN, true)
    fun setNewPlayerDesignEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_NEW_PLAYER_DESIGN, enabled) }

    fun getPlayerDesign(): PlayerDesign {
        val raw = prefs.getString(KEY_PLAYER_DESIGN, null)
        if (raw != null) {
            try {
                return PlayerDesign.valueOf(raw)
            } catch (_: Exception) {}
        }
        if (getPlayerProgressMode() == PlayerProgressMode.SOUNDCLOUD) {
            return PlayerDesign.SOUNDCLOUD
        }
        return if (getNewPlayerDesignEnabled()) PlayerDesign.MODERN else PlayerDesign.CLASSIC
    }

    fun setPlayerDesign(design: PlayerDesign) {
        prefs.edit {
            putString(KEY_PLAYER_DESIGN, design.name)
            putBoolean(KEY_NEW_PLAYER_DESIGN, design != PlayerDesign.CLASSIC)
            if (design == PlayerDesign.SOUNDCLOUD) {
                putString(KEY_PLAYER_PROGRESS_MODE, PlayerProgressMode.SOUNDCLOUD.name)
                putBoolean(KEY_WAVEFORM_COMMENTS, true)
            } else if (design == PlayerDesign.MODERN) {
                val currentMode = getPlayerProgressMode()
                if (currentMode == PlayerProgressMode.SOUNDCLOUD || !prefs.contains(KEY_PLAYER_PROGRESS_MODE)) {
                    putString(KEY_PLAYER_PROGRESS_MODE, PlayerProgressMode.CLASSIC_BAR.name)
                    putBoolean(KEY_WAVEFORM_COMMENTS, false)
                } else {
                    putBoolean(KEY_WAVEFORM_COMMENTS, currentMode != PlayerProgressMode.CLASSIC_BAR)
                }
            } else {
                if (getPlayerProgressMode() == PlayerProgressMode.SOUNDCLOUD) {
                    putString(KEY_PLAYER_PROGRESS_MODE, PlayerProgressMode.CLASSIC_BAR.name)
                }
                putBoolean(KEY_WAVEFORM_COMMENTS, false)
            }
        }
    }

    fun getPlayerDesignFlow(): Flow<PlayerDesign> = callbackFlow {
        trySend(getPlayerDesign())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_PLAYER_DESIGN || key == KEY_NEW_PLAYER_DESIGN) {
                trySend(getPlayerDesign())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getWaveformCommentsEnabled(): Boolean = prefs.getBoolean(KEY_WAVEFORM_COMMENTS, false)
    fun setWaveformCommentsEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_WAVEFORM_COMMENTS, enabled)
            putString(
                KEY_PLAYER_PROGRESS_MODE,
                if (enabled) PlayerProgressMode.SOUNDCLOUD.name else PlayerProgressMode.CLASSIC_BAR.name
            )
        }
    }

    fun getPlayerProgressMode(): PlayerProgressMode {
        val raw = prefs.getString(KEY_PLAYER_PROGRESS_MODE, null)
        return if (raw != null) {
            try {
                PlayerProgressMode.valueOf(raw)
            } catch (e: Exception) {
                PlayerProgressMode.CLASSIC_BAR
            }
        } else {
            PlayerProgressMode.CLASSIC_BAR
        }
    }

    fun setPlayerProgressMode(mode: PlayerProgressMode) {
        prefs.edit {
            putString(KEY_PLAYER_PROGRESS_MODE, mode.name)
            putBoolean(KEY_WAVEFORM_COMMENTS, mode != PlayerProgressMode.CLASSIC_BAR)
        }
    }

    fun getWaveformCommentsPopupEnabled(): Boolean = prefs.getBoolean(KEY_WAVEFORM_COMMENTS_POPUP, true)
    fun setWaveformCommentsPopupEnabled(enabled: Boolean) =
        prefs.edit { putBoolean(KEY_WAVEFORM_COMMENTS_POPUP, enabled) }

    fun getWaveformColorMode(): WaveformColorMode {
        val raw = prefs.getString(KEY_WAVEFORM_COLOR_MODE, WaveformColorMode.SOUNDCLOUD.name)
        return try {
            WaveformColorMode.valueOf(raw!!)
        } catch (_: Exception) {
            WaveformColorMode.SOUNDCLOUD
        }
    }

    fun setWaveformColorMode(mode: WaveformColorMode) =
        prefs.edit { putString(KEY_WAVEFORM_COLOR_MODE, mode.name) }

    fun getWaveformCustomColor(): Int = prefs.getInt(KEY_WAVEFORM_CUSTOM_COLOR, 0xFFFF5500.toInt())

    fun setWaveformCustomColor(color: Int) =
        prefs.edit { putInt(KEY_WAVEFORM_CUSTOM_COLOR, color) }

    fun getWaveformPauseMode(): WaveformPauseMode {
        val raw = prefs.getString(KEY_WAVEFORM_PAUSE_MODE, WaveformPauseMode.COLLAPSE_TO_LINE.name)
        return runCatching { WaveformPauseMode.valueOf(raw ?: "") }.getOrDefault(WaveformPauseMode.COLLAPSE_TO_LINE)
    }

    fun setWaveformPauseMode(mode: WaveformPauseMode) =
        prefs.edit { putString(KEY_WAVEFORM_PAUSE_MODE, mode.name) }

    fun getSoundCloudReactionsBarEnabled(): Boolean = prefs.getBoolean(KEY_SOUNDCLOUD_REACTIONS_BAR, true)
    fun setSoundCloudReactionsBarEnabled(enabled: Boolean) =
        prefs.edit { putBoolean(KEY_SOUNDCLOUD_REACTIONS_BAR, enabled) }

    /** The top fans and the badges beside a track's numbers, both off until asked for. */
    fun getPanelTopFansShown(): Boolean = prefs.getBoolean(KEY_PANEL_TOP_FANS, false)
    fun setPanelTopFansShown(shown: Boolean) = prefs.edit { putBoolean(KEY_PANEL_TOP_FANS, shown) }
    /** The way to help the artist, beside the numbers of a track. */
    fun getPanelSupportShown(): Boolean = prefs.getBoolean(KEY_PANEL_SUPPORT, true)
    fun setPanelSupportShown(shown: Boolean) = prefs.edit { putBoolean(KEY_PANEL_SUPPORT, shown) }
    fun getPendingPurchase(): String? = prefs.getString(KEY_PENDING_PURCHASE, null)
    fun setPendingPurchase(value: String?) = prefs.edit { if (value == null) remove(KEY_PENDING_PURCHASE) else putString(KEY_PENDING_PURCHASE, value) }

    fun getPanelBadgesShown(): Boolean = prefs.getBoolean(KEY_PANEL_BADGES, false)
    fun setPanelBadgesShown(shown: Boolean) = prefs.edit { putBoolean(KEY_PANEL_BADGES, shown) }

    /** Whether 💸 can be left without paying the artist, which SoundCloud's own app never does. */
    fun getFreeSupportEmoji(): Boolean = prefs.getBoolean(KEY_FREE_SUPPORT, false)
    fun setFreeSupportEmoji(on: Boolean) = prefs.edit { putBoolean(KEY_FREE_SUPPORT, on) }

    /** The payment to an artist the browser was last opened for. */
    fun getPendingSupport(): String? = prefs.getString(KEY_PENDING_SUPPORT, null)
    fun setPendingSupport(value: String?) = prefs.edit { if (value == null) remove(KEY_PENDING_SUPPORT) else putString(KEY_PENDING_SUPPORT, value) }

    fun getSoundCloudParallaxEnabled(): Boolean = prefs.getBoolean(KEY_SOUNDCLOUD_PARALLAX, true)
    fun setSoundCloudParallaxEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_SOUNDCLOUD_PARALLAX, enabled) }

    fun getPlayerSliderStyle(): PlayerSliderStyle {
        val raw = prefs.getString(KEY_PLAYER_SLIDER_STYLE, null)
        return if (raw != null) {
            try {
                PlayerSliderStyle.valueOf(raw)
            } catch (e: Exception) {
                PlayerSliderStyle.BAR
            }
        } else {
            if (getPlayerDesign() == PlayerDesign.PIXEL_PLAYER) {
                PlayerSliderStyle.WAVY
            } else {
                PlayerSliderStyle.BAR
            }
        }
    }

     // Raw slider style: null when the user has never picked one in settings.
     // Players with their own signature look (e.g. the Apple Music capsule
     // slider) fall back to their own design when this is null.
     
    fun getPlayerSliderStyleOrNull(): PlayerSliderStyle? {
        val raw = prefs.getString(KEY_PLAYER_SLIDER_STYLE, null) ?: return null
        return try {
            PlayerSliderStyle.valueOf(raw)
        } catch (e: Exception) {
            null
        }
    }

    fun setPlayerSliderStyle(style: PlayerSliderStyle) {
        prefs.edit { putString(KEY_PLAYER_SLIDER_STYLE, style.name) }
    }

    fun getSoundCloudSlot(index: Int): PlayerActionButtonSlot {
        val defaultSlot = when (index) {
            0 -> PlayerActionButtonSlot.LIKE
            1 -> PlayerActionButtonSlot.COMMENTS
            2 -> PlayerActionButtonSlot.SHARE
            3 -> PlayerActionButtonSlot.QUEUE
            4 -> PlayerActionButtonSlot.MORE
            else -> PlayerActionButtonSlot.NONE
        }
        val raw = prefs.getString("${KEY_SOUNDCLOUD_SLOT_PREFIX}$index", null) ?: return defaultSlot
        return try {
            PlayerActionButtonSlot.valueOf(raw)
        } catch (e: Exception) {
            defaultSlot
        }
    }

    fun setSoundCloudSlot(index: Int, slot: PlayerActionButtonSlot) {
        prefs.edit { putString("${KEY_SOUNDCLOUD_SLOT_PREFIX}$index", slot.name) }
    }

    fun getClassicSlot(index: Int): PlayerActionButtonSlot {
        val defaultSlot = when (index) {
            0 -> PlayerActionButtonSlot.AUDIO_FX
            1 -> PlayerActionButtonSlot.SHUFFLE
            2 -> PlayerActionButtonSlot.REPEAT
            3 -> PlayerActionButtonSlot.QUEUE
            else -> PlayerActionButtonSlot.NONE
        }
        val raw = prefs.getString("${KEY_CLASSIC_SLOT_PREFIX}$index", null) ?: return defaultSlot
        return try {
            PlayerActionButtonSlot.valueOf(raw)
        } catch (e: Exception) {
            defaultSlot
        }
    }

    fun setClassicSlot(index: Int, slot: PlayerActionButtonSlot) {
        prefs.edit { putString("${KEY_CLASSIC_SLOT_PREFIX}$index", slot.name) }
    }

    fun getPixelSlot(index: Int): PlayerActionButtonSlot {
        val defaultSlot = when (index) {
            0 -> PlayerActionButtonSlot.SHUFFLE
            1 -> PlayerActionButtonSlot.REPEAT
            2 -> PlayerActionButtonSlot.LIKE
            3 -> PlayerActionButtonSlot.AUDIO_FX
            else -> PlayerActionButtonSlot.NONE
        }
        val raw = prefs.getString("${KEY_PIXEL_SLOT_PREFIX}$index", null) ?: return defaultSlot
        return try {
            PlayerActionButtonSlot.valueOf(raw)
        } catch (e: Exception) {
            defaultSlot
        }
    }

    fun setPixelSlot(index: Int, slot: PlayerActionButtonSlot) {
        prefs.edit { putString("${KEY_PIXEL_SLOT_PREFIX}$index", slot.name) }
    }

    fun getSlotForDesign(design: PlayerDesign, index: Int): PlayerActionButtonSlot {
        return when (design) {
            PlayerDesign.PIXEL_PLAYER -> getPixelSlot(index)
            PlayerDesign.SOUNDCLOUD -> getSoundCloudSlot(index)
            // The iPad design inherits the Apple Music slots: it has a fixed row
            // of glass buttons (like, lyrics, queue, menu), just like Apple's.
            PlayerDesign.APPLE_MUSIC, PlayerDesign.IPAD -> getAppleMusicSlot(index)
            PlayerDesign.MODERN, PlayerDesign.CLASSIC -> getClassicSlot(index)
        }
    }

    fun setSlotForDesign(design: PlayerDesign, index: Int, slot: PlayerActionButtonSlot) {
        when (design) {
            PlayerDesign.PIXEL_PLAYER -> setPixelSlot(index, slot)
            PlayerDesign.SOUNDCLOUD -> setSoundCloudSlot(index, slot)
            PlayerDesign.APPLE_MUSIC, PlayerDesign.IPAD -> setAppleMusicSlot(index, slot)
            PlayerDesign.MODERN, PlayerDesign.CLASSIC -> setClassicSlot(index, slot)
        }
    }

    fun resetDesignCustomization(design: PlayerDesign) {
        prefs.edit {
            when (design) {
                PlayerDesign.PIXEL_PLAYER -> {
                    remove(KEY_PLAYER_SLIDER_STYLE)
                    for (i in 0..3) {
                        remove("${KEY_PIXEL_SLOT_PREFIX}$i")
                    }
                }
                PlayerDesign.SOUNDCLOUD -> {
                    remove(KEY_WAVEFORM_COMMENTS_POPUP)
                    remove(KEY_SOUNDCLOUD_REACTIONS_BAR)
                    remove(KEY_FREE_SUPPORT)
                    remove(KEY_PANEL_TOP_FANS)
                    remove(KEY_PANEL_BADGES)
                    remove(KEY_PANEL_SUPPORT)
                    remove(KEY_SOUNDCLOUD_PARALLAX)
                    for (i in 0..4) {
                        remove("${KEY_SOUNDCLOUD_SLOT_PREFIX}$i")
                    }
                }
                PlayerDesign.MODERN, PlayerDesign.CLASSIC -> {
                    remove(KEY_PLAYER_SLIDER_STYLE)
                    remove(KEY_PLAYER_PROGRESS_MODE)
                    remove(KEY_WAVEFORM_COMMENTS_POPUP)
                    for (i in 0..3) {
                        remove("${KEY_CLASSIC_SLOT_PREFIX}$i")
                    }
                }
                PlayerDesign.APPLE_MUSIC -> {
                    remove(KEY_APPLE_MUSIC_CONTROLS_ALIGN)
                    remove(KEY_APPLE_TABLET_LANDSCAPE_LAYOUT)
                    remove(KEY_APPLE_MUSIC_PORTRAIT_ART)
                    remove(KEY_HIDE_VOLUME_SLIDER)
                    for (i in 0..3) {
                        remove("${KEY_APPLE_MUSIC_SLOT_PREFIX}$i")
                    }
                }
                PlayerDesign.IPAD -> {
                    // The iPad design has no customizable slots — only the cover mode.
                    remove(KEY_APPLE_TABLET_COVER_MODE)
                }
            }
        }
    }

    fun getSlot(mode: PlayerProgressMode, index: Int): PlayerActionButtonSlot {
        return if (mode == PlayerProgressMode.SOUNDCLOUD) {
            getSoundCloudSlot(index)
        } else {
            getClassicSlot(index)
        }
    }

    fun setSlot(mode: PlayerProgressMode, index: Int, slot: PlayerActionButtonSlot) {
        if (mode == PlayerProgressMode.SOUNDCLOUD) {
            setSoundCloudSlot(index, slot)
        } else {
            setClassicSlot(index, slot)
        }
    }

    fun resetSoundCloudCustomization() {
        prefs.edit {
            remove(KEY_WAVEFORM_COMMENTS_POPUP)
            remove(KEY_SOUNDCLOUD_REACTIONS_BAR)
            remove(KEY_FREE_SUPPORT)
            remove(KEY_PANEL_TOP_FANS)
            remove(KEY_PANEL_BADGES)
            remove(KEY_PANEL_SUPPORT)
            remove(KEY_SOUNDCLOUD_PARALLAX)
            for (i in 0..4) {
                remove("${KEY_SOUNDCLOUD_SLOT_PREFIX}$i")
            }
            for (i in 0..3) {
                remove("${KEY_CLASSIC_SLOT_PREFIX}$i")
            }
            for (i in 0..3) {
                remove("${KEY_PIXEL_SLOT_PREFIX}$i")
            }
        }
    }

    fun bottomMenuBlurFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_BOTTOM_MENU_BLUR) trySend(getBottomMenuBlurEnabled())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getBottomMenuBlurEnabled())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getSavePositionEnabled(): Boolean = prefs.getBoolean(KEY_SAVE_POSITION, true)
    fun setSavePositionEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_SAVE_POSITION, enabled) }

    fun savePosition(position: Long) {
        if (getSavePositionEnabled()) {
            prefs.edit { putLong(KEY_POSITION, position) }
        }
    }

    fun savePlaybackState(
        track: Track?,
        position: Long,
        queue: List<Track>,
        context: PlaybackContext?,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode,
        currentQueueIndex: Int = -1
    ) {
        if (!getPersistentQueueEnabled()) {
            prefs.edit {
                putBoolean(KEY_SHUFFLE_MODE, shuffleEnabled)
                putString(KEY_REPEAT_MODE, repeatMode.name)
                remove(KEY_TRACK_JSON)
                remove("last_queue_index")
                synchronized(queueLock) {
                    if (queueFile.exists()) queueFile.delete()
                    lastWrittenQueue = null
                    queueVersion++
                }
                remove(KEY_POSITION)
                remove(KEY_CONTEXT_JSON)
            }
            return
        }

        synchronized(queueLock) {
            val previous = lastWrittenQueue
            // Identity includes metadata replacements even when the song ID is unchanged.
            if (previous == null || writtenVersion != queueVersion || !queueFile.exists() ||
                !sameQueueEntries(previous, queue)
            ) {
                val safeQueue = (queue as List<*>).filterIsInstance<Track>()
                if (safeQueue.isEmpty()) {
                    if (queueFile.exists()) queueFile.delete()
                    lastWrittenQueue = null
                    queueVersion++
                    prefs.edit { remove("last_queue_full_json") }
                } else {
                    try {
                        writeQueueAtomically(queueFile) { writer ->
                            gson.toJson(safeQueue, writer)
                        }
                        lastWrittenQueue = safeQueue
                        queueVersion++
                        writtenVersion = queueVersion
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }

        val safeTrack = if (track is Track && track.id != 0L) track else null
        prefs.edit {
            if (safeTrack != null) putString(KEY_TRACK_JSON, gson.toJson(safeTrack)) else remove(KEY_TRACK_JSON)
            putInt("last_queue_index", currentQueueIndex)
            putString(KEY_CONTEXT_JSON, gson.toJson(context))
            if (getSavePositionEnabled()) putLong(KEY_POSITION, position) else remove(KEY_POSITION)
            putBoolean(KEY_SHUFFLE_MODE, shuffleEnabled)
            putString(KEY_REPEAT_MODE, repeatMode.name)
        }
    }

    fun saveAudioControls(state: AudioEffectsState, equalizer: EqualizerState) {
        prefs.edit {
            putString(KEY_EFFECTS, gson.toJson(state))
            putString(KEY_EQUALIZER_STATE, gson.toJson(equalizer))
        }
    }

    fun saveEffects(state: AudioEffectsState) {
        prefs.edit { putString(KEY_EFFECTS, gson.toJson(state)) }
    }

    fun getAudioFxPresets(): Map<String, AudioFxPreset> {
        val json = prefs.getString(KEY_AUDIO_FX_PRESETS, null) ?: return emptyMap()
        val saved = runCatching { com.google.gson.JsonParser.parseString(json) }.getOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyMap()
        val presets = LinkedHashMap<String, AudioFxPreset>()
        for ((rawName, element) in saved.entrySet()) {
            val name = rawName.trim().take(AudioFxPreset.MAX_NAME_LENGTH)
            if (name.isEmpty() || presets.keys.any { it.equals(name, ignoreCase = true) }) continue
            decodeAudioFxPreset(element)?.let { presets[name] = it }
        }
        return presets
    }

    fun saveAudioFxPresets(presets: Map<String, AudioFxPreset>) {
        prefs.edit { putString(KEY_AUDIO_FX_PRESETS, gson.toJson(presets)) }
    }

    internal fun getAudioFxPresetActivation(): AudioFxPresetActivation? {
        val json = prefs.getString(KEY_AUDIO_FX_PRESET_ACTIVATION, null) ?: return null
        val saved = runCatching { com.google.gson.JsonParser.parseString(json) }.getOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val name = saved.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() } ?: return null
        val previous = decodeAudioFxPreset(saved.get("previous")) ?: return null
        return AudioFxPresetActivation(name, previous)
    }

    /**
     * Reads a preset whatever version of the app wrote it. Gson fills a missing field with null or zero
     * rather than its Kotlin default, so a preset saved before an effect existed came back with holes in
     * it; each part is laid over a default instance instead, and numbers that cannot be right fall back.
     */
    private fun decodeAudioFxPreset(element: com.google.gson.JsonElement?): AudioFxPreset? {
        val saved = element?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val effects = decodeWithDefaults(saved.get("effects"), AudioEffectsState(), AudioEffectsState::class.java) ?: return null
        val equalizer = decodeWithDefaults(saved.get("equalizer"), EqualizerState(), EqualizerState::class.java) ?: EqualizerState()
        val gains = List(16) { i ->
            equalizer.bandGainsDb.getOrNull(i)?.takeIf { it.isFinite() }?.coerceIn(-12f, 12f) ?: 0f
        }
        val cleanEqualizer = equalizer.copy(
            bandGainsDb = gains,
            preampDb = equalizer.preampDb.takeIf { it.isFinite() }?.coerceIn(-12f, 12f) ?: 0f,
        )
        val speed = effects.speed.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.5f, 2f) ?: 1f
        return AudioFxPreset(effects.copy(speed = speed), cleanEqualizer).portable()
    }

    /** [defaults] with every field [element] holds that still makes a valid object laid on top. */
    private fun <T : Any> decodeWithDefaults(element: com.google.gson.JsonElement?, defaults: T, type: Class<T>): T? {
        val saved = element?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        fun valid(value: T?): Boolean = value != null && runCatching { value.hashCode() }.isSuccess
        val merged = gson.toJsonTree(defaults).asJsonObject
        saved.entrySet().forEach { (key, value) -> if (!value.isJsonNull) merged.add(key, value) }
        runCatching { gson.fromJson(merged, type) }.getOrNull()?.takeIf(::valid)?.let { return it }
        // Something in there does not fit (an unknown enum, a string where a number was): keep the rest.
        val safe = gson.toJsonTree(defaults).asJsonObject
        for ((key, value) in saved.entrySet()) {
            if (value.isJsonNull) continue
            val attempt = safe.deepCopy().apply { add(key, value) }
            if (valid(runCatching { gson.fromJson(attempt, type) }.getOrNull())) safe.add(key, value)
        }
        return runCatching { gson.fromJson(safe, type) }.getOrNull()?.takeIf(::valid)
    }

    internal fun saveAudioFxPresetActivation(activation: AudioFxPresetActivation?) {
        prefs.edit { putString(KEY_AUDIO_FX_PRESET_ACTIVATION, activation?.let(gson::toJson)) }
    }

    fun getEqualizerState(): EqualizerState {
        val json = prefs.getString(KEY_EQUALIZER_STATE, null) ?: return EqualizerState()
        return try {
            val state = gson.fromJson(json, EqualizerState::class.java)
            if (state == null || (state.bandGainsDb as List<Float>?) == null || (state.selectedPreset as String?) == null) {
                EqualizerState(
                    isEnabled = state?.isEnabled ?: false,
                    preampDb = state?.preampDb ?: 0f,
                    bandGainsDb = state?.bandGainsDb ?: List(16) { 0f },
                    selectedPreset = state?.selectedPreset ?: "Flat",
                    autoProfileId = state?.autoProfileId,
                    autoProfileName = state?.autoProfileName,
                    autoProfileSource = state?.autoProfileSource,
                    autoProfileDeviceKey = state?.autoProfileDeviceKey,
                    autoProfileDeviceName = state?.autoProfileDeviceName
                )
            } else {
                state
            }
        } catch (_: Exception) {
            EqualizerState()
        }
    }

    fun saveEqualizerState(state: EqualizerState) {
        prefs.edit { putString(KEY_EQUALIZER_STATE, gson.toJson(state)) }
    }

    /** Whether a profile remembered for a headphone is restored when it is connected again. */
    fun getAutoEqAutoApply(): Boolean = prefs.getBoolean(KEY_EQ_AUTO_APPLY, false)

    fun setAutoEqAutoApply(enabled: Boolean) = prefs.edit { putBoolean(KEY_EQ_AUTO_APPLY, enabled) }

    fun getSavedEqProfileForDevice(deviceKey: String): SavedEqProfile? {
        if (deviceKey.isBlank()) return null
        return readSavedEqProfiles()[deviceKey]
    }

    fun saveEqProfileForDevice(profile: SavedEqProfile) {
        if (profile.deviceKey.isBlank()) return
        val current = readSavedEqProfiles().toMutableMap()
        current[profile.deviceKey] = profile
        prefs.edit { putString(KEY_EQ_DEVICE_PROFILES, gson.toJson(current)) }
    }

    fun clearSavedEqProfileForDevice(deviceKey: String) {
        if (deviceKey.isBlank()) return
        val current = readSavedEqProfiles().toMutableMap()
        current.remove(deviceKey)
        prefs.edit { putString(KEY_EQ_DEVICE_PROFILES, gson.toJson(current)) }
    }

    private fun readSavedEqProfiles(): Map<String, SavedEqProfile> {
        val raw = prefs.getString(KEY_EQ_DEVICE_PROFILES, null) ?: return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, SavedEqProfile>>() {}.type
            gson.fromJson<Map<String, SavedEqProfile>>(raw, type) ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveDownloadLocation(uriString: String?) {
        if (uriString != null) prefs.edit { putString(KEY_DOWNLOAD_DIR, uriString) } else prefs.edit {
            remove(
                KEY_DOWNLOAD_DIR
            )
        }
    }

    fun getDownloadLocation(): String? = prefs.getString(KEY_DOWNLOAD_DIR, null)
    /** How many songs of a list one click on Download fetches; 0 is all of them. */
    fun getDownloadCount(): Int = prefs.getInt(KEY_DOWNLOAD_COUNT, 0).coerceAtLeast(0)
    fun setDownloadCount(count: Int) = prefs.edit { putInt(KEY_DOWNLOAD_COUNT, count) }

    fun getLastTrack(): Track? {
        if (!getPersistentQueueEnabled()) return null
        val json = prefs.getString(KEY_TRACK_JSON, null) ?: return null
        return try {
            val track = gson.fromJson(json, Track::class.java)
            if (track != null && track.id != 0L) track else null
        } catch (_: Exception) {
            null
        }
    }

    fun getLastPosition(): Long = if (getSavePositionEnabled()) prefs.getLong(KEY_POSITION, 0L) else 0L
    fun getLastQueueIndex(): Int = if (getPersistentQueueEnabled()) prefs.getInt("last_queue_index", -1) else -1
    fun getLastQueue(): List<Track> {
        if (!getPersistentQueueEnabled()) return emptyList()
        // Deliberately parse a concrete Track[] instead of using TypeToken<List<Track>>.
        // The queue is the one persisted structure whose corruption used to reach the
        // player's save path (LinkedTreeMap cannot be cast to Track), so it must not
        // depend on reflective generic signatures surviving R8.
        if (queueFile.exists()) {
            return try {
                synchronized(queueLock) {
                    queueFile.bufferedReader(Charsets.UTF_8).use { reader ->
                        gson.fromJson<Array<Track>>(reader, Array<Track>::class.java)?.filterNotNull() ?: emptyList()
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
        val json = prefs.getString("last_queue_full_json", null) ?: return emptyList()
        return try {
            gson.fromJson<Array<Track>>(json, Array<Track>::class.java)?.filterNotNull() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getLastContext(): PlaybackContext? {
        if (!getPersistentQueueEnabled()) return null
        val json = prefs.getString(KEY_CONTEXT_JSON, null) ?: return null
        return try {
            val ctx = gson.fromJson(json, PlaybackContext::class.java)
            if (ctx == null || (ctx.displayText as String?) == null || (ctx.navigationId as String?) == null) {
                null
            } else {
                ctx
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getLastShuffleEnabled(): Boolean = prefs.getBoolean(KEY_SHUFFLE_MODE, false)
    fun getLastRepeatMode(): RepeatMode {
        val modeName = prefs.getString(KEY_REPEAT_MODE, RepeatMode.NONE.name); return try {
            RepeatMode.valueOf(modeName ?: RepeatMode.NONE.name)
        } catch (_: Exception) {
            RepeatMode.NONE
        }
    }

    fun getLastEffects(): AudioEffectsState {
        val json = prefs.getString(KEY_EFFECTS, null) ?: return AudioEffectsState()
        return try {
            val state = gson.fromJson(json, AudioEffectsState::class.java)
            if (state == null || (state.ambientType as String?) == null || (state.normalizationLevel as NormalizationLevel?) == null) {
                AudioEffectsState(
                    speed = state?.speed ?: 1f,
                    isPitchEnabled = state?.isPitchEnabled ?: true,
                    fixedPitch = state?.fixedPitch,
                    is8DEnabled = state?.is8DEnabled ?: false,
                    isMuffledEnabled = state?.isMuffledEnabled ?: false,
                    isBassBoostEnabled = state?.isBassBoostEnabled ?: false,
                    isReverbEnabled = state?.isReverbEnabled ?: false,
                    isRainEnabled = state?.isRainEnabled ?: false,
                    rainVolume = state?.rainVolume ?: 1.0f,
                    bassBoostIntensity = state?.bassBoostIntensity ?: 0.5f,
                    eightDSpeed = state?.eightDSpeed ?: 0.5f,
                    reverbIntensity = state?.reverbIntensity ?: 0.5f,
                    muffledIntensity = state?.muffledIntensity ?: 0.5f,
                    isEarrapeEnabled = state?.isEarrapeEnabled ?: false,
                    earrapeIntensity = state?.earrapeIntensity ?: 1.0f,
                    isMonoEnabled = state?.isMonoEnabled ?: false,
                    isNormalizationEnabled = state?.isNormalizationEnabled ?: false,
                    normalizationLevel = state?.normalizationLevel ?: NormalizationLevel.NORMAL,
                    isVintageMp3Enabled = state?.isVintageMp3Enabled ?: false,
                    vintageMp3Compression = state?.vintageMp3Compression ?: 0.75f,
                    isVocalRemoverEnabled = state?.isVocalRemoverEnabled ?: false,
                    vocalRemoverLevel = state?.vocalRemoverLevel ?: 1.0f,
                    isVocalBoostEnabled = state?.isVocalBoostEnabled ?: false,
                    vocalBoostIntensity = state?.vocalBoostIntensity ?: 0.75f,
                    isFlangerEnabled = state?.isFlangerEnabled ?: false,
                    flangerIntensity = state?.flangerIntensity ?: 0.75f,
                    flangerSpeed = state?.flangerSpeed ?: 0.50f,
                    isPartyNextDoorEnabled = state?.isPartyNextDoorEnabled ?: false,
                    partyNextDoorIsolation = state?.partyNextDoorIsolation ?: 0.60f,
                    partyNextDoorReverb = state?.partyNextDoorReverb ?: 0.50f,
                    partyNextDoorBassRumble = state?.partyNextDoorBassRumble ?: 0.70f,
                    isSuperWideEnabled = state?.isSuperWideEnabled ?: false,
                    superWideWidth = state?.superWideWidth ?: 0.70f,
                    superWideDepth = state?.superWideDepth ?: 0.50f,
                    isVinylLoFiEnabled = state?.isVinylLoFiEnabled ?: false,
                    vinylCrackles = state?.vinylCrackles ?: 0.65f,
                    vinylFlutter = state?.vinylFlutter ?: 0.50f,
                    isPhaserEnabled = state?.isPhaserEnabled ?: false,
                    phaserSpeed = state?.phaserSpeed ?: 0.50f,
                    phaserFeedback = state?.phaserFeedback ?: 0.65f,
                    isMegaphoneEnabled = state?.isMegaphoneEnabled ?: false,
                    megaphoneTone = state?.megaphoneTone ?: 0.50f,
                    megaphoneDrive = state?.megaphoneDrive ?: 0.60f,
                    isRobotVocoderEnabled = state?.isRobotVocoderEnabled ?: false,
                    robotFrequency = state?.robotFrequency ?: 0.40f,
                    robotMix = state?.robotMix ?: 0.75f,
                    isChorusEnabled = state?.isChorusEnabled ?: false,
                    chorusRate = state?.chorusRate ?: 0.30f,
                    chorusDepth = state?.chorusDepth ?: 0.70f,
                    isUnderwaterEnabled = state?.isUnderwaterEnabled ?: false,
                    underwaterDepth = state?.underwaterDepth ?: 0.60f,
                    underwaterBubbles = state?.underwaterBubbles ?: 0.40f,
                    isTranceGateEnabled = state?.isTranceGateEnabled ?: false,
                    tranceGateSpeed = state?.tranceGateSpeed ?: 0.50f,
                    tranceGatePattern = state?.tranceGatePattern ?: 0.85f,
                    tranceGateMix = state?.tranceGateMix ?: 0.90f,
                    isPingPongDelayEnabled = state?.isPingPongDelayEnabled ?: false,
                    pingPongDelayTime = state?.pingPongDelayTime ?: 0.45f,
                    pingPongFeedback = state?.pingPongFeedback ?: 0.60f,
                    isChiptuneEnabled = state?.isChiptuneEnabled ?: false,
                    chiptuneBits = state?.chiptuneBits ?: 0.50f,
                    chiptuneSampleRate = state?.chiptuneSampleRate ?: 0.55f,
                    isShimmerReverbEnabled = state?.isShimmerReverbEnabled ?: false,
                    shimmerSize = state?.shimmerSize ?: 0.65f,
                    shimmerMix = state?.shimmerMix ?: 0.60f,
                    isRotarySpeakerEnabled = state?.isRotarySpeakerEnabled ?: false,
                    rotarySpeed = state?.rotarySpeed ?: 0.40f,
                    rotaryDepth = state?.rotaryDepth ?: 0.75f,
                    isTapeSaturationEnabled = state?.isTapeSaturationEnabled ?: false,
                    tapeWarmth = state?.tapeWarmth ?: 0.65f,
                    tapeExciter = state?.tapeExciter ?: 0.50f,
                    isSubOctaverEnabled = state?.isSubOctaverEnabled ?: false,
                    subOctaverLevel = state?.subOctaverLevel ?: 0.70f,
                    subOctaverCutoff = state?.subOctaverCutoff ?: 0.50f,
                    isEmptyMallEnabled = state?.isEmptyMallEnabled ?: false,
                    emptyMallDistance = state?.emptyMallDistance ?: 0.65f,
                    emptyMallReverb = state?.emptyMallReverb ?: 0.55f,
                    isGramophoneEnabled = state?.isGramophoneEnabled ?: false,
                    gramophoneAge = state?.gramophoneAge ?: 0.65f,
                    gramophoneHorn = state?.gramophoneHorn ?: 0.60f,
                    isReverseEchoEnabled = state?.isReverseEchoEnabled ?: false,
                    reverseEchoTime = state?.reverseEchoTime ?: 0.50f,
                    reverseEchoFeedback = state?.reverseEchoFeedback ?: 0.55f,
                    isStadiumEnabled = state?.isStadiumEnabled ?: false,
                    stadiumSize = state?.stadiumSize ?: 0.65f,
                    stadiumAtmosphere = state?.stadiumAtmosphere ?: 0.60f,
                    isWalkmanEnabled = state?.isWalkmanEnabled ?: false,
                    walkmanDrive = state?.walkmanDrive ?: 0.65f,
                    walkmanHiss = state?.walkmanHiss ?: 0.40f,
                    isAsmrVocalEnabled = state?.isAsmrVocalEnabled ?: false,
                    asmrProximity = state?.asmrProximity ?: 0.70f,
                    asmrAir = state?.asmrAir ?: 0.65f,
                    isNightDriveEnabled = state?.isNightDriveEnabled ?: false,
                    nightDriveCabin = state?.nightDriveCabin ?: 0.65f,
                    nightDriveRoad = state?.nightDriveRoad ?: 0.45f,
                    ambientType = state?.ambientType ?: "rain",
                    isEqualizerEnabled = state?.isEqualizerEnabled ?: false
                )
            } else {
                state
            }
        } catch (_: Exception) {
            AudioEffectsState()
        }
    }

    fun getPinnedAudioFx(): List<String> {
        val stored = prefs.getString(KEY_PINNED_AUDIO_FX, null)
        val json = stored ?: prefs.getString(KEY_LEGACY_PINNED_AUDIO_FX, null)
        val pinned = json?.let { raw ->
            runCatching {
                val type = object : TypeToken<List<String?>>() {}.type
                gson.fromJson<List<String?>>(raw, type)?.filterNotNull()?.distinct()
            }.getOrNull()
        } ?: DEFAULT_PINNED_AUDIO_FX
        // Saved presets have a row of their own now; the grid holds effects only.
        return pinned.filterNot(AudioFxPreset::isTileId)
    }

    fun setPinnedAudioFx(fxIds: List<String>) {
        prefs.edit { putString(KEY_PINNED_AUDIO_FX, gson.toJson(fxIds)) }
    }

    fun getSoundCloudHistorySyncEnabled(): Boolean = prefs.getBoolean(KEY_SOUNDCLOUD_HISTORY_SYNC, true)

    fun setSoundCloudHistorySyncEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_SOUNDCLOUD_HISTORY_SYNC, enabled) }
    }

    // What the SoundCloud telemetry may carry beyond the plays themselves. The plays are the
    // master switch above; these only narrow what goes with them.
    fun getScTelemetryContextsEnabled(): Boolean = prefs.getBoolean("sc_telemetry_contexts", true)
    fun setScTelemetryContextsEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_contexts", enabled) }

    fun getScTelemetrySourceEnabled(): Boolean = prefs.getBoolean("sc_telemetry_source", true)
    fun setScTelemetrySourceEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_source", enabled) }

    fun getScTelemetryDeviceEnabled(): Boolean = prefs.getBoolean("sc_telemetry_device", false)
    fun setScTelemetryDeviceEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_device", enabled) }

    fun getScTelemetryLinkAccountEnabled(): Boolean = prefs.getBoolean("sc_telemetry_link_account", true)
    fun setScTelemetryLinkAccountEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_link_account", enabled) }

    fun getScTelemetryDownloadsEnabled(): Boolean = prefs.getBoolean("sc_telemetry_downloads", true)
    fun setScTelemetryDownloadsEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_downloads", enabled) }

    fun getScTelemetryAltSourcesEnabled(): Boolean = prefs.getBoolean("sc_telemetry_alt_sources", true)
    fun setScTelemetryAltSourcesEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_alt_sources", enabled) }

    fun getScTelemetryPreviewsEnabled(): Boolean = prefs.getBoolean("sc_telemetry_previews", false)
    fun setScTelemetryPreviewsEnabled(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_previews", enabled) }

    fun getScTelemetryWifiOnly(): Boolean = prefs.getBoolean("sc_telemetry_wifi_only", false)
    fun setScTelemetryWifiOnly(enabled: Boolean) = prefs.edit { putBoolean("sc_telemetry_wifi_only", enabled) }


    fun getProxyEnabled(): Boolean = prefs.getBoolean(KEY_PROXY_ENABLED, false)

    fun setProxyEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_PROXY_ENABLED, enabled) }
    }

    fun getProxyType(): String = prefs.getString(KEY_PROXY_TYPE, "HTTP") ?: "HTTP"

    fun setProxyType(type: String) {
        prefs.edit { putString(KEY_PROXY_TYPE, type) }
    }

    fun getProxyHost(): String = prefs.getString(KEY_PROXY_HOST, "") ?: ""

    fun setProxyHost(host: String) {
        prefs.edit { putString(KEY_PROXY_HOST, host.trim()) }
    }

    fun getProxyPort(): Int = prefs.getInt(KEY_PROXY_PORT, 8080)

    fun setProxyPort(port: Int) {
        prefs.edit { putInt(KEY_PROXY_PORT, port) }
    }

    fun getProxyAuthEnabled(): Boolean = prefs.getBoolean(KEY_PROXY_AUTH_ENABLED, false)

    fun setProxyAuthEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_PROXY_AUTH_ENABLED, enabled) }
    }

    fun getProxyUsername(): String = prefs.getString(KEY_PROXY_USERNAME, "") ?: ""

    fun setProxyUsername(username: String) {
        prefs.edit { putString(KEY_PROXY_USERNAME, username.trim()) }
    }

    fun getProxyPassword(): String = prefs.getString(KEY_PROXY_PASSWORD, "") ?: ""

    fun setProxyPassword(password: String) {
        prefs.edit { putString(KEY_PROXY_PASSWORD, password) }
    }

    // Proxy Profiles (Multi-proxy list)
    fun getSavedProxyProfiles(): List<com.alananasss.kittytune.data.network.ProxyProfile> {
        val json = prefs.getString(KEY_PROXY_PROFILES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<com.alananasss.kittytune.data.network.ProxyProfile>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveProxyProfiles(profiles: List<com.alananasss.kittytune.data.network.ProxyProfile>) {
        prefs.edit { putString(KEY_PROXY_PROFILES, gson.toJson(profiles)) }
    }

    fun addOrUpdateProxyProfile(profile: com.alananasss.kittytune.data.network.ProxyProfile) {
        val list = getSavedProxyProfiles().toMutableList()
        val index = list.indexOfFirst { it.id == profile.id }
        if (index >= 0) {
            list[index] = profile
        } else {
            list.add(profile)
        }
        saveProxyProfiles(list)
    }

    fun deleteProxyProfile(profileId: String) {
        val list = getSavedProxyProfiles().filterNot { it.id == profileId }
        saveProxyProfiles(list)
        if (getSelectedProxyProfileId() == profileId) {
            setSelectedProxyProfileId(null)
        }
    }

    // Zapret: in-app DPI bypass (no folder, no VPN, no proxy)
    fun getZapretEnabled(): Boolean = prefs.getBoolean(KEY_ZAPRET_ENABLED, false)

    fun setZapretEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ZAPRET_ENABLED, enabled) }
    }

    fun getZapretStrategy(): String =
        prefs.getString(KEY_ZAPRET_STRATEGY, "split2") ?: "split2"

    fun setZapretStrategy(strategyId: String) {
        prefs.edit { putString(KEY_ZAPRET_STRATEGY, strategyId) }
    }

    fun getZapretDomains(): Set<String> {
        val raw = prefs.getString(KEY_ZAPRET_DOMAINS, "") ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split(",", ";", "\n").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
    }

    fun setZapretDomains(domains: Set<String>) {
        prefs.edit { putString(KEY_ZAPRET_DOMAINS, domains.sorted().joinToString(",")) }
    }

    fun getZapretAutoChecked(): Boolean = prefs.getBoolean(KEY_ZAPRET_AUTO_CHECKED, false)

    fun setZapretAutoChecked(checked: Boolean) {
        prefs.edit { putBoolean(KEY_ZAPRET_AUTO_CHECKED, checked) }
    }

    fun getLikedSpotifyArtists(): Set<String> {
        return prefs.getStringSet("liked_spotify_artists", emptySet()) ?: emptySet()
    }

    fun isSpotifyArtistLiked(artistId: String): Boolean {
        return getLikedSpotifyArtists().contains(artistId)
    }

    fun toggleLikeSpotifyArtist(artistId: String): Boolean {
        val current = getLikedSpotifyArtists().toMutableSet()
        val isNowLiked = if (current.contains(artistId)) {
            current.remove(artistId)
            false
        } else {
            current.add(artistId)
            true
        }
        prefs.edit { putStringSet("liked_spotify_artists", current) }
        likedSpotifyArtistsVersion.value++
        return isNowLiked
    }

    fun saveSpotifyArtistMapping(numericId: Long, spotifyId: String) {
        prefs.edit { putString("spotify_artist_mapping_$numericId", spotifyId) }
    }

    fun getSpotifyArtistIdForStableId(numericId: Long): String? {
        return prefs.getString("spotify_artist_mapping_$numericId", null)
    }

    fun removeSpotifyArtistMapping(numericId: Long) {
        prefs.edit { remove("spotify_artist_mapping_$numericId") }
    }

    fun getSelectedProxyProfileId(): String? = prefs.getString(KEY_SELECTED_PROXY_PROFILE_ID, null)

    fun setSelectedProxyProfileId(id: String?) {
        prefs.edit {
            if (id != null) putString(KEY_SELECTED_PROXY_PROFILE_ID, id)
            else remove(KEY_SELECTED_PROXY_PROFILE_ID)
        }
    }

    fun getTrackRemovalMethod(): TrackRemovalMethod {
        val raw = prefs.getString(KEY_TRACK_REMOVAL_METHOD, TrackRemovalMethod.SWIPE_AND_MENU.name)
        return try {
            TrackRemovalMethod.valueOf(raw ?: TrackRemovalMethod.SWIPE_AND_MENU.name)
        } catch (_: Exception) {
            TrackRemovalMethod.SWIPE_AND_MENU
        }
    }

    fun getLastActiveTrackRemovalMethod(): TrackRemovalMethod {
        val raw = prefs.getString(KEY_LAST_ACTIVE_TRACK_REMOVAL_METHOD, TrackRemovalMethod.SWIPE_AND_MENU.name)
        return try {
            val parsed = TrackRemovalMethod.valueOf(raw ?: TrackRemovalMethod.SWIPE_AND_MENU.name)
            if (parsed == TrackRemovalMethod.DISABLED) TrackRemovalMethod.SWIPE_AND_MENU else parsed
        } catch (_: Exception) {
            TrackRemovalMethod.SWIPE_AND_MENU
        }
    }

    fun getTrackRemovalMethodFlow(): kotlinx.coroutines.flow.Flow<TrackRemovalMethod> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getTrackRemovalMethod())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TRACK_REMOVAL_METHOD) {
                trySend(getTrackRemovalMethod())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun setTrackRemovalMethod(method: TrackRemovalMethod) {
        val current = getTrackRemovalMethod()
        prefs.edit {
            if (method != TrackRemovalMethod.DISABLED) {
                putString(KEY_LAST_ACTIVE_TRACK_REMOVAL_METHOD, method.name)
            } else if (current != TrackRemovalMethod.DISABLED) {
                putString(KEY_LAST_ACTIVE_TRACK_REMOVAL_METHOD, current.name)
            }
            putString(KEY_TRACK_REMOVAL_METHOD, method.name)
        }
    }

    fun setTrackRemovalEnabled(enabled: Boolean) {
        if (enabled) {
            if (getTrackRemovalMethod() == TrackRemovalMethod.DISABLED) {
                setTrackRemovalMethod(getLastActiveTrackRemovalMethod())
            }
        } else {
            setTrackRemovalMethod(TrackRemovalMethod.DISABLED)
        }
    }

    /**
     * Controls what swiping a track row does. Defaults to [TrackSwipeAction.REMOVE] to preserve
     * KittyTune's existing behavior until the user opts into SoundCloud-style Swipe-to-Play-Next.
     */
    fun getTrackSwipeAction(): TrackSwipeAction {
        val raw = prefs.getString(KEY_TRACK_SWIPE_ACTION, TrackSwipeAction.REMOVE.name)
        return try {
            TrackSwipeAction.valueOf(raw ?: TrackSwipeAction.REMOVE.name)
        } catch (_: Exception) {
            TrackSwipeAction.REMOVE
        }
    }

    fun getTrackSwipeActionFlow(): kotlinx.coroutines.flow.Flow<TrackSwipeAction> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getTrackSwipeAction())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TRACK_SWIPE_ACTION) {
                trySend(getTrackSwipeAction())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun setTrackSwipeAction(action: TrackSwipeAction) {
        prefs.edit { putString(KEY_TRACK_SWIPE_ACTION, action.name) }
    }

    fun setCachedUserId(id: Long) {
        prefs.edit { putLong(KEY_CACHED_USER_ID, id) }
    }

    fun getCachedUserId(): Long {
        return prefs.getLong(KEY_CACHED_USER_ID, 0L)
    }

    fun setCachedUsername(username: String?) {
        prefs.edit {
            if (username != null) putString(KEY_CACHED_USERNAME, username)
            else remove(KEY_CACHED_USERNAME)
        }
    }

    fun getCachedUsername(): String? {
        return prefs.getString(KEY_CACHED_USERNAME, null)
    }

    fun setCachedAvatarUrl(avatarUrl: String?) {
        prefs.edit {
            if (!avatarUrl.isNullOrBlank()) putString(KEY_CACHED_AVATAR_URL, avatarUrl)
            else remove(KEY_CACHED_AVATAR_URL)
        }
    }

    fun getCachedAvatarUrl(): String? = prefs.getString(KEY_CACHED_AVATAR_URL, null)

    // Audio Provider Order
    fun getAudioProviderOrder(): List<com.alananasss.kittytune.audio.providers.AudioProviderOrderItem> {
        val raw = prefs.getString(KEY_AUDIO_PROVIDER_ORDER, null)
        return com.alananasss.kittytune.audio.providers.AudioProviderOrder.deserialize(raw)
    }

    fun setAudioProviderOrder(order: List<com.alananasss.kittytune.audio.providers.AudioProviderOrderItem>) {
        prefs.edit { putString(KEY_AUDIO_PROVIDER_ORDER, com.alananasss.kittytune.audio.providers.AudioProviderOrder.serialize(order)) }
    }

    // Disabled audio providers (traffic saver for Qobuz / TIDAL / Deezer)
    fun getDisabledAudioProviders(): Set<com.alananasss.kittytune.audio.providers.AudioProviderOrderItem> {
        val raw = prefs.getString(KEY_DISABLED_AUDIO_PROVIDERS, null)
        return com.alananasss.kittytune.audio.providers.AudioProviderOrder.deserializeDisabled(raw)
    }

    fun isAudioProviderDisabled(provider: com.alananasss.kittytune.audio.providers.AudioProviderOrderItem): Boolean {
        return provider.isDisableable() && provider in getDisabledAudioProviders()
    }

    fun setAudioProviderDisabled(provider: com.alananasss.kittytune.audio.providers.AudioProviderOrderItem, disabled: Boolean) {
        if (!provider.isDisableable()) return
        val current = getDisabledAudioProviders().toMutableSet()
        if (disabled) current.add(provider) else current.remove(provider)
        prefs.edit { putString(KEY_DISABLED_AUDIO_PROVIDERS, com.alananasss.kittytune.audio.providers.AudioProviderOrder.serializeDisabled(current)) }
    }

    /** When true, Qobuz / TIDAL / Deezer are skipped automatically while on a metered (mobile) network. */
    fun getDisableProvidersOnMetered(): Boolean = prefs.getBoolean(KEY_DISABLE_PROVIDERS_ON_METERED, false)

    fun setDisableProvidersOnMetered(enabled: Boolean) = prefs.edit { putBoolean(KEY_DISABLE_PROVIDERS_ON_METERED, enabled) }

    /** Master traffic switch: eco streams, light covers and no animated artwork on every source at once. */
    fun getDataSaverEnabled(): Boolean = prefs.getBoolean(KEY_DATA_SAVER, false)

    fun setDataSaverEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_DATA_SAVER, enabled) }

    /** When true, the data saver only bites while the device is on a metered (mobile) network. */
    fun getDataSaverMeteredOnly(): Boolean = prefs.getBoolean(KEY_DATA_SAVER_METERED_ONLY, false)

    fun setDataSaverMeteredOnly(enabled: Boolean) = prefs.edit { putBoolean(KEY_DATA_SAVER_METERED_ONLY, enabled) }

    /**
     * When true, lyrics lookups are limited to [getDataSaverLyricsProviders] while the
     * data saver is in effect. Off by default: the saver alone keeps the previous
     * behaviour of asking every enabled provider.
     */
    fun getDataSaverLyricsRestrictEnabled(): Boolean =
        prefs.getBoolean(KEY_DATA_SAVER_LYRICS_RESTRICT, false)

    fun setDataSaverLyricsRestrictEnabled(enabled: Boolean) =
        prefs.edit { putBoolean(KEY_DATA_SAVER_LYRICS_RESTRICT, enabled) }

    /**
     * The allowlist used while [getDataSaverLyricsRestrictEnabled] is on. An empty or
     * unreadable value falls back to Musixmatch + LrcLib, the two sources that cover
     * most tracks without the heavier provider fan-out.
     */
    fun getDataSaverLyricsProviders(): List<PreferredLyricsProvider> {
        val raw = prefs.getString(KEY_DATA_SAVER_LYRICS_PROVIDERS, null)
        if (raw.isNullOrBlank()) return DefaultDataSaverLyricsProviders
        return raw.split(",")
            .mapNotNull { PreferredLyricsProvider.fromName(it.trim()) }
            .distinct()
            .ifEmpty { DefaultDataSaverLyricsProviders }
    }

    fun setDataSaverLyricsProviders(providers: List<PreferredLyricsProvider>) {
        val serialized = providers.distinct().joinToString(",") { it.name }
        prefs.edit { putString(KEY_DATA_SAVER_LYRICS_PROVIDERS, serialized) }
    }

    // Qobuz
    fun getQobuzCountry(): String = prefs.getString(KEY_QOBUZ_COUNTRY, "US") ?: "US"
    fun setQobuzCountry(country: String) = prefs.edit { putString(KEY_QOBUZ_COUNTRY, country.trim().uppercase(java.util.Locale.US)) }

    fun getQobuzCustomInstances(): String = prefs.getString(KEY_QOBUZ_CUSTOM_INSTANCES, com.alananasss.kittytune.audio.providers.qobuz.QobuzAudioProvider.DEFAULT_INSTANCE) ?: com.alananasss.kittytune.audio.providers.qobuz.QobuzAudioProvider.DEFAULT_INSTANCE
    fun setQobuzCustomInstances(instances: String) = prefs.edit { putString(KEY_QOBUZ_CUSTOM_INSTANCES, instances.trim()) }

    fun getQobuzUserAuthToken(): String? = prefs.getString(KEY_QOBUZ_USER_AUTH_TOKEN, null)?.takeIf { it.isNotBlank() }
    fun setQobuzUserAuthToken(token: String?) = prefs.edit { if (token.isNullOrBlank()) remove(KEY_QOBUZ_USER_AUTH_TOKEN) else putString(KEY_QOBUZ_USER_AUTH_TOKEN, token.trim()) }

    fun getQobuzGoogleClientId(): String = prefs.getString(KEY_QOBUZ_GOOGLE_CLIENT_ID, "") ?: ""
    fun setQobuzGoogleClientId(value: String) = prefs.edit { putString(KEY_QOBUZ_GOOGLE_CLIENT_ID, value.trim()) }
    fun getQobuzGoogleRedirect(): String = prefs.getString(KEY_QOBUZ_GOOGLE_REDIRECT, "") ?: ""
    fun setQobuzGoogleRedirect(value: String) = prefs.edit { putString(KEY_QOBUZ_GOOGLE_REDIRECT, value.trim()) }
    fun getQobuzFacebookClientId(): String = prefs.getString(KEY_QOBUZ_FACEBOOK_CLIENT_ID, "") ?: ""
    fun setQobuzFacebookClientId(value: String) = prefs.edit { putString(KEY_QOBUZ_FACEBOOK_CLIENT_ID, value.trim()) }
    fun getQobuzFacebookRedirect(): String = prefs.getString(KEY_QOBUZ_FACEBOOK_REDIRECT, "") ?: ""
    fun setQobuzFacebookRedirect(value: String) = prefs.edit { putString(KEY_QOBUZ_FACEBOOK_REDIRECT, value.trim()) }

    fun getQobuzQuality(): Int = prefs.getInt(KEY_QOBUZ_QUALITY, 27)
    fun setQobuzQuality(quality: Int) = prefs.edit { putInt(KEY_QOBUZ_QUALITY, quality) }

    // Tidal
    fun getTidalResolverEndpoints(): String = prefs.getString(KEY_TIDAL_RESOLVER_ENDPOINTS, "") ?: ""
    fun setTidalResolverEndpoints(endpoints: String) = prefs.edit { putString(KEY_TIDAL_RESOLVER_ENDPOINTS, endpoints.trim()) }

    fun getTidalAudioQuality(): com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality {
        val raw = prefs.getString(KEY_TIDAL_AUDIO_QUALITY, com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality.AAC_320.name)
        return try {
            com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality.valueOf(raw ?: com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality.AAC_320.name)
        } catch (_: Exception) {
            com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality.AAC_320
        }
    }
    fun setTidalAudioQuality(quality: com.alananasss.kittytune.audio.providers.tidal.TidalAudioQuality) =
        prefs.edit { putString(KEY_TIDAL_AUDIO_QUALITY, quality.name) }

    fun getTidalCookie(): String = prefs.getString(KEY_TIDAL_COOKIE, "") ?: ""
    fun setTidalCookie(cookie: String) = prefs.edit { putString(KEY_TIDAL_COOKIE, cookie.trim()) }

    // Deezer
    fun getDeezerResolverUrl(): String = prefs.getString(KEY_DEEZER_RESOLVER_URL, com.alananasss.kittytune.audio.providers.deezer.DeezerAudioProvider.DEFAULT_RESOLVER_URL) ?: com.alananasss.kittytune.audio.providers.deezer.DeezerAudioProvider.DEFAULT_RESOLVER_URL
    fun setDeezerResolverUrl(url: String) = prefs.edit { putString(KEY_DEEZER_RESOLVER_URL, url.trim()) }

    fun getDeezerAudioQuality(): com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality {
        val raw = prefs.getString(KEY_DEEZER_AUDIO_QUALITY, com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality.MP3_128.name)
        return try {
            com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality.valueOf(raw ?: com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality.MP3_128.name)
        } catch (_: Exception) {
            com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality.MP3_128
        }
    }
    fun setDeezerAudioQuality(quality: com.alananasss.kittytune.audio.providers.deezer.DeezerAudioQuality) =
        prefs.edit { putString(KEY_DEEZER_AUDIO_QUALITY, quality.name) }

    fun getDeezerFastMode(): Boolean = prefs.getBoolean(KEY_DEEZER_FAST_MODE, false)
    fun setDeezerFastMode(fastMode: Boolean) = prefs.edit { putBoolean(KEY_DEEZER_FAST_MODE, fastMode) }

    fun getDeezerProxyMode(): com.alananasss.kittytune.audio.providers.deezer.DeezerProxyMode {
        val raw = prefs.getString(KEY_DEEZER_PROXY_MODE, com.alananasss.kittytune.audio.providers.deezer.DeezerProxyMode.DIRECT.name)
        return try {
            com.alananasss.kittytune.audio.providers.deezer.DeezerProxyMode.valueOf(raw ?: com.alananasss.kittytune.audio.providers.deezer.DeezerProxyMode.DIRECT.name)
        } catch (_: Exception) {
            com.alananasss.kittytune.audio.providers.deezer.DeezerProxyMode.DIRECT
        }
    }
    fun setDeezerProxyMode(mode: com.alananasss.kittytune.audio.providers.deezer.DeezerProxyMode) =
        prefs.edit { putString(KEY_DEEZER_PROXY_MODE, mode.name) }

    fun getDeezerProxyUrl(): String = prefs.getString(KEY_DEEZER_PROXY_URL, "") ?: ""
    fun setDeezerProxyUrl(url: String) = prefs.edit { putString(KEY_DEEZER_PROXY_URL, url.trim()) }

    fun getDeezerCookie(): String = prefs.getString(KEY_DEEZER_COOKIE, "") ?: ""
    fun setDeezerCookie(cookie: String) = prefs.edit { putString(KEY_DEEZER_COOKIE, cookie.trim()) }

    fun getDeezerUseAccount(): Boolean = prefs.getBoolean(KEY_DEEZER_USE_ACCOUNT, true)
    fun setDeezerUseAccount(useAccount: Boolean) = prefs.edit { putBoolean(KEY_DEEZER_USE_ACCOUNT, useAccount) }

    fun isSetupCompleted(): Boolean = prefs.getBoolean("is_setup_completed", false)
    fun setSetupCompleted(completed: Boolean) = prefs.edit { putBoolean("is_setup_completed", completed) }

    fun isSupportBannerDismissed(): Boolean = prefs.getBoolean("support_banner_dismissed", false)
    fun setSupportBannerDismissed(dismissed: Boolean) = prefs.edit { putBoolean("support_banner_dismissed", dismissed) }

    fun getTracksPlayedCount(): Int = prefs.getInt("tracks_played_count", 0)
    fun incrementTracksPlayedCount() {
        prefs.edit { putInt("tracks_played_count", getTracksPlayedCount() + 1) }
    }

    fun getSupportBannerRemindLaterUntil(): Long = prefs.getLong("support_banner_remind_later_until", 0L)
    fun snoozeSupportBanner(days: Int = 3) {
        val until = System.currentTimeMillis() + (days * 24 * 60 * 60 * 1000L)
        prefs.edit { putLong("support_banner_remind_later_until", until) }
    }

    fun shouldShowSupportBanner(historyTrackCount: Int = 0): Boolean {
        if (isSupportBannerDismissed()) return false

        // Check if snoozed via "Remind me later"
        if (System.currentTimeMillis() < getSupportBannerRemindLaterUntil()) return false

        // Check install / first launch time
        val firstInstallTime = try {
            context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        } catch (_: Exception) {
            0L
        }
        val firstLaunchTime = prefs.getLong("app_first_launch_time", 0L).let { stored ->
            if (stored == 0L) {
                val initTime = if (firstInstallTime > 0L) firstInstallTime else System.currentTimeMillis()
                prefs.edit { putLong("app_first_launch_time", initTime) }
                initTime
            } else stored
        }

        val twoDaysMillis = 2 * 24 * 60 * 60 * 1000L
        val isUsedForTwoDays = (System.currentTimeMillis() - firstLaunchTime) >= twoDaysMillis

        val totalTracks = maxOf(historyTrackCount, getTracksPlayedCount())
        val hasPlayedEnoughTracks = totalTracks >= 5

        // Condition: at least 5-10 tracks played OR at least 2 days of usage (with at least 1 track played)
        return hasPlayedEnoughTracks || (isUsedForTwoDays && totalTracks >= 1)
    }

    fun getShowRemainingTime(): Boolean = prefs.getBoolean(KEY_SHOW_REMAINING_TIME, false)
    fun setShowRemainingTime(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_REMAINING_TIME, enabled) }

    fun getShowRemainingTimeFlow(): Flow<Boolean> = callbackFlow {
        trySend(getShowRemainingTime())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_REMAINING_TIME) {
                trySend(getShowRemainingTime())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getVerticalVolumeSlider(): Boolean = prefs.getBoolean(KEY_VERTICAL_VOLUME_SLIDER, false)
    fun setVerticalVolumeSlider(enabled: Boolean) = prefs.edit { putBoolean(KEY_VERTICAL_VOLUME_SLIDER, enabled) }

    fun getVolumeSliderStyle(): PlayerSliderStyle? {
        val raw = prefs.getString(KEY_VOLUME_SLIDER_STYLE, null) ?: return null
        return runCatching { PlayerSliderStyle.valueOf(raw) }.getOrNull()
    }
    fun setVolumeSliderStyle(style: PlayerSliderStyle?) = prefs.edit { putString(KEY_VOLUME_SLIDER_STYLE, style?.name) }

    fun getPlayerBarButtons(): Set<String> {
        val raw = prefs.getString(KEY_PLAYER_BAR_BUTTONS, null) ?: return DEFAULT_PLAYER_BAR_BUTTONS
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
    fun setPlayerBarButtons(buttons: Set<String>) = prefs.edit { putString(KEY_PLAYER_BAR_BUTTONS, buttons.joinToString(",")) }

    fun getPlayerBarStyle(): PlayerBarStyle {
        val raw = prefs.getString(KEY_PLAYER_BAR_STYLE, null) ?: return PlayerBarStyle.DEFAULT
        return runCatching { PlayerBarStyle.valueOf(raw) }.getOrDefault(PlayerBarStyle.DEFAULT)
    }
    fun setPlayerBarStyle(style: PlayerBarStyle) = prefs.edit { putString(KEY_PLAYER_BAR_STYLE, style.name) }

    fun getFloatingBarLook(): FloatingBarLook {
        val raw = prefs.getString(KEY_FLOATING_BAR_LOOK, null) ?: return FloatingBarLook.DEFAULT
        return runCatching { gson.fromJson(raw, FloatingBarLook::class.java) }.getOrDefault(FloatingBarLook.DEFAULT)
    }
    fun setFloatingBarLook(look: FloatingBarLook) = prefs.edit { putString(KEY_FLOATING_BAR_LOOK, gson.toJson(look)) }

    fun getSeekWheelSeconds(): Float = prefs.getFloat(KEY_SEEK_WHEEL_SECONDS, 5f)
    fun setSeekWheelSeconds(seconds: Float) = prefs.edit { putFloat(KEY_SEEK_WHEEL_SECONDS, seconds) }

    fun getHiddenMenuTiles(menu: String): Set<String> {
        val key = "menu_tiles_hidden_$menu"
        if (!prefs.getBoolean("menu_tiles_defaults_init_v6", false)) {
            prefs.edit {
                putBoolean("menu_tiles_defaults_init_v6", true)
                remove(key)
            }
        }
        val raw = prefs.getString(key, null) ?: return defaultHiddenMenuTiles(menu)
        val stored = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        // A choice saved before "Report" was off by default does not mention it, which is not the same as wanting it.
        return if (menu == MENU_TRACK && !prefs.getBoolean(KEY_REPORT_TILE_CHOSEN, false)) stored + "report" else stored
    }
    fun setHiddenMenuTiles(menu: String, tiles: Set<String>) = prefs.edit {
        if (menu == MENU_TRACK) putBoolean(KEY_REPORT_TILE_CHOSEN, true)
        putString("menu_tiles_hidden_$menu", tiles.joinToString(","))
    }

    fun getMenuTileOrder(menu: String): List<String> {
        val raw = prefs.getString("menu_tile_order_$menu", null) ?: return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }
    fun setMenuTileOrder(menu: String, order: List<String>) = prefs.edit { putString("menu_tile_order_$menu", order.joinToString(",")) }

    fun resetMenuTiles(menu: String) {
        prefs.edit {
            remove("menu_tiles_hidden_$menu")
            remove("menu_tile_order_$menu")
        }
    }

    fun getNotificationExtraButton(): NotificationExtraButton {
        val raw = prefs.getString(KEY_NOTIF_EXTRA_BUTTON, NotificationExtraButton.OFF.id)
        return NotificationExtraButton.fromId(raw)
    }

    fun setNotificationExtraButton(button: NotificationExtraButton) {
        prefs.edit { putString(KEY_NOTIF_EXTRA_BUTTON, button.id) }
    }

    fun getLastUsedPlaylistId(): Long = prefs.getLong(KEY_LAST_USED_PLAYLIST_ID, LastUsedPlaylist.NO_PLAYLIST)
    fun setLastUsedPlaylistId(id: Long) {
        prefs.edit { putLong(KEY_LAST_USED_PLAYLIST_ID, id) }
    }

    fun getLastUsedPlaylistTitle(): String? = prefs.getString(KEY_LAST_USED_PLAYLIST_TITLE, null)
    fun setLastUsedPlaylistTitle(title: String?) {
        prefs.edit { putString(KEY_LAST_USED_PLAYLIST_TITLE, title) }
    }

    /**
     * Bookmarks the playlist the user just used, with the name the notification action shows.
     *
     * The two are written together: storing only the id left the notification's "Add to last
     * playlist" action without a destination to name, and it gave up instead of adding the track.
     */
    fun setLastUsedPlaylist(playlistId: Long, title: String?) {
        prefs.edit {
            putLong(KEY_LAST_USED_PLAYLIST_ID, playlistId)
            if (title.isNullOrBlank()) remove(KEY_LAST_USED_PLAYLIST_TITLE)
            else putString(KEY_LAST_USED_PLAYLIST_TITLE, title)
        }
    }

    fun getShowDevicesButtonTopBar(): Boolean = prefs.getBoolean(KEY_SHOW_DEVICES_BUTTON_TOP_BAR, false)
    fun setShowDevicesButtonTopBar(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_DEVICES_BUTTON_TOP_BAR, enabled) }

    fun getShowDevicesButtonMiniPlayer(): Boolean = prefs.getBoolean(KEY_SHOW_DEVICES_BUTTON_MINI_PLAYER, false)
    fun setShowDevicesButtonMiniPlayer(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_DEVICES_BUTTON_MINI_PLAYER, enabled) }

    fun getShowDevicesButtonBottomBar(): Boolean = prefs.getBoolean(KEY_SHOW_DEVICES_BUTTON_BOTTOM_BAR, false)
    fun setShowDevicesButtonBottomBar(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_DEVICES_BUTTON_BOTTOM_BAR, enabled) }

    // ─── Settings search history ──────────────────────────────────────────────

    /**
     * Persisted representation of a single recently-accessed setting item.
     * Stored as a JSON array in SharedPreferences.
     */
    data class RecentSettingsEntry(
        @SerializedName("title") val title: String,
        @SerializedName("subtitle") val subtitle: String? = null,
        @SerializedName("categoryName") val categoryName: String,
        @SerializedName("route") val route: String? = null,
        @SerializedName("highlightKey") val highlightKey: String? = null,
        @SerializedName("iconRes") val iconRes: Int? = null
    )

    fun getSettingsRecentSearches(): List<RecentSettingsEntry> {
        val json = prefs.getString(KEY_SETTINGS_RECENT_SEARCHES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<RecentSettingsEntry>>() {}.type
            gson.fromJson<List<RecentSettingsEntry>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Prepends [entry] to the recent-searches list, deduplicates by [title], and caps at
     * [SETTINGS_RECENT_SEARCHES_MAX] entries.
     */
    fun addSettingsRecentSearch(entry: RecentSettingsEntry) {
        val current = getSettingsRecentSearches().toMutableList()
        current.removeAll { it.title == entry.title }
        current.add(0, entry)
        if (current.size > SETTINGS_RECENT_SEARCHES_MAX) {
            current.subList(SETTINGS_RECENT_SEARCHES_MAX, current.size).clear()
        }
        prefs.edit { putString(KEY_SETTINGS_RECENT_SEARCHES, gson.toJson(current)) }
    }

    fun removeSettingsRecentSearch(title: String) {
        val current = getSettingsRecentSearches().toMutableList()
        current.removeAll { it.title == title }
        prefs.edit { putString(KEY_SETTINGS_RECENT_SEARCHES, gson.toJson(current)) }
    }

    fun clearSettingsRecentSearches() {
        prefs.edit { remove(KEY_SETTINGS_RECENT_SEARCHES) }
    }

    // ─── Mix Preferences ────────────────────────────────────────────────────────

    fun getMixDislikedTrackIds(): Set<Long> {
        val json = prefs.getString(KEY_MIX_DISLIKED_TRACK_IDS, null) ?: return emptySet()
        return try {
            gson.fromJson(json, object : com.google.gson.reflect.TypeToken<Set<Long>>() {}.type) ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun addMixDislikedTrack(trackId: Long) {
        val current = getMixDislikedTrackIds().toMutableSet()
        current.add(trackId)
        prefs.edit { putString(KEY_MIX_DISLIKED_TRACK_IDS, gson.toJson(current)) }
    }

    fun removeMixDislikedTrack(trackId: Long) {
        val current = getMixDislikedTrackIds().toMutableSet()
        current.remove(trackId)
        prefs.edit { putString(KEY_MIX_DISLIKED_TRACK_IDS, gson.toJson(current)) }
    }

    fun isMixTrackDisliked(trackId: Long): Boolean = getMixDislikedTrackIds().contains(trackId)
    fun getMixPrioritizeTrusted(): Boolean = prefs.getBoolean(KEY_MIX_PRIORITIZE_TRUSTED, true)
    fun setMixPrioritizeTrusted(enabled: Boolean) = prefs.edit { putBoolean(KEY_MIX_PRIORITIZE_TRUSTED, enabled) }

    // ─── Home Screen Cards Preferences ──────────────────────────────────────────

    fun getShowHomeListeningStats(): Boolean = prefs.getBoolean(KEY_SHOW_HOME_LISTENING_STATS, true)
    fun setShowHomeListeningStats(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_HOME_LISTENING_STATS, enabled) }

    fun getShowHomeListeningStatsFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getShowHomeListeningStats())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_HOME_LISTENING_STATS) {
                trySend(getShowHomeListeningStats())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getShowHomeYourMix(): Boolean = prefs.getBoolean(KEY_SHOW_HOME_YOUR_MIX, false)
    fun setShowHomeYourMix(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_HOME_YOUR_MIX, enabled) }

    fun getShowHomeYourMixFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getShowHomeYourMix())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_HOME_YOUR_MIX) {
                trySend(getShowHomeYourMix())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun migrateMyWaveDefaultOff() = synchronized(prefs) {
        if (prefs.getBoolean(KEY_HOME_MY_WAVE_FORCE_DISABLED, false)) return@synchronized
        prefs.edit {
            putBoolean(KEY_SHOW_HOME_MY_WAVE, false)
            putBoolean(KEY_HOME_MY_WAVE_FORCE_DISABLED, true)
        }
    }

    fun getShowHomeMyWave(): Boolean {
        migrateMyWaveDefaultOff()
        return prefs.getBoolean(KEY_SHOW_HOME_MY_WAVE, false)
    }

    fun setShowHomeMyWave(enabled: Boolean) = synchronized(prefs) {
        prefs.edit {
            putBoolean(KEY_HOME_MY_WAVE_FORCE_DISABLED, true)
            putBoolean(KEY_SHOW_HOME_MY_WAVE, enabled)
        }
    }

    fun getShowHomeMyWaveFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getShowHomeMyWave())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_HOME_MY_WAVE) {
                trySend(getShowHomeMyWave())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun migrateChartsDefaultOff() = synchronized(prefs) {
        if (prefs.getBoolean(KEY_HOME_CHARTS_FORCE_DISABLED, false)) return@synchronized
        prefs.edit {
            putBoolean(KEY_SHOW_HOME_CHARTS, false)
            putBoolean(KEY_HOME_CHARTS_FORCE_DISABLED, true)
        }
    }

    // Off by default; resets legacy enabled values once on upgrade while leaving the toggle usable in Settings.
    fun getShowHomeCharts(): Boolean {
        migrateChartsDefaultOff()
        return prefs.getBoolean(KEY_SHOW_HOME_CHARTS, false)
    }

    fun setShowHomeCharts(enabled: Boolean) = synchronized(prefs) {
        prefs.edit {
            putBoolean(KEY_HOME_CHARTS_FORCE_DISABLED, true)
            putBoolean(KEY_SHOW_HOME_CHARTS, enabled)
        }
    }

    fun getShowHomeChartsFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getShowHomeCharts())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_HOME_CHARTS) {
                trySend(getShowHomeCharts())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getHomeHeroConfig(): HomeHeroConfig = HomeHeroConfig(
        style = HomeHeroStyle.fromName(prefs.getString(KEY_HOME_HERO_STYLE, null)),
        avatarShape = HomeHeroShape.fromName(prefs.getString(KEY_HOME_HERO_AVATAR_SHAPE, null)),
        accent = HomeHeroAccent.fromName(prefs.getString(KEY_HOME_HERO_ACCENT, null)),
        shortcutStyle = HomeHeroShortcutStyle.fromName(
            prefs.getString(KEY_HOME_HERO_SHORTCUT_STYLE, null),
            HomeHeroConfig.DEFAULT.shortcutStyle,
        ),
        showAvatar = prefs.getBoolean(KEY_HOME_HERO_SHOW_AVATAR, true),
        showDate = prefs.getBoolean(KEY_HOME_HERO_SHOW_DATE, true),
        showClock = prefs.getBoolean(KEY_HOME_HERO_SHOW_CLOCK, false),
        showGreeting = prefs.getBoolean(KEY_HOME_HERO_SHOW_GREETING, true),
        showWeekStrip = prefs.getBoolean(KEY_HOME_HERO_SHOW_WEEK_STRIP, true),
        showOrnament = prefs.getBoolean(KEY_HOME_HERO_SHOW_ORNAMENT, true),
        customGreeting = prefs.getString(KEY_HOME_HERO_CUSTOM_GREETING, "").orEmpty()
            .take(HomeHeroConfig.MAX_CUSTOM_GREETING_LENGTH),
    )

    fun setHomeHeroConfig(config: HomeHeroConfig) {
        val sanitizedGreeting = config.customGreeting.replace('\n', ' ').trim()
            .take(HomeHeroConfig.MAX_CUSTOM_GREETING_LENGTH)
        prefs.edit {
            putString(KEY_HOME_HERO_STYLE, config.style.name)
            putString(KEY_HOME_HERO_AVATAR_SHAPE, config.avatarShape.name)
            putString(KEY_HOME_HERO_ACCENT, config.accent.name)
            putString(KEY_HOME_HERO_SHORTCUT_STYLE, config.shortcutStyle.name)
            putBoolean(KEY_HOME_HERO_SHOW_AVATAR, config.showAvatar)
            putBoolean(KEY_HOME_HERO_SHOW_DATE, config.showDate)
            putBoolean(KEY_HOME_HERO_SHOW_CLOCK, config.showClock)
            putBoolean(KEY_HOME_HERO_SHOW_GREETING, config.showGreeting)
            putBoolean(KEY_HOME_HERO_SHOW_WEEK_STRIP, config.showWeekStrip)
            putBoolean(KEY_HOME_HERO_SHOW_ORNAMENT, config.showOrnament)
            putString(KEY_HOME_HERO_CUSTOM_GREETING, sanitizedGreeting)
        }
    }

    fun getHomeHeroConfigFlow(): kotlinx.coroutines.flow.Flow<HomeHeroConfig> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getHomeHeroConfig())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in HomeHeroConfig.ALL_KEYS) {
                trySend(getHomeHeroConfig())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getHomeLayoutConfig(): HomeLayoutConfig = HomeLayoutConfig(
        order = HomeLayoutResolver.decodeStringList(prefs.getString(KEY_HOME_LAYOUT_ORDER, null)),
        hidden = HomeLayoutResolver.decodeStringList(prefs.getString(KEY_HOME_LAYOUT_HIDDEN, null)).toSet(),
        knownLabels = HomeLayoutResolver.decodeStringMap(prefs.getString(KEY_HOME_LAYOUT_LABELS, null)),
        showSubtitles = prefs.getBoolean(KEY_HOME_LAYOUT_SHOW_SUBTITLES, true),
        showSectionBadges = prefs.getBoolean(KEY_HOME_LAYOUT_SHOW_BADGES, true),
        density = HomeFeedDensity.fromName(prefs.getString(KEY_HOME_LAYOUT_DENSITY, null)),
        newSectionsPlacement = HomeNewSectionsPlacement.fromName(prefs.getString(KEY_HOME_LAYOUT_NEW_PLACEMENT, null)),
        showSoundCloudShelves = prefs.getBoolean(KEY_HOME_LAYOUT_SHOW_SC_SHELVES, true),
    )

    fun setHomeLayoutConfig(config: HomeLayoutConfig) {
        prefs.edit {
            putString(KEY_HOME_LAYOUT_ORDER, HomeLayoutResolver.encodeStringList(config.order.distinct()))
            putString(KEY_HOME_LAYOUT_HIDDEN, HomeLayoutResolver.encodeStringList(config.hidden))
            putString(KEY_HOME_LAYOUT_LABELS, HomeLayoutResolver.encodeStringMap(config.knownLabels))
            putBoolean(KEY_HOME_LAYOUT_SHOW_SUBTITLES, config.showSubtitles)
            putBoolean(KEY_HOME_LAYOUT_SHOW_BADGES, config.showSectionBadges)
            putString(KEY_HOME_LAYOUT_DENSITY, config.density.name)
            putString(KEY_HOME_LAYOUT_NEW_PLACEMENT, config.newSectionsPlacement.name)
            putBoolean(KEY_HOME_LAYOUT_SHOW_SC_SHELVES, config.showSoundCloudShelves)
        }
    }

    fun getHomeLayoutConfigFlow(): kotlinx.coroutines.flow.Flow<HomeLayoutConfig> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getHomeLayoutConfig())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in HomeLayoutConfig.ALL_KEYS) {
                trySend(getHomeLayoutConfig())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun resetHomeCustomization() {
        setHomeHeroConfig(HomeHeroConfig.DEFAULT)
        setHomeLayoutConfig(HomeLayoutConfig.DEFAULT)
        setShowHomeMyWave(HomeBuiltInSection.MY_WAVE.defaultVisible)
        setShowHomeCharts(HomeBuiltInSection.CHARTS.defaultVisible)
        setShowHomeListeningStats(HomeBuiltInSection.LISTENING_STATS.defaultVisible)
        setShowHomeYourMix(HomeBuiltInSection.YOUR_MIX.defaultVisible)
    }

    fun getShowPlaylistTotalDuration(): Boolean = prefs.getBoolean(KEY_SHOW_PLAYLIST_TOTAL_DURATION, true)
    fun setShowPlaylistTotalDuration(enabled: Boolean) = prefs.edit { putBoolean(KEY_SHOW_PLAYLIST_TOTAL_DURATION, enabled) }

    fun getPlaylistOverflowPartsEnabled(): Boolean = prefs.getBoolean(KEY_PLAYLIST_OVERFLOW_PARTS, false)
    fun setPlaylistOverflowPartsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_PLAYLIST_OVERFLOW_PARTS, enabled) }

    fun getShowPlaylistTotalDurationFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getShowPlaylistTotalDuration())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SHOW_PLAYLIST_TOTAL_DURATION) {
                trySend(getShowPlaylistTotalDuration())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getFullPlayerSourceIndicatorEnabled(): Boolean = prefs.getBoolean(KEY_FULL_PLAYER_SOURCE_INDICATOR_ENABLED, false)
    fun setFullPlayerSourceIndicatorEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_FULL_PLAYER_SOURCE_INDICATOR_ENABLED, enabled) }

    fun getFullPlayerSourceIndicatorEnabledFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getFullPlayerSourceIndicatorEnabled())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_FULL_PLAYER_SOURCE_INDICATOR_ENABLED) {
                trySend(getFullPlayerSourceIndicatorEnabled())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getTrackSourceBadgeStyle(): TrackSourceBadgeStyle =
        TrackSourceBadgeStyle.fromString(prefs.getString(KEY_TRACK_SOURCE_BADGE_STYLE, "ICON_ONLY"))
    fun setTrackSourceBadgeStyle(style: TrackSourceBadgeStyle) = prefs.edit { putString(KEY_TRACK_SOURCE_BADGE_STYLE, style.name) }

    fun getTrackSourceBadgeStyleFlow(): kotlinx.coroutines.flow.Flow<TrackSourceBadgeStyle> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getTrackSourceBadgeStyle())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TRACK_SOURCE_BADGE_STYLE) {
                trySend(getTrackSourceBadgeStyle())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** Where the notifications feed was when last looked at (its startCursor), for SoundCloud's own new-count. */
    fun getActivitiesSeenCursor(): String? = prefs.getString(KEY_ACTIVITIES_SEEN_CURSOR, null)
    fun setActivitiesSeenCursor(cursor: String) = prefs.edit { putString(KEY_ACTIVITIES_SEEN_CURSOR, cursor) }

    /** The newest activity seen, so the feed can mark what came after it and notifications skip the rest. */
    fun getActivitiesSeenAt(): Long = prefs.getLong(KEY_ACTIVITIES_SEEN_AT, 0L)
    fun setActivitiesSeenAt(ms: Long) = prefs.edit { putLong(KEY_ACTIVITIES_SEEN_AT, ms) }

    /** A device notification for each new like, repost, follow, comment or reaction while active. */
    fun getActivityNotificationsEnabled(): Boolean = prefs.getBoolean(KEY_ACTIVITY_NOTIFICATIONS, true)
    fun setActivityNotificationsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_ACTIVITY_NOTIFICATIONS, enabled) }
    fun activityNotificationsFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getActivityNotificationsEnabled())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ACTIVITY_NOTIFICATIONS) trySend(getActivityNotificationsEnabled())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** A device notification for the releases of followed artists, by the level chosen for each on their page. */
    fun getReleaseNotificationsEnabled(): Boolean = prefs.getBoolean(KEY_RELEASE_NOTIFICATIONS, true)
    fun setReleaseNotificationsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_RELEASE_NOTIFICATIONS, enabled) }
    /** Where ReleaseWatch left the feed; null before its first look. */
    fun getReleasesSeen(): String? = prefs.getString(KEY_RELEASES_SEEN, null)
    fun setReleasesSeen(seen: String?) = prefs.edit { putString(KEY_RELEASES_SEEN, seen) }

    /** The kinds of activity that trigger device notifications (ActivityFilter names); all by default. */
    fun getActivityNotificationKinds(): Set<String> =
        prefs.getString(KEY_ACTIVITY_NOTIFICATION_KINDS, null)?.split(',')?.filter { it.isNotBlank() }?.toSet()
            ?: setOf("LIKE", "REPOST", "FOLLOW", "COMMENT", "REACTION")
    fun setActivityNotificationKinds(kinds: Set<String>) =
        prefs.edit { putString(KEY_ACTIVITY_NOTIFICATION_KINDS, kinds.joinToString(",")) }
    fun activityNotificationKindsFlow(): kotlinx.coroutines.flow.Flow<Set<String>> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getActivityNotificationKinds())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_ACTIVITY_NOTIFICATION_KINDS) trySend(getActivityNotificationKinds())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** A device notification for each new direct message. */
    fun getMessageNotificationsEnabled(): Boolean = prefs.getBoolean(KEY_MESSAGE_NOTIFICATIONS, true)
    fun setMessageNotificationsEnabled(enabled: Boolean) = prefs.edit { putBoolean(KEY_MESSAGE_NOTIFICATIONS, enabled) }
    fun messageNotificationsFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getMessageNotificationsEnabled())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MESSAGE_NOTIFICATIONS) trySend(getMessageNotificationsEnabled())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** Whether a message notification shows what was written, or only who wrote. */
    fun getMessageNotificationPreview(): Boolean = prefs.getBoolean(KEY_MESSAGE_NOTIFICATION_PREVIEW, true)
    fun setMessageNotificationPreview(enabled: Boolean) = prefs.edit { putBoolean(KEY_MESSAGE_NOTIFICATION_PREVIEW, enabled) }
    fun messageNotificationPreviewFlow(): kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.callbackFlow {
        trySend(getMessageNotificationPreview())
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_MESSAGE_NOTIFICATION_PREVIEW) trySend(getMessageNotificationPreview())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
