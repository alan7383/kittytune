package com.google.gson.reflect

import com.google.gson.internal.toJType
import java.lang.reflect.Type
import kotlin.reflect.typeOf

/** What `object : TypeToken<T>() {}.type` becomes in build/ported: no subclass keeps its arguments here. */
inline fun <reified T> typeToken(): Type = typeOf<T>().toJType()

/** What `Array<T>::class.java` becomes: here the class alone does not know its elements. */
@Suppress("UNCHECKED_CAST")
inline fun <reified T : Any> arrayClass(): java.lang.Class<Array<T>> =
    java.lang.Class(Array::class as kotlin.reflect.KClass<Array<T>>, listOf(typeOf<T>().toJType()))

/** Only so that the import still names something. */
class TypeToken<T> private constructor()
