package androidx.browser.customtabs

import android.content.Context
import android.net.Uri
import platform.Foundation.NSURL
import platform.SafariServices.SFSafariViewController
import platform.UIKit.UIApplication
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.UIKit.UIWindow
import platform.darwin.NSObject

class CustomTabsIntent private constructor() {
    companion object { const val SHARE_STATE_OFF = 2; const val SHARE_STATE_ON = 1; const val SHARE_STATE_DEFAULT = 0 }
    class Builder { fun setShowTitle(value: Boolean) = this; fun setUrlBarHidingEnabled(value: Boolean) = this; fun setShareState(value: Int) = this; fun build() = CustomTabsIntent() }
    val intent = android.content.Intent()
    fun launchUrl(context: Context, url: Uri) {
        val address = NSURL.URLWithString(url.toString()) ?: return
        if (address.scheme !in listOf("http", "https")) { UIApplication.sharedApplication.openURL(address, emptyMap<Any?, Any>(), null); return }
        val back = (url.getQueryParameter("redirect_uri") ?: url.getQueryParameter("returnUrl"))?.let(Uri::parse)?.scheme
        if (back != null && back !in listOf("http", "https")) return signIn(address, back)
        var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
        while (true) top = top.presentedViewController ?: break
        top.presentViewController(SFSafariViewController(address), true, null)
    }

    /**
     * A page that ends by opening one of the app's addresses. The system's sign-in sheet hands that address over by
     * itself and closes: a Safari sheet would stay on top of the app, and another app may answer to the same scheme.
     */
    private fun signIn(address: NSURL, scheme: String) {
        running?.cancel()
        val session = ASWebAuthenticationSession(uRL = address, callbackURLScheme = scheme) { found, error ->
            running = null
            if (found != null) com.alananasss.kittytune.AppLinks.open(found)
            else android.util.Log.w("CustomTabs", "The sign-in page closed: ${error?.localizedDescription}")
        }
        session.presentationContextProvider = anchor
        running = session
        if (!session.start()) { running = null; android.util.Log.w("CustomTabs", "The sign-in page does not open") }
    }
}

/** Kept while it shows: the system does not. */
private var running: ASWebAuthenticationSession? = null
private val anchor = Anchor()
private class Anchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor = UIApplication.sharedApplication.keyWindow ?: UIWindow()
}
