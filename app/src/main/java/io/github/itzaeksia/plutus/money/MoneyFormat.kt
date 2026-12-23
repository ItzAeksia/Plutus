package io.github.itzaeksia.plutus.money

import java.math.BigDecimal

/**
 * Display and parsing for [Money]. UK conventions only: "£1,234.56", negatives as "−£12.00"
 * (true minus sign, which screen readers announce correctly).
 */
object MoneyFormat {

    private const val MINUS = '−'

    /** "£1,234.56" / "−£1,234.56". */
    fun format(money: Money, showPlusSign: Boolean = false): String {
        val sign = when {
            money.isNegative -> MINUS.toString()
            showPlusSign && money.isPositive -> "+"
            else -> ""
        }
        return sign + "£" + groupedPounds(money) + "." + penceDigits(money)
    }

    /** "£1,235" — whole pounds, for compact chart labels. Rounds half up. */
    fun formatWholePounds(money: Money): String {
        val pounds = money.toPounds().setScale(0, java.math.RoundingMode.HALF_UP).abs().toBigInteger().toString()
        val sign = if (money.isNegative) MINUS.toString() else ""
        return sign + "£" + group(pounds)
    }

    /**
     * Spoken form for accessibility labels, e.g. "241 pounds 30", "minus 12 pounds", "1 pound 1 penny".
     * Screen readers read "£241.30" inconsistently, so money gets an explicit content description.
     */
    fun spoken(money: Money): String {
        val absPence = if (money.pence == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(money.pence)
        val pounds = absPence / 100
        val pence = absPence % 100
        val parts = buildList {
            if (pounds != 0L || pence == 0L) add("$pounds ${if (pounds == 1L) "pound" else "pounds"}")
            if (pence != 0L) {
                add(if (pounds == 0L) "$pence ${if (pence == 1L) "penny" else "pence"}" else "$pence")
            }
        }
        val text = parts.joinToString(" ")
        return if (money.isNegative) "minus $text" else text
    }

    /**
     * Strict parser for clean user input or normalised text: optional sign, optional "£",
     * optional thousands separators in correct positions, at most two decimal places.
     * Text read from a receipt photo needs cleaning before it gets here.
     */
    fun parseOrNull(text: String): Money? {
        var s = text.trim()
        if (s.isEmpty()) return null
        var negative = false
        if (s.first() == '-' || s.first() == MINUS) {
            negative = true
            s = s.substring(1).trimStart()
        }
        if (s.startsWith("£")) s = s.substring(1).trimStart()
        if (!negative && (s.startsWith("-") || s.startsWith(MINUS.toString()))) {
            negative = true
            s = s.substring(1).trimStart()
        }
        if (!PATTERN.matches(s)) return null
        val digits = s.replace(",", "")
        val value = try {
            BigDecimal(digits)
        } catch (e: NumberFormatException) {
            return null
        }
        val money = try {
            Money.fromPounds(value)
        } catch (e: IllegalArgumentException) {
            return null
        }
        return if (negative) -money else money
    }

    // Digits with either no separators or correctly grouped thousands; up to 2 decimals.
    private val PATTERN = Regex("""^(\d+|\d{1,3}(,\d{3})+)(\.\d{1,2})?$""")

    private fun groupedPounds(money: Money): String {
        val abs = money.toPounds().abs()
        return group(abs.toBigInteger().toString())
    }

    private fun penceDigits(money: Money): String {
        val pence = money.toPounds().abs().remainder(BigDecimal.ONE).movePointRight(2).toInt()
        return pence.toString().padStart(2, '0')
    }

    private fun group(digits: String): String =
        digits.reversed().chunked(3).joinToString(",").reversed()
}
