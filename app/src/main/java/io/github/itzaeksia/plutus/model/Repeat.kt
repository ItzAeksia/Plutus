package io.github.itzaeksia.plutus.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class RepeatUnit(val one: String, val many: String, internal val chrono: ChronoUnit) {
    WEEK("week", "weeks", ChronoUnit.WEEKS),
    MONTH("month", "months", ChronoUnit.MONTHS),
    YEAR("year", "years", ChronoUnit.YEARS),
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
