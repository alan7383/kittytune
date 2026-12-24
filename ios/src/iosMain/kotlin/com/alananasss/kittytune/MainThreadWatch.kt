package com.alananasss.kittytune

import kotlin.concurrent.Volatile
import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSLog
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Says when the screen stood still, in development builds only: tools/ios/use.sh reads it. */
internal object MainThreadWatch {
    private const val HELD_MS = 250L
    @Volatile private var answered = true
    private var started = false

    @OptIn(ExperimentalNativeApi::class)
    fun start() {
        if (started || !Platform.isDebugBinary) return
        started = true
        Thread({
            while (true) {
                val asked = System.nanoTime()
                answered = false
                dispatch_async(dispatch_get_main_queue()) { answered = true }
                while (!answered) Thread.sleep(10)
                val held = (System.nanoTime() - asked) / 1_000_000
                if (held >= HELD_MS) NSLog("KittyTune main thread held $held ms")
                Thread.sleep(50)
            }
        }).start()
    }
}
