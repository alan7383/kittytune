package kotlin

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

typealias Class<T> = java.lang.Class<T>
annotation class JvmName(val name: String)
object Integer { fun highestOneBit(v: Int) = v.takeHighestOneBit(); fun bitCount(v: Int) = v.countOneBits(); fun parseInt(text: String) = text.toInt(); fun toHexString(v: Int) = v.toUInt().toString(16) }

// Gson leaves "may this be null" open on the JVM, and the shared code reads what it knows is there.
private fun <T : Any> T?.there(): T = this ?: throw NullPointerException("Missing in the JSON")
val JsonElement?.asString: String get() = there().asString
val JsonElement?.asLong: Long get() = there().asLong
val JsonElement?.asInt: Int get() = there().asInt
val JsonElement?.asBoolean: Boolean get() = there().asBoolean
val JsonElement?.asJsonObject: JsonObject get() = there().asJsonObject
val JsonElement?.asJsonArray: JsonArray get() = there().asJsonArray
fun JsonObject?.has(name: String) = there().has(name)
operator fun JsonObject?.get(name: String): JsonElement? = there().get(name)
fun JsonObject?.getAsJsonObject(name: String): JsonObject? = there().getAsJsonObject(name)
fun JsonObject?.getAsJsonArray(name: String): JsonArray? = there().getAsJsonArray(name)
fun JsonArray?.size(): Int = there().size()
operator fun JsonArray?.get(index: Int): JsonElement = there()[index]
val java.net.InetAddress?.hostAddress: String? get() = there().hostAddress
