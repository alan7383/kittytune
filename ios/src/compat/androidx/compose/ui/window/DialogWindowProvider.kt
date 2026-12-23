package androidx.compose.ui.window

/** Dialogs are drawn in the app's own window here, so no view ever offers another one. */
interface DialogWindowProvider { val window: android.view.Window }
