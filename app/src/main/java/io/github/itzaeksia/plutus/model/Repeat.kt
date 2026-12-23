package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class RepeatUnit(val one: String, val many: String, internal val chrono: ChronoUnit, val perYear: Int) {
    WEEK("week", "weeks", ChronoUnit.WEEKS, 52),
    MONTH("month", "months", ChronoUnit.MONTHS, 12),
    YEAR("year", "years", ChronoUnit.YEARS, 1),
}

/** How often something is paid: every [every] weeks, months or years. */
data class Repeat(val unit: RepeatUnit, val every: Int) {
    init {
        require(every in 1..MOST) { "Repeat out of range" }
    }

    val label: String
        get() = when (this) {
            WEEKLY -> "Weekly"
            FORTNIGHTLY -> "Fortnightly"
            FOUR_WEEKLY -> "Every 4 weeks"
            MONTHLY -> "Monthly"
            QUARTERLY -> "Quarterly"
            YEARLY -> "Yearly"
            else -> "Every $every ${unit.many}"
        }

    /** Counted from the anchor each time, so the 31st comes back after a short month. */
    fun date(anchor: LocalDate, index: Long): LocalDate {
        val steps = index * every
        return when (unit) {
            RepeatUnit.WEEK -> anchor.plusWeeks(steps)
            RepeatUnit.MONTH -> anchor.plusMonths(steps)
            RepeatUnit.YEAR -> anchor.plusYears(steps)
        }
    }

    /** Which repeat is the first on or after [date]. Negative when that's before the anchor. */
    fun indexOnOrAfter(anchor: LocalDate, date: LocalDate): Long {
        var index = unit.chrono.between(anchor, date) / every - 2
        while (date(anchor, index) < date) index++
        return index
    }

    /** Counts 52 weeks or 12 months to the year, so 4-weekly is 13 payments. */
    fun yearly(amount: Money): Money = share(amount, unit.perYear, every)

    fun monthly(amount: Money): Money = share(amount, unit.perYear, every * 12)

    private fun share(amount: Money, times: Int, over: Int): Money = Money(
        BigDecimal.valueOf(amount.pence).multiply(BigDecimal.valueOf(times.toLong()))
            .divide(BigDecimal.valueOf(over.toLong()), 0, RoundingMode.HALF_UP).longValueExact(),
    )

    companion object {
        const val MOST = 99
        val WEEKLY = Repeat(RepeatUnit.WEEK, 1)
        val FORTNIGHTLY = Repeat(RepeatUnit.WEEK, 2)
        val FOUR_WEEKLY = Repeat(RepeatUnit.WEEK, 4)
        val MONTHLY = Repeat(RepeatUnit.MONTH, 1)
        val QUARTERLY = Repeat(RepeatUnit.MONTH, 3)
        val YEARLY = Repeat(RepeatUnit.YEAR, 1)
        val common = listOf(WEEKLY, FORTNIGHTLY, FOUR_WEEKLY, MONTHLY, QUARTERLY, YEARLY)
    }
}

/** Every payment date between two dates, both included, whether or not it was paused at the time. */
fun Item.dates(from: LocalDate, to: LocalDate): List<LocalDate> {
    var index = repeat.indexOnOrAfter(anchor, from)
    if (startsOnAnchor && index < 0) index = 0
    val found = mutableListOf<LocalDate>()
    while (true) {
        val date = repeat.date(anchor, index)
        if (date > to) return found
        found += date
        index++
    }
}

fun Item.nextDate(today: LocalDate): LocalDate {
    val index = repeat.indexOnOrAfter(anchor, today)
    return repeat.date(anchor, if (startsOnAnchor && index < 0) 0 else index)
}

fun Item.upcoming(today: LocalDate, count: Int): List<LocalDate> {
    val first = repeat.indexOnOrAfter(anchor, nextDate(today))
    return List(count) { repeat.date(anchor, first + it) }
}
