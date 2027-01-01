package com.google.gson.stream

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

enum class JsonToken { BEGIN_ARRAY, END_ARRAY, BEGIN_OBJECT, END_OBJECT, NAME, STRING, NUMBER, BOOLEAN, NULL, END_DOCUMENT }

/** One value at a time; the text itself has already been parsed. */
class JsonReader internal constructor(private var value: JsonElement?) : AutoCloseable {
    constructor(text: java.io.Reader) : this(com.google.gson.JsonParser.parseString(text.readText()))
    private class Level(val members: Iterator<Map.Entry<String, JsonElement>>?, val items: Iterator<JsonElement>?)
    private val inside = ArrayDeque<Level>()
    private fun next(): JsonElement? = value ?: inside.lastOrNull()?.items?.takeIf { it.hasNext() }?.next().also { value = it }
    private fun take(): JsonElement = (next() ?: throw IllegalStateException("No value here")).also { value = null }
    fun beginObject() { inside.addLast(Level(take().asJsonObject.entrySet().iterator(), null)) }
    fun beginArray() { inside.addLast(Level(null, take().asJsonArray.iterator())) }
    fun endObject() { inside.removeLast() }
    fun endArray() { value = null; inside.removeLast() }
    fun hasNext(): Boolean = value != null || inside.lastOrNull()?.let { it.members?.hasNext() ?: it.items!!.hasNext() } == true
    fun nextName(): String = inside.last().members!!.next().let { value = it.value; it.key }
    internal fun nextElement(): JsonElement = take()
    override fun close() = Unit
    fun peek(): JsonToken { val value = next(); return when {
        value == null -> inside.lastOrNull().let { if (it == null) JsonToken.END_DOCUMENT else if (it.items != null) JsonToken.END_ARRAY else if (it.members!!.hasNext()) JsonToken.NAME else JsonToken.END_OBJECT }
        value is JsonNull -> JsonToken.NULL
        value is JsonObject -> JsonToken.BEGIN_OBJECT
        value is JsonArray -> JsonToken.BEGIN_ARRAY
        (value as JsonPrimitive).isString -> JsonToken.STRING
        value.isBoolean -> JsonToken.BOOLEAN
        else -> JsonToken.NUMBER
    } }
    fun nextNull() { take() }
    fun nextLong(): Long = take().asLong
    fun nextInt(): Int = take().asInt
    fun nextString(): String = take().asString
    fun nextBoolean(): Boolean = take().asBoolean
    fun nextDouble(): Double = take().asDouble
    fun skipValue() { take() }
}

class JsonWriter internal constructor() {
    internal var result: JsonElement = JsonNull.INSTANCE
    /** Asked for while writing a null, it has that null written where others are left out. */
    var serializeNulls = false
    fun nullValue() = apply { result = if (serializeNulls) JsonNull.WRITTEN else JsonNull.INSTANCE }
    fun value(value: Long) = apply { result = JsonPrimitive(value) }
    fun value(value: Number?) = apply { result = value?.let(::JsonPrimitive) ?: JsonNull.INSTANCE }
    fun value(value: String?) = apply { result = value?.let(::JsonPrimitive) ?: JsonNull.INSTANCE }
    fun value(value: Boolean) = apply { result = JsonPrimitive(value) }
}
