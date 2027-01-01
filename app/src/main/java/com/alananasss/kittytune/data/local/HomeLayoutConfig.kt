package com.alananasss.kittytune.data.local

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Built-in cards and local shelves on the Home screen, each with a language-independent stable key. */
enum class HomeBuiltInSection(
    val key: String,
    val defaultVisible: Boolean,
    val isFeatureCard: Boolean,
) {
    MY_WAVE("builtin:my_wave", defaultVisible = false, isFeatureCard = true),
    CONTINUE("builtin:continue", defaultVisible = true, isFeatureCard = false),
    LATEST_UPLOAD("builtin:latest_upload", defaultVisible = true, isFeatureCard = false),
    LISTENING_STATS("builtin:listening_stats", defaultVisible = true, isFeatureCard = true),
    CHARTS("builtin:charts", defaultVisible = false, isFeatureCard = true),
    HOME_CLIPS("builtin:home_clips", defaultVisible = true, isFeatureCard = false),
    FROM_ARTISTS("builtin:from_artists", defaultVisible = true, isFeatureCard = false),
    YOUR_MIX("builtin:your_mix", defaultVisible = false, isFeatureCard = true);

    companion object {
        fun fromKey(key: String): HomeBuiltInSection? = entries.firstOrNull { it.key == key }
    }
}

/** Vertical spacing density between Home screen sections. */
enum class HomeFeedDensity {
    COMFORTABLE,
    COMPACT;

    companion object {
        fun fromName(raw: String?): HomeFeedDensity =
            entries.firstOrNull { it.name == raw } ?: COMFORTABLE
    }
}

/** Where newly discovered dynamic SoundCloud sections appear once the user has a custom order. */
enum class HomeNewSectionsPlacement {
    DEFAULT_SPOT,
    TOP_OF_FEED,
    BOTTOM;

    companion object {
        fun fromName(raw: String?): HomeNewSectionsPlacement =
            entries.firstOrNull { it.name == raw } ?: DEFAULT_SPOT
    }
}

/**
 * Full persisted layout & feed customization for the Home screen.
 *
 * Visibility of [HomeBuiltInSection.MY_WAVE], [HomeBuiltInSection.CHARTS],
 * [HomeBuiltInSection.LISTENING_STATS], and [HomeBuiltInSection.YOUR_MIX] remains in their
 * existing [PlayerPreferences] booleans as the single source of truth.
 */
data class HomeLayoutConfig(
    /** Custom ordered canonical keys (empty = platform's default ordering). */
    val order: List<String> = emptyList(),
    /** Canonical keys explicitly hidden by the user (non-boolean-backed sections & dynamic shelves). */
    val hidden: Set<String> = emptySet(),
    /** Last-seen titles for remembered dynamic keys so hidden shelves can still be restored when offline/absent. */
    val knownLabels: Map<String, String> = emptyMap(),
    /** Show subtitles under shelf titles. */
    val showSubtitles: Boolean = true,
    /** Show decorative Material shape badges next to shelf titles. */
    val showSectionBadges: Boolean = true,
    /** Vertical spacing rhythm between home sections. */
    val density: HomeFeedDensity = HomeFeedDensity.COMFORTABLE,
    /** Where newly added dynamic SoundCloud sections land when [order] is customized. */
    val newSectionsPlacement: HomeNewSectionsPlacement = HomeNewSectionsPlacement.DEFAULT_SPOT,
    /** Master toggle for SoundCloud's own dynamic editorial/personalized shelves. */
    val showSoundCloudShelves: Boolean = true,
) {
    val isDefault: Boolean
        get() = order.isEmpty() &&
            hidden.isEmpty() &&
            showSubtitles &&
            showSectionBadges &&
            density == HomeFeedDensity.COMFORTABLE &&
            newSectionsPlacement == HomeNewSectionsPlacement.DEFAULT_SPOT &&
            showSoundCloudShelves

    companion object {
        val DEFAULT = HomeLayoutConfig()
        const val MAX_KNOWN_LABELS = 80

        val ALL_KEYS = setOf(
            PlayerPreferences.KEY_HOME_LAYOUT_ORDER,
            PlayerPreferences.KEY_HOME_LAYOUT_HIDDEN,
            PlayerPreferences.KEY_HOME_LAYOUT_LABELS,
            PlayerPreferences.KEY_HOME_LAYOUT_SHOW_SUBTITLES,
            PlayerPreferences.KEY_HOME_LAYOUT_SHOW_BADGES,
            PlayerPreferences.KEY_HOME_LAYOUT_DENSITY,
            PlayerPreferences.KEY_HOME_LAYOUT_NEW_PLACEMENT,
            PlayerPreferences.KEY_HOME_LAYOUT_SHOW_SC_SHELVES,
        )
    }
}

private val KNOWN_SC_FRAGMENTS: List<String> = listOf(
    "liked-by-your-crew",
    "home-reposts",
    "your-discoveries",
    "your-favorites",
    "hot-for-you",
    "artists-shortcuts",
    "personalized-tracks",
    "your-moods",
    "artist-stations",
    "buzzing",
    "friends-of-friends",
    "trending-by-genre",
    "made-for-you",
    "personalised-curated-global",
    "personalized-albums",
    "all-you-no-algorithm",
    "home-get-back",
    "liked-by",
)

private val LEGACY_ID_TO_SC: Map<String, String> = mapOf(
    "reposts_from_friends" to "sc:home-reposts",
    "more_of_what_you_like" to "sc:personalized-tracks",
    "mixed_for" to "sc:your-moods",
    "trending_by_genre" to "sc:trending-by-genre",
    "artists_to_watch" to "sc:buzzing",
    "made_for_you" to "sc:made-for-you",
    "curated_by_soundcloud" to "sc:personalised-curated-global",
)

private val TRAILING_USER_ID = Regex("""^([^:]+:[^:]+:[^:]+):(\d+)$""")

/**
 * Computes a stable, language- and account-independent canonical key for a dynamic Home section
 * so user ordering and hiding survive locale switches, account IDs, and SDUI ↔ mixed-selections fallback.
 */
fun canonicalHomeSectionKey(urn: String?, id: String?, title: String): String {
    val cleanUrn = urn?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanUrn != null) {
        KNOWN_SC_FRAGMENTS.firstOrNull { cleanUrn.contains(it, ignoreCase = true) }?.let { return "sc:$it" }
        val normalized = TRAILING_USER_ID.matchEntire(cleanUrn)?.groupValues?.get(1) ?: cleanUrn
        return "urn:${normalized.lowercase()}"
    }
    val cleanId = id?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanId != null) {
        LEGACY_ID_TO_SC[cleanId]?.let { return it }
        KNOWN_SC_FRAGMENTS.firstOrNull { cleanId.contains(it, ignoreCase = true) }?.let { return "sc:$it" }
        return "app:${cleanId.lowercase()}"
    }
    val cleanTitle = title.trim().lowercase()
    return if (cleanTitle.isNotEmpty()) "own:$cleanTitle" else "own:untitled"
}

/** True for sections originating dynamically from SoundCloud (SDUI or mixed-selections). */
fun isSoundCloudDynamicKey(key: String): Boolean = key.startsWith("sc:") || key.startsWith("urn:")

object HomeLayoutResolver {

    /**
     * Orders [defaults] according to [config.order], placing any brand-new dynamic keys according to
     * [config.newSectionsPlacement]. Does not remove hidden entries — callers filter visibility separately
     * so the customizer can display the exact live order.
     */
    fun <T> resolveOrder(
        defaults: List<T>,
        keyOf: (T) -> String,
        isSoundCloudOf: (T) -> Boolean,
        config: HomeLayoutConfig,
    ): List<T> {
        if (defaults.isEmpty()) return emptyList()
        if (config.order.isEmpty()) return defaults

        val orderIndex = HashMap<String, Int>(config.order.size * 2)
        config.order.forEachIndexed { idx, key -> orderIndex.putIfAbsent(key, idx) }

        val placed = defaults
            .withIndex()
            .filter { orderIndex.containsKey(keyOf(it.value)) }
            .sortedWith(compareBy<IndexedValue<T>> { orderIndex.getValue(keyOf(it.value)) }.thenBy { it.index })
            .map { it.value }
            .toMutableList()

        val unseen = defaults.withIndex().filter { !orderIndex.containsKey(keyOf(it.value)) }
        if (unseen.isEmpty()) return placed

        fun placeAtDefaultSpot(entry: IndexedValue<T>) {
            for (prev in entry.index - 1 downTo 0) {
                val found = placed.indexOfLast { keyOf(it) == keyOf(defaults[prev]) }
                if (found >= 0) {
                    placed.add(found + 1, entry.value)
                    return
                }
            }
            placed.add(0, entry.value)
        }

        if (config.newSectionsPlacement == HomeNewSectionsPlacement.DEFAULT_SPOT) {
            unseen.forEach(::placeAtDefaultSpot)
        } else {
            // Hidden built-ins can be absent from a saved visible order; the SoundCloud-only
            // preference must not pull them away from the default position when re-enabled.
            unseen.filterNot { isSoundCloudOf(it.value) }.forEach(::placeAtDefaultSpot)
            val addedSoundCloud = unseen.filter { isSoundCloudOf(it.value) }
            val insertAt = when (config.newSectionsPlacement) {
                HomeNewSectionsPlacement.TOP_OF_FEED -> placed.indexOfFirst { isSoundCloudOf(it) }
                    .takeIf { it >= 0 } ?: placed.size
                else -> placed.size
            }
            placed.addAll(insertAt, addedSoundCloud.map { it.value })
        }
        return placed
    }

    /**
     * Moves the item at [fromIndex] to [toIndex] inside [visibleKeys] and produces an updated persisted
     * order list that preserves any currently-absent dynamic keys in [existingOrder].
     */
    fun moveVisibleKey(
        visibleKeys: List<String>,
        existingOrder: List<String>,
        fromIndex: Int,
        toIndex: Int,
    ): List<String> {
        if (fromIndex == toIndex || fromIndex !in visibleKeys.indices || toIndex !in visibleKeys.indices) {
            return existingOrder
        }
        val movedVisible = visibleKeys.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        val visibleSet = movedVisible.toHashSet()
        val absent = existingOrder.filter { it !in visibleSet }
        return (movedVisible + absent).distinct()
    }

    /** Prunes and refreshes [HomeLayoutConfig.knownLabels] for currently referenced dynamic keys. */
    fun pruneAndRememberLabels(
        config: HomeLayoutConfig,
        liveLabels: Map<String, String>,
    ): HomeLayoutConfig {
        val referenced = (config.order + config.hidden).toHashSet()
        val merged = LinkedHashMap<String, String>()
        for ((k, v) in config.knownLabels) {
            if (k in referenced && v.isNotBlank() && HomeBuiltInSection.fromKey(k) == null) {
                merged[k] = v
            }
        }
        for ((k, v) in liveLabels) {
            if (k in referenced && v.isNotBlank() && HomeBuiltInSection.fromKey(k) == null) {
                merged[k] = v.take(64)
            }
        }
        while (merged.size > HomeLayoutConfig.MAX_KNOWN_LABELS) {
            val first = merged.keys.firstOrNull() ?: break
            merged.remove(first)
        }
        return if (merged == config.knownLabels) config else config.copy(knownLabels = merged)
    }

    fun encodeStringList(values: Collection<String>): String =
        JsonArray().apply { values.forEach { if (it.isNotBlank()) add(it) } }.toString()

    fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val el = JsonParser.parseString(raw)
            if (!el.isJsonArray) return emptyList()
            el.asJsonArray.mapNotNull { item ->
                item.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    fun encodeStringMap(values: Map<String, String>): String =
        JsonObject().apply { values.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) addProperty(k, v) } }.toString()

    fun decodeStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val el = JsonParser.parseString(raw)
            if (!el.isJsonObject) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for ((k, v) in el.asJsonObject.entrySet()) {
                val s = v.takeIf { it.isJsonPrimitive }?.asString
                if (k.isNotBlank() && !s.isNullOrBlank()) out[k] = s
            }
            out
        }.getOrDefault(emptyMap())
    }
}
