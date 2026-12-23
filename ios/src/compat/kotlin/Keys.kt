package kotlin

val androidx.compose.ui.input.key.KeyEvent.androidKeyEvent: android.view.KeyEvent get() = android.view.androidKeyEventOf(this)
