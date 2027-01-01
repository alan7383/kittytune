package java.math

/** [unscaled] over ten to the power of [scale]: enough for amounts of money. */
class BigDecimal internal constructor(private val unscaled: Long, private val scale: Int) : Comparable<BigDecimal> {
    fun scale() = scale
    fun movePointRight(n: Int) = if (scale >= n) BigDecimal(unscaled, scale - n) else BigDecimal(unscaled * power(n - scale), 0)
    fun toInt(): Int = (unscaled / power(scale)).toInt()
    override fun compareTo(other: BigDecimal): Int = maxOf(scale, other.scale).let { (unscaled * power(it - scale)).compareTo(other.unscaled * power(it - other.scale)) }
    override fun equals(other: Any?) = other is BigDecimal && other.unscaled == unscaled && other.scale == scale
    override fun hashCode() = unscaled.hashCode() * 31 + scale
    private fun power(n: Int): Long { var p = 1L; repeat(n) { p *= 10 }; return p }
}
