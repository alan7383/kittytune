package com.google.gson.stream

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

enum class JsonToken { BEGIN_ARRAY, END_ARRAY, BEGIN_OBJECT, END_OBJECT, NAME, STRING, NUMBER, BOOLEAN, NULL, END_DOCUMENT }

/** One value at a time, for a TypeAdapter; the text itself has already been parsed. */
class JsonReader internal constructor(private var value: JsonElement) : AutoCloseable {
    constructor(text: java.io.Reader) : this(com.google.gson.JsonParser.parseString(text.readText()))
    private var used = false
    // Only objects are walked through; what is inside one is handed out whole.
    private var members: Iterator<Map.Entry<String, JsonElement>>? = null
    fun beginObject() { members = take().asJsonObject.entrySet().iterator() }
    fun hasNext() = members?.hasNext() ?: !used
    fun nextName(): String = members!!.next().let { value = it.value; used = false; it.key }
    fun endObject() { members = null; used = true }
    internal fun nextElement(): JsonElement = take()
    override fun close() = Unit
    fun peek(): JsonToken { val value = value; return when {
        used -> JsonToken.END_DOCUMENT
        value is JsonNull -> JsonToken.NULL
        value is JsonObject -> JsonToken.BEGIN_OBJECT
        value is JsonArray -> JsonToken.BEGIN_ARRAY
        (value as JsonPrimitive).isString -> JsonToken.STRING
        value.isBoolean -> JsonToken.BOOLEAN
        else -> JsonToken.NUMBER
    } }
    private fun take() = value.also { used = true }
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
    fun nullValue() = apply { result = JsonNull.INSTANCE }
    fun value(value: Long) = apply { result = JsonPrimitive(value) }
    fun value(value: Number?) = apply { result = value?.let(::JsonPrimitive) ?: JsonNull.INSTANCE }
    fun value(value: String?) = apply { result = value?.let(::JsonPrimitive) ?: JsonNull.INSTANCE }
    fun value(value: Boolean) = apply { result = JsonPrimitive(value) }
}
