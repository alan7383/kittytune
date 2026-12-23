package androidx.webkit

import java.util.concurrent.Executor
import platform.Network.nw_endpoint_create_host
import platform.Network.nw_proxy_config_create_http_connect
import platform.Network.nw_proxy_config_create_socksv5
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

object WebViewFeature {
    const val PROXY_OVERRIDE = "PROXY_OVERRIDE"
    const val DOCUMENT_START_SCRIPT = "DOCUMENT_START_SCRIPT"
    const val REQUESTED_WITH_HEADER_ALLOW_LIST = "REQUESTED_WITH_HEADER_ALLOW_LIST"
    const val WEB_AUTHENTICATION = "WEB_AUTHENTICATION"
    fun isFeatureSupported(feature: String) = if (feature != PROXY_OVERRIDE) feature == DOCUMENT_START_SCRIPT else platform.UIKit.UIDevice.currentDevice.systemVersion.substringBefore('.').toInt() >= 17
}

class ProxyConfig private constructor(internal val rule: String) {
    class Builder {
        private var rule = ""
        fun addProxyRule(url: String) = apply { rule = url }
        fun build() = ProxyConfig(rule)
    }
}

/** The sign-in pages go through the user's proxy too, from iOS 17. */
class ProxyController private constructor() {
    fun setProxyOverride(config: ProxyConfig, executor: Executor, done: () -> Unit) {
        val address = java.net.URI(config.rule)
        val endpoint = nw_endpoint_create_host(address.host, address.port.toString())
        val proxy = if (address.scheme == "socks5") nw_proxy_config_create_socksv5(endpoint) else nw_proxy_config_create_http_connect(endpoint, null)
        apply(listOf(proxy), executor, done)
    }
    fun clearProxyOverride(executor: Executor, done: () -> Unit) = apply(emptyList<Any>(), executor, done)
    private fun apply(proxies: List<Any?>, executor: Executor, done: () -> Unit) = dispatch_async(dispatch_get_main_queue()) {
        WKWebsiteDataStore.defaultDataStore().setProxyConfigurations(proxies)
        executor.execute(done)
    }
    companion object { private val instance = ProxyController(); fun getInstance() = instance }
}
