package io.github.itzaeksia.plutus.receipt

import io.github.itzaeksia.plutus.model.Category
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Made-up receipts, each with one of the traps that real ones set. */
class ReceiptReaderTest {
    private val today = LocalDate.parse("2027-01-14")

    /** Lines such as "Total | £3.75": words on the left, a price on the right. [lean] tilts the paper. */
    private fun receipt(vararg lines: String, lean: Float = 0f, confidence: Float = 0.98f, crisp: Float = 0.3f): List<Snippet> = lines.flatMapIndexed { row, line ->
        val y = 0.1f + row * 0.05f
        val big = line.startsWith("#")
        line.removePrefix("#").split(" | ").mapIndexed { i, text ->
            val left = if (i == 0) 0.1f else 0.8f
            val right = if (i == 0) 0.1f + text.length * 0.015f else 0.92f
            Snippet(text, left, y + left * lean, right, y + right * lean, if (big) 0.08f else 0.035f, confidence, crisp)
        }
    }

    private fun read(vararg lines: String, lean: Float = 0f) = ReceiptReader.read(receipt(*lines, lean = lean), today)
    private fun total(vararg lines: String) = read("#Corner Shop", *lines).total?.let { it.value.pence to it.sure }

    @Test
    fun `an ordinary receipt`() {
        val found = read("#TESCO", "Milk | £1.20", "Bread | £1.05", "TOTAL | £2.25", "Visa Debit | £2.25", "12/01/27 14:32")
        assertEquals(Read("Tesco", true), found.shop)
        assertEquals(225L, found.total?.value?.pence)
        assertTrue(found.total!!.sure)
        assertEquals(Read(LocalDate.parse("2027-01-12"), true), found.date)
    }

    @Test
    fun `cash and change aren't the total`() {
        assertEquals(375L to true, total("Sweets | 3.75", "Total to Pay | £3.75", "Cash Tendered | £5.00", "Change | £1.25"))
        assertEquals(690L to true, total("Drinks | 6.90", "Total | £6.90", "Cash | -£7.00", "Change | £0.10"))
    }

    @Test
    fun `savings, points and tax aren't the total`() {
        assertEquals(
            4083L to true,
            total("Food | £41.03", "TOTAL | £41.03", "TOTAL SAVINGS | -0.20", "TOTAL TO PAY | 40.83", "Mastercard SALE | £40.83", "CHANGE DUE | £0.00", "Qualifying Spend | 40.83"),
        )
        assertEquals(200L to true, total("Salt | £160.00", "Subtotal: | £160.00", "Savings: | -£158.00", "TOTAL: | £2.00", "Cash | £2.00", "CHANGE DUE: | £0.00"))
        assertEquals(19_900L to true, total("Tablet | 199.00", "Subtotal | 165.83", "Tax | 33.17", "Total | 199.00", "Card | 199.00"))
    }

    @Test
    fun `service is counted, even when total is printed twice`() {
        assertEquals(6446L to true, total("Food | 57.30", "Total | 57.30", "Optional Service 12.50% | 7.16", "Total | 64.46", "Balance Due | £64.46"))
        assertEquals(7228L to true, total("Food | 64.25", "Sub Total: | £64.25", "Service Charge: | £8.03", "Total: | £72.28"))
        assertEquals(5530L to true, total("Food Total | £39.00", "Drink Total | £16.30", "Total | £55.30"))
    }

    @Test
    fun `misread labels and prices still work`() {
        assertEquals(4100L, total("Food | 41.00", "TOIAL | £41.00", "CARD | £41.00")?.first)
        assertEquals(896L, total("Food | £8.96", "T0TAL | £8.96")?.first)
        // A letter in the price is put right, but it isn't trusted.
        assertEquals(960L to false, total("Total | £9.6O"))
    }

    @Test
    fun `one lonely total is offered but not certain`() = assertEquals(2500L to false, total("Total | £25.00"))

    @Test
    fun `with no label, the largest repeated price is only a guess`() {
        assertEquals(848L to false, total("Burger | 8.48", "Xqz | 8.48", "Buzzer | 0.00"))
        assertNull(total("Thank you", "Come again"))
    }

    @Test
    fun `times, dates, weights and codes aren't prices`() {
        assertEquals(300L, total("Table 4 | 19:47", "13.11.26", "1.145 kg @ | £0.73/kg", "Fruit | £3.00", "Total | £3.00", "Card | £3.00", "12.50% | 20.00%")?.first)
    }

    @Test
    fun `tilted paper keeps prices with their labels`() {
        for (lean in listOf(-0.15f, -0.05f, 0.05f, 0.15f)) {
            val found = read("#Corner Shop", "Tea | 1.10", "Cake | 2.40", "Pie | 3.00", "Subtotal | 6.50", "Total | 6.50", "Cash | 10.00", "Change | 3.50", lean = lean)
            assertEquals(650L, found.total?.value?.pence, "$lean")
        }
    }

    @Test
    fun `an offer's date isn't the receipt's`() {
        val found = read("#Harrods", "11/01/27 14:32", "Total | £3.75", "remember to spend it before it", "expires on 31st May 2026.")
        assertEquals(LocalDate.parse("2027-01-11"), found.date?.value)
    }

    @Test
    fun `dates in every style`() {
        for (text in listOf("02/01/2027 18:04", "02-01-202718:04", "2 Jan 2027 18:22", "2nd Jan 2027 1:49 PM", "January 2, 2027 5:17pm", "18:27 02 JANUARY 2027", "2027-01-02 09:00", "Date & Time:02/01/2027 18:08", "02.01.27")) {
            assertEquals(LocalDate.parse("2027-01-02"), read("#Shop", text).date?.value, text)
        }
        // Not a real day, or not here yet.
        assertNull(read("#Shop", "31/02/2027 10:00").date)
        assertNull(read("#Shop", "02/06/2027 10:00").date)
        // Years old is possible, but more likely a misread year.
        assertFalse(read("#Shop", "02/01/2019 10:00").date!!.sure)
    }

    @Test
    fun `shops not on the list come from the receipt`() {
        assertEquals("Westminster Kitchen", read("#WESTMINSTER KITCHEN", "3A Belvedere Road", "London SE1 7GQ", "TEL:020 7946 0000").shop?.value)
        assertEquals("Handy Wines", read("Handy Wines", "SW7 3LE", "MID: | *****016").shop?.value)
        assertEquals("Marianna", read("Merchant copy", "Marianna", "London Street", "EC1A 1BB London").shop?.value)
        // The web address backs it up.
        assertEquals(Read("Pint Place", true), read("Pint Place", "Your Server was Sam", "Total | 5.00", "www.pintplace.co.uk").shop)
    }

    @Test
    fun `a town printed twice isn't the shop`() {
        val found = read("Parcel Counter Ltd.", "Your Receipt", "West Croydon", "25 London Road", "Croydon", "Surrey", "CRO 2RE", "Total | 11.35").shop
        assertEquals("Parcel Counter", found?.value)
        assertFalse(found!!.sure)
        // The same with the postcode half missing.
        assertNotEquals(true, read("ers", "2402-WEST CROYDON", "145-147 North End E", "Croydon", "CRO 1T", "Total | 0.49").shop?.sure)
    }

    @Test
    fun `a missed logo is made up for by the small print`() {
        val top = arrayOf("HEALTH HOME BEAUTY", "2402-WEST CROYDON", "145-147 North End E", "Croydon", "CRO 1TN", "Water | 0.49", "Total | 0.49", "Card | 0.49")
        for (line in listOf("THANK YOU FOR SHOPPING AT SAVERS", "SAVERS HEALTH AND BEAUTY LIMITED", "WWW.SAVERS.CO.UK")) {
            assertEquals(Read("Savers", true), read(*top, line).shop, line)
        }
        assertNotEquals("Savers", read(*top, "Savers get more points").shop?.value)
    }

    @Test
    fun `a known name is forgiven one wrong letter but not mixed up with another`() {
        assertEquals("Waitrose", read("#Waltrose").shop?.value)
        assertEquals("Asda", read("ASDA STORES LTD", "Any Street").shop?.value)
        assertNotEquals("Burger King", read("#BIG FLAME", "BURGERWINGS").shop?.value)
        assertEquals(Category.GROCERIES, Shops.category("tesco"))
        assertEquals(Shops.names.size, Shops.names.toSet().size)
    }

    @Test
    fun `nothing on a blurry photo is certain`() {
        val found = ReceiptReader.read(receipt("#TESCO", "Milk | £2.25", "TOTAL | £2.25", "Visa | £2.25", "12/01/27 14:32", crisp = 0.1f), today)
        assertFalse(found.clear)
        assertEquals(listOf(false, false, false), listOf(found.shop?.sure, found.total?.sure, found.date?.sure))
    }

    @Test
    fun `an empty or unreadable photo gives nothing, not a crash`() {
        val found = ReceiptReader.read(emptyList(), today)
        assertEquals(ReceiptReading(null, null, null, false), found)
    }
}
