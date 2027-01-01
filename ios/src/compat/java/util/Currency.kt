package java.util

class Currency private constructor(val currencyCode: String) {
    companion object { fun getInstance(code: String) = if (code.length == 3) Currency(code) else throw IllegalArgumentException(code) }
}
