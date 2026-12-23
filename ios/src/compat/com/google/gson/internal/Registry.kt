package com.google.gson.internal

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.lang.Class
import java.lang.reflect.Type
import kotlin.reflect.KClass
import kotlin.reflect.KType

/** A type with its arguments, which Kotlin/Native cannot rebuild from a class alone. */
data class JType(val kotlin: KClass<*>, val args: List<JType> = emptyList()) : Type

fun KType.toJType(): JType = JType(classifier as? KClass<*> ?: Any::class, arguments.map { it.type?.toJType() ?: JType(Any::class) })

fun Type.toJType(): JType = when (this) {
    is JType -> this
    is java.lang.Class<*> -> JType(kotlin, args)
    else -> error("Unknown type $this")
}

class Model(
    val adapter: Any?,
    val read: (JsonObject, Gson, List<JType>) -> Any,
    val write: (Any, Gson, List<JType>) -> List<Pair<String, JsonElement>>,
)

internal val models = HashMap<KClass<*>, Model>()
internal val enums = HashMap<KClass<*>, List<Pair<String, Any>>>()
internal val apis = HashMap<KClass<*>, (retrofit2.Retrofit) -> Any>()

fun registerModel(type: KClass<*>, adapter: Any?, read: (JsonObject, Gson, List<JType>) -> Any, write: (Any, Gson, List<JType>) -> List<Pair<String, JsonElement>>) {
    models[type] = Model(adapter, read, write)
}
fun registerEnum(type: KClass<*>, entries: List<Pair<String, Any>>) { enums[type] = entries }
fun registerApi(type: KClass<*>, create: (retrofit2.Retrofit) -> Any) { apis[type] = create }

/** What a field gets when the JSON lacks it. Gson leaves null in non-null fields; an empty value is safer. */
fun missing(type: JType): Any = when (type.kotlin) {
    Boolean::class -> false
    Int::class -> 0
    Long::class -> 0L
    Double::class -> 0.0
    Float::class -> 0f
    String::class -> ""
    List::class, Collection::class -> emptyList<Any?>()
    Set::class -> emptySet<Any?>()
    Map::class -> emptyMap<Any?, Any?>()
    JsonObject::class -> JsonObject()
    else -> enums[type.kotlin]?.first()?.second
        ?: models[type.kotlin]?.read?.invoke(JsonObject(), Gson(), type.args)
        ?: throw com.google.gson.JsonParseException("Missing ${type.kotlin.simpleName}")
}
