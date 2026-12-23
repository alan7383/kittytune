package kotlin.io

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.Writer

/** A member of okio on the JVM. */
fun okio.BufferedSource.inputStream(): java.io.InputStream { val source = this; return object : java.io.InputStream() {
    override fun read() = if (source.exhausted()) -1 else source.readByte().toInt() and 0xff
    override fun read(buffer: ByteArray, offset: Int, length: Int) = source.read(buffer, offset, length)
    override fun close() = source.close()
} }
fun File.inputStream() = FileInputStream(this)
fun File.outputStream() = FileOutputStream(this)
fun InputStream.bufferedReader(charset: kotlin.text.Charset = Charsets.UTF_8) = BufferedReader(InputStreamReader(this))
fun File.bufferedReader(charset: kotlin.text.Charset = Charsets.UTF_8) = inputStream().bufferedReader()
fun File.reader(charset: kotlin.text.Charset = Charsets.UTF_8): Reader = InputStreamReader(inputStream())
fun File.writer(charset: kotlin.text.Charset = Charsets.UTF_8): Writer = OutputStreamWriter(outputStream())
fun File.bufferedWriter(charset: kotlin.text.Charset = Charsets.UTF_8) = BufferedWriter(writer())
fun java.io.OutputStream.writer(charset: kotlin.text.Charset = Charsets.UTF_8): Writer = OutputStreamWriter(this)
fun java.io.OutputStream.bufferedWriter(charset: kotlin.text.Charset = Charsets.UTF_8) = BufferedWriter(writer())
fun Reader.forEachLine(action: (String) -> Unit) = readText().removeSuffix("\n").lineSequence().forEach(action)
fun <T> Reader.useLines(block: (Sequence<String>) -> T): T = use { block(it.readText().removeSuffix("\n").lineSequence()) }
fun <T> File.useLines(block: (Sequence<String>) -> T): T = FileInputStream(this).bufferedReader().useLines(block)
fun File.forEachLine(action: (String) -> Unit) = readLines().forEach(action)
fun createTempFile(prefix: String = "tmp", suffix: String? = null, directory: File? = null): File = File.createTempFile(prefix, suffix, directory)
fun okio.Path.startsWith(other: okio.Path): Boolean = segments.size >= other.segments.size && root == other.root && segments.subList(0, other.segments.size) == other.segments
fun java.io.InputStream.buffered(size: Int = 8192) = java.io.BufferedInputStream(this, size)
fun java.io.OutputStream.buffered(size: Int = 8192): java.io.OutputStream = this

fun File.walkTopDown(): Sequence<File> = sequence { yield(this@walkTopDown); if (isDirectory) listFiles().orEmpty().forEach { yieldAll(it.walkTopDown()) } }

const val DEFAULT_BUFFER_SIZE = 8 * 1024
