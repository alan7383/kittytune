package androidx.compose.ui.text

/** Only Android pads its fonts. */
fun PlatformTextStyle(includeFontPadding: Boolean): PlatformTextStyle = PlatformTextStyle(null, null)
