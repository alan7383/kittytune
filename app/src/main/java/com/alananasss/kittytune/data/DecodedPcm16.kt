package com.alananasss.kittytune.data
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal fun decodedPcm16(buffer: ByteBuffer, offset: Int, size: Int): ByteBuffer =
    buffer.duplicate().order(ByteOrder.nativeOrder()).apply { limit(offset + size); position(offset) }
