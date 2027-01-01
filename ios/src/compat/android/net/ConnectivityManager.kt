package android.net

import kotlin.concurrent.Volatile
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_other
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_get_status
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create

class Network internal constructor(internal val id: Int) {
    val socketFactory: javax.net.SocketFactory get() = javax.net.SocketFactory.getDefault()
    override fun equals(other: Any?) = other is Network && other.id == id
    override fun hashCode() = id
}

class NetworkCapabilities internal constructor(private val transports: Set<Int>, private val metered: Boolean = false) {
    fun hasTransport(transport: Int) = transport in transports
    fun hasCapability(capability: Int) = when (capability) { NET_CAPABILITY_NOT_VPN -> TRANSPORT_VPN !in transports; NET_CAPABILITY_NOT_METERED -> !metered; else -> true }
    companion object {
        const val TRANSPORT_CELLULAR = 0; const val TRANSPORT_WIFI = 1; const val TRANSPORT_ETHERNET = 3; const val TRANSPORT_VPN = 4
        const val NET_CAPABILITY_NOT_METERED = 11; const val NET_CAPABILITY_INTERNET = 12; const val NET_CAPABILITY_NOT_VPN = 15; const val NET_CAPABILITY_VALIDATED = 16
    }
}

class NetworkRequest private constructor(internal val vpn: Boolean) {
    class Builder {
        private var vpn = false
        fun addCapability(capability: Int) = this
        fun removeCapability(capability: Int) = this
        fun addTransportType(transport: Int) = apply { if (transport == NetworkCapabilities.TRANSPORT_VPN) vpn = true }
        fun build() = NetworkRequest(vpn)
    }
}

/** The system's path monitor, seen as Android's one active network. */
class ConnectivityManager internal constructor() {
    open class NetworkCallback {
        open fun onAvailable(network: Network) = Unit
        open fun onLost(network: Network) = Unit
        open fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = Unit
    }

    private class State(val network: Network?, val capabilities: NetworkCapabilities?, val metered: Boolean, val where: Set<String> = emptySet(), val kinds: Set<Int> = emptySet())

    // Until the first report, assume a network: a wrong "offline" would hide the whole app.
    @Volatile private var state = State(Network(0), NetworkCapabilities(setOf(NetworkCapabilities.TRANSPORT_WIFI)), false)
    private val callbacks = java.util.concurrent.ConcurrentHashMap<NetworkCallback, Boolean>()
    private var count = 0
    private val queue = dispatch_queue_create("kittytune.network", null)
    private val monitor = nw_path_monitor_create()

    init {
        nw_path_monitor_set_queue(monitor, queue)
        nw_path_monitor_set_update_handler(monitor) { path ->
            val before = state
            state = if (nw_path_get_status(path) != nw_path_status_satisfied) State(null, null, false) else {
                val kinds = buildSet {
                    if (nw_path_uses_interface_type(path, nw_interface_type_wifi)) add(NetworkCapabilities.TRANSPORT_WIFI)
                    if (nw_path_uses_interface_type(path, nw_interface_type_cellular)) add(NetworkCapabilities.TRANSPORT_CELLULAR)
                    if (nw_path_uses_interface_type(path, nw_interface_type_wired)) add(NetworkCapabilities.TRANSPORT_ETHERNET)
                    if (nw_path_uses_interface_type(path, nw_interface_type_other)) add(NetworkCapabilities.TRANSPORT_VPN)
                }
                // The system also reports small changes of the same network; a new one here would hang up on every paired device.
                val where = runCatching { java.net.NetworkInterface.getNetworkInterfaces().filter { it.isUp && !it.isLoopback }.flatMap { i -> i.inetAddresses.map { "${i.name} ${it.hostAddress}" } }.toSet() }.getOrDefault(emptySet())
                val same = before.network?.takeIf { before.where == where && before.kinds == kinds }
                State(same ?: Network(++count), NetworkCapabilities(kinds, nw_path_is_expensive(path)), nw_path_is_expensive(path), where, kinds)
            }
            callbacks.keys.forEach { tell(it, before, state) }
        }
        nw_path_monitor_start(monitor)
    }

    private fun tell(callback: NetworkCallback, before: State?, now: State) {
        val vpnOnly = callbacks[callback] ?: return
        fun of(s: State?) = s?.network?.takeIf { !vpnOnly || s.capabilities!!.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        val old = of(before); val new = of(now)
        if (new != null) { callback.onAvailable(new); callback.onCapabilitiesChanged(new, now.capabilities!!) } else if (old != null) callback.onLost(old)
    }

    val activeNetwork: Network? get() = state.network
    val allNetworks: Array<Network> get() = listOfNotNull(state.network).toTypedArray()
    val isActiveNetworkMetered: Boolean get() = state.metered
    fun getNetworkCapabilities(network: Network?): NetworkCapabilities? = state.takeIf { network != null && it.network == network }?.capabilities
    fun registerNetworkCallback(request: NetworkRequest, callback: NetworkCallback) {
        callbacks[callback] = request.vpn
        platform.darwin.dispatch_async(queue) { tell(callback, null, state) }
    }
    fun registerDefaultNetworkCallback(callback: NetworkCallback) = registerNetworkCallback(NetworkRequest.Builder().build(), callback)
    fun unregisterNetworkCallback(callback: NetworkCallback) { callbacks.remove(callback) }
}
