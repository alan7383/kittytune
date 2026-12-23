package java.lang.ref

class WeakReference<T : Any>(value: T?) {
    private val inner = value?.let { kotlin.native.ref.WeakReference(it) }
    fun get(): T? = inner?.get()
    fun clear() { inner?.clear() }
}
class SoftReference<T : Any>(value: T?) { private val inner = value?.let { kotlin.native.ref.WeakReference(it) }; fun get(): T? = inner?.get() }
