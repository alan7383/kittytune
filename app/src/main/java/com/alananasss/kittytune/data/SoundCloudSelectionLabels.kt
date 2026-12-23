package com.alananasss.kittytune.data

import android.content.Context
import androidx.annotation.StringRes
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.utils.LocaleUtils

/**
 * Our own names for SoundCloud's home selections.
 *
 * `mixed-selections` and SoundCloud's home return editorial titles that can remain in English
 * regardless of `Accept-Language`. Matching stable URNs keeps section titles & subtitles localized.
 */
object SoundCloudSelectionLabels {

    /** Matched on a fragment of the URN, because several end in the listener's own id. */
    private val TITLES: List<Pair<String, Int>> = listOf(
        // HomeSdui sections first, because "liked-by-your-crew" also contains "liked-by".
        "liked-by-your-crew" to R.string.sc_selection_liked_by_crew,
        "home-reposts" to R.string.sc_selection_reposts,
        "your-discoveries" to R.string.sc_selection_discoveries,
        "your-favorites" to R.string.sc_selection_favorites,
        "hot-for-you" to R.string.sc_selection_hot_for_you,
        "artists-shortcuts" to R.string.home_stream,
        "personalized-tracks" to R.string.sc_selection_personalized_tracks,
        "your-moods" to R.string.sc_selection_your_moods,
        "artist-stations" to R.string.home_discover_stations,
        "buzzing" to R.string.sc_selection_buzzing,
        "friends-of-friends" to R.string.home_section_new_crew,
        "trending-by-genre" to R.string.sc_selection_trending_by_genre,
        "made-for-you" to R.string.sc_selection_made_for_you,
        "personalised-curated-global" to R.string.sc_selection_curated,
        "personalized-albums" to R.string.home_albums_for_you,
        "all-you-no-algorithm" to R.string.sc_selection_all_you,
        "home-get-back" to R.string.sc_selection_get_back,
        "liked-by" to R.string.home_liked_by_section_title,
    )

    private val SUBTITLES: Map<String, Int> = mapOf(
        "friends-of-friends" to R.string.home_section_new_crew_sub,
        "liked-by" to R.string.home_liked_by_section_subtitle,
    )

    @StringRes
    private fun keyFor(urn: String?, table: List<Pair<String, Int>>): Int? {
        val id = urn ?: return null
        return table.firstOrNull { (fragment, _) -> id.contains(fragment, ignoreCase = true) }?.second
    }

    private fun locContext(context: Context): Context =
        runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)

    fun title(urn: String?, fallback: String?, context: Context = KittyTuneApp.instance): String? =
        keyFor(urn, TITLES)?.let { locContext(context).getString(it) } ?: fallback

    fun subtitle(urn: String?, fallback: String?, context: Context = KittyTuneApp.instance): String? {
        val id = urn ?: return fallback
        // "liked-by-your-crew" contains "liked-by", whose subtitle is about something else.
        if (id.contains("liked-by-your-crew", ignoreCase = true)) return null
        SUBTITLES.entries.firstOrNull { id.contains(it.key, ignoreCase = true) }?.let {
            return locContext(context).getString(it.value)
        }
        return if (keyFor(id, TITLES) != null) null else fallback
    }
}
