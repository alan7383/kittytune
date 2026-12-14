package com.alananasss.kittytune.data
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
class PendingScanRequestsTest {
    @Test fun requestsBeforeAndAfterCompletionAreNeverLost() {
        val q=PendingScanRequests()
        assertTrue(q.request());assertFalse(q.request());assertTrue(q.complete());assertFalse(q.complete());assertTrue(q.request());assertFalse(q.complete())
    }
    @Test fun racingCompletionEitherKeepsWorkerOrStartsReplacement() {
        repeat(200) {
            val q=PendingScanRequests();q.request()
            val gate=CountDownLatch(1);var started=false
            val t=Thread { gate.await();started=q.request() };t.start();gate.countDown()
            val keep=q.complete();t.join()
            assertTrue("request lost",keep || started || q.complete())
        }
    }
}
