package com.alananasss.kittytune.data
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
class DecodedPcm16Test {
    @Test fun knownSamplesRetainTheirSignAndAmplitude() {
        val b=ByteBuffer.allocate(12).order(ByteOrder.nativeOrder())
        b.putShort(0,123);b.putShort(2,1);b.putShort(4,-32768);b.putShort(6,32767)
        b.position(8)
        val pcm=decodedPcm16(b,2,6)
        assertEquals(1,pcm.short.toInt());assertEquals(-32768,pcm.short.toInt());assertEquals(32767,pcm.short.toInt());assertFalse(pcm.hasRemaining())
        assertEquals(8,b.position())
    }
}
