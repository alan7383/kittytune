package java.util

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

typealias LinkedHashMap<K, V> = kotlin.collections.LinkedHashMap<K, V>
typealias HashMap<K, V> = kotlin.collections.HashMap<K, V>
typealias HashSet<T> = kotlin.collections.HashSet<T>
typealias LinkedHashSet<T> = kotlin.collections.LinkedHashSet<T>
typealias ArrayList<T> = kotlin.collections.ArrayList<T>

@OptIn(ExperimentalUuidApi::class)
class UUID private constructor(private val value: Uuid) {
    override fun toString() = value.toString()
    override fun equals(other: Any?) = other is UUID && other.value == value
    override fun hashCode() = value.hashCode()

    constructor(high: Long, low: Long) : this(Uuid.fromLongs(high, low))

    companion object {
        fun randomUUID() = UUID(Uuid.random())
        fun fromString(text: String) = UUID(Uuid.parse(text))
    }
}
