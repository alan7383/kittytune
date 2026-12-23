package java.io

class DataInputStream(private val input: InputStream) : InputStream() {
    override fun read() = input.read()
    override fun read(buffer: ByteArray, offset: Int, length: Int) = input.read(buffer, offset, length)
    override fun close() = input.close()
    fun readFully(bytes: ByteArray) { var n = 0; while (n < bytes.size) { val got = input.read(bytes, n, bytes.size - n); if (got < 0) throw EOFException(); n += got } }
    private fun big(size: Int): Long = ByteArray(size).also(::readFully).fold(0L) { n, b -> n shl 8 or (b.toLong() and 0xff) }
    fun readByte() = big(1).toByte()
    fun readBoolean() = big(1) != 0L
    fun readShort() = big(2).toShort()
    fun readInt() = big(4).toInt()
    fun readLong() = big(8)
    fun readFloat() = Float.fromBits(readInt())
    fun readDouble() = Double.fromBits(readLong())
}

class DataOutputStream(private val out: OutputStream) : OutputStream() {
    override fun write(byte: Int) = out.write(byte)
    override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
    override fun flush() = out.flush()
    override fun close() = out.close()
    private fun big(v: Long, size: Int) = out.write(ByteArray(size) { (v shr 8 * (size - 1 - it)).toByte() })
    fun writeByte(v: Int) = big(v.toLong(), 1)
    fun writeBoolean(v: Boolean) = big(if (v) 1 else 0, 1)
    fun writeShort(v: Int) = big(v.toLong(), 2)
    fun writeInt(v: Int) = big(v.toLong(), 4)
    fun writeLong(v: Long) = big(v, 8)
    fun writeFloat(v: Float) = writeInt(v.toRawBits())
    fun writeDouble(v: Double) = writeLong(v.toRawBits())
}
