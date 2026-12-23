package java.io

class StringWriter : Writer() {
    private val text = StringBuilder()
    override fun write(text: String) { this.text.append(text) }
    override fun toString() = text.toString()
}
class PrintWriter(private val out: Writer) : Writer() {
    override fun write(text: String) = out.write(text)
    fun println(text: String) = write(text + "\n")
    override fun flush() = out.flush()
}
fun Throwable.printStackTrace(out: PrintWriter) = out.write(stackTraceToString())
open class InterruptedIOException(message: String? = null) : IOException(message)
