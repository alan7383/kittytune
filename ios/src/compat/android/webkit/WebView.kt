@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package android.webkit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.util.AttributeSet
import android.view.ViewGroup
import kotlinx.cinterop.ObjCSignatureOverride
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.setValue
import platform.WebKit.*
import platform.darwin.NSObject

/** Marks what a page may call; see [JsBridge]. */
@Target(AnnotationTarget.FUNCTION) annotation class JavascriptInterface

/** Android finds these methods by reflection. The source copy registers each one here instead. */
abstract class JsBridge {
    internal val methods = LinkedHashMap<String, (String) -> Unit>()
    protected fun listen(name: String, act: (String) -> Unit) { methods[name] = act }
}

class WebSettings internal constructor(private val web: WKWebView) {
    var javaScriptEnabled = true
    var domStorageEnabled = true
    var databaseEnabled = true
    var useWideViewPort = true
    var loadWithOverviewMode = true
    var javaScriptCanOpenWindowsAutomatically: Boolean
        get() = web.configuration.preferences.javaScriptCanOpenWindowsAutomatically
        set(value) { web.configuration.preferences.javaScriptCanOpenWindowsAutomatically = value }
    var allowFileAccess = false
    var allowContentAccess = false
    var builtInZoomControls = true
    var displayZoomControls = false
    var mediaPlaybackRequiresUserGesture = true
    var cacheMode = LOAD_DEFAULT
    var mixedContentMode = 0
    var userAgentString: String?
        get() = web.customUserAgent
        set(value) { web.customUserAgent = value }
    fun setSupportMultipleWindows(value: Boolean) = Unit
    fun setSupportZoom(value: Boolean) = Unit
    companion object { const val LOAD_DEFAULT = -1; const val LOAD_NO_CACHE = 2; const val MIXED_CONTENT_ALWAYS_ALLOW = 0; const val MIXED_CONTENT_COMPATIBILITY_MODE = 2 }
}

interface WebResourceRequest { val url: Uri?; val method: String; val isForMainFrame: Boolean; val requestHeaders: Map<String, String> }
private class Asked(override val url: Uri?, override val method: String, override val isForMainFrame: Boolean, override val requestHeaders: Map<String, String>) : WebResourceRequest
class WebResourceResponse(val mimeType: String?, val encoding: String?, val data: java.io.InputStream?)
class WebResourceError(val errorCode: Int, val description: CharSequence)

open class WebViewClient {
    open fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest?): Boolean = shouldOverrideUrlLoading(view, request?.url?.toString())
    open fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean = false
    open fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = Unit
    open fun onPageFinished(view: WebView, url: String?) = Unit
    open fun onLoadResource(view: WebView, url: String?) = Unit
    /** Told afterwards here: WebKit shows a request but does not let it be replaced. */
    open fun shouldInterceptRequest(view: WebView, request: WebResourceRequest?): WebResourceResponse? = null
    open fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) = Unit
    open fun onReceivedError(view: WebView, request: WebResourceRequest?, error: WebResourceError?) = onReceivedError(view, error?.errorCode ?: 0, error?.description?.toString(), request?.url?.toString())
}

class JsResult internal constructor(private val done: () -> Unit) { private var told = false
    fun confirm() { if (!told) { told = true; done() } }
    fun cancel() = confirm() }

open class WebChromeClient {
    open fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean = false
    open fun onCloseWindow(window: WebView) = Unit
    open fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult?): Boolean = false
    open fun onProgressChanged(view: WebView, newProgress: Int) = Unit
}

class WebStorage private constructor() {
    fun deleteAllData() = CookieManager.getInstance().removeAllCookies(null)
    companion object { private val one = WebStorage(); fun getInstance() = one }
}

/** Shows the page's requests to the client, which is all the login screens need of them. */
private const val WATCH = """(function(){ if (window.__kittyWatch) return; window.__kittyWatch = true;
var tell = function(u, h) { try { webkit.messageHandlers.kitty.postMessage(['', '', JSON.stringify({url: String(new URL(u, location.href)), headers: h})]); } catch (e) {} };
var f = window.fetch; if (f) window.fetch = function(a, b) { var h = {}; try { new Headers((b && b.headers) || (a && a.headers) || {}).forEach(function(v, k) { h[k] = v; }); } catch (e) {} tell((a && a.url) || a, h); return f.apply(this, arguments); };
var o = XMLHttpRequest.prototype.open, s = XMLHttpRequest.prototype.send, r = XMLHttpRequest.prototype.setRequestHeader;
XMLHttpRequest.prototype.open = function(m, u) { this.__u = u; this.__h = {}; return o.apply(this, arguments); };
XMLHttpRequest.prototype.setRequestHeader = function(k, v) { if (this.__h) this.__h[String(k).toLowerCase()] = String(v); return r.apply(this, arguments); };
XMLHttpRequest.prototype.send = function() { tell(this.__u, this.__h || {}); return s.apply(this, arguments); }; })();"""

/** WebKit's page behind Android's names. Main thread only, like the original. */
open class WebView(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) : ViewGroup(context) {
    class WebViewTransport { var webView: WebView? = null }

    private val bridges = HashMap<String, JsBridge>()
    private val scripts = WKUserContentController()
    private val web: WKWebView
    private val events = Events()
    var webViewClient = WebViewClient()
    var webChromeClient: WebChromeClient? = null
    val settings: WebSettings
    override val native get() = web

    init {
        // A window opened by a page must be made from the configuration WebKit hands over.
        val setup = opening ?: WKWebViewConfiguration().also { it.allowsInlineMediaPlayback = true }
        opening = null
        setup.userContentController = scripts
        scripts.addScriptMessageHandler(events, "kitty")
        scripts.addUserScript(WKUserScript(WATCH, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, false))
        web = WKWebView(frame = kotlinx.cinterop.cValue<platform.CoreGraphics.CGRect>(), configuration = setup)
        web.navigationDelegate = events; web.UIDelegate = events
        web.allowsBackForwardNavigationGestures = true
        settings = WebSettings(web)
    }

    val url: String? get() = web.URL?.absoluteString
    val title: String? get() = web.title
    fun canGoBack() = web.canGoBack
    fun goBack() { web.goBack() }
    fun reload() { web.reload() }
    fun stopLoading() { web.stopLoading() }
    fun loadUrl(url: String, headers: Map<String, String> = emptyMap()) {
        if (url.startsWith("javascript:")) { evaluateJavascript(url.removePrefix("javascript:"), null); return }
        val request = NSMutableURLRequest(uRL = NSURL.URLWithString(url) ?: return)
        headers.forEach { (name, value) -> request.setValue(value, forHTTPHeaderField = name) }
        web.loadRequest(request)
    }
    fun loadDataWithBaseURL(baseUrl: String?, data: String, mimeType: String?, encoding: String?, historyUrl: String?) { web.loadHTMLString(data, baseUrl?.let { NSURL.URLWithString(it) }) }
    /** The answer comes as JSON, as on Android. */
    fun evaluateJavascript(script: String, done: ((String) -> Unit)?) {
        web.evaluateJavaScript(script) { value, _ -> done?.invoke(when (value) { null, is platform.Foundation.NSNull -> "null"; is String -> org.json.JSONObject.quote(value); else -> value.toString() }) }
    }
    fun addJavascriptInterface(bridge: JsBridge, name: String) {
        bridges[name] = bridge
        val methods = bridge.methods.keys.joinToString(",") { "$it: function(a) { webkit.messageHandlers.kitty.postMessage(['$name', '$it', a == null ? '' : String(a)]); }" }
        scripts.addUserScript(WKUserScript("window.$name = { $methods };", WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, false))
    }
    internal fun addDocumentStartScript(script: String) = scripts.addUserScript(WKUserScript(script, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, false))
    /** WebKit keeps the message handler, and it keeps this view: without this neither would ever go. */
    fun destroy() { web.stopLoading(); scripts.removeScriptMessageHandlerForName("kitty"); scripts.removeAllUserScripts(); web.navigationDelegate = null; web.UIDelegate = null }

    private inner class Events : NSObject(), WKNavigationDelegateProtocol, WKUIDelegateProtocol, WKScriptMessageHandlerProtocol {
        private val page get() = this@WebView
        override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
            val (name, method, value) = (didReceiveScriptMessage.body as? List<*>)?.map { it.toString() }?.takeIf { it.size == 3 } ?: return
            if (name.isNotEmpty()) { bridges[name]?.methods?.get(method)?.invoke(value); return }
            val seen = runCatching { org.json.JSONObject(value) }.getOrNull() ?: return
            val headers = seen.optJSONObject("headers"); val url = seen.optString("url")
            webViewClient.onLoadResource(page, url)
            webViewClient.shouldInterceptRequest(page, Asked(Uri.parse(url), "GET", false, headers?.keys()?.asSequence()?.associateWith { headers.optString(it) }.orEmpty()))
        }
        override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
            val request = decidePolicyForNavigationAction.request; val main = decidePolicyForNavigationAction.targetFrame?.mainFrame ?: true
            val url = request.URL?.absoluteString
            val taken = main && url != null && webViewClient.shouldOverrideUrlLoading(page, Asked(Uri.parse(url), "GET", true, emptyMap()))
            decisionHandler(if (taken) WKNavigationActionPolicy.WKNavigationActionPolicyCancel else WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
        }
        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) = webViewClient.onPageStarted(page, webView.URL?.absoluteString, null)
        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
            webChromeClient?.onProgressChanged(page, 100)
            CookieManager.getInstance().syncFromWeb { webViewClient.onPageFinished(page, webView.URL?.absoluteString) }
        }
        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = failed(withError)
        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = failed(withError)
        private fun failed(e: NSError) { if (e.code != -999L) webViewClient.onReceivedError(page, Asked(Uri.parse((e.userInfo["NSErrorFailingURLStringKey"] as? String) ?: web.URL?.absoluteString.orEmpty()), "GET", true, emptyMap()), WebResourceError(e.code.toInt(), e.localizedDescription)) }

        override fun webView(webView: WKWebView, createWebViewWithConfiguration: WKWebViewConfiguration, forNavigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures): WKWebView? {
            val transport = WebViewTransport()
            opening = createWebViewWithConfiguration
            val taken = webChromeClient?.onCreateWindow(page, false, true, Message().also { it.obj = transport }) == true
            opening = null
            if (taken) return transport.webView?.web
            // Without a window of its own the page opens here.
            web.loadRequest(forNavigationAction.request)
            return null
        }
        override fun webViewDidClose(webView: WKWebView) { webChromeClient?.onCloseWindow(page) }
        override fun webView(webView: WKWebView, runJavaScriptAlertPanelWithMessage: String, initiatedByFrame: WKFrameInfo, completionHandler: () -> Unit) {
            val result = JsResult(completionHandler)
            if (webChromeClient?.onJsAlert(page, webView.URL?.absoluteString, runJavaScriptAlertPanelWithMessage, result) != true) result.confirm()
        }
    }
    private companion object { var opening: WKWebViewConfiguration? = null }
}
