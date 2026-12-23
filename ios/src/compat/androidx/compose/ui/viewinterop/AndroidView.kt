@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package androidx.compose.ui.viewinterop

import android.content.Context
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import platform.UIKit.UIView

@Composable
fun <T : View> AndroidView(factory: (Context) -> T, modifier: Modifier = Modifier, onReset: ((T) -> Unit)? = null, onRelease: (T) -> Unit = {}, update: (T) -> Unit = {}) {
    val context = LocalContext.current
    val view = remember { factory(context) }
    UIKitView<UIView>(
        factory = { view.native ?: UIView() },
        modifier = modifier,
        update = { update(view) },
        onRelease = { onRelease(view) },
        // A video only shows: taps on it belong to the screen around.
        properties = if (view is TextureView) UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false) else UIKitInteropProperties(),
    )
}
