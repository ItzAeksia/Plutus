package io.github.itzaeksia.plutus.money

import java.math.BigDecimal
import java.math.RoundingMode

/** A currency Plutus can show. [digits] is how many decimal places it uses: 2 for pounds, 0 for yen. */
data class CurrencyInfo(val code: String, val symbol: String, val name: String, val digits: Int = 2)

/**
 * Currencies, and amounts written in them. Nothing is ever converted from one to another: rates change
 * daily and Plutus has no internet access, so each currency keeps its own totals.
 */
object Currencies {
    const val DEFAULT = "GBP"

    /** The largest amount one payment can be, which keeps every total far away from overflowing. */
    val LARGEST: Money = Money(1_000_000_000_00)

    val all = listOf(
        CurrencyInfo("GBP", "£", "British pound"),
        CurrencyInfo("EUR", "€", "Euro"),
        CurrencyInfo("USD", "$", "US dollar"),
        CurrencyInfo("AUD", "A$", "Australian dollar"),
        CurrencyInfo("CAD", "C$", "Canadian dollar"),
        CurrencyInfo("CHF", "CHF ", "Swiss franc"),
        CurrencyInfo("CZK", "CZK ", "Czech koruna"),
        CurrencyInfo("DKK", "DKK ", "Danish krone"),
        CurrencyInfo("HKD", "HK$", "Hong Kong dollar"),
        CurrencyInfo("INR", "₹", "Indian rupee"),
        CurrencyInfo("JPY", "JP¥", "Japanese yen", digits = 0),
        CurrencyInfo("NOK", "NOK ", "Norwegian krone"),
        CurrencyInfo("NZD", "NZ$", "New Zealand dollar"),
        CurrencyInfo("PLN", "PLN ", "Polish zloty"),
        CurrencyInfo("SEK", "SEK ", "Swedish krona"),
        CurrencyInfo("SGD", "S$", "Singapore dollar"),
        CurrencyInfo("TRY", "TRY ", "Turkish lira"),
        CurrencyInfo("ZAR", "R", "South African rand"),
    )
    private val byCode = all.associateBy { it.code }

    fun of(code: String): CurrencyInfo = byCode[code] ?: CurrencyInfo(code, "$code ", code)

    /** "£1,234.56", "€9.99", "JP¥1,500". */
    fun format(amount: Money, code: String): String {
        val currency = of(code)
        if (currency.code == DEFAULT) return MoneyFormat.format(amount)
        val value = BigDecimal.valueOf(amount.pence, currency.digits).abs()
        val whole = value.toBigInteger().toString().reversed().chunked(3).joinToString(",").reversed()
        val fraction = if (currency.digits == 0) "" else "." + value.setScale(currency.digits).toPlainString().substringAfter('.')
        return (if (amount.isNegative) "−" else "") + currency.symbol + whole + fraction
    }

    /** The bare number, for putting back into a text box: "1234.56". */
    fun plain(amount: Money, code: String): String = BigDecimal.valueOf(amount.pence, of(code).digits).toPlainString()

    /**
     * Reads an amount someone typed. Allows the currency's symbol, spaces and thousands commas. Returns null
     * for anything unclear, including "9,99", which could mean 9.99 or 999.
     */
    fun parse(text: String, code: String): Money? {
        val currency = of(code)
        var s = text.trim().removePrefix(currency.symbol.trim()).trim()
        if (s.startsWith(".")) s = "0$s"
        s = s.removeSuffix(".")
        if (!PATTERN.matches(s)) return null
        val value = BigDecimal(s.replace(",", ""))
        val minor = value.movePointRight(currency.digits)
        val whole = try {
            minor.setScale(0, RoundingMode.UNNECESSARY)
        } catch (e: ArithmeticException) {
            return null
        }
        if (whole > BigDecimal.valueOf(LARGEST.pence)) return null
        return Money(whole.longValueExact())
    }

    private val PATTERN = Regex("""^(\d+|\d{1,3}(,\d{3})+)(\.\d+)?$""")
}
