package android.view.inputmethod

import android.view.View

/** WebKit raises the keyboard itself when a field is touched. */
class InputMethodManager internal constructor() {
    fun showSoftInput(view: View, flags: Int) = true
    fun hideSoftInputFromWindow(token: Any?, flags: Int) = platform.UIKit.UIApplication.sharedApplication.sendAction(platform.objc.sel_registerName("resignFirstResponder"), null, null, null)
    companion object { const val SHOW_IMPLICIT = 1; const val SHOW_FORCED = 2 }
}
