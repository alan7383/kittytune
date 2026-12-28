package com.alananasss.kittytune.data.network

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.GenericArrayType
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType

/** Release builds rename classes: one read from JSON without a keep rule only fails there, as the inbox did. */
class ReleaseRulesTest {
    private val ours = "com.alananasss.kittytune."

    private fun classesIn(type: Type?, found: MutableSet<Class<*>>) {
        when (type) {
            is ParameterizedType -> { classesIn(type.rawType, found); type.actualTypeArguments.forEach { classesIn(it, found) } }
            is WildcardType -> (type.lowerBounds + type.upperBounds).forEach { classesIn(it, found) }
            is GenericArrayType -> classesIn(type.genericComponentType, found)
            is Class<*> -> when {
                type.isArray -> classesIn(type.componentType, found)
                type.name.startsWith(ours) && found.add(type) -> type.declaredFields.forEach { classesIn(it.genericType, found) }
            }
        }
    }

    @Test
    fun whatIsReadFromJsonIsKeptInReleaseBuilds() {
        val rules = listOf("proguard-rules.pro", "app/proguard-rules.pro").map(::File).first { it.exists() }.readLines()
        val kept = rules.mapNotNull { Regex("""^-keep class (com\.alananasss\.kittytune\.[\w.]+)\.\*\* \{ \*; }""").find(it)?.groupValues?.get(1) }
        val keptAlone = rules.mapNotNull { Regex("""^-keep class (com\.alananasss\.kittytune\.[\w.]+) \{ \*; }""").find(it)?.groupValues?.get(1) }.toSet()
        val found = mutableSetOf<Class<*>>()
        SoundCloudApi::class.java.methods.forEach { method -> method.genericParameterTypes.forEach { classesIn(it, found) } }
        // The backup file is read back by other versions, and by the desktop app.
        classesIn(com.alananasss.kittytune.data.FullBackupData::class.java, found)
        assertTrue(found.any { it.simpleName == "ApiConversation" })
        val renamed = found.map { it.name }.filterNot { name -> name in keptAlone || kept.any { name.startsWith("$it.") } }
        assertTrue("No keep rule in proguard-rules.pro for $renamed", renamed.isEmpty())
    }
}
