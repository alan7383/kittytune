package com.google.gson

import kotlinx.serialization.json.Json

open class JsonParseException(message: String?, cause: Throwable? = null) : RuntimeException(message, cause)
class JsonSyntaxException(message: String?, cause: Throwable? = null) : JsonParseException(message, cause)
class JsonIOException(message: String?, cause: Throwable? = null) : JsonParseException(message, cause)
enum class Strictness { LENIENT, LEGACY_STRICT, STRICT }

abstract class JsonElement {
    val isJsonObject get() = this is JsonObject
    val isJsonArray get() = this is JsonArray
    val isJsonPrimitive get() = this is JsonPrimitive
    val isJsonNull get() = this is JsonNull
    val asJsonObject: JsonObject get() = this as? JsonObject ?: throw IllegalStateException("Not a JSON Object: $this")
    val asJsonArray: JsonArray get() = this as? JsonArray ?: throw IllegalStateException("Not a JSON Array: $this")
    val asJsonPrimitive: JsonPrimitive get() = this as? JsonPrimitive ?: throw IllegalStateException("Not a JSON Primitive: $this")
    open val asString: String get() = throw UnsupportedOperationException(this::class.simpleName)
    open val asBoolean: Boolean get() = throw UnsupportedOperationException(this::class.simpleName)
    open val asNumber: Number get() = throw UnsupportedOperationException(this::class.simpleName)
    val asInt: Int get() = whole().toInt()
    val asLong: Long get() = whole()
    val asDouble: Double get() = (this as? JsonPrimitive)?.asString?.toDouble() ?: asNumber.toDouble()
    val asFloat: Float get() = asDouble.toFloat()
    private fun whole(): Long = single().asString.let { it.toLongOrNull() ?: it.toDouble().toLong() }
    private fun single(): JsonElement = if (this is JsonArray && size() == 1) get(0) else this
    abstract fun deepCopy(): JsonElement
    internal abstract fun write(out: StringBuilder, nulls: Boolean, html: Boolean)
    override fun toString() = StringBuilder().also { write(it, nulls = true, html = false) }.toString()
}

class JsonNull private constructor() : JsonElement() {
    override fun deepCopy() = this
    override fun write(out: StringBuilder, nulls: Boolean, html: Boolean) { out.append("null") }
    companion object { val INSTANCE = JsonNull(); internal val WRITTEN = JsonNull() }
}

class JsonPrimitive private constructor(private val value: Any) : JsonElement() {
    constructor(text: String) : this(text as Any)
    constructor(number: Number) : this(number as Any)
    constructor(flag: Boolean) : this(flag as Any)

    val isString get() = value is String
    val isBoolean get() = value is Boolean
    val isNumber get() = value is Number || value is RawNumber
    override val asString: String get() = value.toString()
    override val asBoolean: Boolean get() = value as? Boolean ?: value.toString().equals("true", ignoreCase = true)
    override val asNumber: Number get() = value as? Number ?: value.toString().let { it.toLongOrNull() ?: it.toDouble() }
    override fun deepCopy() = this
    override fun equals(other: Any?) = other is JsonPrimitive && other.isNumber == isNumber && other.asString == asString
    override fun hashCode() = asString.hashCode()
    override fun write(out: StringBuilder, nulls: Boolean, html: Boolean) { if (value is String) quote(out, value, html) else out.append(value.toString()) }

    /** Digits as received, so that no id loses precision on its way through. */
    private class RawNumber(private val text: String) { override fun toString() = text }

    internal companion object {
        fun raw(text: String) = JsonPrimitive(RawNumber(text) as Any)

        fun quote(out: StringBuilder, text: String, html: Boolean) {
            out.append('"')
            for (c in text) when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c == '\b' -> out.append("\\b")
                c == '\u000c' -> out.append("\\f")
                c < ' ' || c == '\u2028' || c == '\u2029' || html && c in "<>&='" -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> out.append(c)
            }
            out.append('"')
        }
    }
}

class JsonArray(capacity: Int = 10) : JsonElement(), Iterable<JsonElement> {
    private val items = ArrayList<JsonElement>(capacity)
    fun add(element: JsonElement?) { items += element ?: JsonNull.INSTANCE }
    fun add(text: String?) = add(text?.let(::JsonPrimitive))
    fun add(number: Number?) = add(number?.let(::JsonPrimitive))
    fun add(flag: Boolean?) = add(flag?.let(::JsonPrimitive))
    fun addAll(array: JsonArray) { items += array.items }
    fun size() = items.size
    val isEmpty: Boolean get() = items.isEmpty()
    operator fun get(index: Int): JsonElement = items[index]
    fun set(index: Int, element: JsonElement): JsonElement = items.set(index, element)
    fun remove(index: Int): JsonElement = items.removeAt(index)
    override fun iterator() = items.iterator()
    override val asString: String get() = items.single().asString
    override fun deepCopy() = JsonArray().also { a -> items.forEach { a.add(it.deepCopy()) } }
    override fun equals(other: Any?) = other is JsonArray && other.items == items
    override fun hashCode() = items.hashCode()
    override fun write(out: StringBuilder, nulls: Boolean, html: Boolean) {
        out.append('[')
        items.forEachIndexed { i, e -> if (i > 0) out.append(','); e.write(out, nulls, html) }
        out.append(']')
    }
}

class JsonObject : JsonElement() {
    private val members = LinkedHashMap<String, JsonElement>()
    fun add(name: String, value: JsonElement?) { members[name] = value ?: JsonNull.INSTANCE }
    fun addProperty(name: String, value: String?) = add(name, value?.let(::JsonPrimitive))
    fun addProperty(name: String, value: Number?) = add(name, value?.let(::JsonPrimitive))
    fun addProperty(name: String, value: Boolean?) = add(name, value?.let(::JsonPrimitive))
    fun remove(name: String): JsonElement? = members.remove(name)
    fun has(name: String) = name in members
    operator fun get(name: String): JsonElement? = members[name]
    fun getAsJsonObject(name: String): JsonObject? = members[name] as JsonObject?
    fun getAsJsonArray(name: String): JsonArray? = members[name] as JsonArray?
    fun getAsJsonPrimitive(name: String): JsonPrimitive? = members[name] as JsonPrimitive?
    fun entrySet(): Set<Map.Entry<String, JsonElement>> = members.entries
    fun keySet(): Set<String> = members.keys
    fun size() = members.size
    val isEmpty: Boolean get() = members.isEmpty()

    /** The first of [names] present, as Gson's `alternate` allows. */
    fun field(vararg names: String): JsonElement? = names.firstNotNullOfOrNull { members[it] }

    override fun deepCopy() = JsonObject().also { o -> members.forEach { (k, v) -> o.add(k, v.deepCopy()) } }
    override fun equals(other: Any?) = other is JsonObject && other.members == members
    override fun hashCode() = members.hashCode()
    override fun write(out: StringBuilder, nulls: Boolean, html: Boolean) {
        out.append('{')
        var first = true
        members.forEach { (k, v) ->
            if (v === JsonNull.INSTANCE && !nulls) return@forEach
            if (!first) out.append(',')
            first = false
            JsonPrimitive.quote(out, k, html); out.append(':'); v.write(out, nulls, html)
        }
        out.append('}')
    }
}

object JsonParser {
    private val json = Json { isLenient = true; allowTrailingComma = true }

    fun parseReader(reader: com.google.gson.stream.JsonReader): JsonElement = reader.nextElement()

    fun parseString(text: String): JsonElement = try {
        if (text.isBlank()) JsonNull.INSTANCE else convert(json.parseToJsonElement(text))
    } catch (e: IllegalArgumentException) {
        throw JsonSyntaxException(e.message, e)
    }

    fun parseReader(reader: java.io.Reader): JsonElement = parseString(reader.readText())

    private fun convert(e: kotlinx.serialization.json.JsonElement): JsonElement = when (e) {
        kotlinx.serialization.json.JsonNull -> JsonNull.INSTANCE
        is kotlinx.serialization.json.JsonObject -> JsonObject().also { o -> e.forEach { (k, v) -> o.add(k, convert(v)) } }
        is kotlinx.serialization.json.JsonArray -> JsonArray(e.size).also { a -> e.forEach { a.add(convert(it)) } }
        is kotlinx.serialization.json.JsonPrimitive -> when {
            e.isString -> JsonPrimitive(e.content)
            e.content == "true" || e.content == "false" -> JsonPrimitive(e.content == "true")
            e.content.toDoubleOrNull() != null -> JsonPrimitive.raw(e.content)
            else -> JsonPrimitive(e.content)
        }
    }
}
