package io.github.itzaeksia.plutus.bank

import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Event
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Repeat
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.money.Money
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RepeatsTest {
    private val england = HolidayRegion.ENGLAND_WALES
    private fun day(text: String) = LocalDate.parse(text)
    private fun line(date: String, name: String, pence: Long) = BankLine(day(date), name, Money(-pence), "GBP")
    private fun monthly(name: String, pence: Long, date: Int, months: IntRange = 7..12) = months.map { line("2026-%02d-%02d".format(it, date), name, pence) }
    private fun find(lines: List<BankLine>, items: List<ItemWithEvents> = emptyList()) = findRepeats(lines + line("2026-12-31", "LAST LINE", 1), items, england)
    private fun item(name: String, pence: Long, status: Status = Status.ACTIVE, cancelled: String? = null) = ItemWithEvents(
        Item(1, name, Kind.SUBSCRIPTION, pence, "GBP", Category.TV, Schedule(anchor = day("2026-01-05")), status = status),
        listOfNotNull(cancelled?.let { Event(1, 1, EventType.CANCELLED, day(it)) }),
    )

    @Test
    fun `names are cleaned up however the bank writes them`() {
        val names = mapOf(
            "DIRECT DEBIT PAYMENT TO NETFLIX.COM REF 1234, MANDATE NO 0012" to "Netflix", "CARD PAYMENT TO SPOTIFY UK ON 04-01-2027" to "Spotify", "PAYPAL *DISNEYPLUS" to "Disney+",
            "AMZNPrime*AB12CD34E amzn.co.uk/pm" to "Amazon Prime", "GOOGLE *YouTubePremium" to "YouTube Premium", "H3G" to "Three", "EE LIMITED Q0123456789" to "EE", "DVLA-AB12CDE" to "Vehicle tax",
            "TV LICENCE MBP" to "TV Licence", "LB CROYDON CTAX" to "Council tax", "THAMES WATER 9001234567" to "Thames Water", "PUREGYM LTD 0344 477 0005" to "PureGym", "))) TESCO STORES 3066" to "Tesco Stores",
            "THREE COOKS CAFE BATH" to "Three Cooks Cafe", "O2 RETAIL" to "O2", "SumUp *Corner Coffee" to "Corner Coffee", "STANDING ORDER TO J SMITH" to "J Smith", "J SMITH SO" to "J Smith", "CORNER COFFEE CROYDON VIS" to "Corner Coffee Croydon", "BP" to "Bp",
        )
        for ((text, name) in names) assertEquals(name, Payees.of(text).name, text)
    }

    @Test
    fun `a subscription is found with its day, price and category`() {
        val found = find(monthly("NETFLIX.COM 866-579", 1_299, 14)).found.single()
        assertEquals(listOf("Netflix", 1_299L, 6, true), listOf(found.payee.name, found.money.pence, found.times, found.likely))
        val item = found.toDraft().toItem(null)!!
        assertEquals(listOf(Category.TV, Kind.SUBSCRIPTION), listOf(item.category, item.kind))
        assertEquals(day("2027-01-14"), ItemWithEvents(item, emptyList()).nextPayment(day("2027-01-02"), england)?.date)
    }

    @Test
    fun `a price rise is one subscription at the new price`() {
        val found = find(monthly("NETFLIX.COM", 1_099, 14, 7..11) + line("2026-12-14", "NETFLIX.COM", 1_299)).found.single()
        assertEquals(1_299L to true, found.money.pence to found.varies)
    }

    @Test
    fun `weekends and bank holidays don't hide the real day`() {
        // Due on the 1st. August's was a Saturday and November's a Sunday.
        val rent = listOf("2026-07-01", "2026-08-03", "2026-09-01", "2026-10-01", "2026-11-02", "2026-12-01").map { line(it, "RENT AGENCY", 82_500) }
        val cadence = find(rent).found.single().cadence
        assertEquals(Cadence(Repeat(RepeatUnit.MONTH, 1), day("2026-12-01"), WeekendRule.AFTER), cadence)
        // Due on the 31st, so it can go out early in the next month.
        assertEquals(Repeat(RepeatUnit.MONTH, 1), cadence(listOf("2026-08-31", "2026-09-30", "2026-11-02", "2026-11-30", "2026-12-31").map(::day), england)?.repeat)
    }

    @Test
    fun `other rhythms`() {
        fun rhythm(vararg dates: String) = cadence(dates.map(::day), england)?.repeat?.let { "${it.every} ${it.unit}" }
        assertEquals("4 WEEK", rhythm("2026-09-01", "2026-09-29", "2026-10-27", "2026-11-24"))
        assertEquals("1 WEEK", rhythm("2026-12-01", "2026-12-08", "2026-12-15", "2026-12-22"))
        assertEquals("2 WEEK", rhythm("2026-11-06", "2026-11-20", "2026-12-04", "2026-12-18"))
        assertEquals("3 MONTH", rhythm("2026-03-10", "2026-06-10", "2026-09-10", "2026-12-10"))
        assertEquals("1 YEAR", rhythm("2025-06-02", "2026-06-02"))
        // Council tax, with February and March free.
        assertEquals("1 MONTH", rhythm("2025-11-15", "2025-12-15", "2026-01-15", "2026-04-15", "2026-05-15", "2026-06-15"))
        assertNull(rhythm("2026-12-01", "2026-12-04", "2026-12-13", "2026-12-20"))
        assertNull(rhythm("2026-12-01"))
        assertNull(rhythm("2026-12-01", "2026-12-01"))
    }

    @Test
    fun `shopping isn't a subscription`() {
        val shopping = listOf("2026-11-03" to 4_210L, "2026-11-09" to 865L, "2026-11-21" to 5_120L, "2026-11-22" to 300L, "2026-12-05" to 7_744L, "2026-12-19" to 2_010L).map { (date, pence) -> line(date, "TESCO STORES 3066", pence) }
        assertEquals(emptyList(), find(shopping).found)
        // Money coming in regularly isn't either.
        assertEquals(emptyList(), find(monthly("SHOP WAGES", -142_050, 8)).found)
    }

    @Test
    fun `two subscriptions from one company are told apart`() {
        val both = monthly("APPLE.COM/BILL", 299, 3) + monthly("APPLE.COM/BILL", 1_099, 20)
        assertEquals(listOf(1_099L, 299L), find(both).found.map { it.money.pence })
        // Even when they go out together.
        assertEquals(2, find(monthly("APPLE.COM/BILL", 299, 3) + monthly("APPLE.COM/BILL", 1_699, 3)).found.size)
    }

    @Test
    fun `an energy bill that changes is found but marked`() {
        val bills = listOf(6_010L, 6_120L, 7_340L, 9_990L, 12_210L, 14_005L).mapIndexed { i, pence -> line("2026-%02d-20".format(i + 7), "OCTOPUS ENERGY", pence) }
        assertEquals(listOf(true, true), find(bills).found.single().let { listOf(it.varies, it.likely) })
    }

    @Test
    fun `something that stopped is left out`() = assertEquals(emptyList(), find(monthly("DISNEY PLUS", 899, 5, 3..9)).found)

    @Test
    fun `what's already in Plutus is left out, unless it was cancelled and still charges`() {
        val netflix = monthly("NETFLIX.COM", 1_299, 14)
        assertEquals(Findings(emptyList(), listOf("Netflix")), find(netflix, listOf(item("Netflix", 1_299))))
        assertEquals(listOf("My rent agency"), find(monthly("RENT AGENCY", 82_500, 2), listOf(item("My rent agency", 82_500))).already)
        assertEquals(true, find(netflix, listOf(item("Netflix", 1_299, Status.CANCELLED, "2026-10-01"))).found.single().stillCharged)
        // Cancelled after the last payment, so all is well.
        assertEquals(listOf("Netflix"), find(netflix, listOf(item("Netflix", 1_299, Status.CANCELLED, "2026-12-20"))).already)
    }

    @Test
    fun `an empty statement finds nothing`() = assertEquals(Findings(emptyList(), emptyList()), findRepeats(emptyList(), emptyList(), england))
}
