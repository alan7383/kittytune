package androidx.compose.ui.text.googlefonts

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.alananasss.kittytune.wear.common.R

class GoogleFont(val name: String) { class Provider(providerAuthority: String, providerPackage: String, certificates: Int) }

/** Play services download these on Android. Here the app's own typeface stands in, as wide as the one asked for. */
fun Font(googleFont: GoogleFont, fontProvider: GoogleFont.Provider, weight: FontWeight): Font =
    Font(R.font.kittytune_flex, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.width(115f)))
