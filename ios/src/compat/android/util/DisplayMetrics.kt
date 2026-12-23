package android.util

import platform.CoreGraphics.CGRectGetHeight
import platform.CoreGraphics.CGRectGetWidth
import platform.UIKit.UIScreen

class DisplayMetrics {
    val density: Float = UIScreen.mainScreen.scale.toFloat()
    val densityDpi: Int = (density * 160).toInt()
    val widthPixels: Int = (CGRectGetWidth(UIScreen.mainScreen.bounds) * density).toInt()
    val heightPixels: Int = (CGRectGetHeight(UIScreen.mainScreen.bounds) * density).toInt()
}
