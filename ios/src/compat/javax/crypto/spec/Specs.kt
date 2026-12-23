package javax.crypto.spec

class SecretKeySpec(val encoded: ByteArray, val algorithm: String)
class IvParameterSpec(val iv: ByteArray)
class GCMParameterSpec(val tLen: Int, val iv: ByteArray)
