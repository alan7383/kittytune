package com.alananasss.kittytune.data
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test
class BackupOutputTest {
    @Test(expected=IOException::class) fun missingDestinationFails() { writeBackupOutput(null,"{}") }
    @Test fun writesUtf8AndClosesDestination() {
        var closed=false
        val stream=object:ByteArrayOutputStream(){ override fun close(){ closed=true;super.close() } }
        writeBackupOutput(stream,"🎵")
        assertEquals("🎵",stream.toString("UTF-8")); assertTrue(closed)
    }
    @Test(expected=IOException::class) fun writeFailurePropagates() { writeBackupOutput(object:OutputStream(){ override fun write(b:Int){throw IOException("full")} },"{}") }
}
