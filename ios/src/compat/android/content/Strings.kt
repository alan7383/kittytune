package android.content

import com.alananasss.kittytune.pluralResourceNames
import com.alananasss.kittytune.stringResourceNames
import platform.Foundation.NSBundle

/** The Android translations, written into the bundle's .lproj folders at build time. */
object Strings {
    // iOS falls back to the key itself; the English text is the one Android would show.
    private val english by lazy { NSBundle.mainBundle.pathForResource("en", "lproj")?.let { NSBundle.bundleWithPath(it) } }

    private var chosen: Pair<String, NSBundle>? = null

    /** Shows the app in [language], or in the phone's own when null. */
    fun use(language: String?) {
        chosen = language?.let { code -> NSBundle.mainBundle.pathForResource(code, "lproj")?.let { NSBundle.bundleWithPath(it) }?.let { code to it } }
    }

    fun text(id: Int): String = find(stringResourceNames[id])
    internal fun englishText(id: Int): String = stringResourceNames[id].let { english?.localizedStringForKey(it, it, null) ?: it }

    fun plural(id: Int, count: Int): String {
        val name = pluralResourceNames[id - PLURALS]
        return lookup("$name#${category(chosen?.first ?: NSBundle.mainBundle.preferredLocalizations.firstOrNull() as? String ?: "en", count)}") ?: find("$name#other")
    }

    /** 0, as on Android, when no string has this name. */
    fun id(name: String): Int = ids[name] ?: 0
    private val ids by lazy { stringResourceNames.withIndex().associate { (i, n) -> n to i } }

    private fun find(key: String) = lookup(key) ?: english?.localizedStringForKey(key, key, null) ?: key
    private fun lookup(key: String) = (chosen?.second ?: NSBundle.mainBundle).localizedStringForKey(key, MISSING, null).takeIf { it != MISSING }

    /** CLDR's cardinal rules for the languages the app ships. */
    internal fun category(language: String, n: Int): String = when (language.take(2)) {
        "vi" -> "other"
        "fr", "pt" -> if (n == 0 || n == 1) "one" else "other"
        "ru" -> when {
            n % 10 == 1 && n % 100 != 11 -> "one"
            n % 10 in 2..4 && n % 100 !in 12..14 -> "few"
            else -> "many"
        }
        else -> if (n == 1) "one" else "other"
    }

    const val PLURALS = 0x10000
    const val DRAWABLES = 0x20000
    private const val MISSING = "\u0000"
}
