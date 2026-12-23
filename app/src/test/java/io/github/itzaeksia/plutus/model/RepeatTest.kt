package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RepeatTest {
    private fun day(text: String) = LocalDate.parse(text)
    private fun item(repeat: Repeat, anchor: String, first: Boolean = false) = Item(
        name = "Test", kind = Kind.BILL, amount = 1000, category = Category.OTHER,
        schedule = Schedule(repeatUnit = repeat.unit, repeatEvery = repeat.every, anchor = day(anchor), startsOnAnchor = first),
    )

    private val england = HolidayRegion.ENGLAND_WALES
    private fun Item.dates(from: LocalDate, to: LocalDate) = schedule.payments(from, to, money, emptyList(), england).map { it.date }
    private fun Item.nextDate(today: LocalDate) = schedule.upcoming(today, 1, money, emptyList(), england).single().date
    private fun Repeat.yearly(amount: Money) = Schedule(repeatUnit = unit, repeatEvery = every, anchor = day("2027-01-05")).yearly(amount)
    private fun Repeat.monthly(amount: Money) = Schedule(repeatUnit = unit, repeatEvery = every, anchor = day("2027-01-05")).monthly(amount)

    @Test
    fun `the 31st uses the last day of short months and then comes back`() {
        val rent = item(Repeat.MONTHLY, "2027-01-31")
        assertEquals(
            listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31").map(::day),
            rent.dates(day("2027-01-01"), day("2027-05-31")),
        )
    }

    @Test
    fun `29 February yearly lands on the 28th until the next leap year`() {
        val yearly = item(Repeat.YEARLY, "2028-02-29")
        assertEquals(day("2029-02-28"), yearly.nextDate(day("2028-03-01")))
        assertEquals(day("2032-02-29"), yearly.nextDate(day("2031-03-01")))
    }

    @Test
    fun `4-weekly carries across years`() {
        val bill = item(Repeat.FOUR_WEEKLY, "2026-12-18")
        assertEquals(day("2027-01-15"), bill.nextDate(day("2026-12-19")))
        assertEquals(13, bill.dates(day("2026-12-18"), day("2027-12-16")).size)
    }

    @Test
    fun `a payment due today is the next payment`() {
        assertEquals(day("2026-12-23"), item(Repeat.MONTHLY, "2026-12-23").nextDate(day("2026-12-23")))
        assertEquals(day("2027-01-23"), item(Repeat.MONTHLY, "2026-12-23").nextDate(day("2026-12-24")))
    }

    @Test
    fun `dates run back before the anchor unless it was the first payment`() {
        val old = item(Repeat.MONTHLY, "2027-01-05")
        val new = item(Repeat.MONTHLY, "2027-01-05", first = true)
        assertEquals(listOf(day("2026-12-05")), old.dates(day("2026-12-01"), day("2026-12-31")))
        assertEquals(emptyList(), new.dates(day("2026-12-01"), day("2026-12-31")))
        assertEquals(day("2027-01-05"), new.nextDate(day("2026-10-01")))
        assertEquals(day("2026-10-05"), old.nextDate(day("2026-10-01")))
    }

    @Test
    fun `the next date is always right, checked day by day`() {
        val anchors = listOf("2024-02-29", "2026-01-31", "2026-08-30", "2026-12-23", "2027-12-31")
        val repeats = Repeat.common + Repeat(RepeatUnit.WEEK, 3) + Repeat(RepeatUnit.MONTH, 7) + Repeat(RepeatUnit.YEAR, 2)
        for (repeat in repeats) for (anchor in anchors) {
            val item = item(repeat, anchor)
            val every = (-400L..400L).map { repeat.date(day(anchor), it) }
            assertEquals(every.sorted(), every)
            var today = day("2025-06-01")
            while (today < day("2029-06-01")) {
                assertEquals(every.first { it >= today }, item.nextDate(today), "$repeat from $anchor on $today")
                today = today.plusDays(1)
            }
        }
    }

    @Test
    fun `a year is 52 weeks or 12 months`() {
        val tenner = Money(1000)
        assertEquals(Money(52_000), Repeat.WEEKLY.yearly(tenner))
        assertEquals(Money(26_000), Repeat.FORTNIGHTLY.yearly(tenner))
        assertEquals(Money(13_000), Repeat.FOUR_WEEKLY.yearly(tenner))
        assertEquals(Money(12_000), Repeat.MONTHLY.yearly(tenner))
        assertEquals(Money(4_000), Repeat.QUARTERLY.yearly(tenner))
        assertEquals(Money(1000), Repeat.YEARLY.yearly(tenner))
        assertEquals(Money(4333), Repeat.WEEKLY.monthly(tenner))
        assertEquals(Money(1083), Repeat.FOUR_WEEKLY.monthly(tenner))
        assertEquals(Money(83), Repeat.YEARLY.monthly(tenner))
    }

    @Test
    fun `labels and limits`() {
        assertEquals("Every 4 weeks", Repeat.FOUR_WEEKLY.label)
        assertEquals("Every 5 months", Repeat(RepeatUnit.MONTH, 5).label)
        assertFailsWith<IllegalArgumentException> { Repeat(RepeatUnit.WEEK, 0) }
        assertTrue(Repeat.common.map { it.label }.toSet().size == Repeat.common.size)
    }
}
