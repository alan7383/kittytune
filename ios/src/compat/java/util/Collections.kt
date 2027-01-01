package java.util

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

object Collections {
    fun <T> synchronizedList(list: MutableList<T>): MutableList<T> = LockedList(list)
    fun <K, V> synchronizedMap(map: MutableMap<K, V>): MutableMap<K, V> = LockedMap(map)
    fun <T> synchronizedSet(set: MutableSet<T>): MutableSet<T> = LockedSet(set)
    fun <T> newSetFromMap(map: MutableMap<T, Boolean>): MutableSet<T> = LockedSet(object : AbstractMutableSet<T>() {
        override val size get() = map.size
        override fun add(element: T) = map.put(element, true) == null
        override fun remove(element: T) = map.remove(element) != null
        override fun contains(element: T) = map.containsKey(element)
        override fun iterator() = map.keys.iterator()
    })
    fun <T> emptyList(): List<T> = kotlin.collections.emptyList()
    fun <T> unmodifiableList(list: List<T>): List<T> = list
}

private class LockedList<T>(private val list: MutableList<T>) : AbstractMutableList<T>() {
    private val lock = SynchronizedObject()
    override val size get() = synchronized(lock) { list.size }
    override fun get(index: Int) = synchronized(lock) { list[index] }
    override fun set(index: Int, element: T) = synchronized(lock) { list.set(index, element) }
    override fun add(index: Int, element: T) = synchronized(lock) { list.add(index, element) }
    override fun add(element: T) = synchronized(lock) { list.add(element) }
    override fun removeAt(index: Int) = synchronized(lock) { list.removeAt(index) }
    override fun clear() = synchronized(lock) { list.clear() }
}

private class LockedMap<K, V>(private val map: MutableMap<K, V>) : AbstractMutableMap<K, V>() {
    private val lock = SynchronizedObject()
    override val size get() = synchronized(lock) { map.size }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = synchronized(lock) { LinkedHashMap(map).entries }
    override fun get(key: K) = synchronized(lock) { map[key] }
    override fun put(key: K, value: V) = synchronized(lock) { map.put(key, value) }
    override fun remove(key: K) = synchronized(lock) { map.remove(key) }
    override fun containsKey(key: K) = synchronized(lock) { map.containsKey(key) }
    override fun clear() = synchronized(lock) { map.clear() }
}

private class LockedSet<T>(private val set: MutableSet<T>) : AbstractMutableSet<T>() {
    private val lock = SynchronizedObject()
    override val size get() = synchronized(lock) { set.size }
    override fun add(element: T) = synchronized(lock) { set.add(element) }
    override fun remove(element: T) = synchronized(lock) { set.remove(element) }
    override fun contains(element: T) = synchronized(lock) { set.contains(element) }
    override fun clear() = synchronized(lock) { set.clear() }
    override fun iterator() = synchronized(lock) { set.toMutableList() }.iterator()
}

/** LinkedHashMap in the order of use, whose oldest entry a subclass may drop at each put. */
open class AccessOrderMap<K, V> private constructor(private val map: LinkedHashMap<K, V>) : MutableMap<K, V> by map {
    constructor(capacity: Int = 16, load: Float = 0.75f, byAccess: Boolean = true) : this(LinkedHashMap<K, V>(capacity))
    protected open fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean = false
    override fun get(key: K): V? {
        if (!map.containsKey(key)) return null
        @Suppress("UNCHECKED_CAST") val value = map.remove(key) as V
        map[key] = value
        return value
    }
    override fun put(key: K, value: V): V? {
        val before = map.remove(key)
        map[key] = value
        val oldest = map.entries.first()
        if (removeEldestEntry(oldest)) map.remove(oldest.key)
        return before
    }
    override fun putAll(from: Map<out K, V>) = from.forEach { (k, v) -> put(k, v) }
    override fun equals(other: Any?) = map == other
    override fun hashCode() = map.hashCode()
    override fun toString() = map.toString()
}

object PrimitiveIterator { interface OfInt : Iterator<Int> { fun nextInt(): Int } }
