package io.github.itzaeksia.plutus.model

import androidx.room.ColumnInfo
import io.github.itzaeksia.plutus.money.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class ScheduleType {
    /** Every so many weeks, months or years, counted from one real date. */
    EVERY,
    LAST_DAY,

    /** Such as the last Friday or second Tuesday. */
    WEEKDAY,
    LAST_WORKING_DAY,

    /** So many working days before the last working day of the month. */
    BEFORE_END,
    TWICE,

    /** Irregular pay: each date is typed in. */
    TYPED,
}

enum class WeekendRule(val label: String) { NONE("No change"), BEFORE("Working day before"), AFTER("Working day after") }

fun LocalDate.isWorkingDay(region: HolidayRegion): Boolean =
    dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY && BankHolidays.on(this, region) == null

private fun LocalDate.workingDayBefore(region: HolidayRegion): LocalDate {
    var date = this
    while (!date.isWorkingDay(region)) date = date.minusDays(1)
    return date
}

private fun LocalDate.workingDayAfter(region: HolidayRegion): LocalDate {
    var date = this
    while (!date.isWorkingDay(region)) date = date.plusDays(1)
    return date
}

/** When something is paid. Bills and pay use the same schedules. */
data class Schedule(
    @ColumnInfo(defaultValue = "EVERY") val type: ScheduleType = ScheduleType.EVERY,
    val repeatUnit: RepeatUnit = RepeatUnit.MONTH,
    val repeatEvery: Int = 1,
    /** For [ScheduleType.EVERY], one real date. Otherwise only used by [startsOnAnchor]. */
    val anchor: LocalDate,
    /** True when nothing was paid before [anchor]. */
    val startsOnAnchor: Boolean = false,
    /** 1 is Monday. */
    @ColumnInfo(defaultValue = "5") val weekday: Int = 5,
    /** First to fourth, or [LAST]. */
    @ColumnInfo(defaultValue = "5") val nth: Int = LAST,
    @ColumnInfo(defaultValue = "15") val dayA: Int = 15,
    /** 31 means the last day, whatever the month. */
    @ColumnInfo(defaultValue = "31") val dayB: Int = 31,
    @ColumnInfo(defaultValue = "3") val workingDays: Int = 3,
    @ColumnInfo(defaultValue = "NONE") val weekend: WeekendRule = WeekendRule.NONE,
    /** One bit for each month with no payment, January first. */
    @ColumnInfo(defaultValue = "0") val skipMonths: Int = 0,
) {
    val repeat: Repeat get() = Repeat(repeatUnit, repeatEvery)

    fun skips(month: Month): Boolean = skipMonths and (1 shl (month.value - 1)) != 0

    val label: String
        get() = when (type) {
            ScheduleType.EVERY -> repeat.label
            ScheduleType.LAST_DAY -> "Last day of the month"
            ScheduleType.WEEKDAY -> "${nthName(nth)} ${dayName(weekday)} of the month"
            ScheduleType.LAST_WORKING_DAY -> "Last working day of the month"
            ScheduleType.BEFORE_END -> if (workingDays == 1) "1 working day before the last one" else "$workingDays working days before the last one"
            ScheduleType.TWICE -> "Twice a month"
            ScheduleType.TYPED -> "Dates you enter"
        }

    /** For lists, where there's little room. */
    val shortLabel: String
        get() = when (type) {
            ScheduleType.EVERY, ScheduleType.TWICE -> label
            ScheduleType.TYPED -> "Irregular"
            else -> "Monthly"
        }

    /** The date before any weekend rule. Dates only ever move forward as [index] grows. */
    private fun nominal(index: Long, region: HolidayRegion): LocalDate {
        if (type == ScheduleType.EVERY) return repeat.date(anchor, index)
        val first = YearMonth.from(anchor)
        if (type == ScheduleType.TWICE) {
            val month = first.plusMonths(Math.floorDiv(index, 2L))
            val day = if (Math.floorMod(index, 2L) == 0L) dayA else dayB
            return month.atDay(minOf(day, month.lengthOfMonth()))
        }
        val month = first.plusMonths(index)
        return when (type) {
            ScheduleType.LAST_DAY -> month.atEndOfMonth()
            ScheduleType.WEEKDAY -> {
                val day = DayOfWeek.of(weekday)
                month.atDay(1).with(if (nth == LAST) TemporalAdjusters.lastInMonth(day) else TemporalAdjusters.dayOfWeekInMonth(nth, day))
            }
            ScheduleType.LAST_WORKING_DAY -> month.atEndOfMonth().workingDayBefore(region)
            else -> {
                var date = month.atEndOfMonth().workingDayBefore(region)
                repeat(workingDays) { date = date.minusDays(1).workingDayBefore(region) }
                date
            }
        }
    }

    private fun indexOnOrAfter(date: LocalDate, region: HolidayRegion): Long {
        if (type == ScheduleType.EVERY) return repeat.indexOnOrAfter(anchor, date)
        val months = ChronoUnit.MONTHS.between(YearMonth.from(anchor), YearMonth.from(date))
        var index = if (type == ScheduleType.TWICE) months * 2 else months
        while (nominal(index, region) < date) index++
        return index
    }

    /** Dates between two others, both included, before any weekend rule. */
    fun nominalDates(from: LocalDate, to: LocalDate, region: HolidayRegion): List<LocalDate> {
        if (type == ScheduleType.TYPED) return emptyList()
        val start = if (startsOnAnchor && anchor > from) anchor else from
        var index = indexOnOrAfter(start, region)
        val found = mutableListOf<LocalDate>()
        while (true) {
            val date = nominal(index, region)
            if (date > to) return found
            if (!skips(date.month)) found += date
            index++
        }
    }

    /** Moves a date off a weekend or bank holiday, if that's the rule. */
    fun shifted(date: LocalDate, region: HolidayRegion): LocalDate = when (weekend) {
        WeekendRule.NONE -> date
        WeekendRule.BEFORE -> date.workingDayBefore(region)
        WeekendRule.AFTER -> date.workingDayAfter(region)
    }

    /**
     * Payments in a year, as a fraction. A year is 52 weeks or 12 months, less any skipped months.
     * Irregular pay has no yearly figure, so it counts as none.
     */
    private fun yearlyShare(): Pair<Long, Long> {
        val kept = 12L - Integer.bitCount(skipMonths)
        return when (type) {
            ScheduleType.TYPED -> 0L to 1L
            ScheduleType.TWICE -> kept * 2 to 1L
            ScheduleType.EVERY -> when (repeatUnit) {
                RepeatUnit.WEEK -> 52 * kept to 12L * repeatEvery
                RepeatUnit.MONTH -> (0L until 12L).count { !skips(repeat.date(anchor.withDayOfMonth(1), it).month) }.toLong() to repeatEvery.toLong()
                RepeatUnit.YEAR -> (if (skips(anchor.month)) 0L else 1L) to repeatEvery.toLong()
            }
            else -> kept to 1L
        }
    }

    fun yearly(amount: Money): Money = yearlyShare().let { (times, over) -> share(amount, times, over) }

    fun monthly(amount: Money): Money = yearlyShare().let { (times, over) -> share(amount, times, over * 12) }

    private fun share(amount: Money, times: Long, over: Long) = Money(
        BigDecimal.valueOf(amount.pence).multiply(BigDecimal.valueOf(times)).divide(BigDecimal.valueOf(over), 0, RoundingMode.HALF_UP).longValueExact(),
    )

    companion object {
        const val LAST = 5

        fun nthName(nth: Int) = listOf("First", "Second", "Third", "Fourth", "Last")[nth - 1]

        fun dayName(day: Int): String = DayOfWeek.of(day).getDisplayName(TextStyle.FULL, Locale.UK)
    }
}

/** One payment or payday. [nominal] is the date it had before being moved, which is how a change finds it again. */
data class Payment(val nominal: LocalDate, val date: LocalDate, val amount: Money?, val changed: Boolean = false, val paid: Boolean = false)

/**
 * The payments that really fall between two dates, both included, earliest first. [changes] move a single
 * payment or give it a different amount. A change whose date is no longer part of the schedule is ignored.
 */
fun Schedule.payments(from: LocalDate, to: LocalDate, amount: Money?, changes: List<Change>, region: HolidayRegion): List<Payment> {
    if (from > to) return emptyList()
    if (type == ScheduleType.TYPED) {
        return changes.filter { it.date in from..to }.map { Payment(it.nominal, it.date, it.money ?: amount, true) }.sortedBy { it.date }
    }
    val byDate = changes.associateBy { it.nominal }
    // The longest run without a working day is a few days, so ten either side always covers a shift.
    val usual = nominalDates(from.minusDays(10), to.plusDays(10), region)
        .filter { it !in byDate }
        .map { Payment(it, shifted(it, region), amount) }
    val changed = byDate.values
        .filter { nominalDates(it.nominal, it.nominal, region).isNotEmpty() }
        .map { Payment(it.nominal, it.date, it.money ?: amount, true) }
    return (usual + changed).filter { it.date in from..to }.sortedWith(compareBy({ it.date }, { it.nominal }))
}

/** The next few that pass [wanted], looking further ahead only when it has to. May be fewer than [count]. */
fun Schedule.upcoming(
    from: LocalDate,
    count: Int,
    amount: Money?,
    changes: List<Change>,
    region: HolidayRegion,
    wanted: (Payment) -> Boolean = { true },
): List<Payment> {
    var found = emptyList<Payment>()
    for (until in listOf(from.plusMonths(3), from.plusMonths(15), from.plusYears(12), from.plusYears(210))) {
        found = payments(from, until, amount, changes, region).filter(wanted)
        if (found.size >= count || type == ScheduleType.TYPED) break
    }
    return found.take(count)
}
