package io.github.itzaeksia.plutus.model

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class BankHolidaysTest {
    @Test
    fun `holiday regions and coverage are explicit`() {
        assertEquals("World Cup bank holiday", BankHolidays.on(LocalDate.of(2026, 6, 15), HolidayRegion.SCOTLAND))
        assertNull(BankHolidays.on(LocalDate.of(2026, 6, 15), HolidayRegion.ENGLAND_WALES))
        assertFalse(BankHolidays.covered(LocalDate.of(2029, 1, 1)))
        assertEquals(10, BankHolidays.dates(HolidayRegion.SCOTLAND).keys.count { it.year == 2026 })
    }

    @Test
    fun `bank holidays never fall on a weekend`() {
        for (region in HolidayRegion.entries) for (date in BankHolidays.dates(region).keys) assertFalse(date.dayOfWeek.value > 5, "$date")
    }
}
