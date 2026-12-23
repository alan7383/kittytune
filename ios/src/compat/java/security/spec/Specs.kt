package java.security.spec

class MGF1ParameterSpec private constructor(val digestAlgorithm: String) { companion object { val SHA256 = MGF1ParameterSpec("SHA-256"); val SHA1 = MGF1ParameterSpec("SHA-1") } }
