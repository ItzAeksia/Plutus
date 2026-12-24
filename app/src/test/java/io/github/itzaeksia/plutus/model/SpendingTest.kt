package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.model.SpendingDraft.Part
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.receipt.Read
import io.github.itzaeksia.plutus.receipt.ReceiptReading
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SpendingTest {
    private val today = LocalDate.parse("2027-01-14")
    private val blank = SpendingDraft(date = today)
    private fun spent(shop: String, pence: Long, date: String = "2027-01-14", category: Category = Category.GROCERIES, currency: String = "GBP", at: Long = 0, id: Long = 9) =
        Spending(id, shop, pence, currency, category, LocalDate.parse(date), addedAt = at)

    @Test
    fun `what's read fills the form and says what to check`() {
        val found = ReceiptReading(Read("Tesco", true), null, Read(Money(4083), false), true)
        val form = blank.filledIn(found, emptyList(), today)
        assertEquals(listOf("Tesco", "40.83", Category.GROCERIES), listOf(form.shop, form.amount, form.category))
        assertEquals(setOf(Part.AMOUNT), form.unsure)
        assertEquals(setOf(Part.DATE), form.missing)
        assertEquals(today, form.date)
    }

    @Test
    fun `nothing typed is ever overwritten`() {
        val typed = blank.copy(shop = "My shop", amount = "5", date = today.minusDays(2), dateChosen = true)
        val found = ReceiptReading(Read("Tesco", true), Read(today, true), Read(Money(4083), true), true)
        val form = typed.filledIn(found, emptyList(), today)
        assertEquals(typed, form)
    }

    @Test
    fun `a different photo replaces what the last one filled in`() {
        val wrong = blank.filledIn(ReceiptReading(Read("Tesco", true), Read(today.minusDays(3), true), Read(Money(4083), true), true), emptyList(), today)
        // The new photo has no date, so the old one's mustn't stay.
        val right = wrong.filledIn(ReceiptReading(Read("Greggs", true), null, Read(Money(355), true), true), emptyList(), today)
        assertEquals(listOf("Greggs", "3.55", Category.EATING_OUT, today), listOf(right.shop, right.amount, right.category, right.date))
        assertEquals(setOf(Part.DATE), right.missing)
        // Removing the only photo leaves just what was typed.
        assertEquals(blank.copy(amount = "9"), wrong.withAmount("9").withoutRead(today))
    }

    @Test
    fun `a shop goes where it went last time`() {
        val past = listOf(spent("Tesco", 1, category = Category.EATING_OUT, at = 1), spent("tesco ", 1, category = Category.HOME, at = 2))
        assertEquals(Category.HOME, blank.withShop("Tesco", past).category)
        assertEquals(Category.GROCERIES, blank.withShop("Tesco", emptyList()).category)
        assertEquals(Category.FUN, blank.copy(category = Category.FUN, categoryChosen = true).withShop("Tesco", past).category)
    }

    @Test
    fun `the same receipt twice is noticed`() {
        val past = listOf(spent("Tesco", 4083))
        val form = blank.copy(shop = "tesco", amount = "40.83")
        assertNotNull(form.twin(past))
        assertNull(form.copy(id = 9).twin(past))
        assertNull(form.copy(amount = "40.84").twin(past))
        assertNull(form.copy(date = today.minusDays(1)).twin(past))
    }

    @Test
    fun `saving needs a shop and a total, and keeps when it was added`() {
        assertNull(blank.toSpending(null, 5))
        assertNull(blank.copy(shop = "A", amount = "0").toSpending(null, 5))
        assertNull(blank.copy(shop = "A", amount = "1", paymentMethod = "4111111111111111").toSpending(null, 5))
        val new = assertNotNull(blank.copy(shop = " A ", amount = "1.50").toSpending(null, 5))
        assertEquals(Spending(0, "A", 150, category = Category.OTHER, date = today, addedAt = 5), new)
        assertEquals(5, SpendingDraft.from(SpendingWithPhotos(new)).copy(amount = "2").toSpending(new, 99)?.addedAt)
    }

    @Test
    fun `spending comes off what's left, but not twice`() {
        val pay = listOf(IncomeWithChanges(Income(1, "Shop", 100_000, schedule = Schedule(anchor = LocalDate.parse("2027-01-08"))), emptyList()))
        val spending = listOf(spent("A", 1_000, at = 10), spent("B", 500, "2027-01-02", at = 10), spent("C", 700, currency = "USD", at = 10))
        fun left(balance: Balance?) = outlook(emptyList(), pay, balance, today, HolidayRegion.ENGLAND_WALES, spending)?.leftOver
        assertEquals(Money(99_000) to Money(1_000), left(null)?.let { it.amount to it.spent })
        // A balance typed after buying it already has it taken off. One typed before doesn't.
        assertEquals(Money(5_000), left(Balance(amount = 5_000, currency = "GBP", date = today, at = 20))?.amount)
        assertEquals(Money(4_000), left(Balance(amount = 5_000, currency = "GBP", date = today, at = 5))?.amount)
    }

    @Test
    fun `months add up by currency`() {
        val all = listOf(spent("A", 100), spent("B", 250), spent("C", 900, currency = "EUR"), spent("D", 5, "2026-12-31"))
        assertEquals(listOf("GBP" to Money(350), "EUR" to Money(900)), spentIn(YearMonth.of(2027, 1), all, "GBP"))
    }
}
