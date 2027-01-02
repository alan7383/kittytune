package com.alananasss.kittytune.data.sync

/** Apple has one time limit for a whole request, thirty seconds here. Whether anyone is there is known within six, as on Android. */
internal fun knock(host: String, port: Int) = java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 6_000) }
