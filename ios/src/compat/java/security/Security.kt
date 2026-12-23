package java.security

import okio.Buffer
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned

open class GeneralSecurityException(message: String?) : Exception(message)
class NoSuchAlgorithmException(message: String?) : GeneralSecurityException(message)

class MessageDigest private constructor(private val algorithm: String) {
    private val buffer = Buffer()
    fun update(bytes: ByteArray) { buffer.write(bytes) }
    fun update(bytes: ByteArray, offset: Int, length: Int) { buffer.write(bytes, offset, length) }
    fun update(byte: Byte) { buffer.writeByte(byte.toInt()) }
    fun reset() = buffer.clear()
    fun digest(): ByteArray = when (algorithm) {
        "MD5" -> buffer.md5(); "SHA-1", "SHA1" -> buffer.sha1(); "SHA-256" -> buffer.sha256(); "SHA-512" -> buffer.sha512()
        else -> throw NoSuchAlgorithmException(algorithm)
    }.toByteArray().also { reset() }
    fun digest(bytes: ByteArray): ByteArray { update(bytes); return digest() }

    companion object {
        fun getInstance(algorithm: String) = MessageDigest(algorithm.uppercase())
        fun isEqual(a: ByteArray?, b: ByteArray?): Boolean {
            if (a == null || b == null) return a === b
            var difference = a.size xor b.size
            for (i in 0 until minOf(a.size, b.size)) difference = difference or (a[i].toInt() xor b[i].toInt())
            return difference == 0
        }
    }
}

class SecureRandom {
    fun nextBytes(bytes: ByteArray) {
        if (bytes.isNotEmpty()) check(bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, bytes.size.toULong(), it.addressOf(0)) } == 0) { "No secure randomness" }
    }
    fun nextInt(): Int = ByteArray(4).also(::nextBytes).fold(0) { n, b -> n shl 8 or (b.toInt() and 0xff) }
    fun nextInt(bound: Int): Int { while (true) { val n = nextInt() and Int.MAX_VALUE; val r = n % bound; if (n - r + (bound - 1) >= 0) return r } }
    fun nextLong(): Long = nextInt().toLong() shl 32 or (nextInt().toLong() and 0xffffffffL)
}
