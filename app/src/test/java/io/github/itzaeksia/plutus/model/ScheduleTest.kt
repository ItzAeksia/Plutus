package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScheduleTest {
    private val england = HolidayRegion.ENGLAND_WALES
    private val scotland = HolidayRegion.SCOTLAND
    private fun day(text: String) = LocalDate.parse(text)
    private val tenner = Money(1000)
    private fun skip(vararg months: Month) = months.fold(0) { all, month -> all or (1 shl (month.value - 1)) }

    private fun Schedule.dates(from: String, to: String, region: HolidayRegion = england, changes: List<Change> = emptyList()) =
        payments(day(from), day(to), tenner, changes, region).map { it.date.toString() }

    @Test
    fun `last working day avoids weekends and Christmas`() {
        val schedule = Schedule(ScheduleType.LAST_WORKING_DAY, anchor = day("2026-12-23"))
        assertEquals(listOf("2027-01-29", "2027-02-26", "2027-03-31", "2027-04-30", "2027-05-28"), schedule.dates("2027-01-01", "2027-05-31"))
        assertEquals(listOf("2026-12-31"), schedule.dates("2026-12-01", "2026-12-31"))
    }

    @Test
    fun `working days before the last one`() {
        val schedule = Schedule(ScheduleType.BEFORE_END, anchor = day("2026-12-01"), workingDays = 3)
        // Thursday 31 is the last working day; Monday 28 is a bank holiday.
        assertEquals(listOf("2026-12-24"), schedule.dates("2026-12-01", "2026-12-31"))
        assertEquals(listOf("2026-12-29"), schedule.copy(workingDays = 2).dates("2026-12-01", "2026-12-31"))
    }

    @Test
    fun `last Friday and second Tuesday`() {
        val friday = Schedule(ScheduleType.WEEKDAY, anchor = day("2027-01-01"), weekday = 5, nth = Schedule.LAST)
        assertEquals(listOf("2027-01-29", "2027-02-26", "2027-03-26"), friday.dates("2027-01-01", "2027-03-31"))
        assertEquals(listOf("2027-01-12", "2027-02-09"), friday.copy(weekday = 2, nth = 2).dates("2027-01-01", "2027-02-28"))
        // The last Friday of March 2027 is Good Friday.
        assertEquals(listOf("2027-03-25"), friday.copy(weekend = WeekendRule.BEFORE).dates("2027-03-01", "2027-03-31"))
    }

    @Test
    fun `twice a month and the last day`() {
        val twice = Schedule(ScheduleType.TWICE, anchor = day("2027-01-20"))
        assertEquals(listOf("2027-01-15", "2027-01-31", "2027-02-15", "2027-02-28"), twice.dates("2027-01-01", "2027-02-28"))
        assertEquals(listOf("2028-02-29"), Schedule(ScheduleType.LAST_DAY, anchor = day("2027-01-20")).dates("2028-02-01", "2028-02-29"))
        assertEquals(Money(24_000), twice.yearly(tenner))
    }

    @Test
    fun `weekend rules cross month ends and differ by region`() {
        val first = Schedule(anchor = day("2027-01-01"), weekend = WeekendRule.BEFORE)
        assertEquals(listOf("2026-12-31"), first.dates("2026-12-05", "2027-01-20"))
        assertEquals(listOf("2027-01-04"), first.copy(weekend = WeekendRule.AFTER).dates("2026-12-05", "2027-01-20"))
        // Scotland's 2 January holiday is taken on the 4th in 2027.
        assertEquals(listOf("2027-01-05"), first.copy(weekend = WeekendRule.AFTER).dates("2026-12-05", "2027-01-20", scotland))
        assertEquals(listOf("2027-01-01"), first.copy(weekend = WeekendRule.NONE).dates("2026-12-05", "2027-01-20"))
    }

    @Test
    fun `pay on Christmas Day comes on Christmas Eve`() {
        val pay = Schedule(anchor = day("2026-12-25"), weekend = WeekendRule.BEFORE)
        assertEquals(listOf("2026-12-24", "2027-01-25", "2027-02-25", "2027-03-25", "2027-04-23"), pay.dates("2026-12-01", "2027-04-30"))
    }

    @Test
    fun `council tax over ten months`() {
        val schedule = Schedule(anchor = day("2027-04-01"), skipMonths = skip(Month.FEBRUARY, Month.MARCH))
        assertEquals(10, schedule.dates("2027-04-01", "2028-03-31").size)
        assertEquals(Money(10_000), schedule.yearly(tenner))
        assertEquals("2028-04-01", schedule.upcoming(day("2028-01-02"), 1, tenner, emptyList(), england).single().date.toString())
    }

    @Test
    fun `yearly costs allow for skipped months`() {
        val february = skip(Month.FEBRUARY)
        val anchor = day("2027-02-10")
        assertEquals(Money(47_667), Schedule(repeatUnit = RepeatUnit.WEEK, anchor = anchor, skipMonths = february).yearly(tenner))
        assertEquals(Money(3_000), Schedule(repeatEvery = 3, anchor = anchor, skipMonths = february).yearly(tenner))
        assertEquals(Money.ZERO, Schedule(repeatUnit = RepeatUnit.YEAR, anchor = anchor, skipMonths = february).yearly(tenner))
        assertEquals(Money(22_000), Schedule(ScheduleType.TWICE, anchor = anchor, skipMonths = february).yearly(tenner))
    }

    @Test
    fun `one payment can move or change without touching the rest`() {
        val schedule = Schedule(anchor = day("2026-11-25"))
        val moved = Change(itemId = 1, nominal = day("2026-12-25"), date = day("2026-12-18"), amount = 500)
        val paid = schedule.payments(day("2026-11-01"), day("2027-01-31"), tenner, listOf(moved), england)
        assertEquals(listOf("2026-11-25", "2026-12-18", "2027-01-25"), paid.map { it.date.toString() })
        assertEquals(listOf(1000L, 500L, 1000L), paid.map { it.amount?.pence })
        // Moved a long way, it's only found where it went.
        val far = moved.copy(date = day("2027-06-01"))
        assertEquals(emptyList(), schedule.dates("2026-12-01", "2026-12-31", changes = listOf(far)))
        assertEquals(listOf("2027-06-01", "2027-06-25"), schedule.dates("2027-06-01", "2027-06-30", changes = listOf(far)))
        // Left over from an old schedule, it's ignored.
        assertEquals(listOf("2026-12-25"), schedule.dates("2026-12-01", "2026-12-31", changes = listOf(moved.copy(nominal = day("2026-12-03")))))
    }

    @Test
    fun `a moved payment with a weekend rule is found by its original date`() {
        val schedule = Schedule(anchor = day("2027-01-31"), weekend = WeekendRule.BEFORE) // A Sunday, so paid Friday 29.
        val change = Change(itemId = 1, nominal = day("2027-01-31"), date = day("2027-01-31"), amount = null)
        assertEquals(listOf("2027-01-31"), schedule.dates("2027-01-20", "2027-02-10", changes = listOf(change)))
    }

    @Test
    fun `irregular pay is only what's typed`() {
        val typed = Schedule(ScheduleType.TYPED, anchor = day("2027-01-01"))
        assertEquals(emptyList(), typed.dates("2027-01-01", "2028-01-01"))
        val changes = listOf(Change(incomeId = 1, nominal = day("2027-03-02"), date = day("2027-03-02")), Change(incomeId = 1, nominal = day("2027-01-09"), date = day("2027-01-10"), amount = 5))
        assertEquals(listOf("2027-01-10", "2027-03-02"), typed.dates("2027-01-01", "2028-01-01", changes = changes))
        assertEquals(Money.ZERO, typed.yearly(tenner))
    }

    @Test
    fun `every kind of schedule moves forward, a day at a time over five years`() {
        val anchor = day("2026-12-31")
        val all = ScheduleType.entries.filter { it != ScheduleType.TYPED && it != ScheduleType.EVERY }.map { Schedule(it, anchor = anchor) } +
            (1..15).map { Schedule(ScheduleType.BEFORE_END, anchor = anchor, workingDays = it) } +
            (1..5).flatMap { nth -> (1..7).map { Schedule(ScheduleType.WEEKDAY, anchor = anchor, nth = nth, weekday = it) } } +
            Repeat.common.map { Schedule(repeatUnit = it.unit, repeatEvery = it.every, anchor = anchor) }
        for (base in all) for (rule in WeekendRule.entries) for (region in HolidayRegion.entries) {
            val schedule = base.copy(weekend = rule)
            val whole = schedule.payments(day("2024-01-01"), day("2029-01-01"), tenner, emptyList(), region)
            assertEquals(whole.map { it.date }.sorted(), whole.map { it.date }, "$schedule")
            if (rule != WeekendRule.NONE) assertTrue(whole.all { it.date.isWorkingDay(region) }, "$schedule")
            // Asking month by month must find exactly the same payments as asking once.
            val parts = (0L until 60L).flatMap {
                val start = day("2024-01-01").plusMonths(it)
                schedule.payments(start, start.plusMonths(1).minusDays(1), tenner, emptyList(), region)
            }
            assertEquals(whole.filter { it.date < day("2029-01-01") }, parts, "$schedule in $region")
        }
    }

    @Test
    fun `the form names what's wrong`() {
        val form = ScheduleDraft(date = day("2027-01-05"))
        assertNull(form.error)
        assertNotNull(form.copy(type = ScheduleType.TWICE, dayA = "20", dayB = "10").error)
        assertNotNull(form.copy(type = ScheduleType.TWICE, dayA = "", dayB = "10").error)
        assertNotNull(form.copy(type = ScheduleType.BEFORE_END, workingDays = "0").error)
        assertNotNull(form.copy(skipMonths = 0xFFF).error)
        assertNotNull(form.copy(unit = RepeatUnit.YEAR, skipMonths = skip(Month.JANUARY)).error)
        assertNull(form.copy(type = ScheduleType.TYPED, skipMonths = 0xFFF, every = "x").error)
    }

    @Test
    fun `the form gives back the schedule it was opened with`() {
        val anchor = day("2027-01-31")
        for (type in ScheduleType.entries) {
            val schedule = Schedule(type, anchor = anchor, weekday = 2, nth = 3, dayA = 4, dayB = 20, workingDays = 6)
            assertEquals(schedule, ScheduleDraft.from(schedule, day("2027-01-10"), england).toSchedule(), "$type")
        }
        val monday = Schedule(repeatUnit = RepeatUnit.WEEK, repeatEvery = 4, anchor = day("2026-01-05"), weekend = WeekendRule.AFTER)
        val opened = assertNotNull(ScheduleDraft.from(monday, day("2027-01-10"), england).toSchedule())
        assertEquals(DayOfWeek.MONDAY, opened.anchor.dayOfWeek)
        assertEquals(monday.dates("2027-01-10", "2028-01-10"), opened.dates("2027-01-10", "2028-01-10"))
    }
}
