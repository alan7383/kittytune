package java.net

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.Volatile
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocPointerTo
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.*

private fun swap(n: Int) = (n and 0xff shl 8) or (n ushr 8 and 0xff)
private fun reason() = strerror(errno)?.toKString() ?: "error $errno"

open class InetAddress internal constructor(internal val bytes: ByteArray) {
    val address: ByteArray get() = bytes.copyOf()
    val hostAddress: String get() = bytes.joinToString(".") { (it.toInt() and 0xff).toString() }
    val hostName: String get() = hostAddress
    private val first get() = bytes[0].toInt() and 0xff
    private val second get() = bytes[1].toInt() and 0xff
    val isLoopbackAddress get() = first == 127
    val isLinkLocalAddress get() = first == 169 && second == 254
    val isAnyLocalAddress get() = bytes.all { it == 0.toByte() }
    val isSiteLocalAddress get() = first == 10 || first == 172 && second in 16..31 || first == 192 && second == 168
    internal val raw: UInt get() = bytes.foldIndexed(0u) { i, n, b -> n or ((b.toUInt() and 0xffu) shl (8 * i)) }
    override fun equals(other: Any?) = other is InetAddress && other.bytes.contentEquals(bytes)
    override fun hashCode() = bytes.contentHashCode()
    override fun toString() = "/$hostAddress"

    companion object {
        internal fun of(raw: UInt) = Inet4Address(ByteArray(4) { (raw shr (8 * it)).toByte() })
        fun getLoopbackAddress(): InetAddress = Inet4Address(byteArrayOf(127, 0, 0, 1))
        fun getByAddress(bytes: ByteArray): InetAddress = Inet4Address(bytes.copyOf())
        fun getByName(host: String): InetAddress {
            val parts = host.split('.').map { it.toIntOrNull() }
            if (parts.size == 4 && parts.all { it != null && it in 0..255 }) return Inet4Address(ByteArray(4) { parts[it]!!.toByte() })
            return memScoped {
                val hints = alloc<addrinfo>().apply { ai_family = AF_INET; ai_socktype = SOCK_STREAM; ai_flags = 0; ai_protocol = 0; ai_addrlen = 0u; ai_addr = null; ai_canonname = null; ai_next = null }
                val found = allocPointerTo<addrinfo>()
                if (getaddrinfo(host, null, hints.ptr, found.ptr) != 0) throw UnknownHostException(host)
                val address = found.value?.pointed?.ai_addr?.reinterpret<sockaddr_in>()?.pointed?.sin_addr?.s_addr
                freeaddrinfo(found.value)
                of(address ?: throw UnknownHostException(host))
            }
        }
    }
}
class Inet4Address internal constructor(bytes: ByteArray) : InetAddress(bytes)

open class SocketAddress
class InetSocketAddress private constructor(private val given: InetAddress?, private val name: String, val port: Int) : SocketAddress() {
    constructor(port: Int) : this(Inet4Address(ByteArray(4)), "0.0.0.0", port)
    constructor(address: InetAddress, port: Int) : this(address, address.hostAddress, port)
    constructor(host: String, port: Int) : this(null, host, port)
    val hostName get() = name
    val hostString get() = name
    /** Looked up when first asked for. */
    val address: InetAddress? by lazy { given ?: runCatching { InetAddress.getByName(name) }.getOrNull() }
    val isUnresolved get() = address == null
    override fun toString() = "$name:$port"
    companion object { fun createUnresolved(host: String, port: Int) = InetSocketAddress(host, port) }
}

class InterfaceAddress internal constructor(val address: InetAddress, val broadcast: InetAddress?, val networkPrefixLength: Short)
class NetworkInterface internal constructor(val name: String, val isUp: Boolean, val isLoopback: Boolean, val interfaceAddresses: List<InterfaceAddress>) {
    val displayName get() = name
    val isVirtual get() = false
    val inetAddresses: List<InetAddress> get() = interfaceAddresses.map { it.address }

    companion object {
        fun getNetworkInterfaces(): List<NetworkInterface> = memScoped {
            val list = allocPointerTo<ifaddrs>()
            if (getifaddrs(list.ptr) != 0) throw SocketException(reason())
            val found = LinkedHashMap<String, Pair<UInt, MutableList<InterfaceAddress>>>()
            var at: CPointer<ifaddrs>? = list.value
            while (at != null) {
                val e = at.pointed
                val entry = found.getOrPut(e.ifa_name!!.toKString()) { e.ifa_flags to ArrayList() }
                if (e.ifa_addr?.pointed?.sa_family?.toInt() == AF_INET) {
                    fun ip(p: CPointer<sockaddr>?) = p?.let { InetAddress.of(it.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr) }
                    entry.second += InterfaceAddress(ip(e.ifa_addr)!!, if (e.ifa_flags and IFF_BROADCAST.toUInt() != 0u) ip(e.ifa_dstaddr) else null, ip(e.ifa_netmask)?.raw?.countOneBits()?.toShort() ?: 24)
                }
                at = e.ifa_next
            }
            freeifaddrs(list.value)
            found.map { (name, v) -> NetworkInterface(name, v.first and IFF_UP.toUInt() != 0u, v.first and IFF_LOOPBACK.toUInt() != 0u, v.second) }
        }
        private const val IFF_UP = 0x1
        private const val IFF_BROADCAST = 0x2
        private const val IFF_LOOPBACK = 0x8
    }
}

/** What the three kinds of socket share: the descriptor, its options and its addresses. */
abstract class PosixSocket internal constructor(type: Int, given: Int = -1) : Closeable {
    internal val fd: Int = if (given >= 0) given else socket(AF_INET, type, 0).also { if (it < 0) throw SocketException(reason()) }
    @Volatile var isClosed = false
        private set
    init { flag(SO_NOSIGPIPE, true) }

    internal fun flag(option: Int, on: Boolean) = memScoped { val v = alloc<platform.posix.int32_tVar>(); v.value = if (on) 1 else 0; setsockopt(fd, SOL_SOCKET, option, v.ptr, sizeOf<platform.posix.int32_tVar>().convert()); Unit }
    var reuseAddress = false
        set(value) { field = value; flag(SO_REUSEADDR, value) }
    var soTimeout = 0
        set(value) {
            field = value
            memScoped { val t = alloc<timeval>(); t.tv_sec = (value / 1000).convert(); t.tv_usec = (value % 1000 * 1000).convert(); setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, t.ptr, sizeOf<timeval>().convert()) }
        }

    /** Without it, writing to a device that went away waits for minutes. */
    internal fun sendTimeout(ms: Int) = memScoped { val t = alloc<timeval>(); t.tv_sec = (ms / 1000).convert(); t.tv_usec = 0; setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, t.ptr, sizeOf<timeval>().convert()); Unit }

    internal inline fun <R> named(address: InetAddress, port: Int, use: (CPointer<sockaddr>, UInt) -> R): R = memScoped {
        val a = alloc<sockaddr_in>()
        memset(a.ptr, 0, sizeOf<sockaddr_in>().convert())
        a.sin_len = sizeOf<sockaddr_in>().convert(); a.sin_family = AF_INET.convert(); a.sin_port = swap(port).toUShort(); a.sin_addr.s_addr = address.raw
        use(a.ptr.reinterpret(), sizeOf<sockaddr_in>().convert())
    }

    internal fun name(peer: Boolean): InetSocketAddress? = memScoped {
        val a = alloc<sockaddr_in>(); val n = alloc<socklen_tVar>(); n.value = sizeOf<sockaddr_in>().convert()
        if ((if (peer) getpeername(fd, a.ptr.reinterpret(), n.ptr) else getsockname(fd, a.ptr.reinterpret(), n.ptr)) != 0) null
        else InetSocketAddress(InetAddress.of(a.sin_addr.s_addr), swap(a.sin_port.toInt()))
    }
    val localPort: Int get() = name(false)?.port ?: -1

    open fun bind(address: SocketAddress?) {
        val to = address as? InetSocketAddress ?: InetSocketAddress(0)
        if (named(to.address ?: throw UnknownHostException(to.hostName), to.port) { a, n -> platform.posix.bind(fd, a, n) } != 0) throw BindException(reason())
    }
    internal fun failed(): Nothing = throw if (errno == EAGAIN || errno == EWOULDBLOCK) SocketTimeoutException("Timed out") else SocketException(if (isClosed) "Socket closed" else reason())

    // shutdown wakes whoever waits in accept or read; close alone would leave them there.
    override fun close() { if (!isClosed) { isClosed = true; shutdown(fd, SHUT_RDWR); platform.posix.close(fd) } }
}
class BindException(message: String?) : SocketException(message)

class Socket internal constructor(given: Int) : PosixSocket(SOCK_STREAM, given) {
    constructor() : this(-1)
    val isConnected get() = name(true) != null
    val remoteSocketAddress: InetSocketAddress? get() = name(true)
    val inetAddress: InetAddress? get() = name(true)?.address
    val port: Int get() = name(true)?.port ?: 0
    var tcpNoDelay = false
        set(value) { field = value; memScoped { val v = alloc<platform.posix.int32_tVar>(); v.value = if (value) 1 else 0; setsockopt(fd, IPPROTO_TCP, 1, v.ptr, sizeOf<platform.posix.int32_tVar>().convert()) } }
    var keepAlive = false
        set(value) { field = value; flag(SO_KEEPALIVE, value) }

    fun connect(address: SocketAddress, timeout: Int = 0) {
        val to = address as InetSocketAddress
        val ip = to.address ?: throw UnknownHostException(to.hostName)
        val flags = fcntl(fd, F_GETFL, 0)
        fcntl(fd, F_SETFL, flags or O_NONBLOCK)
        if (named(ip, to.port) { a, n -> platform.posix.connect(fd, a, n) } != 0) {
            if (errno != EINPROGRESS) throw ConnectException(reason())
            memScoped {
                val p = alloc<pollfd>(); p.fd = fd; p.events = POLLOUT.toShort()
                if (poll(p.ptr, 1u, if (timeout > 0) timeout else 75_000) <= 0) throw SocketTimeoutException("connect timed out")
                val e = alloc<platform.posix.int32_tVar>(); val n = alloc<socklen_tVar>(); n.value = sizeOf<platform.posix.int32_tVar>().convert()
                getsockopt(fd, SOL_SOCKET, SO_ERROR, e.ptr, n.ptr)
                if (e.value != 0) throw ConnectException(strerror(e.value)?.toKString())
            }
        }
        fcntl(fd, F_SETFL, flags)
    }

    private val input = object : InputStream() {
        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val n = buffer.usePinned { recv(fd, it.addressOf(offset), length.convert(), 0) }.toInt()
            return if (n > 0) n else if (n == 0) -1 else failed()
        }
        override fun close() = this@Socket.close()
    }
    private val output = object : OutputStream() {
        override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            var sent = 0
            while (sent < length) { if (isClosed) throw SocketException("Socket closed"); val n = bytes.usePinned { send(fd, it.addressOf(offset + sent), (length - sent).convert(), 0) }.toInt(); if (n < 0) failed(); sent += n }
        }
        override fun close() = this@Socket.close()
    }
    fun getInputStream(): InputStream = input
    fun getOutputStream(): OutputStream = output
}

class ServerSocket() : PosixSocket(SOCK_STREAM) {
    constructor(port: Int) : this() { try { bind(InetSocketAddress(port)) } catch (e: IOException) { close(); throw e } }
    override fun bind(address: SocketAddress?) { super.bind(address); if (listen(fd, 50) != 0) throw BindException(reason()) }
    fun accept(): Socket { val client = accept(fd, null, null); if (client < 0) failed(); return Socket(client) }
}

class DatagramPacket(val data: ByteArray, var length: Int, var address: InetAddress?, var port: Int) {
    constructor(data: ByteArray, length: Int) : this(data, length, null, 0)
    val offset get() = 0
}

class DatagramSocket(address: SocketAddress?) : PosixSocket(SOCK_DGRAM) {
    constructor() : this(InetSocketAddress(0))
    constructor(port: Int) : this(InetSocketAddress(port))
    init { if (address != null) bind(address) }
    var broadcast = false
        set(value) { field = value; flag(SO_BROADCAST, value) }

    fun send(packet: DatagramPacket) {
        val n = named(packet.address ?: throw SocketException("No address"), packet.port) { a, size -> packet.data.usePinned { sendto(fd, it.addressOf(0), packet.length.convert(), 0, a, size) } }
        if (n.toInt() < 0) failed()
    }

    fun receive(packet: DatagramPacket) = memScoped {
        val a = alloc<sockaddr_in>(); val size = alloc<socklen_tVar>(); size.value = sizeOf<sockaddr_in>().convert()
        val n = packet.data.usePinned { recvfrom(fd, it.addressOf(0), packet.data.size.convert(), 0, a.ptr.reinterpret(), size.ptr) }.toInt()
        if (n < 0) failed()
        packet.length = n; packet.address = InetAddress.of(a.sin_addr.s_addr); packet.port = swap(a.sin_port.toInt())
    }
}
