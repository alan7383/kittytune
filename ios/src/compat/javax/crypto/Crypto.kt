package javax.crypto

import java.security.GeneralSecurityException
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import okio.ByteString.Companion.toByteString
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCAlgorithmBlowfish
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionECBMode
import platform.CoreCrypto.kCCSuccess
import platform.posix.size_tVar

class AEADBadTagException(message: String?) : GeneralSecurityException(message)
class BadPaddingException(message: String?) : GeneralSecurityException(message)
typealias SecretKey = SecretKeySpec

private fun crypt(encrypt: Boolean, algorithm: UInt, options: UInt, key: ByteArray, iv: ByteArray?, data: ByteArray): ByteArray {
    if (data.isEmpty()) return data
    val out = ByteArray(data.size + 16)
    val written = memScoped {
        val moved = alloc<size_tVar>()
        val status = key.usePinned { k -> data.usePinned { d -> out.usePinned { o -> (iv ?: ByteArray(16)).usePinned { i ->
            CCCrypt(if (encrypt) kCCEncrypt else kCCDecrypt, algorithm, options, k.addressOf(0), key.size.toULong(), if (iv == null) null else i.addressOf(0),
                d.addressOf(0), data.size.toULong(), o.addressOf(0), out.size.toULong(), moved.ptr)
        } } } }
        if (status != kCCSuccess) throw GeneralSecurityException("CCCrypt $status")
        moved.value.toInt()
    }
    return out.copyOf(written)
}

/**
 * The two ciphers the shared code asks for. CommonCrypto keeps GCM private, so its counter mode and
 * its authentication (NIST SP 800-38D) are built here on the system's AES.
 */
class Cipher private constructor(private val name: String) {
    private var encrypt = true
    private lateinit var key: ByteArray
    private lateinit var nonce: ByteArray
    private var tag = 16
    private val extra = okio.Buffer()
    val iv: ByteArray get() = nonce

    private var secret: java.security.PrivateKey? = null
    fun init(mode: Int, key: java.security.PrivateKey, spec: javax.crypto.spec.OAEPParameterSpec) {
        if (mode != DECRYPT_MODE || spec.digestAlgorithm != "SHA-256" || spec.mgf.digestAlgorithm != "SHA-256") throw GeneralSecurityException("Unsupported RSA use")
        secret = key
    }
    fun init(mode: Int, key: SecretKeySpec, spec: Any? = null) {
        encrypt = mode == ENCRYPT_MODE
        this.key = key.encoded
        extra.clear()
        nonce = when (spec) {
            is GCMParameterSpec -> { tag = spec.tLen / 8; spec.iv }
            is IvParameterSpec -> spec.iv
            else -> ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        }
    }
    fun updateAAD(data: ByteArray) { extra.write(data) }

    fun doFinal(data: ByteArray, offset: Int, length: Int, output: ByteArray, at: Int = 0): Int = doFinal(data, offset, length).let { it.copyInto(output, at); it.size }
    fun doFinal(data: ByteArray, offset: Int, length: Int): ByteArray = doFinal(data.copyOfRange(offset, offset + length))
    fun doFinal(data: ByteArray): ByteArray = when (name) {
        "AES/GCM/NoPadding" -> gcm(data)
        "Blowfish/CBC/NoPadding" -> crypt(encrypt, kCCAlgorithmBlowfish, 0u, key, nonce, data)
        "RSA/ECB/OAEPPadding" -> (secret ?: throw GeneralSecurityException("Not initialised")).decryptOaep(data)
        else -> throw GeneralSecurityException("No $name")
    }

    private fun gcm(data: ByteArray): ByteArray {
        val h = block(ByteArray(16))
        val aad = extra.copy().readByteArray()
        val start = if (nonce.size == 12) nonce + byteArrayOf(0, 0, 0, 1) else hash(h, byteArrayOf(), nonce)
        if (encrypt) return counter(start, data).let { it + seal(h, start, aad, it) }
        if (data.size < tag) throw AEADBadTagException("Too short")
        val sealed = data.copyOf(data.size - tag)
        if (!java.security.MessageDigest.isEqual(seal(h, start, aad, sealed), data.copyOfRange(sealed.size, data.size))) throw AEADBadTagException("Tag mismatch")
        return counter(start, sealed)
    }

    private fun block(b: ByteArray) = crypt(true, kCCAlgorithmAES, kCCOptionECBMode, key, null, b)
    private fun seal(h: ByteArray, start: ByteArray, aad: ByteArray, data: ByteArray): ByteArray {
        val s = hash(h, aad, data); val e = block(start)
        return ByteArray(tag) { (s[it].toInt() xor e[it].toInt()).toByte() }
    }

    private fun counter(start: ByteArray, data: ByteArray): ByteArray {
        if (data.isEmpty()) return data
        val blocks = ByteArray((data.size + 15) / 16 * 16); val c = start.copyOf()
        for (i in blocks.indices step 16) { var k = 15; while (k >= 12 && (++c[k]).toInt() == 0) k--; c.copyInto(blocks, i) }
        val stream = block(blocks)
        return ByteArray(data.size) { (data[it].toInt() xor stream[it].toInt()).toByte() }
    }

    private fun hash(h: ByteArray, aad: ByteArray, data: ByteArray): ByteArray {
        fun long(b: ByteArray, at: Int): Long { var v = 0L; for (k in 0 until 8) v = v shl 8 or (if (at + k < b.size) b[at + k].toLong() and 0xff else 0L); return v }
        val h1 = long(h, 0); val h0 = long(h, 8); var y1 = 0L; var y0 = 0L
        fun mix(a: Long, b: Long) {
            val x1 = y1 xor a; val x0 = y0 xor b; var v1 = h1; var v0 = h0; var z1 = 0L; var z0 = 0L
            for (i in 0 until 128) {
                val bit = if (i < 64) x1 ushr 63 - i else x0 ushr 127 - i
                val mask = -(bit and 1)
                z1 = z1 xor (v1 and mask); z0 = z0 xor (v0 and mask)
                val low = -(v0 and 1)
                v0 = v0 ushr 1 or (v1 shl 63); v1 = v1 ushr 1 xor (low and (0xe1L shl 56))
            }
            y1 = z1; y0 = z0
        }
        for (part in listOf(aad, data)) for (i in part.indices step 16) mix(long(part, i), long(part, i + 8))
        mix(aad.size * 8L, data.size * 8L)
        return ByteArray(16) { ((if (it < 8) y1 ushr 56 - 8 * it else y0 ushr 120 - 8 * it) and 0xff).toByte() }
    }

    companion object {
        const val ENCRYPT_MODE = 1
        const val DECRYPT_MODE = 2
        fun getInstance(name: String) = Cipher(name)
    }
}

class Mac private constructor(private val name: String) {
    private lateinit var key: SecretKeySpec
    fun init(key: SecretKeySpec) { this.key = key }
    fun doFinal(data: ByteArray): ByteArray = data.toByteString().let { d -> key.encoded.toByteString().let { k ->
        when (name) { "HmacSHA1" -> d.hmacSha1(k); "HmacSHA256" -> d.hmacSha256(k); "HmacSHA512" -> d.hmacSha512(k); else -> throw GeneralSecurityException("No $name") }
    } }.toByteArray()
    companion object { fun getInstance(name: String) = Mac(name) }
}
