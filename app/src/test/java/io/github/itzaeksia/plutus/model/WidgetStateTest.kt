package io.github.itzaeksia.plutus.model

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class WidgetStateTest {
    private val today = LocalDate.parse("2027-01-14")
    private val england = HolidayRegion.ENGLAND_WALES
    private fun item(date: String) = ItemWithEvents(Item(1, "Netflix", Kind.SUBSCRIPTION, 129_900, "GBP", Category.TV, Schedule(anchor = LocalDate.parse(date))), emptyList())
    private fun pay(date: String) = listOf(IncomeWithChanges(Income(1, "Shop", 100_000, schedule = Schedule(anchor = LocalDate.parse(date))), emptyList()))
    private fun state(items: List<ItemWithEvents>, incomes: List<IncomeWithChanges> = emptyList()) = widgetState(items, incomes, null, emptyList(), today, "GBP", england)

    @Test
    fun `it leads with payday, then the month, then an invitation`() {
        assertEquals(WidgetState("Leaving before payday", "£1,299.00", "Netflix £1,299.00, tomorrow", "Short by £299.00"), state(listOf(item("2027-01-15")), pay("2027-01-08")))
        assertEquals(WidgetState("Still to leave in January", "£1,299.00", "Netflix £1,299.00, tomorrow", ""), state(listOf(item("2027-01-15"))))
        assertEquals("Add a bill or subscription to see it here", state(emptyList()).line)
    }

    @Test
    fun `on payday it looks to the next one`() {
        val state = state(listOf(item("2027-02-10")), pay("2027-01-14"))
        assertEquals("£1,299.00", state.amount)
    }

    @Test
    fun `hiding leaves no amount anywhere`() {
        val hidden = state(listOf(item("2027-01-15")), pay("2027-01-08")).hidden()
        assertEquals(WidgetState("Leaving before payday", "•••", "Netflix •••, tomorrow", "Tap to show amounts"), hidden)
    }
}
