package com.alananasss.kittytune.audio.haptics

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.alananasss.kittytune.data.local.PlayerPreferences
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UISelectionFeedbackGenerator
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

enum class AppHapticMode {
    DISABLED, ENABLED, STRONGER
}

/** The Android haptics, played on the Taptic Engine. */
object HapticUtil {
    val hapticMode = mutableStateOf(AppHapticMode.ENABLED)
    val isAppHapticsEnabled = mutableStateOf(true)
    val isButtonsHapticsEnabled = mutableStateOf(true)
    val isSlidersHapticsEnabled = mutableStateOf(true)

    fun boost(scale: Float): Float = if (hapticMode.value == AppHapticMode.STRONGER) (scale * 1.6f + 0.2f).coerceAtMost(1f) else scale

    fun initialize(context: Context) {
        val prefs = PlayerPreferences(context)
        applyMode(prefs.getAppHapticMode())
        isButtonsHapticsEnabled.value = prefs.getHapticsButtons()
        isSlidersHapticsEnabled.value = prefs.getHapticsSliders()
    }

    fun applyMode(mode: AppHapticMode) {
        hapticMode.value = mode
        isAppHapticsEnabled.value = mode != AppHapticMode.DISABLED
    }

    fun saveHapticMode(context: Context, mode: AppHapticMode) {
        PlayerPreferences(context).setAppHapticMode(mode)
        // Acknowledge the tap while the old mode still allows feedback.
        if (mode == AppHapticMode.DISABLED) { performLightHaptic(context); applyMode(mode) } else { applyMode(mode); performUIHaptic(context) }
    }

    fun applyButtonsHaptics(enabled: Boolean) { isButtonsHapticsEnabled.value = enabled }
    fun applySlidersHaptics(enabled: Boolean) { isSlidersHapticsEnabled.value = enabled }
    fun saveButtonsHaptics(context: Context, enabled: Boolean) { PlayerPreferences(context).setHapticsButtons(enabled); applyButtonsHaptics(enabled) }
    fun saveSlidersHaptics(context: Context, enabled: Boolean) { PlayerPreferences(context).setHapticsSliders(enabled); applySlidersHaptics(enabled) }

    fun gate(context: Context, delegate: HapticFeedback): HapticFeedback = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { if (buttons()) delegate.performHapticFeedback(hapticFeedbackType) }
    }

    private fun buttons() = isAppHapticsEnabled.value && isButtonsHapticsEnabled.value
    private fun sliders() = isAppHapticsEnabled.value && isSlidersHapticsEnabled.value
    private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)

    private fun impact(style: UIImpactFeedbackStyle, strength: Float) {
        if (buttons()) onMain { UIImpactFeedbackGenerator(style).impactOccurredWithIntensity(boost(strength).toDouble()) }
    }
    private fun light(strength: Float) = impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight, strength)
    private fun medium(strength: Float) = impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium, strength)
    private fun rigid(strength: Float) = impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleRigid, strength)
    private fun notify(type: UINotificationFeedbackType) { if (buttons()) onMain { UINotificationFeedbackGenerator().notificationOccurred(type) } }

    fun performUIHaptic(context: Context) = light(0.7f)
    fun performUIHaptic(view: View) = light(0.7f)
    fun performLightHaptic(context: Context) = light(0.45f)
    fun performLightHaptic(view: View) = light(0.45f)
    fun performMicroHaptic(context: Context) = light(0.3f)
    fun performMicroHaptic(view: View) = light(0.3f)
    fun performMediumHaptic(context: Context) = medium(0.7f)
    fun performMediumHaptic(view: View) = medium(0.7f)
    fun performHeavyHaptic(context: Context) = medium(1f)
    fun performHeavyHaptic(view: View) = medium(1f)
    fun performVirtualKeyHaptic(context: Context) = medium(1f)
    fun performVirtualKeyHaptic(view: View) = medium(1f)
    fun performStrongTickHaptic(context: Context) = rigid(1f)
    fun performStrongTickHaptic(view: View) = rigid(1f)
    fun performGestureThresholdHaptic(context: Context) = rigid(0.6f)
    fun performGestureThresholdHaptic(view: View) = rigid(0.6f)
    fun performSliderHaptic(context: Context) { if (sliders()) onMain { UISelectionFeedbackGenerator().selectionChanged() } }
    fun performSliderHaptic(view: View) { if (sliders()) onMain { UISelectionFeedbackGenerator().selectionChanged() } }
    fun performConfirmHaptic(context: Context) = notify(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
    fun performConfirmHaptic(view: View) = notify(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
    fun performRejectHaptic(context: Context) = notify(UINotificationFeedbackType.UINotificationFeedbackTypeError)
    fun performRejectHaptic(view: View) = notify(UINotificationFeedbackType.UINotificationFeedbackTypeError)
    fun performDoubleHaptic(view: View) { rigid(0.7f); dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 70_000_000), dispatch_get_main_queue()) { rigid(1f) } }
    fun performDoubleHaptic(context: Context) = performDoubleHaptic(View())
    fun performCustomHaptic(context: Context, strength: Float) = light(strength.coerceIn(0.01f, 1f))
}

/** Extension function on View to route haptics through HapticUtil */
fun View.performAppHaptic(constant: Int = HapticFeedbackConstants.KEYBOARD_TAP) = when (constant) {
    HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.SEGMENT_TICK, HapticFeedbackConstants.SEGMENT_FREQUENT_TICK -> HapticUtil.performSliderHaptic(this)
    HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.VIRTUAL_KEY -> HapticUtil.performHeavyHaptic(this)
    HapticFeedbackConstants.CONTEXT_CLICK -> HapticUtil.performMediumHaptic(this)
    HapticFeedbackConstants.CONFIRM -> HapticUtil.performConfirmHaptic(this)
    HapticFeedbackConstants.REJECT -> HapticUtil.performRejectHaptic(this)
    else -> HapticUtil.performUIHaptic(this)
}
