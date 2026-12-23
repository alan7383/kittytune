package org.tensorflow.lite

import java.io.File
import java.nio.ByteBuffer

/** The AI-voice model needs TensorFlow Lite, which is not in the iOS app yet: loading it says so. */
class Interpreter(model: File, options: Options) {
    class Options { fun setNumThreads(value: Int) = this
        fun setUseXNNPACK(value: Boolean) = this }
    init { throw UnsupportedOperationException("AI detection is not available on iOS yet") }
    fun run(input: ByteBuffer, output: ByteBuffer) = Unit
    fun close() = Unit
}
