package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SharingTest {
    private val today = LocalDate.parse("2027-01-14")
    private val england = HolidayRegion.ENGLAND_WALES
    private fun day(text: String) = LocalDate.parse(text)

    private fun entry(
        amount: Long = 2_000, ways: Int = 1, own: Long? = null, paysAll: Boolean = true, first: String = "2027-01-20",
        events: List<Event> = emptyList(), changes: List<Change> = emptyList(), prices: List<Price> = emptyList(), paid: List<Paid> = emptyList(), currency: String = "GBP",
    ) = ItemWithEvents(
        Item(1, "Family plan", Kind.SUBSCRIPTION, amount, currency, Category.TV, Schedule(anchor = day(first)), shareWays = ways, shareAmount = own, paysAll = paysAll),
        events, changes, prices, paid,
    )

    private val pay = listOf(IncomeWithChanges(Income(1, "Shop", 100_000, schedule = Schedule(anchor = day("2027-01-08"))), emptyList()))

    @Test
    fun `paying it all takes the whole price before payday but counts your share`() {
        val all = entry(ways = 4)
        assertEquals(Money(2_000), outlook(listOf(all), pay, null, today, england)!!.leaving.single().amount)
        val totals = totals(listOf(all), today, "GBP", england).single()
        assertEquals(listOf(500L, 500L, 500L, 6_000L), listOf(totals.thisMonth, totals.stillToLeave, totals.monthly, totals.yearly).map { it.pence })

        val share = entry(ways = 4, paysAll = false)
        assertEquals(Money(500), outlook(listOf(share), pay, null, today, england)!!.leaving.single().amount)
        assertEquals(Money(500), totals(listOf(share), today, "GBP", england).single().thisMonth)
    }

    @Test
    fun `ten pounds split three ways rounds to the penny`() = assertEquals(Money(333), entry(1_000, ways = 3).monthly(today))

    @Test
    fun `price changes and one-off amounts are shared too`() {
        val up = entry(ways = 2, prices = listOf(Price(1, 1, day("2027-01-15"), 3_000)))
        assertEquals(Money(1_500), totals(listOf(up), today, "GBP", england).single().thisMonth)
        // A typed share stays put, and can't be more than the price.
        val own = entry(own = 700, prices = listOf(Price(1, 1, day("2027-01-15"), 3_000)))
        assertEquals(Money(700), totals(listOf(own), today, "GBP", england).single().thisMonth)
        assertEquals(Money(300), own.item.myShare(Money(300)))
        // Someone who only pays a share types what they themselves paid.
        val change = listOf(Change(1, 1, null, day("2027-01-20"), day("2027-01-20"), 800))
        assertEquals(Money(800), totals(listOf(entry(ways = 2, paysAll = false, changes = change)), today, "GBP", england).single().thisMonth)
        assertEquals(Money(400), totals(listOf(entry(ways = 2, changes = change)), today, "GBP", england).single().thisMonth)
    }

    @Test
    fun `the form checks a share and keeps it`() {
        val form = Draft(name = "A", amount = "20", schedule = ScheduleDraft(date = today), shared = true)
        assertEquals(Money(1_000), form.myCost)
        assertNotNull(form.copy(shareWays = "1").shareError)
        assertNotNull(form.copy(equalShare = false).shareError)
        assertNotNull(form.copy(equalShare = false, shareAmount = "20.01").shareError)
        val saved = form.copy(equalShare = false, shareAmount = "7.50", paysAll = false).toItem(null)!!
        assertEquals(listOf(1, 750L, false), listOf(saved.shareWays, saved.shareAmount, saved.paysAll))
        val again = Draft.from(ItemWithEvents(saved, emptyList()), today, england)
        assertEquals(saved, again.toItem(saved))
        // Turning it off clears it.
        assertEquals(false, again.copy(shared = false).toItem(saved)!!.isShared)
    }

    private fun event(id: Long, type: EventType, date: String) = Event(id, 1, type, day(date))

    @Test
    fun `savings count payments that would have gone, for a year`() {
        fun saved(vararg events: Event, ways: Int = 1) = entry(first = "2025-01-20", ways = ways, events = events.toList()).saved(today, england).pence
        assertEquals(0, saved(event(1, EventType.ADDED, "2025-01-01")))
        // 20 October, November and December.
        assertEquals(6_000, saved(event(1, EventType.CANCELLED, "2026-10-01")))
        assertEquals(1_500, saved(event(1, EventType.CANCELLED, "2026-10-01"), ways = 4))
        assertEquals(24_000, saved(event(1, EventType.CANCELLED, "2025-02-01")))
        // Cancelled, started again, then cancelled again.
        assertEquals(4_000, saved(event(1, EventType.CANCELLED, "2026-08-01"), event(2, EventType.RESTARTED, "2026-09-01"), event(3, EventType.CANCELLED, "2026-12-01")))
        assertEquals(0, saved(event(1, EventType.CANCELLED, "2026-10-01"), event(2, EventType.RESTARTED, "2026-10-01")))
        // Pausing isn't cancelling.
        assertEquals(0, saved(event(1, EventType.PAUSED, "2026-10-01")))
    }

    @Test
    fun `a payment already ticked off wasn't saved`() {
        val entry = entry(events = listOf(event(1, EventType.CANCELLED, "2026-12-20")), first = "2026-12-20", paid = listOf(Paid(1, day("2026-12-20"), 0)))
        assertEquals(Money.ZERO, entry.saved(today, england))
        assertEquals(emptyList(), savings(listOf(entry), today, england))
    }

    @Test
    fun `what if adds up each currency on its own`() {
        val found = whatIf(listOf(entry(ways = 4), entry(1_000), entry(500, currency = "USD")), today, day("2027-02-08"), "GBP", england)
        assertEquals(listOf("GBP", "USD"), found.map { it.currency })
        assertEquals(listOf(1_500L, 18_000L, 3_000L), found[0].let { listOf(it.monthly.pence, it.yearly.pence, it.beforePayday!!.pence) })
        assertNull(whatIf(listOf(entry()), today, null, "GBP", england).single().beforePayday)
    }

    // ---- Spending ----

    private fun spent(id: Long, pence: Long, date: String = "2027-01-14", refund: Boolean = false, of: Long? = null, category: Category = Category.GROCERIES, back: String? = null, warranty: String? = null) =
        Spending(id, "Tesco", pence, category = category, date = day(date), refund = refund, refundOf = of, returnBy = back?.let(::day), warrantyEnds = warranty?.let(::day), addedAt = id)

    @Test
    fun `a refund counts on the day it comes back and never beats the receipt`() {
        val bought = spent(1, 5_000, "2026-12-20")
        val part = spent(2, 2_000, refund = true, of = 1)
        val all = listOf(bought, part)
        assertEquals(Money(3_000), bought.remaining(all))
        assertEquals(Money(102_000), outlook(emptyList(), pay, null, today, england, all)!!.leftOver!!.amount)

        val form = SpendingDraft.refundFor(SpendingWithPhotos(bought), all, today)
        assertEquals("30.00", form.amount)
        assertNull(form.firstError)
        assertEquals("Only £30.00 of that receipt is left to refund", form.withAmount("30.01").firstError)
        // Editing the first refund can use its own amount again.
        assertNull(SpendingDraft.from(SpendingWithPhotos(part), all).withAmount("50").firstError)
        assertEquals(listOf(true, 1L), form.toSpending(null, 9)!!.let { listOf(it.refund, it.refundOf) })
    }

    @Test
    fun `a split always adds up`() {
        val form = SpendingDraft(shop = "Tesco", amount = "10", date = today, category = Category.GROCERIES, splits = listOf(SplitDraft(Category.CLOTHES, "4"), SplitDraft(Category.HOME, "1.50")))
        assertNull(form.firstError)
        assertEquals(Money(450), form.unsplit)
        assertNotNull(form.copy(amount = "5").splitError)
        assertNotNull(form.copy(splits = listOf(SplitDraft(Category.CLOTHES, ""))).splitError)
        val saved = SpendingWithPhotos(form.toSpending(null, 1)!!, splits = form.toSplits())
        assertEquals(listOf(Category.GROCERIES to Money(450), Category.CLOTHES to Money(400), Category.HOME to Money(150)), saved.parts)
        val back = SpendingWithPhotos(spent(5, 100, refund = true, category = Category.CLOTHES))
        assertEquals(
            listOf(Category.GROCERIES to Money(450), Category.CLOTHES to Money(300), Category.HOME to Money(150)),
            spentOn(java.time.YearMonth.of(2027, 1), listOf(saved, back), "GBP"),
        )
    }

    @Test
    fun `return dates follow the receipt's date until picked by hand`() {
        val form = SpendingDraft(shop = "A", amount = "1", date = today, returnDays = 28, warrantyYears = 1)
        assertEquals(day("2027-02-11") to day("2028-01-14"), form.lastReturn to form.warranty)
        assertEquals(day("2027-02-10"), form.withDate(day("2027-01-13")).lastReturn)
        assertNotNull(form.copy(returnDays = null, returnBy = day("2027-01-13")).datesError)
        val saved = form.toSpending(null, 1)!!
        assertEquals(form.lastReturn, SpendingDraft.from(SpendingWithPhotos(saved)).lastReturn)
        assertNull(form.copy(refund = true).toSpending(null, 1)!!.returnBy)
    }

    private fun reminders(vararg spending: Spending) = reminders(
        emptyList(), emptyList(), "1", LocalTime.of(9, 0), LocalDateTime.parse("2026-12-01T00:00"), LocalDateTime.parse("2028-02-01T00:00"), england, spending.toList(),
    )

    @Test
    fun `returns and warranties remind you, unless it's all been refunded`() {
        val bought = spent(1, 5_000, "2026-11-27", back = "2026-12-25", warranty = "2027-11-27")
        val found = reminders(bought)
        assertEquals(listOf("2026-12-22", "2026-12-25", "2027-11-13"), found.map { it.at.toLocalDate().toString() })
        assertEquals(3, found.map { it.name }.toSet().size)
        assertEquals("Last day to return things to Tesco", found[1].title)
        assertEquals(emptyList(), reminders(bought, spent(2, 5_000, refund = true, of = 1)))
        assertEquals(3, reminders(bought, spent(2, 100, refund = true, of = 1)).size)
        // Nothing before it was bought.
        assertEquals(1, reminders(spent(1, 1, "2026-12-24", back = "2026-12-25")).size)
        assertEquals(listOf(1L), deadlines(emptyList(), emptyList(), day("2026-12-20"), england, listOf(bought)).map { it.spendingId })
    }

    @Test
    fun `repeating a receipt starts next month`() {
        val form = spent(1, 999, "2027-01-02").toBill(today)
        assertEquals(listOf("Tesco", "9.99", day("2027-02-02")), listOf(form.name, form.amount, form.schedule.date))
        val item = ItemWithEvents(form.toItem(null)!!, emptyList())
        assertEquals(emptyList(), item.payments(day("2027-01-01"), day("2027-01-31"), england))
        assertEquals(day("2027-02-02"), item.nextPayment(today, england)?.date)
        // One from months ago doesn't start in the past.
        assertEquals(day("2027-02-02"), spent(1, 999, "2026-09-02").toBill(today).schedule.date)
    }

    @Test
    fun `this pay period is compared with the same days of the last`() {
        val now = listOf(spent(1, 1_000, "2027-01-08"), spent(2, 500, "2027-01-14"))
        assertNull(periodSpending(pay, now, today, england)!!.before)
        // The 8th to the 14th counts. The 20th doesn't, because it's further into the period than today is.
        val all = now + spent(3, 4_000, "2026-12-14") + spent(4, 9_000, "2026-12-20") + spent(5, 700, "2026-12-09", refund = true)
        val found = periodSpending(pay, all, today, england)!!
        assertEquals(listOf(7L, 1_500L, 3_300L), listOf(found.day.toLong(), found.spent.pence, found.before!!.pence))
        assertNull(periodSpending(emptyList(), all, today, england))
    }
}
