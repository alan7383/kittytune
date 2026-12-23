package javax.crypto.spec

class SecretKeySpec(val encoded: ByteArray, val algorithm: String)
class IvParameterSpec(val iv: ByteArray)
class GCMParameterSpec(val tLen: Int, val iv: ByteArray)
class OAEPParameterSpec(val digestAlgorithm: String, val mgfAlgorithm: String, val mgf: java.security.spec.MGF1ParameterSpec, val source: PSource)
open class PSource { class PSpecified private constructor() : PSource() { companion object { val DEFAULT = PSpecified() } } }
