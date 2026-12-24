package io.github.itzaeksia.plutus.bank

import io.github.itzaeksia.plutus.model.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExportTest {
    private val today = LocalDate.parse("2027-01-14")
    private val england = HolidayRegion.ENGLAND_WALES
    private fun day(text: String) = LocalDate.parse(text)

    @Test
    fun `an export reads back as it was`() {
        val item = Item(1, "Films, \"HD\"", Kind.SUBSCRIPTION, 2_000, "GBP", Category.TV, Schedule(anchor = day("2027-01-20")), shareWays = 4, notes = "=1+1")
        val rows = BankFile.rows(BankFile.decode(Export.bills(listOf(ItemWithEvents(item, emptyList())), today, england).toByteArray()))
        val row = rows[0].zip(rows[1]).toMap()
        assertEquals(listOf("Films, \"HD\"", "20.00", "5.00", "2027-01-20", "60.00"), listOf("Name", "Price", "Your share", "Next payment", "A year for you").map { row[it] })
        assertTrue("'=1+1" in Export.bills(listOf(ItemWithEvents(item, emptyList())), today, england))
    }

    @Test
    fun `spending adds up, splits and refunds included`() {
        val bought = Spending(1, "Tesco", 1_000, category = Category.GROCERIES, date = today)
        val all = listOf(SpendingWithPhotos(bought, splits = listOf(Split(1, 0, Category.HOME, 400))), SpendingWithPhotos(bought.copy(id = 2, amount = 250, refund = true)))
        val rows = BankFile.rows(BankFile.decode(Export.spending(all).toByteArray())).drop(1)
        assertEquals(listOf("6.00", "4.00", "-2.50"), rows.map { it[3] })
    }

    @Test
    fun `the calendar has everything on its day`() {
        val phone = Item(1, "Phone", Kind.BILL, 3_000, "GBP", Category.PHONE_INTERNET, Schedule(anchor = day("2027-01-20")), contractEnds = day("2027-02-14"))
        val stopped = Item(2, "Gym", Kind.BILL, 3_000, "GBP", Category.FITNESS, Schedule(anchor = day("2027-01-20")), status = Status.CANCELLED, contractEnds = day("2027-01-15"))
        val pay = IncomeWithChanges(Income(1, "Shop", 100_000, schedule = Schedule(anchor = day("2027-01-08"))), emptyList())
        val bought = Spending(1, "Argos", 5_000, category = Category.HOME, date = day("2027-01-20"), returnBy = day("2027-01-31"))
        val found = calendar(
            YearMonth.of(2027, 1), listOf(ItemWithEvents(phone, emptyList()), ItemWithEvents(stopped, listOf(Event(1, 2, EventType.CANCELLED, day("2026-12-01"))))),
            listOf(pay), listOf(PayCard(1, "Monzo", day("2027-01-31"))), listOf(bought), england,
        )
        assertEquals(
            listOf("08 Shop Payday", "15 Phone You can upgrade from today", "15 Phone Last day to say you're leaving", "20 Phone Phone & internet", "20 Argos Spent", "31 Argos Last day to return it", "31 Monzo This card runs out"),
            found.values.flatten().map { "%02d ${it.title} ${it.text}".format(it.date.dayOfMonth) },
        )
    }
}
