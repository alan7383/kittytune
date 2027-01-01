@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.compose.ui.text.font

import com.alananasss.kittytune.fontResourceNames
import java.io.File
import org.jetbrains.skia.FontMgr
import platform.CoreText.CTFontManagerRegisterFontsForURL
import platform.CoreText.kCTFontManagerScopeProcess
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSURL

private val files = HashMap<Int, ByteArray>()
private fun path(id: Int) = "${NSBundle.mainBundle.resourcePath}/font/${fontResourceNames[id - 0x40000]}"
private fun data(id: Int) = files.getOrPut(id) { File(path(id)).readBytes() }

/** The app's large font with its axes and where they rest: the system would set the optical size by itself. */
private const val FLEX = "KittyTune Flex"
private val FLEX_AXES = listOf("opsz" to 18f, "wdth" to 100f, "GRAD" to 0f, "ROND" to 0f, "slnt" to 0f)

/**
 * Compose copies a font's whole file for each weight and shape in use, eighteen megabytes at a time. Once the system
 * knows the font by its name, all of them read the one file where it lies.
 */
private val flexKnown by lazy {
    @Suppress("UNCHECKED_CAST")
    CTFontManagerRegisterFontsForURL(CFBridgingRetain(NSURL.fileURLWithPath(path(com.alananasss.kittytune.R.font.kittytune_flex))) as platform.CoreFoundation.CFURLRef?, kCTFontManagerScopeProcess, null)
    FontMgr.default.matchFamily(FLEX).count() > 0
}

/** Android's font resources, read from the bundle. */
fun Font(resId: Int, weight: FontWeight): Font = Font(resId, weight, FontStyle.Normal, FontVariation.Settings(weight, FontStyle.Normal))
fun Font(resId: Int, weight: FontWeight, variationSettings: FontVariation.Settings): Font = Font(resId, weight, FontStyle.Normal, variationSettings)
fun Font(resId: Int, weight: FontWeight, style: FontStyle, variationSettings: FontVariation.Settings): Font {
    if (resId == com.alananasss.kittytune.R.font.kittytune_flex && flexKnown) {
        val asked = variationSettings.settings; val rest = FLEX_AXES.filter { (axis, _) -> asked.none { it.axisName == axis } }.map { (axis, at) -> FontVariation.Setting(axis, at) }
        return androidx.compose.ui.text.platform.SystemFont(FLEX, weight, style, FontVariation.Settings(*(asked + rest).toTypedArray()))
    }
    return androidx.compose.ui.text.platform.Font("${fontResourceNames[resId - 0x40000]}/$weight/${variationSettings.settings.joinToString { "${it.axisName}=${it.toVariationValue(null)}" }}", data(resId), weight, style, variationSettings)
}
