package java.lang

import kotlin.reflect.KClass

/** Only what the shared sources do with one: name it, and hand it to Gson or Retrofit. */
class Class<T : Any>(val kotlin: KClass<T>, val args: List<com.google.gson.internal.JType> = emptyList()) : java.lang.reflect.Type {
    val simpleName: String get() = kotlin.simpleName.orEmpty()
    val name: String get() = kotlin.qualifiedName.orEmpty()
    override fun equals(other: Any?) = other is Class<*> && other.kotlin == kotlin
    override fun hashCode() = kotlin.hashCode()
}
