package androidx.collection

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

open class LruCache<K : Any, V : Any>(private val maxSize: Int) {
    private val lock = SynchronizedObject()
    private val map = LinkedHashMap<K, V>()
    private var total = 0
    protected open fun sizeOf(key: K, value: V): Int = 1
    protected open fun create(key: K): V? = null
    operator fun get(key: K): V? = synchronized(lock) { map.remove(key)?.also { map[key] = it } } ?: create(key)?.also { put(key, it) }
    fun put(key: K, value: V): V? = synchronized(lock) {
        val old = map.remove(key)?.also { total -= sizeOf(key, it) }
        map[key] = value; total += sizeOf(key, value)
        while (total > maxSize && map.isNotEmpty()) map.entries.first().let { total -= sizeOf(it.key, it.value); map.remove(it.key) }
        old
    }
    fun remove(key: K): V? = synchronized(lock) { map.remove(key)?.also { total -= sizeOf(key, it) } }
    fun evictAll() = synchronized(lock) { map.clear(); total = 0 }
    fun size() = synchronized(lock) { total }
    fun snapshot(): Map<K, V> = synchronized(lock) { LinkedHashMap(map) }
}
