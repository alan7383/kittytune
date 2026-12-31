package com.alananasss.kittytune.data.discord

import androidx.annotation.StringRes
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.DiscordStatusDisplay
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

internal enum class DiscordPresenceOption(
    @StringRes val title: Int,
    @StringRes val description: Int,
    val default: Boolean,
    vararg val keywords: String,
) {
    TRACK(R.string.discord_presence_track, R.string.discord_presence_track_desc, true, "song", "listening"),
    ANONYMOUS(R.string.discord_presence_anonymous, R.string.discord_presence_anonymous_desc, false, "anonymous", "private", "privacy", "hidden", "anonyme", "аноним"),
    BROWSING(R.string.discord_presence_browsing, R.string.discord_presence_browsing_desc, false, "browsing", "activity"),
    SEARCH_QUERY(R.string.discord_presence_search_query, R.string.discord_presence_search_query_desc, false, "search query", "privacy"),
    HIDE_PAUSED(R.string.discord_presence_hide_paused, R.string.discord_presence_hide_paused_desc, false, "paused", "privacy"),
    TIMESTAMPS(R.string.discord_presence_timestamps, R.string.discord_presence_timestamps_desc, true, "timestamps", "progress"),
    COVER(R.string.discord_presence_cover, R.string.discord_presence_cover_desc, true, "cover", "artwork"),
    TRACK_LINK(R.string.discord_presence_track_link, R.string.discord_presence_track_link_desc, true, "listen link", "button"),
    EFFECTS(R.string.discord_presence_effects, R.string.discord_presence_effects_desc, false, "audio fx", "effects", "equalizer");

    val preferenceKey = "discord_presence_" + name.lowercase(Locale.ROOT)
}

internal data class DiscordBrowsing(
    @StringRes val title: Int,
    val searchQuery: String?,
    val startedAtMs: Long,
)

internal object DiscordBrowsingPresence {
    private val _current = MutableStateFlow<DiscordBrowsing?>(null)
    val current = _current.asStateFlow()

    fun update(@StringRes title: Int?, query: String? = null) {
        _current.update { last ->
            if (title == null) null else DiscordBrowsing(
                title,
                query,
                last?.takeIf { it.title == title }?.startedAtMs ?: System.currentTimeMillis(),
            )
        }
    }
}

@StringRes
internal fun discordBrowsingPage(
    route: String?,
    searching: Boolean,
    lyricsOpen: Boolean,
    equalizerOpen: Boolean,
): Int? {
    val page = route?.substringBefore('/')?.substringBefore('?') ?: return null
    if (page in setOf("welcome", "login", "discord_login")) return null
    return when {
        equalizerOpen || page == "equalizer" -> R.string.equalizer_title
        lyricsOpen -> R.string.player_lyrics
        page == "home" && searching || page == "search" -> R.string.nav_search
        page == "home" -> R.string.nav_home
        page == "feed" -> R.string.nav_feed
        page == "charts" -> R.string.home_charts
        page in setOf("genres", "genre_playlists") -> R.string.explorer_title
        page == "new_releases" -> R.string.explorer_new_releases
        page == "upload" -> R.string.nav_upload
        page in setOf("recognition", "recognition_history") -> R.string.pref_bottom_menu_fab_recognition
        page == "listening_stats" -> R.string.listening_stats_title
        page == "music_passport" -> R.string.discord_browsing_passport
        page in setOf("recap", "recaps", "wrapped_hub", "yearly_playback") -> R.string.recaps_title
        page.startsWith("together") -> R.string.together_title
        page.startsWith("profile") -> R.string.discord_browsing_profile
        page == "history" -> R.string.history_title
        page == "library" || page.startsWith("playlist") || page == "downloaded_playlists" -> R.string.nav_library
        page.contains("import") -> R.string.discord_browsing_import
        page == "settings" || page.endsWith("_settings") || page == "settings_search" -> R.string.settings_title
        else -> null
    }
}

/**
 * Tracks how long the user has actively been listening in Anonymous Mode across pauses and track
 * changes, so Discord displays cumulative elapsed listening time without revealing track length.
 */
internal class DiscordAnonymousClock(
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private var accumulatedMs = 0L
    private var playingSinceMs: Long? = null

    @Synchronized
    fun reset() {
        accumulatedMs = 0L
        playingSinceMs = null
    }

    @Synchronized
    fun onPaused(nowMs: Long = clockMs()) {
        val started = playingSinceMs ?: return
        accumulatedMs += (nowMs - started).coerceAtLeast(0L)
        playingSinceMs = null
    }

    @Synchronized
    fun startTimestampMs(nowMs: Long = clockMs()): Long {
        val started = playingSinceMs ?: nowMs.also { playingSinceMs = it }
        val elapsedMs = accumulatedMs + (nowMs - started).coerceAtLeast(0L)
        return (nowMs - elapsedMs).coerceAtLeast(1L)
    }
}

internal data class DiscordPresenceActivity(
    val name: String,
    val details: String,
    val state: String,
    val statusDisplayType: Int = 0,
    val artworkUrl: String? = null,
    val artworkDescription: String = "KittyTune",
    val buttons: List<Pair<String, String>> = emptyList(),
    val startMs: Long? = null,
    val endMs: Long? = null,
)

internal fun buildDiscordTrackPresence(
    track: Track,
    contextName: String?,
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
    mode: DiscordStatusDisplay,
    options: Set<DiscordPresenceOption>,
    listenAlong: Pair<String, String>?,
    effects: String?,
    pausedLabel: String,
    listenLabel: String,
    anonymousStartMs: Long? = null,
    anonymousLabel: String = "Listening to music",
    anonymousStateLabel: String = "Anonymous mode",
    nowMs: Long = System.currentTimeMillis(),
    cover: String? = DiscordArtwork.named(track),
): DiscordPresenceActivity {
    if (DiscordPresenceOption.ANONYMOUS in options) {
        val name = if (mode == DiscordStatusDisplay.SOUNDCLOUD) "SoundCloud" else "KittyTune"
        val statusDisplayType = if (mode == DiscordStatusDisplay.SOUNDCLOUD && playing) 1 else 0
        val state = when {
            !playing -> pausedLabel
            mode == DiscordStatusDisplay.SOUNDCLOUD -> "SoundCloud"
            else -> anonymousStateLabel
        }
        val startMs = if (DiscordPresenceOption.TIMESTAMPS in options && playing) {
            anonymousStartMs ?: (nowMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(1L)
        } else {
            null
        }
        return DiscordPresenceActivity(
            name = name,
            details = presenceText(anonymousLabel, "Listening to music"),
            state = presenceText(state, "Anonymous mode"),
            statusDisplayType = statusDisplayType,
            artworkUrl = null,
            artworkDescription = "KittyTune",
            buttons = emptyList(),
            startMs = startMs,
            endMs = null,
        )
    }

    val title = presenceText(track.title, "Unknown Title")
    val artist = presenceText(track.displayArtist.ifBlank { track.user?.username }, "Unknown Artist")
    val byArtist = "by $artist"
    val statusDisplayType = when (mode) {
        DiscordStatusDisplay.SOUNDCLOUD, DiscordStatusDisplay.ARTIST -> 1
        DiscordStatusDisplay.SONG -> 2
        DiscordStatusDisplay.ACTIVITY -> 0
    }
    val name = if (mode == DiscordStatusDisplay.SOUNDCLOUD) "SoundCloud" else "KittyTune"
    val details = when (mode) {
        DiscordStatusDisplay.SOUNDCLOUD -> presenceText("$title — $artist", title)
        else -> title
    }
    val state = when (mode) {
        DiscordStatusDisplay.SOUNDCLOUD -> if (playing) "SoundCloud" else "SoundCloud · $pausedLabel"
        DiscordStatusDisplay.ARTIST -> if (playing) artist else "$artist · $pausedLabel"
        DiscordStatusDisplay.ACTIVITY, DiscordStatusDisplay.SONG -> if (playing) byArtist else "$byArtist · $pausedLabel"
    }

    val publicTrack = !track.sharing.equals("private", ignoreCase = true) && track.secretToken.isNullOrBlank()
    val artworkUrl = if (publicTrack && DiscordPresenceOption.COVER in options) {
        publicPresenceUrl(cover)?.takeIf { it.length <= DiscordArtwork.MAX_URL_LENGTH }
    } else null
    val publicEffects = effects.takeIf { DiscordPresenceOption.EFFECTS in options }
    val artworkDescription = listOfNotNull(contextName, publicEffects)
        .filter(String::isNotBlank).joinToString(" · ")
    val buttons = buildList {
        listenAlong?.let { (label, link) -> publicPresenceUrl(link)?.let { add(clipPresenceText(label, 32) to it) } }
        if (publicTrack && DiscordPresenceOption.TRACK_LINK in options) {
            publicPresenceUrl(track.permalinkUrl)?.let { add(clipPresenceText(listenLabel, 32) to it) }
        }
    }

    val speed = playbackSpeed.toDouble().takeIf { it.isFinite() && it > 0 } ?: 1.0
    val startMs = if (DiscordPresenceOption.TIMESTAMPS in options && playing && durationMs > 0) {
        nowMs - (positionMs.coerceIn(0L, durationMs) / speed).toLong()
    } else null
    val endMs = startMs?.plus((durationMs / speed).toLong())

    return DiscordPresenceActivity(
        name, presenceText(details, title), presenceText(state, name), statusDisplayType, artworkUrl,
        presenceText(artworkDescription, "KittyTune"), buttons, startMs, endMs,
    )
}

internal fun buildDiscordBrowsingPresence(
    pageTitle: String,
    browsing: DiscordBrowsing,
    options: Set<DiscordPresenceOption>,
    mode: DiscordStatusDisplay,
    browsingLabel: String,
    anonymousLabel: String = "Listening to music",
    anonymousStateLabel: String = "Anonymous mode",
): DiscordPresenceActivity {
    if (DiscordPresenceOption.ANONYMOUS in options) {
        val useSoundCloud = mode == DiscordStatusDisplay.SOUNDCLOUD
        return DiscordPresenceActivity(
            name = if (useSoundCloud) "SoundCloud" else "KittyTune",
            details = presenceText(anonymousLabel, "Listening to music"),
            state = if (useSoundCloud) "SoundCloud" else presenceText(anonymousStateLabel, "Anonymous mode"),
            statusDisplayType = if (useSoundCloud) 1 else 0,
            startMs = browsing.startedAtMs.takeIf { DiscordPresenceOption.TIMESTAMPS in options },
        )
    }
    val query = browsing.searchQuery
        ?.takeIf { DiscordPresenceOption.SEARCH_QUERY in options && browsing.title == R.string.nav_search }
        ?.takeUnless { it.contains("://") || it.startsWith("www.", ignoreCase = true) || '/' in it }
    val useSoundCloud = mode == DiscordStatusDisplay.SOUNDCLOUD
    val baseDetails = presenceText(pageTitle, browsingLabel)
    val baseState = presenceText(query, browsingLabel)
    return DiscordPresenceActivity(
        name = if (useSoundCloud) "SoundCloud" else "KittyTune",
        details = if (useSoundCloud) presenceText("$baseDetails — $baseState", baseDetails) else baseDetails,
        state = if (useSoundCloud) "SoundCloud" else baseState,
        statusDisplayType = if (useSoundCloud) 1 else 0,
        startMs = browsing.startedAtMs.takeIf { DiscordPresenceOption.TIMESTAMPS in options },
    )
}

private fun presenceText(value: String?, fallback: String): String =
    clipPresenceText(value?.trim()?.takeIf(String::isNotEmpty) ?: fallback, 128)

private fun clipPresenceText(value: String, limit: Int): String =
    if (value.length <= limit) value
    else value.take(if (value[limit - 1].isHighSurrogate()) limit - 1 else limit)

private fun publicPresenceUrl(value: String?): String? = value?.toHttpUrlOrNull()
    ?.takeIf { url ->
        url.username.isEmpty() && url.password.isEmpty() &&
            url.queryParameterNames.none { it.equals("secret_token", ignoreCase = true) }
    }
    ?.toString()?.takeIf { it.length <= 512 }
