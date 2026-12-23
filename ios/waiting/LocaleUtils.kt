package com.alananasss.kittytune.utils

import android.content.Context
import com.alananasss.kittytune.data.local.AppLanguage
import com.alananasss.kittytune.data.local.PlayerPreferences
import java.util.Locale

object LocaleUtils {
    fun getSystemLocale(): Locale = Locale.system()
    fun getLocaleForLanguage(language: AppLanguage): Locale = if (language == AppLanguage.SYSTEM) getSystemLocale() else Locale.forLanguageTag(language.code)
    fun getLocale(context: Context): Locale = getLocaleForLanguage(PlayerPreferences(context).getAppLanguage())
    fun getAcceptLanguage(context: Context): String = getAcceptLanguageForLanguage(PlayerPreferences(context).getAppLanguage())

    fun getAcceptLanguageForLanguage(language: AppLanguage): String {
        return when (language) {
            AppLanguage.ENGLISH -> "en-US,en;q=0.9"
            AppLanguage.FRENCH -> "fr-FR,fr;q=0.9,en;q=0.8"
            AppLanguage.GERMAN -> "de-DE,de;q=0.9,en;q=0.8"
            AppLanguage.HUNGARIAN -> "hu-HU,hu;q=0.9,en;q=0.8"
            AppLanguage.RUSSIAN -> "ru-RU,ru;q=0.9,en;q=0.8"
            AppLanguage.VIETNAMESE -> "vi-VN,vi;q=0.9,en;q=0.8"
            AppLanguage.TURKISH -> "tr-TR,tr;q=0.9,en;q=0.8"
            AppLanguage.BRAZILIAN_PORTUGUESE -> "pt-BR,pt;q=0.9,en;q=0.8"
            AppLanguage.SYSTEM -> {
                val defaultLocale = getSystemLocale()
                val lang = defaultLocale.language.ifBlank { "en" }
                val country = defaultLocale.country
                if (country.isNotBlank()) {
                    "$lang-$country,$lang;q=0.9,en;q=0.8"
                } else {
                    "$lang;q=0.9,en;q=0.8"
                }
            }
        }
    }

    /** The strings follow at once: they are looked up in the chosen language's own folder. */
    fun applyAppLanguage(context: Context) {
        val language = PlayerPreferences(context).getAppLanguage()
        Locale.setDefault(getLocaleForLanguage(language))
        android.content.Strings.use(language.code.takeIf { language != AppLanguage.SYSTEM })
    }

    fun updateBaseContextLocale(context: Context): Context = context
}
