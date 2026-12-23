package java.util.concurrent

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** A map guarded by one lock. Its views are snapshots, so iterating while writing is safe as on the JVM. */
class ConcurrentHashMap<K : Any, V : Any>(initialCapacity: Int = 16) : MutableMap<K, V> {
    private val lock = SynchronizedObject()
    private val map = HashMap<K, V>(initialCapacity)

    constructor(from: Map<K, V>) : this(from.size) { map.putAll(from) }

    override val size: Int get() = synchronized(lock) { map.size }
    override val keys: MutableSet<K> get() = synchronized(lock) { Snapshot(map.keys.toList()) { remove(it) } }
    override val values: MutableCollection<V> get() = synchronized(lock) { map.values.toMutableList() }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        get() = synchronized(lock) { Snapshot(HashMap(map).entries.toList()) { remove(it.key) } }
    override fun isEmpty() = size == 0
    override fun containsKey(key: K) = synchronized(lock) { map.containsKey(key) }
    override fun containsValue(value: V) = synchronized(lock) { map.containsValue(value) }
    override fun get(key: K): V? = synchronized(lock) { map[key] }
    override fun put(key: K, value: V): V? = synchronized(lock) { map.put(key, value) }
    override fun putAll(from: Map<out K, V>) = synchronized(lock) { map.putAll(from) }
    override fun remove(key: K): V? = synchronized(lock) { map.remove(key) }
    override fun clear() = synchronized(lock) { map.clear() }
    fun remove(key: K, value: V): Boolean = synchronized(lock) { (map[key] == value).also { if (it) map.remove(key) } }
    fun putIfAbsent(key: K, value: V): V? = synchronized(lock) { map[key] ?: run { map[key] = value; null } }
    fun computeIfAbsent(key: K, create: (K) -> V): V = synchronized(lock) { map.getOrPut(key) { create(key) } }

    companion object {
        fun <T : Any> newKeySet(): MutableSet<T> = ConcurrentSet()
    }
}

private class ConcurrentSet<T : Any> : AbstractMutableSet<T>() {
    private val map = ConcurrentHashMap<T, Unit>()
    override val size get() = map.size
    override fun add(element: T) = map.putIfAbsent(element, Unit) == null
    override fun remove(element: T) = map.remove(element) != null
    override fun contains(element: T) = map.containsKey(element)
    override fun clear() = map.clear()
    override fun iterator() = map.keys.iterator()
}

/** Removing through the view removes from the map, as the JVM's live views do. */
private class Snapshot<T>(private val items: List<T>, private val onRemove: (T) -> Unit) : AbstractMutableSet<T>() {
    override val size get() = items.size
    override fun add(element: T): Boolean = throw UnsupportedOperationException()
    override fun iterator() = object : MutableIterator<T> {
        private var next = 0
        override fun hasNext() = next < items.size
        override fun next() = items[next++]
        override fun remove() = onRemove(items[next - 1])
    }
}

enum class TimeUnit(private val nanos: Long) {
    NANOSECONDS(1), MICROSECONDS(1_000), MILLISECONDS(1_000_000), SECONDS(1_000_000_000),
    MINUTES(60_000_000_000), HOURS(3_600_000_000_000), DAYS(86_400_000_000_000);

    // Whole units first, so a long duration does not overflow on its way through nanoseconds.
    private fun to(unit: TimeUnit, d: Long) = if (nanos >= unit.nanos) d * (nanos / unit.nanos) else d / (unit.nanos / nanos)
    fun toMillis(duration: Long) = to(MILLISECONDS, duration)
    fun toSeconds(duration: Long) = to(SECONDS, duration)
    fun toMinutes(duration: Long) = to(MINUTES, duration)
    fun toHours(duration: Long) = to(HOURS, duration)
    fun toDays(duration: Long) = to(DAYS, duration)
    fun toNanos(duration: Long) = to(NANOSECONDS, duration)
}
