package java.lang

class Process internal constructor(output: String) { val inputStream: java.io.InputStream = java.io.ByteArrayInputStream(output.encodeToByteArray()); fun destroy() = Unit; fun waitFor() = 0 }
