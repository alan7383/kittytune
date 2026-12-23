package com.alananasss.kittytune.domain

import java.text.Collator
import java.util.Locale

data class ProfileCountry(
    val code: String,
    val flag: String,
    val displayName: String,
) {
    val labelWithFlag: String get() = "$flag  $displayName"
}

/**
 * Full 249 ISO-3166-1 alpha-2 country list used by the official SoundCloud mobile app
 * (`CountryDataSource` in `com.soundcloud.android.features.editprofile`).
 */
object CountryCatalog {
    val supportedCodes: List<String> = listOf(
        "AD", "AE", "AF", "AG", "AI", "AL", "AM", "AO", "AQ", "AR", "AS", "AT", "AU", "AW", "AX", "AZ",
        "BA", "BB", "BD", "BE", "BF", "BG", "BH", "BI", "BJ", "BL", "BM", "BN", "BO", "BQ", "BR", "BS", "BT", "BV", "BW", "BY", "BZ",
        "CA", "CC", "CD", "CF", "CG", "CH", "CI", "CK", "CL", "CM", "CN", "CO", "CR", "CU", "CV", "CW", "CX", "CY", "CZ",
        "DE", "DJ", "DK", "DM", "DO", "DZ",
        "EC", "EE", "EG", "EH", "ER", "ES", "ET",
        "FI", "FJ", "FK", "FM", "FO", "FR",
        "GA", "GB", "GD", "GE", "GF", "GG", "GH", "GI", "GL", "GM", "GN", "GP", "GQ", "GR", "GS", "GT", "GU", "GW", "GY",
        "HK", "HM", "HN", "HR", "HT", "HU",
        "ID", "IE", "IL", "IM", "IN", "IO", "IQ", "IR", "IS", "IT",
        "JE", "JM", "JO", "JP",
        "KE", "KG", "KH", "KI", "KM", "KN", "KP", "KR", "KW", "KY", "KZ",
        "LA", "LB", "LC", "LI", "LK", "LR", "LS", "LT", "LU", "LV", "LY",
        "MA", "MC", "MD", "ME", "MF", "MG", "MH", "MK", "ML", "MM", "MN", "MO", "MP", "MQ", "MR", "MS", "MT", "MU", "MV", "MW", "MX", "MY", "MZ",
        "NA", "NC", "NE", "NF", "NG", "NI", "NL", "NO", "NP", "NR", "NU", "NZ",
        "OM",
        "PA", "PE", "PF", "PG", "PH", "PK", "PL", "PM", "PN", "PR", "PS", "PT", "PW", "PY",
        "QA",
        "RE", "RO", "RS", "RU", "RW",
        "SA", "SB", "SC", "SD", "SE", "SG", "SH", "SI", "SJ", "SK", "SL", "SM", "SN", "SO", "SR", "SS", "ST", "SV", "SX", "SY", "SZ",
        "TC", "TD", "TF", "TG", "TH", "TJ", "TK", "TL", "TM", "TN", "TO", "TR", "TT", "TV", "TW", "TZ",
        "UA", "UG", "UM", "US", "UY", "UZ",
        "VA", "VC", "VE", "VG", "VI", "VN", "VU",
        "WF", "WS",
        "YE", "YT",
        "ZA", "ZM", "ZW",
    )

    private val supportedCodeSet: Set<String> = supportedCodes.toHashSet()

    fun flagEmoji(isoCode: String): String {
        val upper = isoCode.trim().uppercase(Locale.US)
        if (upper.length != 2 || upper[0] !in 'A'..'Z' || upper[1] !in 'A'..'Z') return ""
        val first = Character.toChars(0x1F1E6 + (upper[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (upper[1] - 'A'))
        return first.concatToString() + second.concatToString()
    }

    fun all(displayLocale: Locale = Locale.getDefault()): List<ProfileCountry> {
        val collator = Collator.getInstance(displayLocale).apply { strength = Collator.PRIMARY }
        return supportedCodes
            .map { code ->
                val name = Locale("", code).getDisplayCountry(displayLocale).ifBlank { code }
                ProfileCountry(
                    code = code,
                    flag = flagEmoji(code),
                    displayName = name,
                )
            }
            .sortedWith { a, b -> collator.compare(a.displayName, b.displayName) }
    }

    fun findByCode(code: String?, displayLocale: Locale = Locale.getDefault()): ProfileCountry? {
        val normalized = code?.trim()?.uppercase(Locale.US)?.takeIf { it in supportedCodeSet } ?: return null
        val name = Locale("", normalized).getDisplayCountry(displayLocale).ifBlank { normalized }
        return ProfileCountry(
            code = normalized,
            flag = flagEmoji(normalized),
            displayName = name,
        )
    }

    fun findByNameOrCode(
        code: String?,
        countryName: String?,
        displayLocale: Locale = Locale.getDefault(),
    ): ProfileCountry? {
        findByCode(code, displayLocale)?.let { return it }
        val trimmedName = countryName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        findByCode(trimmedName, displayLocale)?.let { return it }
        val lower = trimmedName.lowercase(displayLocale)
        val englishLower = trimmedName.lowercase(Locale.ENGLISH)
        return all(displayLocale).firstOrNull { entry ->
            entry.displayName.lowercase(displayLocale) == lower ||
                Locale("", entry.code).getDisplayCountry(Locale.ENGLISH)
                    .lowercase(Locale.ENGLISH) == englishLower
        }
    }

    fun filter(countries: List<ProfileCountry>, query: String, locale: Locale = Locale.getDefault()): List<ProfileCountry> {
        val q = query.trim().lowercase(locale)
        if (q.isEmpty()) return countries
        return countries.filter { country ->
            country.displayName.lowercase(locale).contains(q) ||
                country.code.lowercase(Locale.US).contains(q)
        }
    }

    fun formatLocation(city: String?, countryCode: String?, countryName: String?, displayLocale: Locale = Locale.getDefault()): String? {
        val cleanCity = city?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedCountry = findByNameOrCode(countryCode, countryName, displayLocale)?.displayName
            ?: countryName?.trim()?.takeIf { it.isNotEmpty() }
            ?: countryCode?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(cleanCity, resolvedCountry)
            .distinctBy { it.lowercase(displayLocale) }
            .joinToString(", ")
            .takeIf { it.isNotBlank() }
    }
}
