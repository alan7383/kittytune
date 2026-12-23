package javax.net

/** iOS opens the sockets itself: this only carries the choice around. */
open class SocketFactory { companion object { private val default = SocketFactory(); fun getDefault() = default } }
