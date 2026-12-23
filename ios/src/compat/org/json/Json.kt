package org.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class JSONException(message: String, cause: Throwable? = null) : Exception(message, cause)

private val lenient = Json { isLenient = true }

private fun parse(text: String): Any? = try {
    unwrap(lenient.parseToJsonElement(text))
} catch (e: IllegalArgumentException) {
    throw JSONException(e.message ?: "Invalid JSON", e)
}

private fun unwrap(e: JsonElement): Any? = when (e) {
    JsonNull -> JSONObject.NULL
    is JsonObject -> JSONObject().also { o -> e.forEach { (k, v) -> o.values[k] = unwrap(v)!! } }
    is JsonArray -> JSONArray().also { a -> e.forEach { a.values += unwrap(it) } }
    is JsonPrimitive -> if (e.isString) e.content else when (e.content) {
        "true" -> true
        "false" -> false
        else -> e.content.toIntOrNull() ?: e.content.toLongOrNull() ?: e.content.toDoubleOrNull() ?: e.content
    }
}

private fun wrap(v: Any?): JsonElement = when (v) {
    null, JSONObject.NULL -> JsonNull
    is JSONObject -> JsonObject(v.values.mapValues { wrap(it.value) })
    is JSONArray -> JsonArray(v.values.map(::wrap))
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    else -> JsonPrimitive(v.toString())
}

private fun number(v: Any?): Number? = v as? Number ?: (v as? String)?.toDoubleOrNull()
private fun long(v: Any?): Long? = (v as? String)?.toLongOrNull() ?: number(v)?.toLong()
private fun bool(v: Any?): Boolean? = v as? Boolean ?: (v as? String)?.lowercase()?.toBooleanStrictOrNull()
private fun <T : Any> need(v: T?, name: Any): T = v ?: throw JSONException("No value for $name")

private val pretty = Json { prettyPrint = true }

class JSONObject() {
    internal val values = LinkedHashMap<String, Any>()

    constructor(json: String) : this() {
        values.putAll((parse(json) as? JSONObject ?: throw JSONException("Not a JSON object")).values)
    }

    constructor(map: Map<*, *>) : this() {
        map.forEach { (k, v) -> put(k.toString(), if (v is Map<*, *>) JSONObject(v) else if (v is Collection<*>) JSONArray(v) else v) }
    }

    fun length() = values.size
    fun has(name: String) = name in values
    fun isNull(name: String) = values[name].let { it == null || it === NULL }
    fun keys(): Iterator<String> = values.keys.toList().iterator()
    fun names(): JSONArray? = if (values.isEmpty()) null else JSONArray(values.keys)
    fun remove(name: String): Any? = values.remove(name)
    fun put(name: String, value: Any?): JSONObject = apply { if (value == null) values.remove(name) else values[name] = value }
    fun putOpt(name: String?, value: Any?): JSONObject = apply { if (name != null && value != null) values[name] = value }

    fun opt(name: String): Any? = values[name]
    fun get(name: String): Any = need(values[name], name)
    fun optString(name: String, fallback: String = ""): String = values[name]?.toString() ?: fallback
    fun getString(name: String): String = need(values[name], name).toString()
    fun optInt(name: String, fallback: Int = 0): Int = number(values[name])?.toInt() ?: fallback
    fun getInt(name: String): Int = need(number(values[name]), name).toInt()
    fun optLong(name: String, fallback: Long = 0): Long = long(values[name]) ?: fallback
    fun getLong(name: String): Long = need(long(values[name]), name)
    fun optDouble(name: String, fallback: Double = Double.NaN): Double = number(values[name])?.toDouble() ?: fallback
    fun getDouble(name: String): Double = need(number(values[name]), name).toDouble()
    fun optBoolean(name: String, fallback: Boolean = false): Boolean = bool(values[name]) ?: fallback
    fun getBoolean(name: String): Boolean = need(bool(values[name]), name)
    fun optJSONObject(name: String): JSONObject? = values[name] as? JSONObject
    fun getJSONObject(name: String): JSONObject = need(optJSONObject(name), name)
    fun optJSONArray(name: String): JSONArray? = values[name] as? JSONArray
    fun getJSONArray(name: String): JSONArray = need(optJSONArray(name), name)
    override fun toString(): String = wrap(this).toString()
    fun toString(indent: Int): String = pretty.encodeToString(JsonElement.serializer(), wrap(this))

    companion object {
        val NULL: Any = object { override fun toString() = "null" }
        fun quote(text: String?): String = JsonPrimitive(text.orEmpty()).toString()
    }
}

class JSONArray() {
    internal val values = ArrayList<Any?>()

    constructor(json: String) : this() {
        values.addAll((parse(json) as? JSONArray ?: throw JSONException("Not a JSON array")).values)
    }

    constructor(items: Collection<*>) : this() {
        items.forEach { values += if (it is Map<*, *>) JSONObject(it) else if (it is Collection<*>) JSONArray(it) else it }
    }

    fun length() = values.size
    fun put(value: Any?): JSONArray = apply { values += value }
    fun isNull(index: Int) = values.getOrNull(index).let { it == null || it === JSONObject.NULL }
    fun opt(index: Int): Any? = values.getOrNull(index)
    fun get(index: Int): Any = need(opt(index), index)
    fun optString(index: Int, fallback: String = ""): String = opt(index)?.toString() ?: fallback
    fun getString(index: Int): String = get(index).toString()
    fun optInt(index: Int, fallback: Int = 0): Int = number(opt(index))?.toInt() ?: fallback
    fun getInt(index: Int): Int = need(number(opt(index)), index).toInt()
    fun optLong(index: Int, fallback: Long = 0): Long = long(opt(index)) ?: fallback
    fun getLong(index: Int): Long = need(long(opt(index)), index)
    fun optDouble(index: Int, fallback: Double = Double.NaN): Double = number(opt(index))?.toDouble() ?: fallback
    fun getDouble(index: Int): Double = need(number(opt(index)), index).toDouble()
    fun optJSONObject(index: Int): JSONObject? = opt(index) as? JSONObject
    fun getJSONObject(index: Int): JSONObject = need(optJSONObject(index), index)
    fun optJSONArray(index: Int): JSONArray? = opt(index) as? JSONArray
    fun getJSONArray(index: Int): JSONArray = need(optJSONArray(index), index)
    override fun toString(): String = wrap(this).toString()
}
