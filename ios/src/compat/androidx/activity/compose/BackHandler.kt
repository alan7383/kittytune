package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** The screens which want the back gesture, innermost last. The app's edge swipe calls [goBack]. */
object BackStack {
    internal val handlers = mutableStateListOf<() -> Unit>()
    val canGoBack: Boolean get() = handlers.isNotEmpty()
    fun goBack(): Boolean = handlers.lastOrNull()?.let { it(); true } ?: false
}

@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val latest = rememberUpdatedState(onBack)
    val handler = remember { { latest.value() } }
    DisposableEffect(enabled) {
        if (enabled) BackStack.handlers += handler
        onDispose { BackStack.handlers -= handler }
    }
}
