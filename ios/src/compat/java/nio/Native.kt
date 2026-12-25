@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package java.nio

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.memcpy

// Kotlin's own readBytes and pointer[i] go one element at a time and may leave two objects behind for each: hundreds of
// thousands a second for a song, all of them for the memory collector to pick up.

internal fun CPointer<*>.copyBytes(count: Int): ByteArray = ByteArray(count).also { out -> if (count > 0) out.usePinned { memcpy(it.addressOf(0), this, count.convert()) } }

internal fun CPointer<*>.copyInto(target: FloatArray, count: Int) { require(count <= target.size); if (count > 0) target.usePinned { memcpy(it.addressOf(0), this, (count * 4).convert()) } }

internal fun FloatArray.copyTo(target: CPointer<*>, count: Int) { if (count > 0) usePinned { memcpy(target, it.addressOf(0), (count * 4).convert()) } }
