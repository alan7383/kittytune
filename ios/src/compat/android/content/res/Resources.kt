package android.content.res

import android.content.Strings
import android.util.DisplayMetrics
import com.alananasss.kittytune.drawableResourceNames
import platform.UIKit.UIScreen
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.currentTraitCollection

object Resources {
    val displayMetrics: DisplayMetrics get() = DisplayMetrics()

    val configuration: Configuration
        get() = UIScreen.mainScreen.bounds.let { bounds ->
            val (w, h) = platform.CoreGraphics.CGRectGetWidth(bounds).toInt() to platform.CoreGraphics.CGRectGetHeight(bounds).toInt()
            val dark = UITraitCollection.currentTraitCollection.userInterfaceStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark
            Configuration(w, h, uiMode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }

    fun getString(id: Int): String = Strings.text(id)
    fun getString(id: Int, vararg args: Any?): String = Strings.text(id).format(*args)
    fun getQuantityString(id: Int, count: Int, vararg args: Any?): String = Strings.plural(id, count).format(*args)

    fun openRawResource(id: Int): java.io.InputStream = java.io.File("${platform.Foundation.NSBundle.mainBundle.resourcePath}/raw/${com.alananasss.kittytune.rawResourceNames[id - 0x30000]}").inputStream()

    /** By name, as the achievements and app icons look theirs up; 0 when there is none. */
    fun getIdentifier(name: String, type: String, packageName: String?): Int = when (type) {
        "string" -> Strings.id(name)
        "drawable" -> drawableResourceNames.indexOfFirst { it.substringBeforeLast('.') == name }.let { if (it < 0) 0 else it + Strings.DRAWABLES }
        else -> 0
    }
}
