package java.util

import platform.Foundation.ISOCountryCodes
import platform.Foundation.ISOLanguageCodes
import platform.Foundation.NSLocale
import platform.Foundation.countryCode
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localizedStringForCountryCode
import platform.Foundation.localizedStringForLanguageCode
import platform.Foundation.preferredLanguages

class Locale(val language: String, val country: String = "") {
    fun toLanguageTag(): String = if (country.isEmpty()) language.ifEmpty { "und" } else "$language-$country"
    fun getDisplayLanguage(inLocale: Locale = getDefault()): String =
        NSLocale(inLocale.toLanguageTag()).localizedStringForLanguageCode(language) ?: language
    fun getDisplayCountry(inLocale: Locale = getDefault()): String =
        NSLocale(inLocale.toLanguageTag()).localizedStringForCountryCode(country) ?: country
    fun getDisplayName(inLocale: Locale = getDefault()): String =
        getDisplayLanguage(inLocale) + if (country.isEmpty()) "" else " (${getDisplayCountry(inLocale)})"
    val displayName: String get() = getDisplayName()
    val displayLanguage: String get() = getDisplayLanguage()
    val displayCountry: String get() = getDisplayCountry()
    override fun equals(other: Any?) = other is Locale && other.language == language && other.country == country
    override fun hashCode() = toLanguageTag().hashCode()
    override fun toString() = if (country.isEmpty()) language else "${language}_$country"

    class Builder {
        private var language = ""; private var region = ""
        fun setLanguage(value: String) = apply { language = value }
        fun setRegion(value: String) = apply { region = value }
        fun build() = Locale(language, region)
    }

    companion object {
        val ROOT = Locale("")
        val ENGLISH = Locale("en")
        val US = Locale("en", "US")
        val UK = Locale("en", "GB")
        val FRANCE = Locale("fr", "FR")
        val FRENCH = Locale("fr")
        val JAPANESE = Locale("ja")
        val KOREAN = Locale("ko")
        val CHINESE = Locale("zh")

        private var chosen: Locale? = null
        fun setDefault(locale: Locale) { chosen = locale }
        fun getISOCountries(): Array<String> = NSLocale.ISOCountryCodes.filterIsInstance<String>().toTypedArray()
        fun getISOLanguages(): Array<String> = NSLocale.ISOLanguageCodes.filterIsInstance<String>().filter { it.length == 2 }.toTypedArray()
        fun getDefault(): Locale = chosen ?: system()

        fun system(): Locale {
            val tag = NSLocale.preferredLanguages.firstOrNull() as? String ?: return ENGLISH
            return forLanguageTag(tag).let { if (it.country.isEmpty()) Locale(it.language, NSLocale.currentLocale.countryCode.orEmpty()) else it }
        }

        fun forLanguageTag(tag: String): Locale = tag.split('-', '_').let { parts ->
            Locale(parts[0].lowercase(), parts.drop(1).firstOrNull { it.length == 2 }.orEmpty().uppercase())
        }
    }
}
