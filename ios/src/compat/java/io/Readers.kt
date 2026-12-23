package java.io

abstract class Reader : Closeable {
    abstract fun readText(): String
    override fun close() = Unit
}

class StringReader(private val text: String) : Reader() { override fun readText() = text }
class InputStreamReader(private val input: InputStream, charset: kotlin.text.Charset = Charsets.UTF_8) : Reader() {
    override fun readText() = input.readBytes().decodeToString()
    override fun close() = input.close()
}
class BufferedWriter(private val out: Writer, size: Int = 8192) : Writer() {
    private val held = StringBuilder()
    private val limit = size
    override fun write(text: String) { held.append(text); if (held.length >= limit) push() }
    private fun push() { if (held.isNotEmpty()) { out.write(held.toString()); held.clear() } }
    fun newLine() = write("\n")
    override fun flush() { push(); out.flush() }
    override fun close() { push(); out.close() }
}

class BufferedReader(private val reader: Reader, size: Int = 8192) : Reader() {
    private val lines by lazy { reader.readText().removeSuffix("\n").lineSequence().iterator() }
    override fun readText() = reader.readText()
    fun readLine(): String? = if (lines.hasNext()) lines.next() else null
    override fun close() = reader.close()
}

abstract class Writer : Closeable {
    // Each is written with the other: a subclass overrides whichever suits it.
    open fun write(text: String): Unit = write(text.toCharArray(), 0, text.length)
    open fun write(chars: CharArray, offset: Int, length: Int): Unit = write(chars.concatToString(offset, offset + length))
    open fun flush() = Unit
    override fun close() = Unit
}

class OutputStreamWriter(private val out: OutputStream, charset: kotlin.text.Charset = Charsets.UTF_8) : Writer() {
    override fun write(text: String) = out.write(text.encodeToByteArray())
    override fun flush() = out.flush()
    override fun close() = out.close()
}

class FileReader(file: File) : Reader() {
    private val input = FileInputStream(file)
    override fun readText() = input.readBytes().decodeToString()
    override fun close() = input.close()
}
