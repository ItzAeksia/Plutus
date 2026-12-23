package io.github.itzaeksia.plutus.money

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * An exact amount, stored as a whole number of pence (or the smallest unit of another currency;
 * see [Currencies]).
 *
 * Design rules:
 * - No floating point anywhere. There is deliberately no constructor from Double.
 * - Arithmetic overflows throw rather than wrap.
 * - Any operation that can produce fractions of a penny requires an explicit [RoundingMode],
 *   so every rounding decision is visible at the call site.
 * - [toString] is redacted so amounts never leak into logs or crash reports by accident.
 *   Use [MoneyFormat] for display.
 */
@JvmInline
value class Money(val pence: Long) : Comparable<Money> {

    operator fun plus(other: Money): Money = Money(Math.addExact(pence, other.pence))

    operator fun minus(other: Money): Money = Money(Math.subtractExact(pence, other.pence))

    operator fun unaryMinus(): Money = Money(Math.negateExact(pence))

    operator fun times(multiplier: Int): Money = Money(Math.multiplyExact(pence, multiplier.toLong()))

    operator fun times(multiplier: Long): Money = Money(Math.multiplyExact(pence, multiplier))

    /** Multiplies by an arbitrary decimal (a rate, a percentage factor), rounding explicitly to whole pence. */
    fun times(multiplier: BigDecimal, rounding: RoundingMode): Money =
        fromPounds(toPounds().multiply(multiplier), rounding)

    /** Divides into whole pence with explicit rounding (e.g. annual figure to a monthly one). */
    fun div(divisor: Int, rounding: RoundingMode): Money {
        require(divisor != 0) { "Division by zero" }
        return Money(BigDecimal.valueOf(pence).divide(BigDecimal.valueOf(divisor.toLong()), 0, rounding).longValueExact())
    }

    /** Percentage of this amount, e.g. `percent(BigDecimal("20"), RoundingMode.DOWN)`. */
    fun percent(percentage: BigDecimal, rounding: RoundingMode): Money =
        times(percentage.movePointLeft(2), rounding)

    /** Exact value in pounds, scale 2. */
    fun toPounds(): BigDecimal = BigDecimal.valueOf(pence, 2)

    /** Whole pounds, truncated towards zero. */
    fun wholePounds(): Long = pence / 100

    /** Rounds down to whole pounds (towards negative infinity for negatives is never wanted, so towards zero). */
    fun truncatedToWholePounds(): Money = Money((pence / 100) * 100)

    val isZero: Boolean get() = pence == 0L
    val isNegative: Boolean get() = pence < 0L
    val isPositive: Boolean get() = pence > 0L

    fun abs(): Money = if (pence < 0) -this else this

    override fun compareTo(other: Money): Int = pence.compareTo(other.pence)

    /** Redacted on purpose. Never rely on toString for display. */
    override fun toString(): String = "Money(•••)"

    companion object {
        val ZERO = Money(0)

        fun ofPence(pence: Long): Money = Money(pence)

        fun ofPounds(pounds: Long): Money = Money(Math.multiplyExact(pounds, 100L))

        /** From an exact decimal amount of pounds. Throws if it has fractions of a penny. */
        fun fromPounds(pounds: BigDecimal): Money {
            val scaled = pounds.movePointRight(2)
            return try {
                Money(scaled.setScale(0, RoundingMode.UNNECESSARY).longValueExact())
            } catch (e: ArithmeticException) {
                throw IllegalArgumentException("Amount has fractions of a penny or is out of range", e)
            }
        }

        /** From a decimal amount of pounds, rounding to whole pence with an explicit mode. */
        fun fromPounds(pounds: BigDecimal, rounding: RoundingMode): Money =
            Money(pounds.movePointRight(2).setScale(0, rounding).longValueExact())

        /** Strict parse of a plain decimal like "1234.56", "-12.5" or "£1,234.56". Returns null if invalid. */
        fun parseOrNull(text: String): Money? = MoneyFormat.parseOrNull(text)
    }
}

fun Iterable<Money>.sum(): Money = fold(Money.ZERO) { acc, m -> acc + m }

inline fun <T> Iterable<T>.sumOfMoney(selector: (T) -> Money): Money =
    fold(Money.ZERO) { acc, item -> acc + selector(item) }
