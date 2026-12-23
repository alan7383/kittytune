@file:OptIn(kotlin.experimental.ExperimentalObjCName::class)

package apple

import kotlin.native.ObjCName
import platform.Foundation.NSData

/** The C libraries of the app (ios/app/Native), which its Swift side builds and hands over at start-up. */
@ObjCName("NativeTools", exact = true)
interface NativeTools {
    /** Opens ByeDPI's listening socket: its number, or below 0. */
    fun openBypass(args: List<String>): Int
    /** Serves [socket] until [stopBypass]; keeps the calling thread. */
    fun runBypass(socket: Int): Int
    fun stopBypass(socket: Int): Int
    fun loadModel(path: String, threads: Int): AiModel?
}

@ObjCName("AiModel", exact = true)
interface AiModel {
    /** One input and one output, both 32-bit floats; null when it could not run. */
    fun run(input: NSData): NSData?
    fun close()
}

object Native { var tools: NativeTools? = null }
