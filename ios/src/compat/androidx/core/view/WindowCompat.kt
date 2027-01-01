package androidx.core.view

import android.view.View
import android.view.Window
import platform.UIKit.UIApplication
import platform.UIKit.UIStatusBarAnimation
import platform.UIKit.setStatusBarHidden
import platform.UIKit.setStatusBarStyle
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleLightContent

class WindowInsetsCompat { object Type { fun systemBars() = 7; fun statusBars() = 1; fun navigationBars() = 2; fun ime() = 8 } }

/** Follows Info.plist's UIViewControllerBasedStatusBarAppearance = NO: the app sets the bar itself. */
class WindowInsetsControllerCompat internal constructor() {
    var systemBarsBehavior = 0
    var isAppearanceLightNavigationBars = false
    var isAppearanceLightStatusBars: Boolean
        get() = light
        set(value) { light = value; paint() }
    internal fun paint() { UIApplication.sharedApplication.setStatusBarStyle(if (light && !overDark) UIStatusBarStyleDarkContent else UIStatusBarStyleLightContent, animated = true) }
    fun show(types: Int) { if (types and 1 != 0) UIApplication.sharedApplication.setStatusBarHidden(false, UIStatusBarAnimation.UIStatusBarAnimationFade) }
    fun hide(types: Int) { if (types and 1 != 0) UIApplication.sharedApplication.setStatusBarHidden(true, UIStatusBarAnimation.UIStatusBarAnimationFade) }
    companion object { const val BEHAVIOR_DEFAULT = 1; const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2; private var light = false; /** A dark picture fills the screen, whatever the theme. */ internal var overDark = false; set(value) { if (field != value) { field = value; WindowCompat.getInsetsController().paint() } } }
}
object WindowCompat {
    private val controller = WindowInsetsControllerCompat()
    internal fun getInsetsController() = controller
    fun getInsetsController(window: Window, view: View) = controller
    fun setDecorFitsSystemWindows(window: Window, fits: Boolean) = Unit
}
