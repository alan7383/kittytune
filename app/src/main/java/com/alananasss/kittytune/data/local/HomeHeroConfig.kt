package com.alananasss.kittytune.data.local

/** Visual layout for the top header of the Home screen, inspired by Material 3 Expressive & ii-p3drovfx. */
enum class HomeHeroStyle {
    /** Tonal card with a bleeding morphing Material shape carrying the day figure and a 7-day shape strip. */
    SHAPES,
    /** Classic side-by-side cookie avatar, date, greeting, username, and shortcuts grid. */
    CLASSIC,
    /** Magazine/poster editorial slab with bold expressive headline and a monospace 2×2 fact sheet. */
    EDITORIAL,
    /** Modular bento grid combining an identity tile, a stacked cookie date/clock tile, and shortcuts. */
    BENTO,
    /** Compact, airy single-row header that brings shelves immediately into view. */
    COMPACT;

    companion object {
        fun fromName(raw: String?): HomeHeroStyle =
            entries.firstOrNull { it.name == raw } ?: SHAPES
    }
}

/** Curated Material 3 Expressive shapes for the home hero avatar and badge (12 shapes → balanced grids). */
enum class HomeHeroShape {
    COOKIE_9,
    COOKIE_12,
    COOKIE_7,
    COOKIE_4,
    CLOVER_4,
    SUNNY,
    FLOWER,
    SOFT_BURST,
    PUFFY,
    GEM,
    HEART,
    CIRCLE;

    companion object {
        fun fromName(raw: String?): HomeHeroShape =
            entries.firstOrNull { it.name == raw } ?: COOKIE_9
    }
}

/** Tonal accent family applied consistently to the hero's surfaces and content pairs. */
enum class HomeHeroAccent {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    NEUTRAL;

    companion object {
        fun fromName(raw: String?): HomeHeroAccent =
            entries.firstOrNull { it.name == raw } ?: PRIMARY
    }
}

/** Presentation of the quick-access shortcuts beside or beneath the home hero. */
enum class HomeHeroShortcutStyle {
    /** Tight inner joins with wide outer corners (the ii grouped shape). */
    GROUPED,
    /** Full-pill stadium capsules. */
    PILLS,
    /** Individual rounded cards with breathing gaps. */
    CARDS,
    /** Hide the shortcuts block completely. */
    HIDDEN;

    companion object {
        fun fromName(raw: String?, fallback: HomeHeroShortcutStyle): HomeHeroShortcutStyle =
            entries.firstOrNull { it.name == raw } ?: fallback
    }
}

/** Full persisted customization state for the Home screen hero banner. */
data class HomeHeroConfig(
    val style: HomeHeroStyle = HomeHeroStyle.SHAPES,
    val avatarShape: HomeHeroShape = HomeHeroShape.COOKIE_9,
    val accent: HomeHeroAccent = HomeHeroAccent.PRIMARY,
    val shortcutStyle: HomeHeroShortcutStyle = HomeHeroShortcutStyle.CARDS,
    val showAvatar: Boolean = true,
    val showDate: Boolean = true,
    val showClock: Boolean = false,
    val showGreeting: Boolean = true,
    val showWeekStrip: Boolean = true,
    val showOrnament: Boolean = true,
    val customGreeting: String = "",
) {
    companion object {
        val DEFAULT = HomeHeroConfig()
        const val MAX_CUSTOM_GREETING_LENGTH = 48

        val ALL_KEYS = setOf(
            PlayerPreferences.KEY_HOME_HERO_STYLE,
            PlayerPreferences.KEY_HOME_HERO_AVATAR_SHAPE,
            PlayerPreferences.KEY_HOME_HERO_ACCENT,
            PlayerPreferences.KEY_HOME_HERO_SHORTCUT_STYLE,
            PlayerPreferences.KEY_HOME_HERO_SHOW_AVATAR,
            PlayerPreferences.KEY_HOME_HERO_SHOW_DATE,
            PlayerPreferences.KEY_HOME_HERO_SHOW_CLOCK,
            PlayerPreferences.KEY_HOME_HERO_SHOW_GREETING,
            PlayerPreferences.KEY_HOME_HERO_SHOW_WEEK_STRIP,
            PlayerPreferences.KEY_HOME_HERO_SHOW_ORNAMENT,
            PlayerPreferences.KEY_HOME_HERO_CUSTOM_GREETING,
        )
    }
}
