package com.alananasss.kittytune.data.messages

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class MessageUpdatesTest {
    @Test fun `a burst longer than a page is read whole, newest first`() = runBlocking {
        val all = (70 downTo 1).map(Int::toString)
        val asked = mutableListOf<String?>()
        val result = collectUpdates(setOf("5"), { it }) { next ->
            asked += next
            val from = next?.toInt() ?: 0
            Page(all.drop(from).take(20), "${from + 20}")
        }
        assertEquals(all - "5", result)
        assertEquals(listOf(null, "20", "40", "60"), asked)
    }

    @Test fun `nothing new costs one page`() = runBlocking {
        var calls = 0
        assertEquals(emptyList<String>(), collectUpdates(setOf("a"), { s: String -> s }) { calls++; Page(listOf("a"), "more") })
        assertEquals(1, calls)
    }

    @Test fun `a server repeating its page does not loop`() = runBlocking {
        var calls = 0
        val result = collectUpdates(setOf("z"), { s: String -> s }) { calls++; Page(listOf("a", "b"), "more") }
        assertEquals(listOf("a", "b"), result)
        assertEquals(2, calls)
    }

    @Test fun `a dropped connection is tried again`() = runBlocking {
        var attempts = 0
        val waits = mutableListOf<Long>()
        assertEquals("preview", retryTransient(pause = { waits += it }) { if (++attempts < 3) throw IOException("offline"); "preview" })
        assertEquals(listOf(1000L, 2000L), waits)
    }

    @Test fun `cancellation is never retried`() = runBlocking {
        var attempts = 0
        try {
            retryTransient(pause = { fail("must not wait") }) { attempts++; throw CancellationException() }
            fail("must cancel")
        } catch (_: CancellationException) {
            assertEquals(1, attempts)
        }
    }
}
