package java.net

import java.io.IOException

open class SocketException(message: String? = null) : IOException(message)
class ConnectException(message: String? = null) : SocketException(message)
class UnknownHostException(message: String? = null) : IOException(message)
class SocketTimeoutException(message: String? = null) : IOException(message)

class InetSocketAddress(val hostName: String, val port: Int) {
    val hostString get() = hostName
    companion object { fun createUnresolved(host: String, port: Int) = InetSocketAddress(host, port) }
}

class Proxy(private val type: Type, private val address: InetSocketAddress?) {
    enum class Type { DIRECT, HTTP, SOCKS }
    fun type() = type
    fun address() = address

    /** The keys CFNetwork reads; the HTTPS and SOCKS ones have no public constant on iOS but are honoured. */
    internal fun settings(): Map<Any?, Any?> = when {
        address == null || type == Type.DIRECT -> emptyMap()
        type == Type.SOCKS -> login("SOCKSUser", "SOCKSPassword") + mapOf("SOCKSEnable" to 1, "SOCKSProxy" to address.hostName, "SOCKSPort" to address.port)
        else -> login("kCFProxyUsernameKey", "kCFProxyPasswordKey") + mapOf("HTTPEnable" to 1, "HTTPProxy" to address.hostName, "HTTPPort" to address.port, "HTTPSEnable" to 1, "HTTPSProxy" to address.hostName, "HTTPSPort" to address.port)
    }

    private fun login(user: String, password: String): Map<Any?, Any?> =
        Authenticator.default?.credentials()?.let { mapOf<Any?, Any?>(user to it.userName, password to it.password.concatToString()) }.orEmpty()

    companion object { val NO_PROXY = Proxy(Type.DIRECT, null) }
}

object URLEncoder {
    fun encode(text: String, charset: kotlin.text.Charset): String = encode(text)
    fun encode(text: String, charset: String = "UTF-8"): String = android.net.Uri.encode(text).replace("%20", "+")
        .replace("!", "%21").replace("~", "%7E").replace("'", "%27").replace("(", "%28").replace(")", "%29")
}

object URLDecoder {
    fun decode(text: String, charset: kotlin.text.Charset): String = decode(text)
    fun decode(text: String, charset: String = "UTF-8"): String = android.net.Uri.decode(text.replace("+", " "))
}
