package java.lang

import kotlin.reflect.KClass

/** Only what the shared sources do with one: name it, and hand it to Gson or Retrofit. */
class Class<T : Any>(val kotlin: KClass<T>, val args: List<com.google.gson.internal.JType> = emptyList()) : java.lang.reflect.Type {
    val simpleName: String get() = kotlin.simpleName.orEmpty()
    val name: String get() = kotlin.qualifiedName.orEmpty()
    /** Files next to the code are in the bundle, with the raw resources. */
    fun getResourceAsStream(path: String): java.io.InputStream? = java.io.File("${platform.Foundation.NSBundle.mainBundle.resourcePath}/raw/${path.substringAfterLast('/')}").takeIf { it.exists() }?.inputStream()
    val classLoader: Class<T>? get() = null
    override fun equals(other: Any?) = other is Class<*> && other.kotlin == kotlin
    override fun hashCode() = kotlin.hashCode()
}
