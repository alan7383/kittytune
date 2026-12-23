package java.security

import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import okhttp3.toByteArray
import okhttp3.toNSData
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Security.SecKeyCopyExternalRepresentation
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateDecryptedData
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyRef
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeRSA
import platform.Security.kSecKeyAlgorithmRSAEncryptionOAEPSHA256

/** As on the JVM: X.509 for the public key. */
class PublicKey internal constructor(val encoded: ByteArray)
class PrivateKey internal constructor(private val key: SecKeyRef) {
    /** OAEP with SHA-256 for both the digest and the mask. */
    @Suppress("UNCHECKED_CAST")
    internal fun decryptOaep(data: ByteArray): ByteArray = memScoped {
        val error = alloc<CFErrorRefVar>()
        val sealed = CFBridgingRetain(data.toNSData()) as CFDataRef?
        val plain = SecKeyCreateDecryptedData(key, kSecKeyAlgorithmRSAEncryptionOAEPSHA256, sealed, error.ptr)
        CFRelease(sealed)
        (CFBridgingRelease(plain ?: throw GeneralSecurityException("Cannot decrypt")) as NSData).toByteArray()
    }
}
class KeyPair internal constructor(val public: PublicKey, val private: PrivateKey)

class KeyPairGenerator private constructor() {
    private var bits = 2048
    fun initialize(size: Int) { bits = size }

    @Suppress("UNCHECKED_CAST")
    fun generateKeyPair(): KeyPair = memScoped {
        val wanted = CFBridgingRetain(mapOf<Any?, Any?>(CFBridgingRelease(platform.CoreFoundation.CFRetain(kSecAttrKeyType)) to CFBridgingRelease(platform.CoreFoundation.CFRetain(kSecAttrKeyTypeRSA)),
            CFBridgingRelease(platform.CoreFoundation.CFRetain(kSecAttrKeySizeInBits)) to bits)) as CFDictionaryRef?
        val error = alloc<CFErrorRefVar>()
        val secret = SecKeyCreateRandomKey(wanted, error.ptr) ?: throw GeneralSecurityException("Cannot make a key")
        CFRelease(wanted)
        val open = SecKeyCopyPublicKey(secret)
        val raw = (CFBridgingRelease(SecKeyCopyExternalRepresentation(open, error.ptr)) as NSData).toByteArray()
        CFRelease(open)
        KeyPair(PublicKey(x509(raw)), PrivateKey(secret))
    }

    /** iOS gives the bare PKCS#1 key; X.509 wraps it with its algorithm. */
    private fun x509(raw: ByteArray): ByteArray {
        fun part(tag: Int, body: ByteArray): ByteArray {
            val size = if (body.size < 128) byteArrayOf(body.size.toByte()) else if (body.size < 256) byteArrayOf(0x81.toByte(), body.size.toByte()) else byteArrayOf(0x82.toByte(), (body.size shr 8).toByte(), body.size.toByte())
            return byteArrayOf(tag.toByte()) + size + body
        }
        val rsa = byteArrayOf(0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00)
        return part(0x30, rsa + part(0x03, byteArrayOf(0) + raw))
    }
    companion object { fun getInstance(algorithm: String): KeyPairGenerator { if (algorithm != "RSA") throw NoSuchAlgorithmException(algorithm); return KeyPairGenerator() } }
}
