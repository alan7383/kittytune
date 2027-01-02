package compat

import androidx.media3.exoplayer.source.Bursts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class BurstsTest {
    /** Full at six, it stays quiet until two are left, then fills up again at once. */
    @Test fun restsUntilLittleIsLeft() = runBlocking {
        val bursts = Bursts({ 6 }, 2); var fetched = 0
        val download = launch(start = CoroutineStart.UNDISPATCHED) { while (true) { fetched++; bursts.got(1) } }
        assertEquals(6, fetched)
        repeat(3) { bursts.took(1); yield(); yield(); assertEquals(6, fetched) }
        bursts.took(1); yield(); yield(); assertEquals(10, fetched)
        download.cancel()
    }

    /** One thread reads what another downloads, and neither ever waits for the other for good. */
    @Test fun neverGetsStuck() = runBlocking {
        val bursts = Bursts({ 48 }, 10); val pieces = kotlinx.coroutines.channels.Channel<Int>(48); var read = 0
        withTimeout(20_000) {
            launch(Dispatchers.Default) { repeat(20_000) { pieces.send(it); bursts.got(1) }; pieces.close() }
            for (piece in pieces) { assertEquals(read++, piece); bursts.took(1) }
        }
        assertTrue(read == 20_000)
    }
}
