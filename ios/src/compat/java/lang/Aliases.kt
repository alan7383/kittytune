package java.lang

typealias StringBuilder = kotlin.text.StringBuilder
typealias Character = kotlin.Character

object Integer { fun min(a: Int, b: Int) = minOf(a, b) }
object Long { fun bitCount(v: kotlin.Long) = v.countOneBits() }
