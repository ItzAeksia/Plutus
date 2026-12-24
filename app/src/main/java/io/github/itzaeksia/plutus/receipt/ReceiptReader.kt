package io.github.itzaeksia.plutus.receipt

import io.github.itzaeksia.plutus.money.Money
import java.time.DateTimeException
import java.time.LocalDate
import java.time.Month
import kotlin.math.abs
import kotlin.math.max

/**
 * A run of text found on a photo. Positions are in widths of the photo, so tall photos aren't stretched.
 * The two ends are kept apart because lines on a creased or tilted receipt aren't level.
 */
data class Snippet(
    val text: String,
    val left: Float,
    val leftY: Float,
    val right: Float,
    val rightY: Float,
    val height: Float,
    /** How sure the text reader was, from 0 to 1. */
    val confidence: Float,
    /** How crisp its edges are. Blurry photos come out under 0.18. */
    val crisp: Float = 1f,
) {
    val centreY: Float get() = (leftY + rightY) / 2
}

/** Something read from a receipt. When it isn't [sure], the person is asked to look, never left to notice. */
data class Read<T>(val value: T, val sure: Boolean)

data class ReceiptReading(
    val shop: Read<String>?,
    val date: Read<LocalDate>?,
    val total: Read<Money>?,
    /** False when the photo was hard to read all over, so another photo is worth taking. */
    val clear: Boolean,
)

/** Picks the shop, date and total out of a receipt's text. Rules only, so the same photo always gives the same answer. */
object ReceiptReader {
    fun read(snippets: List<Snippet>, today: LocalDate): ReceiptReading {
        val page = Page(snippets.filter { it.text.isNotBlank() })
        val clear = page.all.sumOf { it.text.length } >= 20 && page.all.map { it.crisp }.sorted()[page.all.size / 2] >= 0.18f
        // On a blurry photo a wrong letter can look as certain as a right one, so nothing is.
        fun <T> Read<T>?.checked() = this?.copy(sure = sure && clear)
        return ReceiptReading(shop(page).checked(), date(page, today).checked(), total(page).checked(), clear)
    }

    /** Text with its neighbours on the same line worked out. */
    private class Page(val all: List<Snippet>) {
        /** Long lines show the tilt best. A short receipt may only have shorter ones. */
        private val slopes = listOf(4f, 2f).map { times -> all.filter { it.right - it.left > it.height * times } }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val top = all.minOfOrNull { it.centreY } ?: 0f
        val length = max(0.01f, (all.maxOfOrNull { it.centreY } ?: 0f) - top)

        /** How far lines drop from left to right near a height, taken from the longer pieces of text there. */
        private fun textSlope(y: Float): Float {
            val near = slopes.sortedBy { abs(it.centreY - y) }.take(5).map { (it.rightY - it.leftY) / (it.right - it.left) }.sorted()
            return if (near.isEmpty()) 0f else near[near.size / 2]
        }

        private val columns = all.filter { MONEY.containsMatchIn(it.text) && it.left > 0.4f }
        private val worked = HashMap<Int, Float>()

        /**
         * On curled paper the words lean one way and the prices beside them sit another. So this tries slopes
         * either side of the words' own, and keeps the one that lines nearby prices up with something best.
         */
        private fun slope(y: Float): Float = worked.getOrPut((y * 20).toInt()) {
            val lean = textSlope(y)
            val near = columns.sortedBy { abs(it.centreY - y) }.take(7)
            if (near.size < 3) return@getOrPut lean
            (-10..10).map { it to lean + it * 0.005f }.minBy { (step, slope) ->
                near.map { price ->
                    val gap = all.filter { it.right < price.left && it.text.any(Char::isLetter) }.minOfOrNull { abs(it.rightY + slope * (price.left - it.right) - price.leftY) }
                    minOf((gap ?: price.height) / price.height, 1f)
                }.average() + abs(step) * 0.012
            }.second
        }

        /** What's written to the left of [snippet] on its own line. Where two lines are both close, only the closer counts. */
        fun leftOf(snippet: Snippet): List<Snippet> {
            val slope = slope(snippet.centreY)
            fun gap(other: Snippet) = abs(other.rightY + slope * (snippet.left - other.right) - snippet.leftY)
            val kept = mutableListOf<Snippet>()
            all.filter { other ->
                other !== snippet && other.right <= snippet.left + snippet.height && other.left < snippet.left && gap(other) < max(other.height, snippet.height) * 0.55f
            }.sortedBy(::gap).forEach { other -> if (kept.none { it.left < other.right && other.left < it.right }) kept += other }
            return kept.sortedBy { it.left }
        }

        fun line(snippet: Snippet): String = (leftOf(snippet) + snippet).joinToString(" ") { it.text }
    }

    // ---- Total ----

    private class Amount(val label: String, val pence: Long, val y: Float, val confidence: Float, val clean: Boolean)

    private enum class Role { TOTAL, DUE, PAID, CASH, CHANGE, SUBTOTAL, EXTRA, IGNORE, ITEM }

    // A letter straight after, as in "£4.00V", is a tax code. A digit or percent sign means it isn't money.
    private val MONEY = Regex("""([-−–]?)\s?([£€EfF]?)\s?([-−–]?)(\d{1,3}(?:,\d{3})+|[\dOo]{1,5})\s?[.,:]\s?([\dOoB]{2})(?![\d%.,:/])""")

    private fun amounts(page: Page): List<Amount> = page.all.flatMap { snippet ->
        val found = MONEY.findAll(snippet.text).toList()
        val match = found.lastOrNull() ?: return@flatMap emptyList()
        val (minus, symbol, minusAfter, whole, part) = match.destructured
        val before = match.range.first.let { if (it > 0) snippet.text[it - 1] else ' ' }
        // Part of a longer number, a date or a time.
        if (before.isDigit() || before in "./:*" || Regex("""\d{1,2}[:.]\d{2}\s?([AaPp][Mm])""").containsMatchIn(snippet.text)) return@flatMap emptyList()
        if (match.value.contains(':') && symbol.isEmpty()) return@flatMap emptyList()
        val after = snippet.text.substring(match.range.last + 1).trim()
        if (after.startsWith("/") || after.lowercase().startsWith("kg")) return@flatMap emptyList()
        fun digits(text: String) = text.replace(",", "").replace('O', '0').replace('o', '0').replace('B', '8')
        val pence = digits(whole).toLongOrNull()?.let { it * 100 + digits(part).toLong() } ?: return@flatMap emptyList()
        val label = (page.leftOf(snippet).joinToString(" ") { it.text } + " " + snippet.text.substring(0, match.range.first)).trim()
        val clean = (whole + part).all { it.isDigit() || it == ',' } && symbol !in setOf("E", "f", "F")
        listOf(Amount(label, if (minus.isEmpty() && minusAfter.isEmpty()) pence else -pence, snippet.centreY, snippet.confidence, clean))
    }.sortedBy { it.y }

    private fun role(label: String): Role {
        val words = words(label)
        fun has(vararg any: String) = any.any { wanted -> words.any { alike(it, wanted) } }
        val joined = words.joinToString("")
        val total = words.any { alike(it, "total") } || joined.contains("total")
        return when {
            // "Total savings" and "You saved" aren't what was paid.
            has("saving", "savings", "saved", "promotions", "discount", "points", "qualifying", "spend", "items", "clubcard") -> Role.IGNORE
            joined.contains("subtotal") || has("subtotal") || (has("sub") && total) -> Role.SUBTOTAL
            // One letter away from "charge", as in "service charge".
            has("change") && "charge" !in words -> Role.CHANGE
            has("cash", "tendered") && !total -> Role.CASH
            has("balance", "amount") && has("due", "owed", "payable") || has("due") && !has("vat") || total && has("pay", "due", "payable") || joined.contains("topay") -> Role.DUE
            has("vat", "tax", "net", "service", "gratuity", "tip", "delivery") && !total -> Role.EXTRA
            has("vat", "tax", "net") -> Role.IGNORE
            // "Food total" and "Drinks total" are parts of the bill.
            total && has("food", "drink", "drinks", "bar", "kitchen", "wet", "dry") -> Role.SUBTOTAL
            total -> Role.TOTAL
            has("card", "visa", "mastercard", "debit", "credit", "amex", "maestro", "contactless", "paid", "paypal", "sale") -> Role.PAID
            words.size <= 2 && has("amount") -> Role.TOTAL
            else -> Role.ITEM
        }
    }

    private fun total(page: Page): Read<Money>? {
        val amounts = amounts(page)
        val roles = amounts.map { it to role(it.label) }
        fun of(vararg role: Role) = roles.filter { it.second in role }.map { it.first }
        val candidates = of(Role.TOTAL, Role.DUE, Role.PAID).filter { it.pence > 0 }.map { it.pence }.distinct()
        val cash = of(Role.CASH).map { abs(it.pence) }.filter { it > 0 }
        val change = of(Role.CHANGE).map { abs(it.pence) }
        val fromCash = cash.flatMap { given -> change.map { given - it } }.filter { it > 0 }.toSet()
        if (candidates.isEmpty() && fromCash.isEmpty()) {
            // No label could be matched up. The largest price printed twice is nearly always the total, but it's a guess.
            val printed = amounts.filter { it.pence > 0 }.groupBy { it.pence }
            val guess = printed.filter { it.value.size > 1 }.keys.maxOrNull() ?: printed.keys.maxOrNull() ?: return null
            return Read(Money(guess), false)
        }

        val firstTotal = of(Role.TOTAL, Role.DUE, Role.SUBTOTAL).minOfOrNull { it.y } ?: Float.MAX_VALUE
        val items = of(Role.ITEM).filter { it.y < firstTotal && it.label.isNotBlank() }.sumOf { it.pence }
        // "Total" is sometimes printed before service is added as well as after.
        val parts = of(Role.SUBTOTAL, Role.TOTAL).map { it.pence }
        val subtotals = of(Role.SUBTOTAL).map { it.pence }
        val extras = of(Role.EXTRA).map { it.pence }

        class Score(val pence: Long, val points: Int, val proofs: Int)
        val scores = (candidates + fromCash).distinct().map { value ->
            val due = of(Role.DUE).any { it.pence == value }
            val total = of(Role.TOTAL).any { it.pence == value }
            val paid = of(Role.PAID).any { it.pence == value }
            val counted = value in fromCash
            // Adding up is the best check there is: the items, or a subtotal and service, or food and drink.
            val adds = items == value || parts.any { part -> extras.any { it > 0 && part + it == value } } ||
                subtotals.size > 1 && subtotals.sum() == value || value in subtotals ||
                // The same figure on two lines of its own, such as "Total" and "Balance due".
                of(Role.TOTAL, Role.DUE).count { it.pence == value } > 1
            Score(
                value,
                (if (due) 6 else 0) + (if (total) 4 else 0) + (if (paid) 3 else 0) + (if (counted) 4 else 0) + (if (adds) 2 else 0),
                listOf(due || total, paid, counted, adds).count { it },
            )
        }
        val best = scores.maxWith(compareBy({ it.points }, { score -> amounts.filter { it.pence == score.pence }.maxOfOrNull { it.y } ?: 0f }))
        val rival = scores.filter { it !== best }.maxOfOrNull { it.points } ?: 0
        val seen = amounts.filter { it.pence == best.pence }
        val wellRead = seen.any { it.confidence >= 0.85f && it.clean }
        return Read(Money(best.pence), best.proofs >= 2 && best.points > rival && wellRead)
    }

    // ---- Date ----

    private val NUMERIC = Regex("""(?<!\d)(\d{1,2})\s?[/.\-]\s?(\d{1,2})\s?[/.\-]\s?(20\d{2}|\d{2}(?!\d))""")
    private val ISO = Regex("""(?<!\d)(20\d{2})-(\d{2})-(\d{2})""")
    private val DAY_FIRST = Regex("""(?<!\d)(\d{1,2})\s?(?:st|nd|rd|th)?[\s\-/.,]*([A-Za-z]{3,9})[\s\-/.,']*(20\d{2}|\d{2}(?!\d))""")
    private val MONTH_FIRST = Regex("""([A-Za-z]{3,9})\s?(\d{1,2})(?:st|nd|rd|th)?[\s,]+(20\d{2})""")
    private val TIME = Regex("""\d{1,2}[:.]\d{2}(?!\d)""")

    private fun month(text: String): Int? {
        val typed = text.lowercase()
        return Month.entries.firstOrNull { month ->
            val name = month.name.lowercase()
            typed == name || typed == name.take(3) || typed == "sept" && month == Month.SEPTEMBER ||
                typed.length == 3 && alike(typed, name.take(3), 1) && Month.entries.count { alike(typed, it.name.lowercase().take(3), 1) } == 1 ||
                typed.length > 4 && alike(typed, name)
        }?.value
    }

    private fun make(day: String, month: Int?, year: String): LocalDate? {
        if (month == null) return null
        return try {
            LocalDate.of(year.toInt().let { if (it < 100) 2000 + it else it }, month, day.toInt())
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun date(page: Page, today: LocalDate): Read<LocalDate>? {
        class Found(val date: LocalDate, val points: Int, val exact: Boolean, val confidence: Float)
        val found = page.all.flatMap { snippet ->
            val text = snippet.text
            val dates = NUMERIC.findAll(text).mapNotNull { m -> make(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3])?.let { it to true } }.toList() +
                ISO.findAll(text).mapNotNull { m -> make(m.groupValues[3], m.groupValues[2].toInt(), m.groupValues[1])?.let { it to true } } +
                DAY_FIRST.findAll(text).mapNotNull { m -> make(m.groupValues[1], month(m.groupValues[2]), m.groupValues[3])?.let { it to exactMonth(m.groupValues[2]) } } +
                MONTH_FIRST.findAll(text).mapNotNull { m -> make(m.groupValues[2], month(m.groupValues[1]), m.groupValues[3])?.let { it to exactMonth(m.groupValues[1]) } }
            val line = words(page.line(snippet) + " " + previous(page, snippet))
            val offer = line.any { word -> OFFERS.any { alike(word, it) } }
            // The time is usually beside the date, or just under it.
            val time = TIME.containsMatchIn(text.substringAfterLast("/").drop(2)) ||
                page.all.any { it !== snippet && abs(it.centreY - snippet.centreY) < snippet.height * 2.6f && TIME.containsMatchIn(it.text) && !MONEY.containsMatchIn(it.text.replace(':', ' ')) }
            dates.filter { !it.first.isAfter(today.plusDays(1)) && it.first.year >= 2000 }.map { (date, exact) ->
                Found(date, (if (time) 3 else 0) + (if (line.any { alike(it, "date") }) 2 else 0) - (if (offer) 5 else 0), exact, snippet.confidence)
            }
        }
        val best = found.maxByOrNull { it.points } ?: return null
        val agreed = found.filter { it.points == best.points }.map { it.date }.distinct().size == 1
        // Old receipts are fine, but more often it's a misread year, so it's worth a look.
        val recent = best.date > today.minusYears(1)
        return Read(best.date, agreed && best.exact && best.points >= 0 && best.confidence >= 0.85f && recent)
    }

    private fun exactMonth(text: String) = Month.entries.any { text.equals(it.name, true) || text.equals(it.name.take(3), true) }

    private val OFFERS = listOf("expires", "expiry", "valid", "until", "before", "offer", "return", "returns", "refund")

    private fun previous(page: Page, snippet: Snippet): String =
        page.all.filter { it.centreY < snippet.centreY - snippet.height * 0.5f && it.centreY > snippet.centreY - snippet.height * 1.7f }.joinToString(" ") { it.text }

    // ---- Shop ----

    private val GENERIC = listOf(
        "merchant", "customer", "copy", "receipt", "duplicate", "welcome", "thank", "thanks", "table", "server", "sale", "eat", "take", "away", "vat", "tax", "tel",
        "telephone", "phone", "email", "www", "http", "delivery", "street", "road", "lane", "avenue", "square", "london", "ltd.", "please", "chance", "cardholder",
        "store", "till", "invoice", "order", "bill", "any", "questions", "date", "time", "est", "manager", "save", "money", "statement", "points", "clubcard", "cashier", "low", "prices", "live", "well",
    )
    private val COMPANY = setOf("ltd", "limited", "plc", "llp", "restaurant", "cafe", "wines", "stores", "kitchen", "bar", "pub", "grill", "shop", "hotel", "bakery")
    /** A nought is often read as an O, as in "CRO 2RE". */
    private val POSTCODE = Regex("""\b[A-Z]{1,2}[\dO][A-Z\d]?\s?\d[A-Z]{2}\b""")
    private val STREET = setOf("road", "rd", "street", "st", "lane", "avenue", "ave", "square", "end", "way", "parade", "place", "row", "hill", "drive", "broadway")
    private val SITE = Regex("""(?:www[.,\s]*|@)([A-Za-z0-9\-]{3,})\s?[.,]""", RegexOption.IGNORE_CASE)

    private fun shop(page: Page): Read<String>? {
        if (page.all.isEmpty()) return null
        val upper = page.all.filter { it.centreY < page.top + page.length * 0.4f }
        for (known in Shops.names) {
            // The logo, or failing that a line that starts with it, such as "ASDA STORES LTD".
            val hits = upper.filter { snippet ->
                val text = squash(snippet.text)
                val name = squash(known)
                text == name || name.length >= 6 && alike(text, name, 1) || name.length >= 4 && text.startsWith(name)
            }
            if (hits.isNotEmpty()) return Read(known, hits.any { it.confidence >= 0.8f })
        }
        val sites = page.all.mapNotNull { SITE.find(it.text)?.groupValues?.get(1)?.let(::squash) }
        // A cut-off or creased logo. The small print at the bottom often names the shop too.
        for (known in Shops.names) {
            val name = squash(known)
            if (name.length < 4) continue
            if (name in sites) return Read(known, true)
            val line = page.all.firstOrNull { namesCompany(words(it.text), name) }
            if (line != null) return Read(known, line.confidence >= 0.9f)
        }
        val biggest = upper.maxOfOrNull { it.height } ?: return null
        class Named(val text: String, val points: Float, val backed: Boolean, val confidence: Float)
        val address = address(upper)
        val best = (upper - address).mapNotNull { snippet ->
            val text = snippet.text.trim(' ', '*', '-', '.', ',', ':')
            val words = words(text)
            val letters = text.count { it.isLetter() }
            if (letters < 3 || letters < text.length * 0.6 || snippet.text.any { it == '@' || it == ':' } || POSTCODE.containsMatchIn(text) || MONEY.containsMatchIn(text)) return@mapNotNull null
            if (words.all { it in COMPANY }) return@mapNotNull null
            if (words.any { it in GENERIC } && words.none { it in COMPANY }) return@mapNotNull null
            val name = squash(words.filter { it !in setOf("ltd", "limited", "plc", "the") }.joinToString(""))
            val backed = sites.any { it.length >= 4 && (it.contains(name) || name.contains(it) || alike(it, name)) } ||
                name.length >= 5 && upper.any { it !== snippet && it !in address && squash(it.text).startsWith(name) && words(it.text).none { word -> word in STREET } }
            // A logo split over lines, such as "Photo" above "Photobook Cafe", is worse than the full name below it.
            val part = upper.any { other -> other !== snippet && words(other.text).any { it in COMPANY } && squash(other.text).length > name.length + 2 && nearlyIn(name, squash(other.text)) }
            val down = (snippet.centreY - page.top) / page.length
            Named(text, 3 * snippet.height / biggest - 5 * down + (if (backed && !part) 1.5f else 0f) - (if (part && words.none { it in COMPANY }) 2.5f else 0f) + (if (words.any { it in COMPANY }) 0.8f else 0f) + (snippet.confidence - 0.9f) * 2, backed, snippet.confidence)
        }.maxByOrNull { it.points } ?: return null
        return Read(tidy(best.text), best.backed && best.confidence >= 0.9f)
    }

    /** "SAVERS HEALTH AND BEAUTY LIMITED" or "THANK YOU FOR SHOPPING AT SAVERS". */
    private fun namesCompany(line: List<String>, name: String): Boolean {
        fun startsAt(i: Int) = (i + 1..line.size).any { line.subList(i, it).joinToString("") == name }
        val thanks = line.indexOf("shopping")
        return startsAt(0) && line.any { it == "ltd" || it == "limited" || it == "plc" } ||
            thanks >= 0 && line.getOrNull(thanks + 1) in setOf("at", "with") && startsAt(thanks + 2)
    }

    /** From the street down to the postcode. Towns are often printed twice, which mustn't pass for a shop's name. */
    private fun address(lines: List<Snippet>): Set<Snippet> {
        val down = lines.sortedBy { it.centreY }
        val postcode = down.indexOfFirst { POSTCODE.containsMatchIn(it.text) }
        if (postcode < 0) return emptySet()
        val street = (maxOf(0, postcode - 5) until postcode).firstOrNull { i -> down[i].text.first().isDigit() && words(down[i].text).any { it in STREET } } ?: return emptySet()
        return down.subList(street, postcode + 1).toSet()
    }

    /** "WESTMINSTER KITCHEN LTD" to "Westminster Kitchen". Mixed capitals are left as the shop writes them. */
    private fun tidy(text: String): String {
        val short = text.replace(Regex("""(?i)[\s,]+(ltd|limited|plc|llp)\.?$"""), "").trim()
        return if (short.any { it.isLowerCase() }) short else short.lowercase().split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }

    // ---- Forgiving comparisons ----

    /** Lower-case words, with digits that stand in for letters put back, such as "T0TAL". */
    private fun words(text: String): List<String> = text.lowercase().split(Regex("""[^\p{L}\d]+""")).filter { it.isNotEmpty() }.map { word ->
        if (word.any { it.isLetter() } && word.any { it.isDigit() }) word.replace('0', 'o').replace('1', 'i').replace('5', 's') else word
    }

    /** Whether [part] is somewhere in [whole], give or take one letter. */
    private fun nearlyIn(part: String, whole: String): Boolean =
        part.length >= 4 && (part in whole || part.length >= 5 && (part.length - 1..part.length + 1).any { size -> whole.windowed(size).any { alike(it, part, 1) } })

    private fun squash(text: String) = words(text).joinToString("")

    /** The same, give or take a misread letter: none in short words, one from five letters, two from nine. */
    private fun alike(a: String, b: String, allowed: Int = if (b.length >= 9) 2 else if (b.length >= 5) 1 else 0): Boolean {
        if (a == b) return true
        if (allowed == 0 || abs(a.length - b.length) > allowed) return false
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length] <= allowed
    }
}
