package io.github.itzaeksia.plutus.model

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftTest {
    private val today = LocalDate.parse("2026-12-23")
    private val england = HolidayRegion.ENGLAND_WALES
    private val good = Draft(name = " Netflix ", amount = "£12.99", schedule = ScheduleDraft(date = today))

    @Test
    fun `a filled in form becomes an item`() {
        val item = assertNotNull(good.copy(cancelLink = "netflix.com/cancel").toItem(null))
        assertEquals("Netflix", item.name)
        assertEquals(1299, item.amount)
        assertEquals("https://netflix.com/cancel", item.cancelLink)
        assertEquals(0, item.id)
    }

    @Test
    fun `problems are named`() {
        assertEquals("Give it a name", good.copy(name = "  ").nameError)
        assertEquals("Enter the amount", good.copy(amount = "").amountError)
        assertNotNull(good.copy(amount = "0").amountError)
        assertNotNull(good.copy(amount = "9,99").amountError)
        for (every in listOf("", "0", "100", "x")) assertNull(good.copy(schedule = good.schedule.copy(every = every)).toItem(null), every)
        assertNull(good.copy(cancelLink = "not a link").toItem(null))
    }

    @Test
    fun `only web links are kept`() {
        assertEquals("http://example.com", Draft.webLink("http://example.com"))
        for (bad in listOf("javascript:alert(1)", "javascript://example.com/x", "file:///sdcard/a", "intent://example.com", "hello", "https://", "a b.com"))
            assertNull(Draft.webLink(bad), bad)
    }

    @Test
    fun `editing keeps the status, id and archive`() {
        val item = assertNotNull(good.toItem(null)).copy(id = 7, status = Status.PAUSED, archived = true)
        val saved = assertNotNull(Draft.from(ItemWithEvents(item, emptyList()), today, england).copy(amount = "13.99").toItem(item))
        assertEquals(item.copy(amount = 1399), saved)
    }

    @Test
    fun `editing in a short month keeps the 31st`() {
        val item = assertNotNull(good.copy(schedule = ScheduleDraft(date = LocalDate.parse("2027-01-31"))).toItem(null))
        val february = LocalDate.parse("2027-02-10")
        val saved = assertNotNull(Draft.from(ItemWithEvents(item, emptyList()), february, england).toItem(item))
        assertEquals(LocalDate.parse("2027-03-31"), saved.schedule.upcoming(LocalDate.parse("2027-03-01"), 1, null, emptyList(), england).single().date)
    }

    @Test
    fun `an unusual repeat opens as custom`() {
        val item = assertNotNull(good.copy(schedule = good.schedule.copy(every = "10")).toItem(null))
        assertTrue(Draft.from(ItemWithEvents(item, emptyList()), today, england).schedule.custom)
    }

    @Test
    fun `suggestions match the start of any word`() {
        assertEquals("Netflix", Services.suggest("net").first().name)
        assertTrue(Services.suggest("gas").any { it.name == "British Gas" })
        assertEquals(emptyList(), Services.suggest("netflix"))
        assertEquals(emptyList(), Services.suggest(" "))
        assertEquals(Services.all.size, Services.all.map { it.name.lowercase() }.toSet().size)
    }
}
