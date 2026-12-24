package io.github.itzaeksia.plutus.bank

import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.time.DateTimeException
import java.time.LocalDate

/** One line of a statement. Money that left is negative. */
data class BankLine(val date: LocalDate, val name: String, val money: Money, val currency: String)

/** Which column holds what, counted from 0. Either [amount] is set, or [moneyOut]. */
data class Columns(
    val date: Int,
    val name: Int,
    val amount: Int? = null,
    val moneyOut: Int? = null,
    val moneyIn: Int? = null,
    val currency: Int? = null,
    /** Says whether a payment went through, in files that list ones that didn't. */
    val state: Int? = null,
    val firstRow: Int = 0,
    val monthFirst: Boolean = false,
    /** Card statements often write spending as a plain number and payments to the card with a minus. */
    val outIsPositive: Boolean = false,
    val fileCurrency: String? = null,
)

/**
 * Reads the CSV files banks export. There's no list of banks: the columns are found from their headings, or
 * from what's in them when there are none, so a bank nobody has tried still works. What it settles on is
 * shown to the person, who can change it.
 */
object BankFile {
    private const val HEADER_WITHIN = 25

    /** Banks write UTF-8, UTF-16 or the old Windows encoding, and none of them say which. */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() || bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())) return String(bytes, Charsets.UTF_16)
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
        return text.removePrefix("\uFEFF")
    }

    fun rows(text: String): List<List<String>> {
        // The separator is whichever one splits the most lines. A comma wins a tie.
        val sample = text.lineSequence().filter { it.isNotBlank() }.take(40).toList()
        val separator = listOf(',', ';', '\t', '|').maxByOrNull { mark -> sample.count { line -> line.count { it == mark } >= 2 } } ?: ','
        return split(text, separator).filter { row -> row.any { it.isNotBlank() } }
    }

    private fun split(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() {
            // A quote mark in front stops spreadsheets dropping the noughts from sort codes.
            row += cell.toString().trim().removePrefix("'")
            cell.clear()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isBlank() -> { cell.clear(); quoted = true }
                c == separator -> endCell()
                c == '\n' || c == '\r' -> { endCell(); rows += row; row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        endCell()
        rows += row
        return rows
    }

    /** The heading without case, spaces, or what's in brackets: "Paid out (£)" is "paidout". */
    private fun plain(heading: String) = heading.lowercase().replace(Regex("""\(.*?\)"""), "").filter { it.isLetter() }

    // Best first. A file can have several that fit, such as Monzo's Name and Description.
    private val DATES = listOf("transactiondate", "date", "starteddate", "completeddate", "created", "dateposted", "posteddate", "postingdate", "bookingdate", "valuedate", "processeddate", "createdon")
    private val NAMES = listOf(
        "counterparty", "counterpartyname", "name", "merchantname", "merchant", "payee", "payeename", "merchantdescription", "transactiondescription", "description",
        "details", "transactiondetails", "paymentdetails", "narrative", "transactionnarrative", "particulars", "memo", "reference", "transaction", "appearsonyourstatementas",
    )
    private val AMOUNTS = listOf("amount", "value", "transactionamount", "debitcredit", "creditdebit", "gross", "billingamount", "amountgbp", "net", "sum")
    private val OUT = listOf("paidout", "moneyout", "debit", "debitamount", "debits", "withdrawal", "withdrawals", "payments", "out", "amountout", "spent", "outgoing")
    private val IN = listOf("paidin", "moneyin", "credit", "creditamount", "credits", "deposit", "deposits", "receipts", "in", "amountin", "received", "incoming")
    private val CURRENCY = listOf("currency", "accountcurrency", "transactioncurrency", "sourcecurrency")
    private val STATE = listOf("state", "status")
    private val FAILED = listOf("revert", "declin", "fail", "cancel", "reject")

    /** Works out the layout, or null if it doesn't look like a statement. */
    fun columns(rows: List<List<String>>): Columns? {
        val found = fromHeadings(rows) ?: fromContents(rows) ?: return null
        val dates = rows.drop(found.firstRow).mapNotNull { it.getOrNull(found.date) }
        val monthFirst = dates.none { firstPart(it, 0) > 12 } && dates.any { firstPart(it, 1) > 12 }
        val outIsPositive = found.amount != null && rows.drop(found.firstRow).mapNotNull { row -> row.getOrNull(found.amount)?.let { number(it) } }
            .let { all -> all.count { it.signum() > 0 } > all.count { it.signum() < 0 } }
        return found.copy(monthFirst = monthFirst, outIsPositive = outIsPositive)
    }

    private fun fromHeadings(rows: List<List<String>>): Columns? {
        rows.take(HEADER_WITHIN).forEachIndexed { i, row ->
            val headings = row.map(::plain)
            fun find(names: List<String>) = names.firstNotNullOfOrNull { name -> headings.indexOf(name).takeIf { it >= 0 } }
            val date = find(DATES) ?: return@forEachIndexed
            val name = find(NAMES) ?: return@forEachIndexed
            val amount = find(AMOUNTS)
            val out = if (amount == null) find(OUT) else null
            if (amount == null && out == null) return@forEachIndexed
            val inBrackets = Regex("""\(([A-Z]{3})\)""").find(row[amount ?: out!!])?.groupValues?.get(1)
            return Columns(
                date, name, amount, out, if (amount == null) find(IN) else null, find(CURRENCY), find(STATE), firstRow = i + 1,
                fileCurrency = inBrackets?.takeIf { code -> Currencies.all.any { it.code == code } },
            )
        }
        return null
    }

    /** For files with no headings, such as HSBC's. */
    private fun fromContents(rows: List<List<String>>): Columns? {
        val width = rows.groupingBy { it.size }.eachCount().maxByOrNull { it.value }?.key ?: return null
        val first = rows.indexOfFirst { it.size == width }
        val sample = rows.filter { it.size == width }.take(80)
        fun share(column: Int, fits: (String) -> Boolean) = sample.count { fits(it[column]) }.toDouble() / sample.size
        val date = (0 until width).firstOrNull { share(it) { cell -> date(cell, false) != null || date(cell, true) != null } >= 0.8 } ?: return null
        // Real amounts have pence. Account numbers and references don't.
        val money = (0 until width).filter { column ->
            column != date && sample.any { it[column].isNotBlank() } && sample.all { it[column].isBlank() || PENCE.containsMatchIn(it[column]) && number(it[column]) != null }
        }
        if (money.isEmpty()) return null
        val name = (0 until width).filter { it != date && it !in money }
            .maxByOrNull { column -> sample.map { it[column] }.toSet().sumOf { cell -> cell.count { it.isLetter() } } } ?: return null
        // Two columns that are never both filled in are money out and money in. More goes out than comes in.
        val pair = money.zipWithNext().firstOrNull { (a, b) -> sample.none { it[a].isNotBlank() && it[b].isNotBlank() } }
            ?.toList()?.sortedByDescending { column -> sample.count { it[column].isNotBlank() } }
        return if (pair != null) Columns(date, name, moneyOut = pair[0], moneyIn = pair[1], firstRow = first) else Columns(date, name, amount = money.first(), firstRow = first)
    }

    private val PENCE = Regex("""\d[.,]\d{2}\D*$""")

    /** Lines that can't be read, such as totals at the end, are left out. */
    fun lines(rows: List<List<String>>, columns: Columns, usual: String): List<BankLine> = rows.drop(columns.firstRow).mapNotNull { row ->
        fun cell(column: Int?) = column?.let { row.getOrNull(it) }.orEmpty()
        val date = date(cell(columns.date), columns.monthFirst) ?: return@mapNotNull null
        if (FAILED.any { cell(columns.state).lowercase().contains(it) }) return@mapNotNull null
        val currency = cell(columns.currency).uppercase().takeIf { code -> Currencies.all.any { it.code == code } } ?: columns.fileCurrency ?: usual
        val amount = if (columns.amount != null) number(cell(columns.amount))?.let { if (columns.outIsPositive) -it else it }
        else number(cell(columns.moneyOut))?.takeIf { it.signum() != 0 }?.abs()?.negate() ?: number(cell(columns.moneyIn))?.abs()
        val money = amount?.let { toMoney(it, currency) } ?: return@mapNotNull null
        val name = cell(columns.name).replace(Regex("""\s+"""), " ").trim()
        if (name.isEmpty() || money.isZero) null else BankLine(date, name, money, currency)
    }

    private fun toMoney(amount: BigDecimal, currency: String): Money? = try {
        Money(amount.movePointRight(Currencies.of(currency).digits).setScale(0, RoundingMode.HALF_UP).longValueExact())
    } catch (e: ArithmeticException) {
        null
    }

    /** "£1,234.56", "-12.00", "12.00-", "(12.00)", "12.00 DR", "+ 5.00" and "1.234,56". */
    fun number(text: String): BigDecimal? {
        val upper = text.uppercase().replace('\u2212', '-').replace('\u2013', '-')
        val negative = '-' in upper || upper.trim().startsWith("(") && upper.trim().endsWith(")") || Regex("""\bDR$""").containsMatchIn(upper.trim())
        val bare = upper.replace(Regex("""\b(GBP|EUR|USD|CR|DR)\b"""), "").filter { it.isDigit() || it == '.' || it == ',' || it.isLetter() }
        if (bare.isEmpty() || bare.any { it.isLetter() }) return null
        val decimalComma = Regex(""",\d{2}$""").containsMatchIn(bare) && (bare.lastIndexOf('.') < bare.lastIndexOf(','))
        val digits = if (decimalComma) bare.replace(".", "").replace(',', '.') else bare.replace(",", "")
        return digits.toBigDecimalOrNull()?.let { if (negative) it.negate() else it }
    }

    private val ISO = Regex("""^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?:[T ].*)?$""")
    private val NUMBERS = Regex("""^(\d{1,2})[-/. ](\d{1,2})[-/. ](\d{4}|\d{2})(?:[ T,].*)?$""")
    private val DAY_MONTH = Regex("""^(?:[A-Za-z]{3,9},? )?(\d{1,2})(?:st|nd|rd|th)?[-/ ]?([A-Za-z]{3,9})\.?,?[-/ ]?(\d{4}|\d{2})(?:[ T,].*)?$""")
    private val MONTH_DAY = Regex("""^([A-Za-z]{3,9})\.? (\d{1,2}),? (\d{4})(?:[ T,].*)?$""")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private fun firstPart(text: String, part: Int): Int = NUMBERS.find(text.trim())?.groupValues?.get(part + 1)?.toInt() ?: 0

    fun date(text: String, monthFirst: Boolean): LocalDate? {
        val trimmed = text.trim()
        fun month(name: String) = MONTHS.indexOf(name.take(3).lowercase()) + 1
        fun year(text: String) = text.toInt().let { if (it < 100) 2000 + it else it }
        return try {
            ISO.find(trimmed)?.destructured?.let { (y, m, d) -> LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }
                ?: NUMBERS.find(trimmed)?.destructured?.let { (a, b, y) -> if (monthFirst) LocalDate.of(year(y), a.toInt(), b.toInt()) else LocalDate.of(year(y), b.toInt(), a.toInt()) }
                ?: DAY_MONTH.find(trimmed)?.destructured?.let { (d, m, y) -> LocalDate.of(year(y), month(m), d.toInt()) }
                ?: MONTH_DAY.find(trimmed)?.destructured?.let { (m, d, y) -> LocalDate.of(y.toInt(), month(m), d.toInt()) }
        } catch (e: DateTimeException) {
            null
        }
    }
}
