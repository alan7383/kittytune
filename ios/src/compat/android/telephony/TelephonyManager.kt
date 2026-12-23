package android.telephony

/** iOS no longer tells the carrier's country; callers then use the region of the phone. */
class TelephonyManager private constructor() {
    val networkCountryIso: String get() = ""
    val simCountryIso: String get() = ""
}
