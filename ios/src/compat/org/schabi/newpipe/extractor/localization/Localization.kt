package org.schabi.newpipe.extractor.localization

class Localization(val languageCode: String, private val country: String? = null) {
    fun getCountryCode(): String = country.orEmpty()
    companion object { val DEFAULT = Localization("en", "GB") }
}
class ContentCountry(val countryCode: String) { companion object { val DEFAULT = ContentCountry("GB") } }
class DateWrapper(private val date: java.time.OffsetDateTime) { fun offsetDateTime() = date }
