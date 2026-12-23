package androidx.webkit

import android.webkit.WebSettings
import android.webkit.WebView

object WebViewCompat { fun addDocumentStartJavaScript(view: WebView, script: String, origins: Set<String>) = view.addDocumentStartScript(script) }
object WebSettingsCompat {
    const val WEB_AUTHENTICATION_SUPPORT_FOR_APP = 1
    fun setRequestedWithHeaderOriginAllowList(settings: WebSettings, origins: Set<String>) = Unit
    fun setWebAuthenticationSupport(settings: WebSettings, support: Int) = Unit
}
