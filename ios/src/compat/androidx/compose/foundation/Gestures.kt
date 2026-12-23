package androidx.compose.foundation

import androidx.compose.ui.Modifier

/** The back swipe of iOS starts at the very edge and is not the app's to refuse. */
fun Modifier.systemGestureExclusion(): Modifier = this
