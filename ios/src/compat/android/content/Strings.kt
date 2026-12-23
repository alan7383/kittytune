package android.content

import com.alananasss.kittytune.stringResourceNames
import platform.Foundation.NSBundle

/** The Android translations, written into the bundle's .lproj folders at build time. */
object Strings {
    // iOS falls back to the key itself; the English text is the one Android would show.
    private val english by lazy { NSBundle.mainBundle.pathForResource("en", "lproj")?.let { NSBundle.bundleWithPath(it) } }

    fun text(id: Int): String {
        val key = stringResourceNames[id]
        val text = NSBundle.mainBundle.localizedStringForKey(key, MISSING, null)
        return if (text != MISSING) text else english?.localizedStringForKey(key, key, null) ?: key
    }

    private const val MISSING = "\u0000"
}
