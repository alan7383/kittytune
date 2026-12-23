package android.webkit

import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSURL
import platform.Foundation.distantPast
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Android reads web cookies at once, WebKit only later. This one answers from the shared storage, which
 * [syncFromWeb] fills from the web view after each page.
 */
class CookieManager private constructor() {
    private val storage = NSHTTPCookieStorage.sharedHTTPCookieStorage
    fun setAcceptCookie(accept: Boolean) = Unit
    fun setAcceptThirdPartyCookies(view: Any?, accept: Boolean) = Unit
    /** Logins are watched for by flushing and reading: the next read has what the web view knew here. */
    fun flush() = syncFromWeb {}

    fun getCookie(url: String): String? = NSURL.URLWithString(url)?.let { storage.cookiesForURL(it) }.orEmpty()
        .filterIsInstance<NSHTTPCookie>().joinToString("; ") { "${it.name}=${it.value}" }.ifEmpty { null }

    fun setCookie(url: String, value: String) {
        val address = NSURL.URLWithString(url) ?: return
        val made = NSHTTPCookie.cookiesWithResponseHeaderFields(mapOf<Any?, Any?>("Set-Cookie" to value), address).filterIsInstance<NSHTTPCookie>()
        made.forEach(storage::setCookie)
        onMain { made.forEach { WKWebsiteDataStore.defaultDataStore().httpCookieStore.setCookie(it, null) } }
    }

    fun removeAllCookies(done: ((Boolean) -> Unit)?) {
        storage.cookies.orEmpty().filterIsInstance<NSHTTPCookie>().forEach(storage::deleteCookie)
        onMain {
            val web = WKWebsiteDataStore.defaultDataStore()
            web.removeDataOfTypes(WKWebsiteDataStore.allWebsiteDataTypes(), platform.Foundation.NSDate.distantPast) { done?.invoke(true) }
        }
    }
    fun removeSessionCookies(done: ((Boolean) -> Unit)?) = removeAllCookies(done)

    fun syncFromWeb(done: () -> Unit) = onMain {
        WKWebsiteDataStore.defaultDataStore().httpCookieStore.getAllCookies { all ->
            all.orEmpty().filterIsInstance<NSHTTPCookie>().forEach(storage::setCookie)
            done()
        }
    }

    private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)

    companion object {
        private val instance = CookieManager()
        fun getInstance() = instance
    }
}
