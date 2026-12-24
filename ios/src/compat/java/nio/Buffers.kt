@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

package java.nio

class ByteOrder private constructor(private val name: String) {
    override fun toString() = name
    companion object {
        val LITTLE_ENDIAN = ByteOrder("LITTLE_ENDIAN")
        val BIG_ENDIAN = ByteOrder("BIG_ENDIAN")
        fun nativeOrder() = LITTLE_ENDIAN
    }
}
class BufferUnderflowException : RuntimeException()
class BufferOverflowException : RuntimeException()

@Suppress("UNCHECKED_CAST")
abstract class Buffer<Self : Buffer<Self>>(protected val capacity: Int) {
    protected var at = 0
    protected var end = capacity
    private var mark = -1
    fun capacity() = capacity
    fun position() = at
    fun position(n: Int): Self { require(n in 0..end); at = n; return this as Self }
    fun limit() = end
    fun limit(n: Int): Self { require(n in 0..capacity); end = n; if (at > n) at = n; return this as Self }
    fun remaining() = end - at
    fun hasRemaining() = at < end
    fun flip(): Self { end = at; at = 0; return this as Self }
    fun rewind(): Self { at = 0; return this as Self }
    fun clear(): Self { at = 0; end = capacity; return this as Self }
    fun mark(): Self { mark = at; return this as Self }
    fun reset(): Self { check(mark >= 0); at = mark; return this as Self }
    protected fun take(n: Int): Int { if (end - at < n) throw BufferUnderflowException(); return at.also { at += n } }
    protected fun room(n: Int): Int { if (end - at < n) throw BufferOverflowException(); return at.also { at += n } }
    protected fun check(index: Int, n: Int): Int { if (index < 0 || index + n > end) throw IndexOutOfBoundsException("$index of $end"); return index }
}

class ByteBuffer internal constructor(internal val data: ByteArray, internal val offset: Int, size: Int, private val readOnly: Boolean = false) : Buffer<ByteBuffer>(size) {
    private var little = false
    val isDirect get() = true
    val isReadOnly get() = readOnly
    fun order() = if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
    fun order(order: ByteOrder) = apply { little = order === ByteOrder.LITTLE_ENDIAN }
    fun hasArray() = !readOnly
    fun array() = data
    fun arrayOffset() = offset

    private fun load(i: Int, n: Int): Long {
        // Every sample of every effect goes through here: whole words, not bytes. The device itself is little-endian.
        val from = offset + i
        if (little) when (n) {
            2 -> return data.getShortAt(from).toLong()
            4 -> return data.getIntAt(from).toLong()
            8 -> return data.getLongAt(from)
        }
        var v = 0L
        if (little) for (k in n - 1 downTo 0) v = v shl 8 or (data[offset + i + k].toLong() and 0xff)
        else for (k in 0 until n) v = v shl 8 or (data[offset + i + k].toLong() and 0xff)
        return v
    }
    private fun store(i: Int, n: Int, v: Long): ByteBuffer {
        check(!readOnly) { "Read-only buffer" }
        val to = offset + i
        if (n == 1) { data[to] = v.toByte(); return this }
        if (little) when (n) {
            2 -> { data.setShortAt(to, v.toShort()); return this }
            4 -> { data.setIntAt(to, v.toInt()); return this }
            8 -> { data.setLongAt(to, v); return this }
        }
        for (k in 0 until n) data[to + k] = (v shr 8 * (if (little) k else n - 1 - k)).toByte()
        return this
    }

    fun get(): Byte = data[offset + take(1)]
    fun get(index: Int): Byte = data[offset + check(index, 1)]
    fun get(out: ByteArray, from: Int = 0, n: Int = out.size) = apply { val i = offset + take(n); data.copyInto(out, from, i, i + n) }
    fun getShort() = load(take(2), 2).toShort()
    fun getShort(index: Int) = load(check(index, 2), 2).toShort()
    fun getInt() = load(take(4), 4).toInt()
    fun getInt(index: Int) = load(check(index, 4), 4).toInt()
    fun getLong() = load(take(8), 8)
    fun getLong(index: Int) = load(check(index, 8), 8)
    fun getFloat() = Float.fromBits(getInt())
    fun getFloat(index: Int) = Float.fromBits(getInt(index))
    val short get() = getShort()
    val int get() = getInt()
    val long get() = getLong()
    val float get() = getFloat()

    fun put(b: Byte) = store(room(1), 1, b.toLong())
    fun put(index: Int, b: Byte) = store(check(index, 1), 1, b.toLong())
    fun put(from: ByteArray, start: Int = 0, n: Int = from.size) = apply { check(!readOnly); from.copyInto(data, offset + room(n), start, start + n) }
    fun put(from: ByteBuffer) = apply { val n = from.remaining(); check(!readOnly); val i = room(n); val s = from.offset + from.take(n); from.data.copyInto(data, offset + i, s, s + n) }
    fun putShort(v: Short) = store(room(2), 2, v.toLong())
    fun putShort(index: Int, v: Short) = store(check(index, 2), 2, v.toLong())
    fun putInt(v: Int) = store(room(4), 4, v.toLong())
    fun putInt(index: Int, v: Int) = store(check(index, 4), 4, v.toLong())
    fun putLong(v: Long) = store(room(8), 8, v)
    fun putLong(index: Int, v: Long) = store(check(index, 8), 8, v)
    fun putFloat(v: Float) = putInt(v.toRawBits())
    fun putFloat(index: Int, v: Float) = putInt(index, v.toRawBits())

    fun duplicate() = ByteBuffer(data, offset, capacity, readOnly).also { it.end = end; it.at = at }
    fun asReadOnlyBuffer() = ByteBuffer(data, offset, capacity, true).also { it.end = end; it.at = at }
    fun slice() = ByteBuffer(data, offset + at, remaining(), readOnly)
    fun compact() = apply { val n = remaining(); data.copyInto(data, offset, offset + at, offset + end); at = n; end = capacity }
    fun asShortBuffer() = ShortBuffer(slice().order(order()))
    fun asFloatBuffer() = FloatBuffer(slice().order(order()))

    companion object {
        fun allocate(n: Int) = ByteBuffer(ByteArray(n), 0, n)
        fun allocateDirect(n: Int) = allocate(n)
        fun wrap(data: ByteArray) = ByteBuffer(data, 0, data.size)
        fun wrap(data: ByteArray, offset: Int, length: Int) = wrap(data).also { it.limit(offset + length); it.position(offset) }
    }
}

class ShortBuffer internal constructor(private val bytes: ByteBuffer) : Buffer<ShortBuffer>(bytes.capacity() / 2) {
    fun get() = bytes.getShort(take(1) * 2)
    fun get(index: Int) = bytes.getShort(check(index, 1) * 2)
    fun get(out: ShortArray, from: Int = 0, n: Int = out.size) = apply { val i = take(n); for (k in 0 until n) out[from + k] = bytes.getShort((i + k) * 2) }
    fun put(v: Short) = apply { bytes.putShort(room(1) * 2, v) }
    fun put(from: ShortArray, start: Int = 0, n: Int = from.size) = apply { val i = room(n); for (k in 0 until n) bytes.putShort((i + k) * 2, from[start + k]) }
}

class FloatBuffer internal constructor(private val bytes: ByteBuffer) : Buffer<FloatBuffer>(bytes.capacity() / 4) {
    fun get() = bytes.getFloat(take(1) * 4)
    fun get(index: Int) = bytes.getFloat(check(index, 1) * 4)
    fun get(out: FloatArray, from: Int = 0, n: Int = out.size) = apply { val i = take(n); for (k in 0 until n) out[from + k] = bytes.getFloat((i + k) * 4) }
    fun put(v: Float) = apply { bytes.putFloat(room(1) * 4, v) }
    fun put(from: FloatArray, start: Int = 0, n: Int = from.size) = apply { val i = room(n); for (k in 0 until n) bytes.putFloat((i + k) * 4, from[start + k]) }
}
