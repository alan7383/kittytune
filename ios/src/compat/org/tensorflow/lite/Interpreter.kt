package org.tensorflow.lite

import java.io.File
import java.nio.ByteBuffer
import okhttp3.toByteArray
import okhttp3.toNSData

/** TensorFlow Lite's own C library, reached through the app's Swift side. */
class Interpreter(model: File, options: Options) {
    class Options {
        internal var threads = 2
        fun setNumThreads(value: Int) = apply { threads = value }
        /** The iOS library already uses it. */
        fun setUseXNNPACK(value: Boolean) = this
    }
    private val loaded = apple.Native.tools?.loadModel(model.path, options.threads) ?: throw IllegalArgumentException("The model could not be loaded")
    fun run(input: ByteBuffer, output: ByteBuffer) {
        input.rewind()
        val answer = loaded.run(ByteArray(input.remaining()).also { input.get(it) }.toNSData()) ?: throw IllegalStateException("The model could not run")
        output.put(answer.toByteArray())
    }
    fun close() = loaded.close()
}
