package javax.net.ssl

import javax.net.SocketFactory

class SSLSocketFactory private constructor() : SocketFactory() { companion object { private val default = SSLSocketFactory(); fun getDefault(): SocketFactory = default } }
open class SSLException(message: String?) : okio.IOException(message)
class SSLHandshakeException(message: String?) : SSLException(message)
