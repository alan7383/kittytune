package androidx.browser.customtabs

import android.content.Context
import android.net.Uri
import platform.Foundation.NSURL
import platform.SafariServices.SFSafariViewController
import platform.UIKit.UIApplication

class CustomTabsIntent private constructor() {
    companion object { const val SHARE_STATE_OFF = 2; const val SHARE_STATE_ON = 1; const val SHARE_STATE_DEFAULT = 0 }
    class Builder { fun setShowTitle(value: Boolean) = this; fun setUrlBarHidingEnabled(value: Boolean) = this; fun setShareState(value: Int) = this; fun build() = CustomTabsIntent() }
    val intent = android.content.Intent()
    fun launchUrl(context: Context, url: Uri) {
        val address = NSURL.URLWithString(url.toString()) ?: return
        if (address.scheme !in listOf("http", "https")) { UIApplication.sharedApplication.openURL(address, emptyMap<Any?, Any>(), null); return }
        var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
        while (true) top = top.presentedViewController ?: break
        top.presentViewController(SFSafariViewController(address), true, null)
    }
}
