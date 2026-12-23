package io.github.itzaeksia.plutus.money

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CurrenciesTest {
    @Test
    fun `writes each currency its own way`() {
        assertEquals("£1,234.56", Currencies.format(Money(123_456), "GBP"))
        assertEquals("€9.99", Currencies.format(Money(999), "EUR"))
        assertEquals("−$0.05", Currencies.format(Money(-5), "USD"))
        assertEquals("JP¥1,500", Currencies.format(Money(1_500), "JPY"))
        assertEquals("SEK 1,000,000.00", Currencies.format(Money(100_000_000), "SEK"))
        assertEquals("XYZ 1.00", Currencies.format(Money(100), "XYZ"))
    }

    @Test
    fun `reads what people type`() {
        listOf("9.99" to 999L, "£9.99" to 999L, " £ 9.9 " to 990L, "9" to 900L, "9." to 900L, ".5" to 50L, "1,200" to 120_000L, "1,200.50" to 120_050L, "0" to 0L)
            .forEach { (text, pence) -> assertEquals(Money(pence), Currencies.parse(text, "GBP"), text) }
        assertEquals(Money(1500), Currencies.parse("1,500", "JPY"))
        assertEquals(Money(1500), Currencies.parse("1500.0", "JPY"))
        assertEquals(Money(1000), Currencies.parse("CHF 10", "CHF"))
    }

    @Test
    fun `refuses anything unclear`() {
        listOf("", "abc", "9,99", "1.234", "-5", "1e5", "£", "12 50", "1.2.3", "99999999999999999999")
            .forEach { assertNull(Currencies.parse(it, "GBP"), it) }
        assertNull(Currencies.parse("9.99", "JPY"))
    }

    @Test
    fun `plain numbers go back in unchanged`() {
        for (currency in Currencies.all) for (minor in listOf(1L, 99L, 100L, 123_456L)) {
            assertEquals(Money(minor), Currencies.parse(Currencies.plain(Money(minor), currency.code), currency.code), currency.code)
            assertEquals(Money(minor), Currencies.parse(Currencies.format(Money(minor), currency.code), currency.code), currency.code)
        }
    }

    @Test
    fun `the largest amount can't overflow a year of totals`() {
        val yearly = Currencies.LARGEST * 52
        assertEquals(true, List(1000) { yearly }.sum().isPositive)
    }
}
