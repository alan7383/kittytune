package okhttp3

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.Volatile
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import platform.Foundation.*
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.NSObject
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.posix.memcpy

fun interface Interceptor {
    fun intercept(chain: Chain): Response

    interface Chain {
        fun request(): Request
        fun proceed(request: Request): Response
        fun call(): Call
    }
}

interface Call {
    fun request(): Request
    fun execute(): Response
    fun enqueue(responseCallback: Callback)
    fun cancel()
    fun isCanceled(): Boolean
    fun interface Factory { fun newCall(request: Request): Call }
}

interface Callback {
    fun onFailure(call: Call, e: IOException)
    fun onResponse(call: Call, response: Response)
}

data class Cookie(val name: String, val value: String, val domain: String = "", val path: String = "/", val expiresAt: Long = Long.MAX_VALUE, val secure: Boolean = false, val httpOnly: Boolean = false, val hostOnly: Boolean = true) {
    fun matches(url: HttpUrl) = (url.host == domain || !hostOnly && url.host.endsWith(".$domain")) &&
        url.encodedPath.startsWith(path) && (!secure || url.isHttps)
    override fun toString() = "$name=$value"

    class Builder {
        private var cookie = Cookie("", "")
        fun name(name: String) = apply { cookie = cookie.copy(name = name) }
        fun value(value: String) = apply { cookie = cookie.copy(value = value) }
        fun domain(domain: String) = apply { cookie = cookie.copy(domain = domain, hostOnly = false) }
        fun hostOnlyDomain(domain: String) = apply { cookie = cookie.copy(domain = domain, hostOnly = true) }
        fun path(path: String) = apply { cookie = cookie.copy(path = path) }
        fun expiresAt(at: Long) = apply { cookie = cookie.copy(expiresAt = at) }
        fun secure() = apply { cookie = cookie.copy(secure = true) }
        fun httpOnly() = apply { cookie = cookie.copy(httpOnly = true) }
        fun build() = cookie
    }

    companion object {
        fun parseAll(url: HttpUrl, headers: Headers): List<Cookie> = headers.values("Set-Cookie").mapNotNull { parse(url, it) }

        fun parse(url: HttpUrl, line: String): Cookie? {
            val found = NSHTTPCookie.cookiesWithResponseHeaderFields(mapOf<Any?, Any?>("Set-Cookie" to line), NSURL(string = url.toString())).firstOrNull() as? NSHTTPCookie ?: return null
            val domain = found.domain.removePrefix(".")
            return Cookie(
                found.name, found.value, domain, found.path, found.expiresDate?.let { (it.timeIntervalSince1970 * 1000).toLong() } ?: Long.MAX_VALUE,
                found.isSecure(), found.isHTTPOnly(), hostOnly = !found.domain.startsWith("."),
            )
        }
    }
}

class ConnectionPool(maxIdleConnections: Int = 5, keepAliveDuration: Long = 5, timeUnit: TimeUnit = TimeUnit.MINUTES)

interface CookieJar {
    fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>)
    fun loadForRequest(url: HttpUrl): List<Cookie>

    companion object {
        val NO_COOKIES = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            override fun loadForRequest(url: HttpUrl) = emptyList<Cookie>()
        }
    }
}

/** OkHttp's client over NSURLSession. Cookies, caching and redirects follow OkHttp's rules, not Apple's defaults. */
class OkHttpClient internal constructor(private val b: Builder) : Call.Factory {
    constructor() : this(Builder())

    val interceptors: List<Interceptor> = b.interceptors.toList()
    val networkInterceptors: List<Interceptor> = b.networkInterceptors.toList()
    val cookieJar: CookieJar = b.cookies
    val followRedirects = b.follow
    val connectTimeoutMillis = b.connect.toInt()
    val readTimeoutMillis = b.read.toInt()
    internal val callTimeout = b.call
    private val delegate = SessionDelegate()
    private val sessions = java.util.concurrent.ConcurrentHashMap<String, NSURLSession>()

    /** OkHttp asks for the proxy at each connection; an iOS session keeps its own, hence one session per proxy. */
    internal fun proxyFor(url: HttpUrl?): java.net.Proxy? =
        b.proxy ?: (b.selector ?: java.net.ProxySelector.getDefault())?.select(url?.let { runCatching { java.net.URI(it.toString()) }.getOrNull() })?.firstOrNull()?.takeIf { it.type() != java.net.Proxy.Type.DIRECT }

    internal fun session(url: HttpUrl): NSURLSession = proxyFor(url).let { proxy -> sessions.computeIfAbsent(proxy?.settings().toString()) { open(proxy) } }

    private fun open(proxy: java.net.Proxy?): NSURLSession {
        val config = NSURLSessionConfiguration.ephemeralSessionConfiguration.apply {
            HTTPShouldSetCookies = false
            HTTPCookieAcceptPolicy = NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever
            URLCache = null
            requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
            HTTPMaximumConnectionsPerHost = 6
            // Apple has one idle limit where OkHttp has three; the longest keeps slow answers alive.
            timeoutIntervalForRequest = listOf(b.connect, b.read, b.write).let { if (0L in it) 86_400_000L else it.max() } / 1000.0
            proxy?.let { connectionProxyDictionary = it.settings() }
        }
        return NSURLSession.sessionWithConfiguration(config, delegate, null)
    }

    override fun newCall(request: Request): Call = RealCall(this, request)
    fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket = AppleWebSocket(session(request.url), request, listener).also { delegate.sockets.add(it) }.also { it.start() }
    fun newBuilder() = b.copy()

    class Builder {
        internal var interceptors = mutableListOf<Interceptor>()
        internal var networkInterceptors = mutableListOf<Interceptor>()
        internal var cookies: CookieJar = CookieJar.NO_COOKIES
        internal var follow = true
        internal var connect = 10_000L
        internal var read = 10_000L
        internal var write = 10_000L
        internal var call = 0L
        internal var proxy: java.net.Proxy? = null
        internal var selector: java.net.ProxySelector? = null

        internal fun copy() = Builder().also {
            it.interceptors += interceptors; it.networkInterceptors += networkInterceptors; it.cookies = cookies; it.follow = follow
            it.connect = connect; it.read = read; it.write = write; it.call = call; it.proxy = proxy; it.selector = selector
        }
        fun addInterceptor(interceptor: Interceptor) = apply { interceptors += interceptor }
        fun addNetworkInterceptor(interceptor: Interceptor) = apply { networkInterceptors += interceptor }
        fun interceptors(): MutableList<Interceptor> = interceptors
        fun cookieJar(jar: CookieJar) = apply { cookies = jar }
        fun followRedirects(follow: Boolean) = apply { this.follow = follow }
        fun followSslRedirects(follow: Boolean) = this
        fun retryOnConnectionFailure(retry: Boolean) = this
        fun connectTimeout(time: Long, unit: TimeUnit) = apply { connect = unit.toMillis(time) }
        fun readTimeout(time: Long, unit: TimeUnit) = apply { read = unit.toMillis(time) }
        fun writeTimeout(time: Long, unit: TimeUnit) = apply { write = unit.toMillis(time) }
        fun callTimeout(time: java.time.Duration) = apply { call = time.toMillis() }
        fun callTimeout(time: Long, unit: TimeUnit) = apply { call = unit.toMillis(time) }
        /** Each client has a session of its own, and so its own connections. */
        fun connectionPool(pool: ConnectionPool) = this
        fun pingInterval(time: Long, unit: TimeUnit) = this
        fun proxy(proxy: java.net.Proxy?) = apply { this.proxy = proxy }
        fun proxySelector(selector: java.net.ProxySelector) = apply { this.selector = selector }
        fun proxyAuthenticator(authenticator: Authenticator) = this
        fun socketFactory(factory: javax.net.SocketFactory) = this
        fun build() = OkHttpClient(copy())
    }
}

private class RealCall(private val client: OkHttpClient, private val original: Request) : Call {
    @Volatile private var canceled = false
    @Volatile private var task: NSURLSessionTask? = null

    override fun request() = original
    override fun isCanceled() = canceled
    override fun cancel() { canceled = true; task?.cancel() }

    override fun enqueue(responseCallback: Callback) {
        NSOperationQueue().addOperationWithBlock {
            val result = runCatching { execute() }
            result.onSuccess { responseCallback.onResponse(this, it) }
                .onFailure { responseCallback.onFailure(this, it as? IOException ?: IOException(it.message, it)) }
        }
    }

    override fun execute(): Response = Link(client.interceptors, 0).proceed(original)

    private inner class Link(private val chain: List<Interceptor>, private val index: Int, private var current: Request = original) : Interceptor.Chain {
        override fun request() = current
        override fun call() = this@RealCall
        override fun proceed(request: Request): Response =
            if (index < chain.size) chain[index].intercept(Link(chain, index + 1, request)) else follow(request)
    }

    /** Redirects are followed here rather than by iOS, so that cookies and prior answers are kept. */
    private fun follow(first: Request): Response {
        var request = first
        var prior: Response? = null
        repeat(21) {
            val response = NetworkLink(0, request).proceed(request).newBuilder().priorResponse(prior).build()
            val target = response.header("Location")?.takeIf { client.followRedirects && response.isRedirect }?.let { request.url.resolve(it) } ?: return response
            val next = request.newBuilder().url(target)
            if (response.code !in intArrayOf(307, 308) && request.method != "GET" && request.method != "HEAD") {
                next.method("GET", null).removeHeader("Content-Type").removeHeader("Content-Length")
            }
            if (target.host != request.url.host || target.port != request.url.port || target.scheme != request.url.scheme) next.removeHeader("Authorization")
            prior = response
            request = next.build()
        }
        throw IOException("Too many redirects")
    }

    private inner class NetworkLink(private val index: Int, private val current: Request) : Interceptor.Chain {
        override fun request() = current
        override fun call() = this@RealCall
        override fun proceed(request: Request): Response =
            client.networkInterceptors.getOrNull(index)?.intercept(NetworkLink(index + 1, request)) ?: send(request)
    }

    private fun send(request: Request): Response {
        if (canceled) throw IOException("Canceled")
        val native = request.toNative()
        client.cookieJar.loadForRequest(request.url).takeIf { it.isNotEmpty() && request.header("Cookie") == null }
            ?.let { cookies -> native.setValue(cookies.joinToString("; "), forHTTPHeaderField = "Cookie") }
        val finished = dispatch_semaphore_create(0)
        var data: NSData? = null; var answer: NSHTTPURLResponse? = null; var failure: NSError? = null
        val running = client.session(request.url).dataTaskWithRequest(native) { d, r, e ->
            data = d; answer = r as? NSHTTPURLResponse; failure = e
            dispatch_semaphore_signal(finished)
        }
        task = running
        running.resume()
        if (canceled) running.cancel()
        val limit = if (client.callTimeout == 0L) DISPATCH_TIME_FOREVER else platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, client.callTimeout * 1_000_000)
        if (dispatch_semaphore_wait(finished, limit) != 0L) { running.cancel(); throw java.net.SocketTimeoutException("timeout") }
        val http = answer ?: throw failure.toIOException(canceled)
        val headers = http.headers()
        client.cookieJar.takeIf { it !== CookieJar.NO_COOKIES }?.let { jar ->
            Cookie.parseAll(request.url, headers).takeIf { it.isNotEmpty() }?.let { jar.saveFromResponse(request.url, it) }
        }
        return Response(request, http.statusCode.toInt(), "", headers, ResponseBody(headers["Content-Type"], data?.toByteArray() ?: ByteArray(0)), null)
    }
}

private fun NSError?.toIOException(canceled: Boolean): IOException {
    val text = this?.localizedDescription ?: "No answer"
    return when {
        canceled -> IOException("Canceled")
        this?.code == NSURLErrorTimedOut -> java.net.SocketTimeoutException(text)
        this?.code == NSURLErrorCannotFindHost || this?.code == NSURLErrorDNSLookupFailed || this?.code == NSURLErrorNotConnectedToInternet -> java.net.UnknownHostException(text)
        this?.code == NSURLErrorCannotConnectToHost -> java.net.ConnectException(text)
        else -> IOException(text)
    }
}

internal fun Request.toNative() = NSMutableURLRequest(NSURL(string = url.toString())).also { native ->
    native.setHTTPMethod(method)
    headers.names().forEach { native.setValue(headers.values(it).joinToString(if (it.equals("Cookie", true)) "; " else ", "), forHTTPHeaderField = it) }
    body?.let { body ->
        if (header("Content-Type") == null) body.contentType()?.let { native.setValue(it.toString(), forHTTPHeaderField = "Content-Type") }
        if (body.streamed) { native.setValue(body.contentLength().toString(), forHTTPHeaderField = "Content-Length"); native.setHTTPBodyStream(body.stream()) }
        else native.setHTTPBody(body.bytes().toNSData())
    }
}

/** Apple joins repeated headers with a comma, which only Set-Cookie cannot survive: dates hold commas too. */
private fun NSHTTPURLResponse.headers(): Headers = Headers(allHeaderFields.entries.flatMap { (k, v) ->
    if (k.toString().equals("Set-Cookie", true)) v.toString().split(Regex(",(?=\\s*[^;,=\\s]+=)")).map { "Set-Cookie" to it.trim() }
    else listOf(k.toString() to v.toString())
})

fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { out ->
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
}

private class SessionDelegate : NSObject(), NSURLSessionDataDelegateProtocol, NSURLSessionWebSocketDelegateProtocol {
    val sockets = java.util.concurrent.ConcurrentHashMap.newKeySet<AppleWebSocket>()

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) =
        completionHandler(null)

    override fun URLSession(session: NSURLSession, webSocketTask: NSURLSessionWebSocketTask, didOpenWithProtocol: String?) {
        sockets.firstOrNull { it.task == webSocketTask }?.opened()
    }

    override fun URLSession(session: NSURLSession, webSocketTask: NSURLSessionWebSocketTask, didCloseWithCode: NSURLSessionWebSocketCloseCode, reason: NSData?) {
        sockets.firstOrNull { it.task == webSocketTask }?.let { sockets.remove(it); it.closed(didCloseWithCode.toInt(), reason?.toByteArray()?.decodeToString().orEmpty()) }
    }
}
