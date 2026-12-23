package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemindersTest {
    private val england = HolidayRegion.ENGLAND_WALES
    private val nine = LocalTime.of(9, 0)
    private fun day(text: String) = LocalDate.parse(text)

    private fun entry(
        date: String = "2027-01-15", amount: Long = 1000, id: Long = 1, name: String = "Test", prices: List<Price> = emptyList(),
        paid: List<Paid> = emptyList(), changes: List<Change> = emptyList(), edit: (Item) -> Item = { it },
    ) = ItemWithEvents(
        edit(Item(id, name, Kind.BILL, amount, "GBP", Category.OTHER, Schedule(anchor = day(date)))), emptyList(), changes, prices, paid,
    )

    private fun all(vararg entries: ItemWithEvents, cards: List<PayCard> = emptyList(), usual: String = "1", from: String = "2027-01-01T00:00", to: String = "2027-01-31T23:59") =
        reminders(entries.toList(), cards, usual, nine, LocalDateTime.parse(from), LocalDateTime.parse(to), england)

    @Test
    fun `the usual reminder is the day before at nine`() {
        val one = all(entry()).single()
        assertEquals(LocalDateTime.parse("2027-01-14T09:00"), one.at)
        assertEquals("Test: £10.00 tomorrow", one.title)
        assertFalse(one.loud)
    }

    @Test
    fun `an item can have its own days, or none`() {
        assertEquals(listOf("08", "14", "15"), all(entry { it.copy(remind = "7,1,0") }).map { it.at.toString().substring(8, 10) })
        assertEquals(emptyList(), all(entry { it.copy(remind = RemindRule.NONE) }))
        assertEquals(emptyList(), all(entry(), usual = RemindRule.NONE))
        // A payment next month still reminds this month.
        assertEquals("2027-01-29T09:00", all(entry("2027-02-12") { it.copy(remind = "14") }).last().at.toString())
    }

    @Test
    fun `reminders follow a moved payment and skip ones already dealt with`() {
        val moved = Change(itemId = 1, nominal = day("2027-01-15"), date = day("2027-01-20"), amount = null)
        assertEquals("2027-01-19T09:00", all(entry(changes = listOf(moved))).single().at.toString())
        assertEquals(emptyList(), all(entry(changes = listOf(moved.copy(amount = 0)))))
        assertEquals(emptyList(), all(entry(paid = listOf(Paid(1, day("2027-01-15"), 0)))))
        assertEquals(emptyList(), all(entry { it.copy(status = Status.CANCELLED, trialEnds = day("2027-01-10"), contractEnds = day("2027-03-01")) }))
    }

    @Test
    fun `splitting time up never loses or repeats a reminder`() {
        val entries = arrayOf(
            entry { it.copy(remind = "7,3,1,0", contractEnds = day("2027-03-20")) },
            entry("2027-01-04", id = 2, prices = listOf(Price(1, 2, day("2027-02-01"), 5))) { it.copy(schedule = Schedule(repeatUnit = RepeatUnit.WEEK, anchor = day("2027-01-04")), trialEnds = day("2027-01-20")) },
        )
        val whole = all(*entries, to = "2027-04-30T00:00")
        val hours = generateSequence(LocalDateTime.parse("2027-01-01T00:00")) { it.plusHours(5) }.takeWhile { it < LocalDateTime.parse("2027-04-30T00:00") }
            .flatMap { all(*entries, from = it.toString(), to = minOf(it.plusHours(5), LocalDateTime.parse("2027-04-30T00:00")).toString()) }.toList()
        assertEquals(whole, hours)
        assertTrue(whole.size > 30)
        assertEquals(whole.size, whole.map { it.name }.toSet().size)
    }

    @Test
    fun `a trial warns three days before, sounds the alarm the day before, and has a last day`() {
        val trial = entry("2027-01-21", 1299) { it.copy(name = "Netflix", trialEnds = day("2027-01-20"), schedule = it.schedule.copy(startsOnAnchor = true)) }
        val list = all(trial)
        assertEquals(listOf("2027-01-17T09:00", "2027-01-19T09:00", "2027-01-20T09:00"), list.map { it.at.toString() })
        assertEquals(listOf(false, true, false), list.map { it.loud })
        assertEquals("Cancel by Wed 20 Jan, or you'll be charged £12.99.", list[1].text)
        // The month after, it's an ordinary payment.
        assertEquals(ReminderKind.PAYMENT, all(trial, from = "2027-02-01T00:00", to = "2027-02-28T00:00").single().kind)
    }

    @Test
    fun `a contract says when to upgrade, when to tell them, and when it ends`() {
        val contract = entry { it.copy(name = "Broadband", remind = "", contractEnds = day("2027-06-30"), noticeDays = 30, upgradeDays = 45) }
        assertEquals(day("2027-05-16"), contract.item.upgradeFrom)
        assertEquals(day("2027-05-31"), contract.item.noticeBy)
        val list = all(contract, to = "2027-12-31T00:00")
        assertEquals(
            listOf("UPGRADE 2027-05-16", "NOTICE 2027-05-24", "NOTICE 2027-05-30", "CONTRACT_END 2027-06-23"),
            list.map { "${it.kind} ${it.at.toLocalDate()}" },
        )
        assertTrue("tell them by Mon 31 May" in list[0].text)
        // No notice needed and no early upgrades leaves just the end.
        assertEquals(listOf(ReminderKind.CONTRACT_END), all(entry { it.copy(remind = "", contractEnds = day("2027-06-30"), noticeDays = 0, upgradeDays = 0) }, to = "2027-12-31T00:00").map { it.kind })
    }

    @Test
    fun `a card lists only what will really fail`() {
        val card = PayCard(4, "Monzo card", day("2027-02-28"))
        val on = entry(id = 1, name = "Netflix") { it.copy(paymentMethod = " monzo CARD ", remind = "") }
        val off = entry(id = 2, name = "Rent") { it.copy(paymentMethod = "Bank", remind = "") }
        val stopped = entry(id = 3, name = "Gym") { it.copy(paymentMethod = "Monzo card", status = Status.CANCELLED) }
        val one = all(on, off, stopped, cards = listOf(card)).single()
        assertEquals("2027-01-28T09:00", one.at.toString())
        assertEquals("Update it with Netflix, or the payment will fail.", one.text)
        assertEquals(emptyList(), all(off, cards = listOf(card)))
        assertEquals("A, B, C, D and 2 more", listed(listOf("A", "B", "C", "D", "E", "F")))
    }

    @Test
    fun `prices change from their date and not before`() {
        val entry = entry("2026-12-15", 999, prices = listOf(Price(1, 1, day("2027-03-01"), 1299), Price(2, 1, day("2028-01-01"), 1499)))
        assertEquals(listOf(999L, 999L, 1299L, 1299L), entry.payments(day("2027-01-01"), day("2027-04-30"), england).map { it.amount?.pence })
        assertEquals(Money(1299 * 12), entry.yearly(day("2027-06-01")))
        assertEquals(1299, entry.nextPrice(day("2027-02-01"))?.amount)
        val note = all(entry.copy(item = entry.item.copy(remind = "")), from = "2027-02-01T00:00", to = "2027-03-01T00:00").single()
        assertEquals("Test goes up to £12.99", note.title)
        assertEquals("2027-02-22T09:00", note.at.toString())
    }

    @Test
    fun `editing the price can start today or correct a mistake`() {
        val today = day("2027-01-20")
        val plain = entry("2027-01-15", 999)
        val dearer = plain.item.copy(amount = 1299, notes = "x")
        assertEquals(plain.item.copy(notes = "x") to Price(itemId = 1, start = today, amount = 1299), plain.edited(dearer, today, true))
        assertEquals(dearer to null, plain.edited(dearer, today, false))
        // Not touching the price leaves the original and its history alone.
        val risen = plain.copy(prices = listOf(Price(5, 1, day("2027-01-01"), 1299)))
        assertEquals(plain.item.copy(notes = "x") to null, risen.edited(dearer, today, true))
        assertEquals(plain.item to Price(5, 1, day("2027-01-01"), 1399), risen.edited(plain.item.copy(amount = 1399), today, false))
        assertEquals("12.99", Draft.from(risen, today, england).amount)
    }

    @Test
    fun `ticking off a payment takes it out of what's still to leave`() {
        val today = day("2027-01-14")
        val paid = entry(paid = listOf(Paid(1, day("2027-01-15"), 500)))
        assertEquals(Money.ZERO, totals(listOf(paid), today, "GBP", england).single().stillToLeave)
        assertEquals(Money(1000), totals(listOf(paid), today, "GBP", england).single().thisMonth)
        val pay = listOf(IncomeWithChanges(Income(1, "Shop", 5000, schedule = Schedule(anchor = day("2027-01-10"))), emptyList()))
        assertEquals(emptyList(), outlook(listOf(paid), pay, null, today, england)?.leaving)
        // Counting from payday it still came out of the pay. A balance typed after paying already has it taken off.
        fun left(balance: Balance?) = outlook(listOf(paid), pay, balance, today, england)?.leftOver?.amount?.pence
        assertEquals(4000, left(null))
        assertEquals(3000, left(Balance(amount = 3000, currency = "GBP", date = today, at = 600)))
        assertEquals(2000, left(Balance(amount = 3000, currency = "GBP", date = today, at = 400)))
    }

    @Test
    fun `deadlines show the next thing to do`() {
        val contract = entry { it.copy(name = "Phone", contractEnds = day("2027-06-30"), noticeDays = 30, upgradeDays = 45) }
        fun at(date: String) = deadlines(listOf(contract), emptyList(), day(date), england).singleOrNull()?.text
        assertNull(at("2027-03-01"))
        assertEquals("You can upgrade from Sun 16 May", at("2027-05-01"))
        assertEquals("You can upgrade now. Tell them by Mon 31 May to leave", at("2027-05-20"))
        assertEquals("You can upgrade now. Contract ends Wed 30 Jun", at("2027-06-10"))
        assertNull(at("2027-07-01"))
        // The common case: 30 days for both.
        val same = contract.copy(item = contract.item.copy(upgradeDays = 30))
        assertEquals("Upgrade from Mon 31 May, or tell them by then if you're leaving", deadlines(listOf(same), emptyList(), day("2027-05-20"), england).single().text)
        assertEquals("You can upgrade now. Tell them by Mon 31 May to leave", deadlines(listOf(same), emptyList(), day("2027-05-31"), england).single().text)
        val card = PayCard(1, "Visa", day("2027-01-31"))
        assertNotNull(deadlines(listOf(entry { it.copy(paymentMethod = "Visa") }), listOf(card), day("2027-01-10"), england).singleOrNull()?.cardId)
    }

    @Test
    fun `reminder choices read well`() {
        assertEquals("7,1", RemindRule.toggle("1", 7))
        assertEquals("", RemindRule.toggle("1", 1))
        assertEquals("7 days before and the day before", RemindRule.describe(listOf(7, 1)))
        assertEquals("On the day", RemindRule.describe(listOf(0)))
    }

    @Test
    fun `snoozing is three hours but never the middle of the night`() {
        fun until(text: String) = snoozeUntil(LocalDateTime.parse(text), nine).toString()
        assertEquals("2027-01-14T12:05", until("2027-01-14T09:05"))
        assertEquals("2027-01-15T09:00", until("2027-01-14T19:30"))
        assertEquals("2027-01-15T09:00", until("2027-01-14T23:30"))
        assertEquals("2027-01-14T09:00", until("2027-01-14T01:00"))
    }

    @Test
    fun `starting a trial sets the first payment, and card numbers are refused`() {
        val draft = Draft(name = "Netflix", amount = "12.99", schedule = ScheduleDraft(date = day("2027-01-01"))).withTrial(day("2027-01-20"))
        val item = assertNotNull(draft.toItem(null))
        assertEquals(day("2027-01-21"), item.schedule.anchor)
        assertTrue(item.schedule.startsOnAnchor)
        assertNotNull(draft.copy(paymentMethod = "4111 1111 1111 1111").firstError)
        assertNull(draft.copy(paymentMethod = "Visa ending 1111").firstError)
        assertNotNull(draft.copy(contractEnds = day("2027-01-20"), noticeDays = "").firstError)
    }
}
