package com.alananasss.kittytune.ui.profile
import org.junit.Assert.*
import org.junit.Test
class LinkMetadataRequestsTest {
    @Test fun failuresCanRetryWithoutDuplicatingConcurrentRequests() {
        val r=LinkMetadataRequests();assertTrue(r.begin("a"));assertFalse(r.begin("a"));assertTrue(r.begin("b"));r.finish("a");assertTrue(r.begin("a"));assertFalse(r.begin("b"))
    }
    @Test fun transientFailureRetriesWhilePreviewRemainsOnScreen() = kotlinx.coroutines.runBlocking {
        val r=LinkMetadataRequests(); var attempts=0; val waits=mutableListOf<Long>()
        val value=r.retry(pause={ waits.add(it) }) { attempts++;if(attempts<3) throw java.io.IOException("offline");"preview" }
        assertEquals("preview",value);assertEquals(3,attempts);assertEquals(listOf(1000L,2000L),waits)
    }
    @Test fun cancellationIsNeverRetried() = kotlinx.coroutines.runBlocking {
        var attempts=0
        try { LinkMetadataRequests().retry(pause={fail("must not delay")}) { attempts++;throw kotlinx.coroutines.CancellationException() };fail("must cancel") }
        catch (_:kotlinx.coroutines.CancellationException) { assertEquals(1,attempts) }
    }
}
