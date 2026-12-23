package java.util.concurrent.atomic

import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.AtomicInt as KInt
import kotlin.concurrent.atomics.AtomicLong as KLong
import kotlin.concurrent.atomics.AtomicBoolean as KBoolean
import kotlin.concurrent.atomics.AtomicReference as KReference
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.decrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
class AtomicInteger(value: Int = 0) {
    private val v = KInt(value)
    fun get() = v.load()
    fun set(value: Int) = v.store(value)
    fun incrementAndGet() = v.incrementAndFetch()
    fun decrementAndGet() = v.decrementAndFetch()
    fun getAndIncrement() = v.fetchAndIncrement()
    fun addAndGet(delta: Int) = v.addAndFetch(delta)
    fun getAndSet(value: Int) = v.exchange(value)
    fun compareAndSet(expected: Int, value: Int) = v.compareAndSet(expected, value)
}

@OptIn(ExperimentalAtomicApi::class)
class AtomicLong(value: Long = 0) {
    private val v = KLong(value)
    fun get() = v.load()
    fun set(value: Long) = v.store(value)
    fun incrementAndGet() = v.incrementAndFetch()
    fun getAndIncrement() = v.fetchAndIncrement()
    fun addAndGet(delta: Long) = v.addAndFetch(delta)
    fun getAndSet(value: Long) = v.exchange(value)
    fun compareAndSet(expected: Long, value: Long) = v.compareAndSet(expected, value)
}

@OptIn(ExperimentalAtomicApi::class)
class AtomicBoolean(value: Boolean = false) {
    private val v = KBoolean(value)
    fun get() = v.load()
    fun set(value: Boolean) = v.store(value)
    fun getAndSet(value: Boolean) = v.exchange(value)
    fun compareAndSet(expected: Boolean, value: Boolean) = v.compareAndSet(expected, value)
}

@OptIn(ExperimentalAtomicApi::class)
class AtomicReference<T>(value: T) {
    private val v = KReference(value)
    fun get(): T = v.load()
    fun updateAndGet(change: (T) -> T): T { while (true) { val old = v.load(); val new = change(old); if (v.compareAndSet(old, new)) return new } }
    fun getAndUpdate(change: (T) -> T): T { while (true) { val old = v.load(); if (v.compareAndSet(old, change(old))) return old } }
    fun set(value: T) = v.store(value)
    fun getAndSet(value: T): T = v.exchange(value)
    fun compareAndSet(expected: T, value: T) = v.compareAndSet(expected, value)
}
