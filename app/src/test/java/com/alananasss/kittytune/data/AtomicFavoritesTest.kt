package com.alananasss.kittytune.data

import org.junit.Assert.*
import org.junit.Test

class AtomicFavoritesTest {
    @Test fun failedSerializationPreservesOldFile() {
        val file = java.io.File.createTempFile("likes", ".json")
        try {
            file.writeText("old")
            assertThrows(java.io.IOException::class.java) {
                writeFavoritesAtomically(file) { it.write("partial"); throw java.io.IOException() }
            }
            assertEquals("old", file.readText())
            writeFavoritesAtomically(file) { it.write("new") }
            assertEquals("new", file.readText())
            assertFalse(java.io.File(file.path + ".tmp").exists())
        } finally {
            file.delete()
        }
    }
}
