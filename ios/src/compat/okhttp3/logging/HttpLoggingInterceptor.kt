package okhttp3.logging

import okhttp3.Interceptor
import okhttp3.Response

class HttpLoggingInterceptor : Interceptor {
    enum class Level { NONE, BASIC, HEADERS, BODY }
    var level = Level.NONE

    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request()).also {
        // No query: it may hold tokens.
        if (level != Level.NONE) android.util.Log.d("OkHttp", "${it.request.method} ${it.request.url.host}${it.request.url.encodedPath} -> ${it.code}")
    }
}
