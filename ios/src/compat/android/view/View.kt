@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package android.view

import kotlinx.cinterop.useContents
import okhttp3.toByteArray
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UISelectionFeedbackGenerator
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

object HapticFeedbackConstants {
    const val LONG_PRESS = 0
    const val FLAG_IGNORE_GLOBAL_SETTING = 2
    const val VIRTUAL_KEY = 1
    const val KEYBOARD_TAP = 3
    const val CLOCK_TICK = 4
    const val CONTEXT_CLICK = 6
    const val KEYBOARD_PRESS = 3
    const val KEYBOARD_RELEASE = 7
    const val TEXT_HANDLE_MOVE = 9
    const val DRAG_START = 25
    const val GESTURE_START = 12
    const val GESTURE_END = 13
    const val CONFIRM = 16
    const val REJECT = 17
    const val TOGGLE_ON = 21
    const val TOGGLE_OFF = 22
    const val GESTURE_THRESHOLD_ACTIVATE = 23
    const val SEGMENT_TICK = 26
    const val SEGMENT_FREQUENT_TICK = 27
}

class MotionEvent internal constructor(val action: Int, val x: Float, val y: Float) { fun recycle() = Unit; companion object { fun obtain(downTime: Long, eventTime: Long, action: Int, x: Float, y: Float, metaState: Int) = MotionEvent(action, x, y); const val ACTION_DOWN = 0; const val ACTION_UP = 1; const val ACTION_MOVE = 2; const val ACTION_CANCEL = 3 } }

/**
 * What the shared code holds of a view: a real one behind [native] when it shows something of the system's, and
 * otherwise only Android's haptic constants, played by the closest iPhone feedback.
 */
open class View(val context: android.content.Context = android.content.Context.app) {
    fun interface OnLayoutChangeListener { fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) }
    companion object { const val VISIBLE = 0; const val INVISIBLE = 4; const val GONE = 8; const val FOCUS_DOWN = 130; const val LAYER_TYPE_NONE = 0; const val LAYER_TYPE_SOFTWARE = 1; const val LAYER_TYPE_HARDWARE = 2 }
    open val native: platform.UIKit.UIView? get() = null
    val parent: ViewParent? get() = null
    val isInEditMode get() = false
    val rootView: View get() = this
    var tag: Any? = null
    var layoutParams: ViewGroup.LayoutParams? = null
    var isFocusable = false
    var isFocusableInTouchMode = false
    var keepScreenOn: Boolean
        get() = platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled
        set(value) { platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled = value }
    var visibility = VISIBLE
        set(value) { field = value; native?.hidden = value != VISIBLE }
    val width: Int get() = native?.let { v -> v.bounds.useContents { (size.width * v.contentScaleFactor).toInt() } } ?: 0
    val height: Int get() = native?.let { v -> v.bounds.useContents { (size.height * v.contentScaleFactor).toInt() } } ?: 0
    fun requestFocus(direction: Int = FOCUS_DOWN) = true
    fun hasFocus() = true
    /** WebKit handles its own touches; Android's screens only used this to give it the focus. */
    fun setOnTouchListener(listener: ((View, MotionEvent) -> Boolean)?) = Unit
    open fun setLayerType(layerType: Int, paint: android.graphics.Paint?) = Unit
    internal val layoutListeners = LinkedHashSet<OnLayoutChangeListener>()
    fun addOnLayoutChangeListener(listener: OnLayoutChangeListener) { layoutListeners += listener }
    fun removeOnLayoutChangeListener(listener: OnLayoutChangeListener) { layoutListeners -= listener }
    /** Only views which take part in a story get touches from the shared code. */
    open fun dispatchTouchEvent(event: MotionEvent): Boolean = false
    /** The slow way to take a picture, for when the quick one failed. */
    fun draw(canvas: android.graphics.Canvas) {
        val shown = native ?: platform.UIKit.UIApplication.sharedApplication.keyWindow ?: return
        val png = platform.UIKit.UIImagePNGRepresentation(platform.UIKit.UIGraphicsImageRenderer(bounds = shown.bounds).imageWithActions { shown.drawViewHierarchyInRect(shown.bounds, afterScreenUpdates = true) })?.toByteArray() ?: return
        android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)?.let { canvas.drawBitmap(it, 0f, 0f, null) }
    }
    fun getLocationInWindow(out: IntArray) { native?.let { v -> v.convertPoint(platform.CoreGraphics.CGPointMake(0.0, 0.0), toView = null).useContents { out[0] = (x * v.contentScaleFactor).toInt(); out[1] = (y * v.contentScaleFactor).toInt() } } }
    fun removeCallbacks(task: () -> Unit) = Unit
    fun postDelayed(task: () -> Unit, delayMs: Long): Boolean { platform.darwin.dispatch_after(platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, delayMs * 1_000_000), dispatch_get_main_queue(), task); return true }

    var isHapticFeedbackEnabled = true
    val isAttachedToWindow get() = true
    fun post(task: () -> Unit): Boolean { dispatch_async(dispatch_get_main_queue(), task); return true }

    fun performHapticFeedback(constant: Int, flags: Int = 0): Boolean {
        if (!isHapticFeedbackEnabled) return false
        dispatch_async(dispatch_get_main_queue()) {
            when (constant) {
                HapticFeedbackConstants.CONFIRM -> notify(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
                HapticFeedbackConstants.REJECT -> notify(UINotificationFeedbackType.UINotificationFeedbackTypeError)
                HapticFeedbackConstants.LONG_PRESS -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
                HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.TEXT_HANDLE_MOVE,
                HapticFeedbackConstants.SEGMENT_TICK, HapticFeedbackConstants.SEGMENT_FREQUENT_TICK ->
                    UISelectionFeedbackGenerator().selectionChanged()
                else -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
            }
        }
        return true
    }

    private fun notify(type: UINotificationFeedbackType) = UINotificationFeedbackGenerator().notificationOccurred(type)
    private fun impact(style: UIImpactFeedbackStyle) = UIImpactFeedbackGenerator(style).impactOccurred()
}

open class ViewGroup(context: android.content.Context) : View(context), ViewParent {
    open class LayoutParams(var width: Int, var height: Int) { companion object { const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2 } }
    fun removeView(view: View) { view.native?.removeFromSuperview() }
}
