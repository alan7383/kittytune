package android.view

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

/** Android's haptic constants, played by the closest iPhone feedback. */
class View {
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
