// What the JVM adds to Kotlin's default imports and the Android sources use without importing.
package kotlin

import java.lang.Class as JavaClass
import kotlin.native.identityHashCode
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlinx.atomicfu.locks.reentrantLock

private val start = TimeSource.Monotonic.markNow()

object System {
    private val properties = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun getProperty(name: String): String? = properties[name]
    fun setProperty(name: String, value: String): String? = properties.put(name, value)
    fun clearProperty(name: String): String? = properties.remove(name)
    fun gc() = Unit
    /** Nothing to load: what the Android library holds is part of the app here. */
    fun loadLibrary(name: String) = Unit
    fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()
    fun nanoTime(): Long = start.elapsedNow().inWholeNanoseconds
    fun identityHashCode(value: Any?): Int = value?.identityHashCode() ?: 0
    fun arraycopy(src: FloatArray, from: Int, dst: FloatArray, to: Int, n: Int) { src.copyInto(dst, to, from, from + n) }
    fun arraycopy(src: ByteArray, from: Int, dst: ByteArray, to: Int, n: Int) { src.copyInto(dst, to, from, from + n) }
    fun arraycopy(src: ShortArray, from: Int, dst: ShortArray, to: Int, n: Int) { src.copyInto(dst, to, from, from + n) }
    fun arraycopy(src: IntArray, from: Int, dst: IntArray, to: Int, n: Int) { src.copyInto(dst, to, from, from + n) }
}

object Math {
    fun random(): Double = kotlin.random.Random.nextDouble()
    const val PI = kotlin.math.PI
    const val E = kotlin.math.E
    fun sin(v: Double): Double = kotlin.math.sin(v)
    fun cos(v: Double): Double = kotlin.math.cos(v)
    fun tan(v: Double): Double = kotlin.math.tan(v)
    fun asin(v: Double): Double = kotlin.math.asin(v)
    fun acos(v: Double): Double = kotlin.math.acos(v)
    fun atan(v: Double): Double = kotlin.math.atan(v)
    fun sinh(v: Double): Double = kotlin.math.sinh(v)
    fun cosh(v: Double): Double = kotlin.math.cosh(v)
    fun tanh(v: Double): Double = kotlin.math.tanh(v)
    fun exp(v: Double): Double = kotlin.math.exp(v)
    fun sqrt(v: Double): Double = kotlin.math.sqrt(v)
    fun ceil(v: Double): Double = kotlin.math.ceil(v)
    fun floor(v: Double): Double = kotlin.math.floor(v)
    fun cbrt(v: Double): Double = kotlin.math.cbrt(v)
    fun log(v: Double): Double = kotlin.math.ln(v)
    fun log10(v: Double): Double = kotlin.math.log10(v)
    fun atan2(y: Double, x: Double): Double = kotlin.math.atan2(y, x)
    fun hypot(x: Double, y: Double): Double = kotlin.math.hypot(x, y)
    fun pow(a: Double, b: Double): Double = platform.posix.pow(a, b)
    fun signum(v: Double): Double = kotlin.math.sign(v)
    fun round(v: Float): Int = kotlin.math.floor(v.toDouble() + 0.5).toInt()
    fun round(v: Double): Long = kotlin.math.floor(v + 0.5).toLong()
    fun rint(v: Double): Double = kotlin.math.round(v)
    fun toRadians(v: Double): Double = v / 180.0 * PI
    fun toDegrees(v: Double): Double = v * 180.0 / PI
    fun abs(v: Int): Int = kotlin.math.abs(v)
    fun max(a: Int, b: Int): Int = maxOf(a, b)
    fun min(a: Int, b: Int): Int = minOf(a, b)
    fun abs(v: Long): Long = kotlin.math.abs(v)
    fun max(a: Long, b: Long): Long = maxOf(a, b)
    fun min(a: Long, b: Long): Long = minOf(a, b)
    fun abs(v: Float): Float = kotlin.math.abs(v)
    fun max(a: Float, b: Float): Float = maxOf(a, b)
    fun min(a: Float, b: Float): Float = minOf(a, b)
    fun abs(v: Double): Double = kotlin.math.abs(v)
    fun max(a: Double, b: Double): Double = maxOf(a, b)
    fun min(a: Double, b: Double): Double = minOf(a, b)
    fun floorMod(a: Int, b: Int): Int = a.mod(b)
    fun floorDiv(a: Int, b: Int): Int = a.floorDiv(b)
    fun floorMod(a: Long, b: Long): Long = a.mod(b)
    fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)
}

/** One lock per object, as on the JVM: objects sharing one would wait for each other for no reason, or for ever. */
@OptIn(kotlin.contracts.ExperimentalContracts::class)
inline fun <R> synchronized(lock: Any, block: () -> R): R {
    kotlin.contracts.contract { callsInPlace(block, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }
    val monitor = enter(lock)
    try { return block() } finally { leave(monitor) }
}

/** An object's lock, which exists while somebody holds it or waits for it. */
@PublishedApi
internal class Monitor(internal val shelf: Shelf) { internal val lock = reentrantLock(); internal var owner: Any? = null; internal var users = 0 }
internal class Shelf { val door = reentrantLock(); val used = ArrayList<Monitor>(); val spare = ArrayList<Monitor>() }
private val shelves = Array(64) { Shelf() }

@PublishedApi
internal fun enter(lock: Any): Monitor {
    val shelf = shelves[(lock.identityHashCode() and Int.MAX_VALUE) % shelves.size]
    shelf.door.lock()
    val monitor = try {
        var found: Monitor? = null
        for (i in shelf.used.indices) if (shelf.used[i].owner === lock) { found = shelf.used[i]; break }
        (found ?: (shelf.spare.removeLastOrNull() ?: Monitor(shelf)).also { it.owner = lock; shelf.used += it }).also { it.users++ }
    } finally { shelf.door.unlock() }
    monitor.lock.lock()
    return monitor
}

@PublishedApi
internal fun leave(monitor: Monitor) {
    monitor.lock.unlock()
    val shelf = monitor.shelf
    shelf.door.lock()
    try { if (--monitor.users == 0) { monitor.owner = null; shelf.used.remove(monitor); shelf.spare += monitor } } finally { shelf.door.unlock() }
}

val <T : Any> kotlin.reflect.KClass<T>.java: JavaClass<T> get() = JavaClass(this)
val <T : Any> T.javaClass: JavaClass<T> get() = @Suppress("UNCHECKED_CAST") JavaClass(this::class as kotlin.reflect.KClass<T>)
val Throwable.localizedMessage: String? get() = message
