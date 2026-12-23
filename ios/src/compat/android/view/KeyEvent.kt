package android.view

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint

/** A keyboard plugged into an iPad, under Android's key codes. */
class KeyEvent internal constructor(val action: Int, val keyCode: Int, val unicodeChar: Int, val repeatCount: Int = 0) {
    companion object {
        const val ACTION_DOWN = 0; const val ACTION_UP = 1
        const val KEYCODE_DPAD_UP = 19; const val KEYCODE_DPAD_DOWN = 20; const val KEYCODE_DPAD_LEFT = 21; const val KEYCODE_DPAD_RIGHT = 22
        const val KEYCODE_J = 38; const val KEYCODE_K = 39; const val KEYCODE_L = 40; const val KEYCODE_M = 41; const val KEYCODE_N = 42; const val KEYCODE_P = 44; const val KEYCODE_R = 46; const val KEYCODE_S = 47
        const val KEYCODE_SPACE = 62; const val KEYCODE_MEDIA_PLAY_PAUSE = 85; const val KEYCODE_MEDIA_NEXT = 87; const val KEYCODE_MEDIA_PREVIOUS = 88
    }
}
internal fun androidKeyEventOf(event: androidx.compose.ui.input.key.KeyEvent): KeyEvent = with(event) { convert() }
private fun androidx.compose.ui.input.key.KeyEvent.convert(): KeyEvent = KeyEvent(if (type == KeyEventType.KeyUp) KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN, when (key) {
    Key.DirectionUp -> 19; Key.DirectionDown -> 20; Key.DirectionLeft -> 21; Key.DirectionRight -> 22
    Key.J -> 38; Key.K -> 39; Key.L -> 40; Key.M -> 41; Key.N -> 42; Key.P -> 44; Key.R -> 46; Key.S -> 47; Key.Spacebar -> 62
    else -> 0
}, utf16CodePoint)
