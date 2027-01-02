package compat

import android.app.ActivityManager
import com.alananasss.kittytune.ui.modifiers.calmFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class CalmTest {
    /** A song played on with the screen off, and what moves with it went on waking the processor thirty times a second. */
    @Test
    fun nothingMovesWhileTheAppIsNotOnScreen() = runBlocking {
        var frames = 0
        val moving = launch(Dispatchers.Default) { while (true) calmFrame(5) { frames++ } }
        try {
            delay(300); assertTrue(frames > 3)
            ActivityManager.onScreen.value = false
            delay(100); val then = frames
            delay(300); assertEquals(then, frames)
            ActivityManager.onScreen.value = true
            delay(300); assertTrue(frames > then)
        } finally { ActivityManager.onScreen.value = true; moving.cancel() }
    }
}
