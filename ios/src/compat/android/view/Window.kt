package android.view

import kotlinx.cinterop.useContents
import platform.UIKit.UIApplication
import platform.UIKit.UIScreen

class WindowInsets internal constructor() {
    /** Every iPhone with a rounded screen tells its safe area; the radius itself is close to this on all of them. */
    fun getRoundedCorner(position: Int): RoundedCorner? { val window = UIApplication.sharedApplication.keyWindow ?: return null
        return if (window.safeAreaInsets.useContents { bottom } > 0) RoundedCorner((47 * UIScreen.mainScreen.scale).toInt()) else null }
}
class WindowMetrics internal constructor() { val windowInsets = WindowInsets(); val bounds: android.graphics.Rect get() = UIScreen.mainScreen.nativeBounds.useContents { android.graphics.Rect(0, 0, size.width.toInt(), size.height.toInt()) } }
class WindowManager internal constructor() {
    val currentWindowMetrics get() = WindowMetrics()
    class LayoutParams {
        var screenBrightness = BRIGHTNESS_OVERRIDE_NONE
        var dimAmount = 0f
        var y = 0
        companion object {
            const val FLAG_KEEP_SCREEN_ON = 0x80; const val FLAG_DIM_BEHIND = 2; const val FLAG_NOT_FOCUSABLE = 8; const val FLAG_NOT_TOUCH_MODAL = 0x20
            const val FLAG_BLUR_BEHIND = 4; const val FLAG_SECURE = 0x2000; const val FLAG_LAYOUT_NO_LIMITS = 0x200; const val BRIGHTNESS_OVERRIDE_NONE = -1f
        }
    }
}

/** The one window. Of all its flags only staying lit means something here. */
class Window internal constructor() {
    val decorView = View()
    var statusBarColor = 0
    var navigationBarColor = 0
    fun addFlags(flags: Int) { if (flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0) UIApplication.sharedApplication.idleTimerDisabled = true }
    fun clearFlags(flags: Int) { if (flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0) UIApplication.sharedApplication.idleTimerDisabled = false }
    fun setLayout(width: Int, height: Int) = Unit
    fun setDimAmount(amount: Float) = Unit
    fun setWindowAnimations(style: Int) = Unit
    fun setGravity(gravity: Int) = Unit
    fun setBackgroundDrawable(value: android.graphics.drawable.Drawable?) = Unit
    private var before: Double? = null
    var attributes = WindowManager.LayoutParams()
        set(value) {
            field = value
            val screen = UIScreen.mainScreen
            if (value.screenBrightness >= 0) { if (before == null) before = screen.brightness; screen.brightness = value.screenBrightness.toDouble() }
            else before?.let { screen.brightness = it; before = null }
        }
}
