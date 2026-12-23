package androidx.compose.ui.text.font

import com.alananasss.kittytune.fontResourceNames
import java.io.File
import platform.Foundation.NSBundle

private val files = HashMap<Int, ByteArray>()
private fun data(id: Int) = files.getOrPut(id) { File("${NSBundle.mainBundle.resourcePath}/font/${fontResourceNames[id - 0x40000]}").readBytes() }

/** Android's font resources, read from the bundle. */
fun Font(resId: Int, weight: FontWeight): Font = Font(resId, weight, FontStyle.Normal, FontVariation.Settings(weight, FontStyle.Normal))
fun Font(resId: Int, weight: FontWeight, variationSettings: FontVariation.Settings): Font = Font(resId, weight, FontStyle.Normal, variationSettings)
fun Font(resId: Int, weight: FontWeight, style: FontStyle, variationSettings: FontVariation.Settings): Font =
    androidx.compose.ui.text.platform.Font("${fontResourceNames[resId - 0x40000]}/$weight/${variationSettings.settings.joinToString { "${it.axisName}=${it.toVariationValue(null)}" }}", data(resId), weight, style, variationSettings)
