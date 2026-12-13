package com.alananasss.kittytune.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VerifiedMediaCopyTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun verifiesBytesAfterClosingOutputAndKeepsSource() {
        val source = temp.newFile().apply { writeBytes(ByteArray(140000) { (it % 251).toByte() }) }
        var closed = false
        val output = object:ByteArrayOutputStream() { override fun close() { closed=true;super.close() } }
        val result = copyMediaVerified(source, {output}, { assertTrue(closed);ByteArrayInputStream(output.toByteArray()) })
        assertEquals(140000L,result.size);assertEquals(fingerprint(source.inputStream()),result);assertTrue(source.exists())
    }
    @Test fun corruptCopyNeverDeletesOriginal() {
        val source=temp.newFile().apply { writeText("original") }
        try { copyMediaVerified(source,{ByteArrayOutputStream()},{ByteArrayInputStream("corrupt!".toByteArray())});fail("must reject") }
        catch (_:IllegalStateException) { assertEquals("original",source.readText()) }
    }
    @Test fun fullDestinationNeverDeletesOriginal() {
        val source=temp.newFile().apply { writeText("original") }
        try { copyMediaVerified(source,{object:OutputStream(){override fun write(b:Int){throw IOException("full")}}},{error("must not verify incomplete copy")});fail("must reject") }
        catch (_:IOException) { assertEquals("original",source.readText()) }
    }
    @Test fun missingSourceNeverOpensDestination() {
        val source=java.io.File(temp.root,"missing")
        try { copyMediaVerified(source,{error("must not write")},{error("must not read")});fail("must reject") }
        catch (_:IllegalArgumentException) { assertFalse(source.exists()) }
    }
}
