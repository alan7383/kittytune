package com.alananasss.kittytune.data

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class FavoriteSnapshotReuseTest {
    @Test fun incrementalSaveMatchesFullJsonAndFallsBackOnEdits() {
        val file = File.createTempFile("likes", ".json")
        try {
            val cache = FavoriteSnapshot<String>()
            val sizes = mutableListOf<Int>()
            fun save(items: List<String>) {
                cache.save(file, items) { values, out ->
                    sizes.add(values.size)
                    out.write(values.joinToString(",", "[", "]") { "\"$it\"" })
                }
                assertEquals(items.joinToString(",", "[", "]") { "\"$it\"" }, file.readText())
            }
            save(listOf("é", "b"))
            save(listOf("c", "é", "b"))
            save(listOf("c", "é", "b"))
            save(listOf("d", "c", "a", "b"))
            save(listOf("b"))
            save(emptyList())
            assertEquals(listOf(2, 1, 4, 1, 0), sizes)
        } finally {
            file.delete()
        }
    }

    @Test fun insertionMatchesStableSortAcrossClockSkewAndImports() {
        for (old in listOf(listOf(3, 2, 1), listOf(2, 3, 1), emptyList())) {
            val tracks = old.map { it to "old" }
            for (time in 0..4) {
                val new = time to "new"
                assertEquals((listOf(new) + tracks).sortedByDescending { it.first },
                    insertLike(tracks, new) { it.first.toLong() })
            }
        }
    }
}
