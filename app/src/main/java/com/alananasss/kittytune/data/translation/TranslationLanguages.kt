package com.alananasss.kittytune.data.translation

import java.util.Locale

/** Language codes: the list the user picks from, and the spelling each service wants. */
object TranslationLanguages {

    /** Spellings that read differently enough to be a choice of their own. */
    private val REGIONAL = listOf("zh-CN", "zh-TW", "pt-BR", "pt-PT")

    /** Every language as code to its own name, the system's first. */
    fun choices(systemCode: String = Locale.getDefault().language): List<Pair<String, String>> {
        val plain = Locale.getISOLanguages().filter { it.length == 2 && it != "zh" && it != "pt" }
        val all = (plain + REGIONAL).distinct().map { it to nameOf(it) }
            // A name that is only the code again is a language Java knows nothing about.
            .filter { (code, name) -> name.isNotBlank() && !name.equals(code, ignoreCase = true) }
            .distinctBy { it.second }
            .sortedBy { it.second.lowercase() }
        return all.filter { matches(it.first, systemCode) } + all.filterNot { matches(it.first, systemCode) }
    }

    /** The language in its own words: "Français", "Português (Brasil)". */
    fun nameOf(code: String): String {
        val locale = Locale.forLanguageTag(code.replace('_', '-'))
        return locale.getDisplayName(locale).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    /** Whether [stored] is the choice [code]: "pt" was stored before "pt-BR" could be picked. */
    fun isSelected(code: String, stored: String): Boolean {
        val wanted = stored.replace('_', '-')
        return code.equals(wanted, ignoreCase = true) ||
            (wanted.equals("zh", true) && code == "zh-CN") || (wanted.equals("pt", true) && code == "pt-PT")
    }

    fun matches(a: String, b: String): Boolean = base(a) == base(b)

    fun base(code: String): String = code.substringBefore('-').substringBefore('_').lowercase()

    internal fun english(code: String): String {
        val locale = Locale.forLanguageTag(code.replace('_', '-'))
        return when (code.lowercase()) {
            "zh", "zh-cn" -> "Simplified Chinese"
            "zh-tw", "zh-hk" -> "Traditional Chinese"
            else -> locale.getDisplayName(Locale.ENGLISH).ifBlank { code }
        }
    }

    internal fun google(code: String): String = when (val tag = code.replace('_', '-').lowercase()) {
        "zh", "zh-cn", "zh-hans" -> "zh-CN"
        "zh-tw", "zh-hk", "zh-hant" -> "zh-TW"
        "pt-pt" -> "pt-PT"
        "nb", "nn" -> "no"
        "he" -> "iw"
        "jv" -> "jw"
        else -> tag.substringBefore('-')
    }

    internal fun yandex(code: String): String = when (val tag = code.replace('_', '-').lowercase()) {
        "zh", "zh-cn", "zh-hans", "zh-tw", "zh-hk", "zh-hant" -> "zh"
        "pt", "pt-br", "pt-pt" -> "pt"
        "iw" -> "he"
        "nn" -> "no"
        else -> tag.substringBefore('-')
    }

    internal fun microsoft(code: String): String = when (val tag = code.replace('_', '-').lowercase()) {
        "zh", "zh-cn", "zh-hans" -> "zh-Hans"
        "zh-tw", "zh-hk", "zh-hant" -> "zh-Hant"
        "pt", "pt-br" -> "pt"
        "pt-pt" -> "pt-pt"
        "nb", "nn", "no" -> "nb"
        "iw" -> "he"
        else -> tag.substringBefore('-')
    }

    internal fun deepL(code: String): String = when (val tag = code.replace('_', '-').lowercase()) {
        "zh", "zh-cn", "zh-hans" -> "ZH-HANS"
        "zh-tw", "zh-hk", "zh-hant" -> "ZH-HANT"
        "en" -> "EN-US"
        "en-gb", "en-us", "fr-ca", "de-ch", "es-419", "pt-br", "pt-pt" -> tag.uppercase()
        "pt" -> "PT-PT"
        "no", "nn" -> "NB"
        "iw" -> "HE"
        else -> tag.substringBefore('-').uppercase()
    }

    /** The Android app's oneshot request keeps the region but uses BCP-47 casing ("en-US", "zh-Hans"). */
    internal fun deepLKeyless(code: String): String = when (val tag = deepL(code)) {
        "ZH-HANS" -> "zh-Hans"
        "ZH-HANT" -> "zh-Hant"
        "EN-US" -> "en-US"
        "EN-GB" -> "en-GB"
        "FR-CA" -> "fr-CA"
        "DE-CH" -> "de-CH"
        "ES-419" -> "es-419"
        "PT-BR" -> "pt-BR"
        "PT-PT" -> "pt-PT"
        else -> tag.lowercase()
    }
}
