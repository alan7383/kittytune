package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch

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

class BackEventCompat(val touchX: Float, val touchY: Float, val progress: Float, val swipeEdge: Int) { companion object { const val EDGE_LEFT = 0; const val EDGE_RIGHT = 1 } }

/** The gesture is over by the time it is known here: the screen closes with its own animation. */
@Composable
fun PredictiveBackHandler(enabled: Boolean = true, onBack: suspend (kotlinx.coroutines.flow.Flow<BackEventCompat>) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latest = rememberUpdatedState(onBack)
    BackHandler(enabled) { scope.launch { latest.value(kotlinx.coroutines.flow.emptyFlow()) } }
}
