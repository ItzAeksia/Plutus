package io.github.itzaeksia.plutus.bank

import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Repeat
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.ScheduleDraft
import io.github.itzaeksia.plutus.model.Service
import io.github.itzaeksia.plutus.model.Services
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.model.isWorkingDay
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Who a payment went to, cleaned up. [service] is set when it's a name Plutus knows. */
data class Payee(val key: String, val name: String, val service: Service?)

object Payees {
    /** What banks put in front of the name. */
    private val BEFORE = Regex(
        """^(\)+|DIRECT DEBIT( PAYMENT)?( TO)?|STANDING ORDER( PAYMENT)?( TO)?|CARD (PAYMENT|PURCHASE)( TO)?|CONTACTLESS( PAYMENT)?( TO)?|(VISA|MASTERCARD|DEBIT CARD) (PURCHASE|PAYMENT|DEBIT)( TO)?|""" +
            """BILL PAYMENT( VIA FASTER PAYMENT)?( TO)?|FASTER PAYMENTS?( PAYMENT)?( TO)?|RECURRING( CARD)? PAYMENT( TO)?|REGULAR (PAYMENT|TRANSFER)( TO)?|PAYMENT TO|PURCHASE( AT)?|TRANSFER TO|ONLINE PAYMENT( TO)?|(DDR?|SO|S/O|D/D|BP|VIS|POS|DEB|FPO|CPT|CLP|DPC)\b)[\s:,-]+""",
    )
    private val AFTER = Regex("""(,|\s)\s*(REF(ERENCE)?\b|MANDATE\b|ON \d|VIA\b|CD \d|FCC\b|BCC\b|RATE\b|CARD ENDING\b|INTERNET\b).*$""")

    /** Some banks, HSBC among them, put how it was paid after the name instead. */
    private val CODE = Regex("""\s(DD|D/D|SO|S/O|STO|VIS|BP|OBP|BBP|CR|DR|DEB|BGC|TFR|FPO|CPM|CPT)$""")

    /** These take payments for other shops, so the name comes after the star. */
    private val COLLECTORS = setOf("PAYPAL", "PP", "GOOGLE", "SQ", "SP", "SUMUP", "ZETTLE", "IZ", "CRV", "WLY", "DD", "STRIPE")
    private val NOISE = setOf("LTD", "LIMITED", "PLC", "UK", "GB", "GBR", "GBP", "LONDON", "CO", "COM", "WWW", "HTTPS", "INC", "BV", "SA", "AB", "THE", "PAYMENT", "PAYMENTS", "BILL", "HELP", "LUX", "LU", "IE", "IRL", "NL", "SE")

    /** How well-known names look on a statement when that isn't how they're written. */
    private val KNOWN_AS: List<Pair<Regex, String>> = listOf(
        """^H3G|THREE MOBILE|HUTCHISON""" to "Three", """DVLA""" to "Vehicle tax", """TV LICEN[CS]""" to "TV Licence", """AMZN ?PRIME|AMAZON PRIME|PRIME VIDEO""" to "Amazon Prime",
        """DISNEY ?PLUS|DISNEY\+""" to "Disney+", """SPOTIFY""" to "Spotify", """NETFLIX""" to "Netflix", """AUDIBLE""" to "Audible", """KINDLE UNLTD|KINDLE UNLIMITED""" to "Kindle Unlimited",
        """OPENAI|CHATGPT""" to "ChatGPT", """YOUTUBE ?PREMIUM""" to "YouTube Premium", """YOUTUBE ?MUSIC""" to "YouTube Music", """GOOGLE ?ONE|GOOGLE STORAGE""" to "Google One",
        """COUNCIL TAX|CTAX|BOROUGH C|CITY COUNCIL|DISTRICT COUNCIL|COUNTY COUNCIL|\bLBC?\b""" to "Council tax", """^SKY (DIGITAL|SUBSCR|UK|TV)""" to "Sky TV", """^EE (LIMITED|LTD|MOBILE)?|T-?MOBILE""" to "EE",
        """^BT GROUP|^BT PLC|BRITISH TELECOM""" to "BT", """^O2\b|TELEFONICA""" to "O2", """PLAYSTATION|SONY INTERACTIVE""" to "PlayStation Plus", """XBOX|MICROSOFT\W*GAME""" to "Xbox Game Pass",
        """MICROSOFT\W*(365|OFFICE)""" to "Microsoft 365", """ADOBE""" to "Adobe Creative Cloud", """E\.?ON\b""" to "E.ON Next", """OCTOPUS""" to "Octopus Energy", """BRITISH ?GAS""" to "British Gas",
        """PURE ?GYM""" to "PureGym", """THE GYM|GYM GROUP""" to "The Gym Group", """GIFF ?GAFF""" to "giffgaff", """VIRGIN MEDIA""" to "Virgin Media", """STUDENT LOAN|\bSLC\b""" to "Student loan",
    ).map { (pattern, name) -> Regex(pattern) to name }

    fun of(text: String): Payee {
        var rest = text.uppercase().replace(Regex("""\s+"""), " ").trim()
        // More than one can be stacked up, such as "DD DIRECT DEBIT PAYMENT TO".
        repeat(3) { rest = rest.replace(BEFORE, "").trim() }
        rest = rest.replace(AFTER, "").trim()
        repeat(2) { rest = rest.replace(CODE, "").trim() }
        val star = rest.indexOf('*')
        if (star > 0) {
            val first = rest.substring(0, star).trim()
            rest = if (first in COLLECTORS || rest.substring(star + 1).trim().length > 3 && first == "GOOGLE") rest.substring(star + 1).trim() else first
        }
        val words = rest.replace("&", " AND ").split(Regex("""[^\p{L}\d+']+""")).filter { word ->
            word.isNotEmpty() && word !in NOISE && word.count { it.isDigit() } < 3
        }
        val key = words.joinToString(" ").ifEmpty { rest }
        val service = known(rest, words)
        if (service != null) return Payee(service.name.uppercase(), service.name, service)
        // Places and branch names come after the first words, and vary.
        val short = words.take(3).joinToString(" ").ifEmpty { key }
        return Payee(words.take(2).joinToString(" ").ifEmpty { key }, short.split(' ').joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercase() } }.take(40), null)
    }

    private fun known(rest: String, words: List<String>): Service? {
        val name = KNOWN_AS.firstOrNull { it.first.containsMatchIn(rest) }?.second
        if (name != null) Services.all.firstOrNull { it.name == name }?.let { return it }
        val spaced = " ${words.joinToString(" ")} "
        return Services.all.filter { service ->
            val own = service.name.uppercase().replace(Regex("""[^\p{L}\d+' ]"""), " ").trim()
            // Short names are ordinary words too: "Three", "Better", "NOW". They only count on their own.
            if (own.length <= 6 && ' ' !in own) words.firstOrNull() == own && words.size <= 2 else spaced.contains(" $own ")
        }.maxByOrNull { it.name.length }
    }
}

/** How often something is paid, and the real date it was last due. */
data class Cadence(val repeat: Repeat, val anchor: LocalDate, val weekend: WeekendRule = WeekendRule.NONE)

/** A payment that keeps coming. */
data class Found(
    val payee: Payee,
    /** The latest amount, as a plain number. */
    val money: Money,
    val currency: String,
    val cadence: Cadence,
    val times: Int,
    val last: LocalDate,
    val varies: Boolean,
    /** Marked cancelled in Plutus, but the bank is still paying it. */
    val stillCharged: Boolean = false,
) {
    /** Seen often enough, and either always the same or a name that's known. */
    val likely: Boolean get() = times >= 3 && (!varies || payee.service != null)

    fun toDraft(): Draft = Draft(
        kind = payee.service?.kind ?: Kind.BILL, name = payee.name, amount = Currencies.plain(money, currency), currency = currency,
        category = payee.service?.category ?: Category.OTHER, categoryChosen = true,
        schedule = ScheduleDraft(
            unit = cadence.repeat.unit, every = cadence.repeat.every.toString(), custom = cadence.repeat !in Repeat.common, date = cadence.anchor, weekend = cadence.weekend,
        ),
    )
}

data class Findings(val found: List<Found>, /** Names left out because they're already in Plutus. */ val already: List<String>)

fun findRepeats(lines: List<BankLine>, items: List<ItemWithEvents>, region: HolidayRegion): Findings {
    val latest = lines.maxOfOrNull { it.date } ?: return Findings(emptyList(), emptyList())
    val out = lines.filter { it.money.isNegative }.map { it to Payees.of(it.name) }
    val all = out.groupBy { (line, payee) -> payee.key to line.currency }.flatMap { (_, group) ->
        val payee = group.maxByOrNull { it.first.date }!!.second
        repeatsIn(group.map { it.first }, region).map { (part, cadence) ->
            val sorted = part.sortedBy { it.date }
            Found(payee, sorted.last().money.abs(), sorted.last().currency, cadence, sorted.size, sorted.last().date, sorted.map { it.money }.toSet().size > 1)
        }
    }.filter { found ->
        // Due well before the file ends, but not there: it has stopped.
        found.cadence.repeat.after(found.cadence.anchor).plusDays(10) >= latest
    }

    val already = mutableListOf<String>()
    val new = all.mapNotNull { found ->
        val same = items.filter { sameName(it.item.name, found.payee) && it.item.currency == found.currency }
        // Two of something from one company are told apart by price.
        val match = same.firstOrNull { it.priceOn(latest) == found.money } ?: same.takeIf { all.count { other -> other.payee.key == found.payee.key } == 1 }?.firstOrNull()
        val cancelled = match?.takeIf { it.item.status == Status.CANCELLED }?.events?.filter { it.type == EventType.CANCELLED }?.maxOfOrNull { it.date }
        when {
            match == null -> found
            // A few days' grace, as payments already on their way still go out.
            cancelled != null && found.last > cancelled.plusDays(5) -> found.copy(stillCharged = true)
            else -> null.also { already += match.item.name }
        }
    }
    return Findings(
        new.sortedWith(compareByDescending<Found> { it.stillCharged }.thenByDescending { it.likely }.thenByDescending { it.cadence.yearly(it.money) }),
        already.distinct(),
    )
}

private fun sameName(own: String, payee: Payee): Boolean {
    val name = Payees.of(own)
    if (name.key == payee.key) return true
    val (a, b) = listOf(name.key, payee.key).sortedBy { it.length }
    return a.length >= 4 && " $b ".contains(" $a ")
}

private fun Repeat.after(date: LocalDate): LocalDate = when (unit) {
    RepeatUnit.WEEK -> date.plusWeeks(every.toLong())
    RepeatUnit.MONTH -> date.plusMonths(every.toLong())
    RepeatUnit.YEAR -> date.plusYears(every.toLong())
}

private fun Cadence.yearly(money: Money): Long = when (repeat.unit) {
    RepeatUnit.WEEK -> money.pence * 52 / repeat.every
    RepeatUnit.MONTH -> money.pence * 12 / repeat.every
    RepeatUnit.YEAR -> money.pence / repeat.every
}

/** Splits one company's payments into those that repeat. Usually that's all of them, or none. */
private fun repeatsIn(lines: List<BankLine>, region: HolidayRegion): List<Pair<List<BankLine>, Cadence>> {
    if (lines.size < 2) return emptyList()
    val amounts = lines.map { it.money.abs().pence }
    // An energy bill can triple in winter. Beyond that it's shopping, or two different things.
    if (amounts.max() <= amounts.min() * 3) cadence(lines.map { it.date }, region)?.let { found ->
        // Twice at different prices is a coincidence as often as not.
        if (lines.size > 2 || amounts.toSet().size == 1) return listOf(lines to found)
    }
    return lines.groupBy { it.money }.values.filter { it.size >= 2 }.mapNotNull { part -> cadence(part.map { it.date }, region)?.let { part to it } }
}

/** The rhythm of some dates, or null if there isn't one. */
fun cadence(dates: List<LocalDate>, region: HolidayRegion): Cadence? {
    val sorted = dates.sorted()
    if (sorted.size < 2 || sorted.toSet().size != sorted.size) return null
    val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
    fun weeks(every: Int) = Cadence(Repeat(RepeatUnit.WEEK, every), sorted.last())
    // Exactly 28 days again and again isn't monthly, however close it looks at first.
    if (sorted.size >= 3 && gaps.all { it == 28 }) return weeks(4)
    if (sorted.size >= 4 && gaps.all { it in 6..8 }) return weeks(1)
    if (sorted.size >= 4 && gaps.all { it in 13..15 }) return weeks(2)
    for ((months, repeat) in listOf(1 to Repeat(RepeatUnit.MONTH, 1), 3 to Repeat(RepeatUnit.MONTH, 3), 6 to Repeat(RepeatUnit.MONTH, 6), 12 to Repeat(RepeatUnit.YEAR, 1))) {
        inMonths(sorted, months, repeat, region)?.let { return it }
    }
    return if (sorted.size >= 4 && gaps.all { it in 27..29 }) weeks(4) else null
}

/** Fits the dates to one day of the month, allowing for weekends, bank holidays and the odd missed month. */
private fun inMonths(dates: List<LocalDate>, step: Int, repeat: Repeat, region: HolidayRegion): Cadence? {
    data class Fit(val due: List<LocalDate>, val exact: Int, val off: Long)

    val fits = (1..31).flatMap { day ->
        // One due on the 31st can go out on the 1st or 2nd, so the month before is tried too.
        listOf(0L, 1L).mapNotNull { back ->
            val start = YearMonth.from(dates.first()).minusMonths(back)
            fun due(k: Int) = start.plusMonths(k.toLong() * step).let { it.atDay(minOf(day, it.lengthOfMonth())) }
            var k = 0
            var missed = 0
            val due = mutableListOf<LocalDate>()
            for (date in dates) {
                while (ChronoUnit.DAYS.between(due(k), date) > 4) { k++; if (due.isNotEmpty()) missed++ }
                if (ChronoUnit.DAYS.between(due(k), date) < -3) return@mapNotNull null
                due += due(k)
                k++
            }
            // Council tax skips two months a year. More than that and it isn't regular.
            if (missed > (if (dates.size >= 6) 2 else if (dates.size >= 4) 1 else 0)) null
            else Fit(due, due.zip(dates).count { it.first == it.second }, due.zip(dates).sumOf { abs(ChronoUnit.DAYS.between(it.first, it.second)) })
        }
    }
    val best = fits.sortedWith(compareByDescending<Fit> { it.exact }.thenBy { it.off }).firstOrNull() ?: return null
    if (dates.size == 2 && best.off > 3) return null
    val moved = best.due.zip(dates).filter { it.first != it.second }
    val weekend = when {
        moved.isEmpty() || moved.any { it.first.isWorkingDay(region) } -> WeekendRule.NONE
        moved.all { it.second > it.first } -> WeekendRule.AFTER
        moved.all { it.second < it.first } -> WeekendRule.BEFORE
        else -> WeekendRule.NONE
    }
    return Cadence(repeat, best.due.last(), weekend)
}
