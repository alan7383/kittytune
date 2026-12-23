package android.content.res

data class Configuration(
    val screenWidthDp: Int = 390,
    val screenHeightDp: Int = 844,
    val fontScale: Float = 1f,
    val uiMode: Int = 0,
) {
    constructor(from: Configuration) : this(from.screenWidthDp, from.screenHeightDp, from.fontScale, from.uiMode) { locale = from.locale }
    private var locale: java.util.Locale? = null
    fun setLocale(value: java.util.Locale?) { locale = value }
    val locales: List<java.util.Locale> get() = listOf(locale ?: java.util.Locale.getDefault())
    val orientation: Int get() = if (screenWidthDp > screenHeightDp) ORIENTATION_LANDSCAPE else ORIENTATION_PORTRAIT
    val smallestScreenWidthDp: Int get() = minOf(screenWidthDp, screenHeightDp)

    companion object {
        const val ORIENTATION_PORTRAIT = 1
        const val ORIENTATION_LANDSCAPE = 2
        const val UI_MODE_NIGHT_MASK = 0x30
        const val UI_MODE_NIGHT_YES = 0x20
        const val UI_MODE_NIGHT_NO = 0x10
    }
}
