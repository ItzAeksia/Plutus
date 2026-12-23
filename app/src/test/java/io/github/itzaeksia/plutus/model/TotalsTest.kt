package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TotalsTest {
    private val today = LocalDate.parse("2026-12-23")
    private val england = HolidayRegion.ENGLAND_WALES
    private fun day(text: String) = LocalDate.parse(text)

    private fun entry(
        amount: Long,
        anchor: String,
        repeat: Repeat = Repeat.MONTHLY,
        category: Category = Category.TV,
        currency: String = "GBP",
        status: Status = Status.ACTIVE,
        events: List<Pair<EventType, String>> = emptyList(),
    ) = ItemWithEvents(
        Item(1, "Test", Kind.SUBSCRIPTION, amount, currency, category, Schedule(repeatUnit = repeat.unit, repeatEvery = repeat.every, anchor = day(anchor)), status = status),
        events.mapIndexed { i, (type, date) -> Event(i + 1L, 1, type, day(date)) },
    )

    @Test
    fun `this month splits into gone and still to leave`() {
        val gbp = totals(listOf(entry(1000, "2026-12-05"), entry(2000, "2026-12-23"), entry(400, "2026-12-31")), today, "GBP", england).single()
        assertEquals(Money(3400), gbp.thisMonth)
        assertEquals(Money(2400), gbp.stillToLeave)
        assertEquals(Money(3400), gbp.monthly)
        assertEquals(Money(40_800), gbp.yearly)
    }

    @Test
    fun `weekly payments are all counted, and yearly ones only in their month`() {
        val gbp = totals(listOf(entry(500, "2026-12-02", Repeat.WEEKLY), entry(9900, "2027-03-01", Repeat.YEARLY)), today, "GBP", england).single()
        assertEquals(Money(2500), gbp.thisMonth) // 2, 9, 16, 23 and 30 December
        assertEquals(Money(1000), gbp.stillToLeave)
        assertEquals(Money(35_900), gbp.yearly)
    }

    @Test
    fun `currencies are never added together`() {
        val all = totals(listOf(entry(1000, "2026-12-05", currency = "USD"), entry(100, "2026-12-05"), entry(5000, "2026-12-05", currency = "EUR")), today, "GBP", england)
        assertEquals(listOf("GBP", "EUR", "USD"), all.map { it.currency })
        assertEquals(listOf(100L, 5000L, 1000L), all.map { it.thisMonth.pence })
    }

    @Test
    fun `categories add up to the total, largest first`() {
        val gbp = totals(
            listOf(
                entry(999, "2026-12-05"), entry(333, "2026-12-05", Repeat.WEEKLY),
                entry(80_000, "2026-12-01", category = Category.HOUSING), entry(1099, "2026-12-11", category = Category.MUSIC),
            ),
            today, "GBP", england,
        ).single()
        assertEquals(listOf(Category.HOUSING, Category.TV, Category.MUSIC), gbp.categories.map { it.category })
        assertEquals(gbp.yearly.pence, gbp.categories.sumOf { it.yearly.pence })
        assertEquals(gbp.monthly.pence, gbp.categories.sumOf { it.monthly.pence })
        assertEquals(2, gbp.categories[1].count)
    }

    @Test
    fun `cancelling keeps what already left this month`() {
        val cancelled = entry(1000, "2026-12-05", status = Status.CANCELLED, events = listOf(EventType.ADDED to "2026-01-01", EventType.CANCELLED to "2026-12-20"))
        val gbp = totals(listOf(cancelled), today, "GBP", england).single()
        assertEquals(Money(1000), gbp.thisMonth)
        assertEquals(Money.ZERO, gbp.stillToLeave)
        assertEquals(Money.ZERO, gbp.yearly)
        assertEquals(emptyList(), totals(listOf(cancelled), day("2027-01-02"), "GBP", england))
        assertNull(cancelled.nextPayment(today, england))
    }

    @Test
    fun `payments missed while paused stay missed after resuming`() {
        val entry = entry(500, "2026-12-02", Repeat.WEEKLY, events = listOf(EventType.PAUSED to "2026-12-09", EventType.RESUMED to "2026-12-23"))
        assertEquals(listOf("2026-12-02", "2026-12-23", "2026-12-30").map(::day), entry.payments(day("2026-12-01"), day("2026-12-31"), england).map { it.date })
    }

    @Test
    fun `pausing and resuming on the same day changes nothing`() {
        val entry = entry(500, "2026-12-23", events = listOf(EventType.PAUSED to "2026-12-23", EventType.RESUMED to "2026-12-23"))
        assertEquals(1, entry.payments(today, today, england).size)
    }

    @Test
    fun `nothing added means no totals`() = assertEquals(emptyList(), totals(emptyList(), today, "GBP", england))
}
