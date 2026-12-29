package com.alananasss.kittytune.ui.profile

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.ui.graphics.vector.ImageVector
import com.alananasss.kittytune.R

/** Pages opened from the settings, each option living on exactly one of them. */
internal enum class SettingsSubPage(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val icon: ImageVector
) {
    // Appearance
    THEMES(R.string.settings_page_themes, R.string.settings_page_themes_sub, Icons.Rounded.ColorLens),
    MY_THEMES(R.string.my_themes_title, R.string.my_themes_sub, Icons.Rounded.Style),
    WALLPAPER(R.string.wallpaper_title, R.string.settings_page_wallpaper_sub, Icons.Rounded.Wallpaper),
    DISPLAY(R.string.settings_page_display, R.string.settings_page_display_sub, Icons.Rounded.TextFields),
    COVERS(R.string.settings_page_covers, R.string.settings_page_covers_sub, Icons.Rounded.Animation),
    WIDGETS(R.string.settings_widgets_title, R.string.settings_widgets_sub, Icons.Rounded.Widgets),
    PET(R.string.pet_settings_title, R.string.pet_settings_sub, Icons.Rounded.Pets),

    // Home and navigation
    HOME_SCREEN(R.string.settings_page_home, R.string.settings_page_home_sub, Icons.Rounded.Home),
    BOTTOM_BAR(R.string.pref_bottom_menu_title, R.string.pref_bottom_menu_subtitle, Icons.Rounded.ViewWeek),
    LIBRARY(R.string.nav_library, R.string.settings_page_library_sub, Icons.Rounded.LibraryMusic),

    // Player and lyrics
    PLAYER(R.string.pref_player_design, R.string.settings_page_player_sub, Icons.Rounded.PlayCircle),
    MINI_PLAYER(R.string.pref_mini_player_title, R.string.settings_page_mini_player_sub, Icons.Rounded.MusicNote),
    LYRICS(R.string.pref_lyrics_title, R.string.settings_page_lyrics_sub, Icons.Rounded.Lyrics),
    TRANSLATION(R.string.translation_settings_title, R.string.translation_settings_sub, Icons.Rounded.Translate),

    // Playback and sound
    AUDIO_PLAYBACK(R.string.settings_cat_playback, R.string.settings_audio_playback_sub, Icons.Rounded.PlayCircle),
    AUDIO_QUALITY(R.string.settings_audio_quality_title, R.string.settings_audio_quality_sub, Icons.Rounded.GraphicEq),
    AUDIO_TRANSITIONS(R.string.settings_audio_transitions_title, R.string.settings_audio_transitions_sub, Icons.Rounded.Tune),
    AUDIO_SLEEP_TIMER(R.string.sleep_timer_title, R.string.settings_audio_sleep_sub, Icons.Rounded.Schedule),
    AUDIO_ALARMS(R.string.alarms_title, R.string.alarms_settings_subtitle, Icons.Rounded.Alarm),
    AUDIO_HAPTICS(R.string.pref_haptics_title, R.string.pref_haptics_subtitle, Icons.Rounded.Vibration),

    // Accounts and sources
    SOURCES_SERVICES(R.string.pref_accounts_title, R.string.sources_services_sub, Icons.Rounded.Cloud),
    SOURCES_IMPORT(R.string.music_import_title, R.string.music_import_settings_subtitle, Icons.Rounded.ImportExport),

    // Content and privacy
    CONTENT_FILTER(R.string.pref_content_filter_title, R.string.pref_content_filter_subtitle, Icons.Rounded.Block),
    CONTENT_RESULTS(R.string.settings_page_results, R.string.settings_page_results_sub, Icons.Rounded.Search),
    CONTENT_HISTORY(R.string.settings_page_history, R.string.settings_page_history_sub, Icons.Rounded.History),
    CONTENT_TELEMETRY(R.string.sc_telemetry_title, R.string.sc_telemetry_entry_sub, Icons.Rounded.Shield),
    // Next to telemetry: both decide what goes to SoundCloud under the user's name.
    CONTENT_SHARING(R.string.settings_sharing_links, R.string.settings_sharing_links_sub, Icons.Rounded.Link),

    // Storage
    STORAGE_CACHE(R.string.pref_storage_title, R.string.storage_cache_sub, Icons.Rounded.Storage),
    STORAGE_LOCAL_FILES(R.string.pref_local_title, R.string.storage_local_files_sub, Icons.Filled.SdStorage),
    STORAGE_BACKUP(R.string.pref_backup_title, R.string.storage_backup_sub, Icons.Rounded.Backup),

    // Sync
    SYNC_DEVICES(R.string.sync_paired_devices_title, R.string.sync_paired_devices_sub, Icons.Rounded.Devices),
    SYNC_OPTIONS(R.string.sync_options_title, R.string.sync_options_sub, Icons.Rounded.Check),
    SYNC_ADVANCED(R.string.sync_advanced_title, R.string.sync_advanced_sub, Icons.Rounded.Tune),

    // Network
    NETWORK_PROXY(R.string.pref_proxy_title, R.string.network_proxy_sub, Icons.Rounded.Dns),
    NETWORK_ZAPRET(R.string.zapret_title, R.string.network_zapret_sub, Icons.Rounded.Security),

    // General
    MISC_GENERAL(R.string.settings_page_general, R.string.settings_page_general_sub, Icons.Rounded.Tune),
    MISC_ABOUT(R.string.pref_about_title, R.string.pref_about_subtitle, Icons.Rounded.Info),
    MISC_DEVELOPER(R.string.pref_developer_options_title, R.string.pref_developer_options_subtitle, Icons.Rounded.Code),
}

/**
 * The settings categories, in the order they are worth opening, and the pages each one holds.
 *
 * The same grouping as the desktop app.
 */
internal enum class SettingsCategory(
    @StringRes val titleRes: Int,
    val pages: List<SettingsSubPage>
) {
    APPEARANCE(
        R.string.settings_cat_appearance,
        listOf(
            SettingsSubPage.THEMES, SettingsSubPage.MY_THEMES, SettingsSubPage.WALLPAPER,
            SettingsSubPage.DISPLAY, SettingsSubPage.COVERS, SettingsSubPage.WIDGETS, SettingsSubPage.PET,
        )
    ),
    HOME(
        R.string.settings_cat_home,
        listOf(SettingsSubPage.HOME_SCREEN, SettingsSubPage.BOTTOM_BAR, SettingsSubPage.LIBRARY)
    ),
    PLAYER(
        R.string.settings_cat_player,
        listOf(SettingsSubPage.PLAYER, SettingsSubPage.MINI_PLAYER, SettingsSubPage.LYRICS, SettingsSubPage.TRANSLATION)
    ),
    SOUND(
        R.string.settings_cat_sound,
        listOf(
            SettingsSubPage.AUDIO_PLAYBACK, SettingsSubPage.AUDIO_QUALITY, SettingsSubPage.AUDIO_TRANSITIONS,
            SettingsSubPage.AUDIO_SLEEP_TIMER, SettingsSubPage.AUDIO_ALARMS, SettingsSubPage.AUDIO_HAPTICS,
        )
    ),
    SOURCES(
        R.string.settings_cat_sources,
        listOf(SettingsSubPage.SOURCES_SERVICES, SettingsSubPage.SOURCES_IMPORT)
    ),
    CONTENT(
        R.string.settings_cat_content,
        listOf(
            SettingsSubPage.CONTENT_FILTER, SettingsSubPage.CONTENT_RESULTS, SettingsSubPage.CONTENT_HISTORY,
            SettingsSubPage.CONTENT_TELEMETRY, SettingsSubPage.CONTENT_SHARING,
        )
    ),
    STORAGE(
        R.string.pref_storage_title,
        listOf(SettingsSubPage.STORAGE_CACHE, SettingsSubPage.STORAGE_LOCAL_FILES, SettingsSubPage.STORAGE_BACKUP)
    ),
    SYNC(
        R.string.sync_title,
        listOf(SettingsSubPage.SYNC_DEVICES, SettingsSubPage.SYNC_OPTIONS, SettingsSubPage.SYNC_ADVANCED)
    ),
    NETWORK(
        R.string.settings_cat_network,
        listOf(SettingsSubPage.NETWORK_PROXY, SettingsSubPage.NETWORK_ZAPRET)
    ),
    MISC(
        R.string.settings_cat_general,
        listOf(SettingsSubPage.MISC_GENERAL, SettingsSubPage.MISC_ABOUT, SettingsSubPage.MISC_DEVELOPER)
    ),
}

/** Where a sub-page lives in the navigation graph. */
internal val SettingsSubPage.route: String
    get() = when (this) {
        SettingsSubPage.THEMES -> "color_palette"
        SettingsSubPage.WALLPAPER -> "wallpaper_settings"
        SettingsSubPage.MY_THEMES -> "my_themes"
        SettingsSubPage.DISPLAY -> "appearance_settings"
        SettingsSubPage.PLAYER -> "player_design_settings"
        SettingsSubPage.COVERS -> "covers_settings"
        SettingsSubPage.HOME_SCREEN -> "home_screen_settings"
        SettingsSubPage.LIBRARY -> "library_settings"
        SettingsSubPage.MINI_PLAYER -> "mini_player_settings"
        SettingsSubPage.BOTTOM_BAR -> "bottom_bar_settings"
        SettingsSubPage.LYRICS -> "lyrics_settings"
        SettingsSubPage.WIDGETS -> "widget_settings"
        SettingsSubPage.PET -> "pet_settings"

        SettingsSubPage.AUDIO_PLAYBACK -> "audio_playback_settings"
        SettingsSubPage.AUDIO_QUALITY -> "audio_quality_settings"
        SettingsSubPage.AUDIO_TRANSITIONS -> "audio_transitions_settings"
        SettingsSubPage.AUDIO_SLEEP_TIMER -> "audio_sleep_settings"
        SettingsSubPage.AUDIO_ALARMS -> "alarms"
        SettingsSubPage.AUDIO_HAPTICS -> "haptic_settings"

        SettingsSubPage.SOURCES_SERVICES -> "accounts_settings"
        SettingsSubPage.SOURCES_IMPORT -> "music_import"
        SettingsSubPage.TRANSLATION -> "translation_settings"

        SettingsSubPage.STORAGE_CACHE -> "storage"
        SettingsSubPage.STORAGE_LOCAL_FILES -> "local_media_settings"
        SettingsSubPage.STORAGE_BACKUP -> "backup_restore"

        SettingsSubPage.SYNC_DEVICES -> "sync_devices_settings"
        SettingsSubPage.SYNC_OPTIONS -> "sync_options_settings"
        SettingsSubPage.SYNC_ADVANCED -> "sync_advanced_settings"

        SettingsSubPage.CONTENT_FILTER -> "content_filter_settings"
        SettingsSubPage.CONTENT_RESULTS -> "search_results_settings"
        SettingsSubPage.CONTENT_HISTORY -> "history_settings"
        SettingsSubPage.CONTENT_TELEMETRY -> "telemetry_settings"
        SettingsSubPage.CONTENT_SHARING -> "sharing_settings"

        SettingsSubPage.NETWORK_PROXY -> "proxy_settings"
        SettingsSubPage.NETWORK_ZAPRET -> "zapret_settings"

        SettingsSubPage.MISC_GENERAL -> "misc_general_settings"
        SettingsSubPage.MISC_ABOUT -> "about"
        SettingsSubPage.MISC_DEVELOPER -> "developer_options"
    }

/** The app screen that preceded a stack of settings pages, when one pop would stay in settings. */
internal fun settingsBackDestination(routes: List<String>): String? {
    val lastAppScreen = routes.indexOfLast { !isSettingsRoute(it) }
    return routes.getOrNull(lastAppScreen)?.takeIf { routes.lastIndex - lastAppScreen > 1 }
}

private fun isSettingsRoute(route: String?): Boolean = route != null && route in settingsRoutes

private val settingsRoutes by lazy {
    SettingsSubPage.entries.map { it.route }.toSet() +
        setOf(
            "settings", "settings_search", "audio_settings", "sync_settings", "app_icon_settings", "home_design_settings",
            "tablet_interface_settings", "fab_settings", "credits", "licenses",
            "drm_explanation", "discord_settings", "provider_order_settings", "qobuz_settings",
            "tidal_settings", "deezer_settings", "soundcloud_account_settings", "vk_account_settings",
        )
}
