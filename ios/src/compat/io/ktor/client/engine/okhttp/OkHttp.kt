package io.ktor.client.engine.okhttp

import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.Darwin

/** Ktor's Apple engine under the Android name, with an OkHttp client's proxy when one is given. */
class OkHttpConfig : HttpClientEngineConfig() {
    var preconfigured: okhttp3.OkHttpClient? = null
    private var builder: okhttp3.OkHttpClient.Builder? = null
    fun config(block: okhttp3.OkHttpClient.Builder.() -> Unit) { builder = (builder ?: okhttp3.OkHttpClient.Builder()).apply(block) }
    internal val client get() = preconfigured ?: builder?.build()
}

object OkHttp : HttpClientEngineFactory<OkHttpConfig> {
    override fun create(block: OkHttpConfig.() -> Unit) = OkHttpConfig().apply(block).let { config ->
        Darwin.create {
            configureSession {
                setHTTPShouldSetCookies(false)
                config.client?.proxyFor(null)?.let { setConnectionProxyDictionary(it.settings()) }
            }
        }
    }
}
