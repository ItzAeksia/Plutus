package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PayTest {
    private val england = HolidayRegion.ENGLAND_WALES
    private fun day(text: String) = LocalDate.parse(text)

    // The plan's example: one source every 4 weeks, and one on the 25th or the working day before, with nothing one month.
    private val shop = source(1, "Shop", 150_000, Schedule(repeatUnit = RepeatUnit.WEEK, repeatEvery = 4, anchor = day("2026-12-18")), main = true)
    private val school = source(
        2, "School", 40_000, Schedule(anchor = day("2026-12-25"), weekend = WeekendRule.BEFORE),
        changes = listOf(Change(incomeId = 2, nominal = day("2027-02-25"), date = day("2027-02-25"), amount = 0)),
    )

    private fun source(id: Long, name: String, amount: Long?, schedule: Schedule, main: Boolean = false, currency: String = "GBP", changes: List<Change> = emptyList()) =
        IncomeWithChanges(Income(id, name, amount, currency, schedule, main), changes)

    private fun bill(pence: Long, date: String, currency: String = "GBP") =
        ItemWithEvents(Item(1, "Bill", Kind.BILL, pence, currency, Category.OTHER, Schedule(anchor = day(date))), emptyList())

    private val bills = listOf(bill(80_000, "2027-01-01"), bill(1_299, "2026-12-23"), bill(5_000, "2027-01-15"), bill(2_000, "2026-12-24"))

    private fun at(date: String, items: List<ItemWithEvents> = bills, incomes: List<IncomeWithChanges> = listOf(shop, school), balance: Balance? = null) =
        outlook(items, incomes, balance, day(date), england)

    @Test
    fun `the next payday comes from any source`() {
        val now = assertNotNull(at("2026-12-23"))
        assertEquals(day("2026-12-24"), now.nextPayday)
        assertEquals(listOf("School"), now.paidBy)
        assertEquals(listOf("School" to day("2026-12-24"), "Shop" to day("2027-01-15")), now.sources)
        assertEquals(listOf(Leaving("GBP", Money(1_299), 1)), now.leaving)
        val after = assertNotNull(at("2026-12-24"))
        assertEquals(listOf("School"), after.paidToday)
        assertEquals(day("2027-01-15"), after.nextPayday)
        // The bill due on payday itself isn't before it.
        assertEquals(listOf(Leaving("GBP", Money(82_000), 2)), after.leaving)
    }

    @Test
    fun `the main source sets the period and other pay adds to it`() {
        val left = assertNotNull(at("2026-12-23")?.leftOver)
        assertEquals(day("2027-01-15"), left.until)
        // 1,500 + 400, less 12.99, 20 and 800.
        assertEquals(Money(190_000 - 1_299 - 2_000 - 80_000), left.amount)
        assertEquals(Money(40_000), left.stillToCome)
        assertEquals(Money.ZERO, at("2026-12-24")?.leftOver?.stillToCome)
    }

    @Test
    fun `the period doesn't change part way through`() {
        val amounts = generateSequence(day("2026-12-18")) { it.plusDays(1) }.takeWhile { it < day("2027-01-15") }
            .map { at(it.toString())!!.leftOver!!.let { left -> left.amount to left.until } }.toSet()
        assertEquals(1, amounts.size)
    }

    @Test
    fun `a payday set to zero is passed over`() {
        assertEquals(day("2027-03-12"), at("2027-02-12")?.nextPayday)
        assertEquals(emptyList(), at("2027-02-25")?.paidToday)
        assertEquals(day("2027-03-25"), at("2027-03-12")?.nextPayday)
    }

    @Test
    fun `every day of a year has a next payday, and it's the right one`() {
        val paid = listOf(shop, school).flatMap { it.paydays(day("2026-12-01"), day("2028-03-01"), england) }.filter { it.isPaid }.map { it.date }.sorted()
        assertEquals(13, shop.paydays(day("2026-12-18"), day("2027-12-16"), england).size)
        var date = day("2026-12-18")
        while (date < day("2027-12-31")) {
            val outlook = assertNotNull(at(date.toString()))
            assertEquals(paid.first { it > date }, outlook.nextPayday, "$date")
            assertEquals(shop.paydays(date.plusDays(1), date.plusDays(60), england).first().date, outlook.leftOver?.until, "$date")
            date = date.plusDays(1)
        }
    }

    @Test
    fun `both sources paying on the same day`() {
        val both = at("2027-01-10", incomes = listOf(shop, source(3, "Cafe", 1_000, Schedule(anchor = day("2027-01-15")))))
        assertEquals(listOf("Shop", "Cafe"), both?.paidBy)
        assertEquals(listOf("Shop", "Cafe"), at("2027-01-15", incomes = listOf(shop, source(3, "Cafe", 1_000, Schedule(anchor = day("2027-01-15")))))?.paidToday)
    }

    @Test
    fun `blank amounts still give the outgoings side`() {
        val blank = at("2026-12-23", incomes = listOf(source(1, "Shop", null, shop.income.schedule)))
        assertEquals(day("2027-01-15"), blank?.nextPayday)
        assertEquals(Money(83_299), blank?.leaving?.single()?.amount)
        assertNull(blank?.leftOver)
        val one = at("2026-12-23", incomes = listOf(shop, source(2, "School", null, school.income.schedule)))
        assertEquals(listOf("School"), one?.leftOver?.uncounted)
    }

    @Test
    fun `a typed balance takes over until the next main payday`() {
        val balance = Balance(amount = 100_000, currency = "GBP", date = day("2026-12-24"))
        val left = assertNotNull(at("2026-12-28", balance = balance)?.leftOver)
        // The school's pay on the 24th is already in it. The 24th's bill and January's rent still come out.
        assertEquals(Money(100_000 - 2_000 - 80_000), left.amount)
        assertEquals(day("2026-12-24"), left.balanceDate)
        assertNull(at("2027-01-15", balance = balance)?.leftOver?.balanceDate)
        assertNull(at("2026-12-28", balance = balance.copy(currency = "EUR"))?.leftOver?.balanceDate)
    }

    @Test
    fun `other currencies are listed but never mixed in`() {
        val now = at("2026-12-24", items = bills + bill(400, "2027-01-02", "USD"))
        assertEquals(listOf("GBP", "USD"), now?.leaving?.map { it.currency })
        assertEquals(at("2026-12-24")?.leftOver?.amount, now?.leftOver?.amount)
    }

    @Test
    fun `without a choice, the first source added is the main one`() {
        assertNull(at("2026-12-23", incomes = emptyList()))
        assertEquals("School", mainSource(listOf(school, shop.copy(income = shop.income.copy(id = 5, isMain = false))))?.income?.name)
        assertEquals("Shop", mainSource(listOf(school, shop))?.income?.name)
    }

    @Test
    fun `irregular pay with nothing typed ahead has no next payday`() {
        val casual = source(1, "Casual", null, Schedule(ScheduleType.TYPED, anchor = day("2026-12-01")))
        val now = assertNotNull(at("2026-12-23", incomes = listOf(casual)))
        assertNull(now.nextPayday)
        assertEquals(emptyList(), now.leaving)
        assertNull(now.leftOver)
    }

    @Test
    fun `pay can be blank but not nonsense`() {
        val form = IncomeDraft(name = "Shop", schedule = ScheduleDraft(date = day("2026-12-18")))
        assertNull(assertNotNull(form.toIncome(null)).amount)
        assertEquals(150_000, form.copy(amount = "1,500").toIncome(null)?.amount)
        assertNull(form.copy(amount = "lots").toIncome(null))
        assertNull(form.copy(name = "").toIncome(null))
        assertFalse(form.toIncome(null)!!.isMain)
    }
}
