package kotlin.collections

fun <K, V> MutableMap<K, V>.putIfAbsent(key: K, value: V): V? = this[key].also { if (it == null) this[key] = value }
fun <K, V> MutableMap<K, V>.computeIfAbsent(key: K, create: (K) -> V): V = this[key] ?: create(key).also { this[key] = it }
fun <K, V : Any> MutableMap<K, V>.computeIfPresent(key: K, change: (K, V) -> V?): V? {
    val old = this[key] ?: return null
    return change(key, old).also { if (it == null) remove(key) else this[key] = it }
}
fun <K, V : Any> MutableMap<K, V>.merge(key: K, value: V, join: (V, V) -> V?): V? {
    val old = this[key]
    return (if (old == null) value else join(old, value)).also { if (it == null) remove(key) else this[key] = it }
}
fun <T> MutableCollection<T>.removeIf(test: (T) -> Boolean): Boolean {
    val all = iterator(); var any = false
    while (all.hasNext()) if (test(all.next())) { all.remove(); any = true }
    return any
}

fun <K, V> Map<K, V>.getOrDefault(key: K, default: V): V = if (containsKey(key)) getValue(key) else default

private inline fun search(size: Int, compare: (Int) -> Int): Int {
    var low = 0; var high = size - 1
    while (low <= high) { val mid = (low + high) ushr 1; val c = compare(mid); if (c < 0) low = mid + 1 else if (c > 0) high = mid - 1 else return mid }
    return -(low + 1)
}
fun DoubleArray.binarySearch(element: Double, fromIndex: Int = 0, toIndex: Int = size): Int = search(toIndex - fromIndex) { this[fromIndex + it].compareTo(element) }.let { if (it >= 0) it + fromIndex else it - fromIndex }
fun FloatArray.binarySearch(element: Float, fromIndex: Int = 0, toIndex: Int = size): Int = search(toIndex - fromIndex) { this[fromIndex + it].compareTo(element) }.let { if (it >= 0) it + fromIndex else it - fromIndex }
fun LongArray.binarySearch(element: Long, fromIndex: Int = 0, toIndex: Int = size): Int = search(toIndex - fromIndex) { this[fromIndex + it].compareTo(element) }.let { if (it >= 0) it + fromIndex else it - fromIndex }
fun IntArray.binarySearch(element: Int, fromIndex: Int = 0, toIndex: Int = size): Int = search(toIndex - fromIndex) { this[fromIndex + it].compareTo(element) }.let { if (it >= 0) it + fromIndex else it - fromIndex }
