package io.github.itzaeksia.plutus.bank

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Made-up statements in the layouts real banks use. Every one holds the same four payments and one wage. */
class BankFileTest {
    private val expected = listOf("2027-01-04 -1299", "2027-01-05 -4210", "2027-01-08 142050", "2027-01-13 -123456")

    private fun check(name: String, file: String, payees: Boolean = true, bytes: ByteArray = file.toByteArray()) {
        val rows = BankFile.rows(BankFile.decode(bytes))
        val columns = assertNotNull(BankFile.columns(rows), "$name: no layout found")
        val lines = BankFile.lines(rows, columns, "GBP").sortedBy { it.date }
        assertEquals(expected, lines.map { "${it.date} ${it.money.pence}" }, name)
        assertTrue(lines.all { it.currency == "GBP" }, name)
        if (payees) assertEquals("Netflix", Payees.of(lines[0].name).name, name)
    }

    @Test
    fun barclays() = check(
        "Barclays",
        "Number,Date,Account,Amount,Subcategory,Memo\n ,13/01/2027,20-00-00 12345678,-1234.56,Bill Payment,RENT LTD\t STO \t \n ,08/01/2027,20-00-00 12345678,1420.50,Counter Credit,SHOP WAGES\t BGC\n" +
            " ,05/01/2027,20-00-00 12345678,-42.10,Card Purchase,TESCO STORES 3066\t ON 04 JAN\n ,04/01/2027,20-00-00 12345678,-12.99,Card Purchase,NETFLIX.COM\t ON 03 JAN CPM\n",
    )

    @Test
    fun `Lloyds, Halifax, Bank of Scotland, TSB and MBNA`() = check(
        "Lloyds",
        "Transaction Date,Transaction Type,Sort Code,Account Number,Transaction Description,Debit Amount,Credit Amount,Balance\r\n13/01/2027,SO,'30-00-00,12345678,RENT,1234.56,,100.00\r\n" +
            "08/01/2027,BGC,'30-00-00,12345678,SHOP WAGES,,1420.50,1334.56\r\n05/01/2027,DEB,'30-00-00,12345678,TESCO STORES,42.10,,-85.94\r\n04/01/2027,DEB,'30-00-00,12345678,NETFLIX.COM,12.99,,-43.84\r\n",
    )

    @Test
    fun `Nationwide, with lines above the headings and the old encoding`() {
        val file = "\"Account Name:\",\"FlexDirect ****12345\"\r\n\"Account Balance:\",\"£100.00\"\r\n\"Available Balance: \",\"£100.00\"\r\n\r\n\"Date\",\"Transaction type\",\"Description\",\"Paid out\",\"Paid in\",\"Balance\"\r\n" +
            "\"04 Jan 2027\",\"Contactless Payment\",\"NETFLIX.COM GB\",\"£12.99\",\"\",\"£87.01\"\r\n\"05 Jan 2027\",\"Contactless Payment\",\"TESCO\",\"£42.10\",\"\",\"£44.91\"\r\n" +
            "\"08 Jan 2027\",\"Bank credit\",\"SHOP WAGES\",\"\",\"£1,420.50\",\"£1,465.41\"\r\n\"13 Jan 2027\",\"Standing order\",\"RENT\",\"£1,234.56\",\"\",\"£230.85\"\r\n"
        check("Nationwide", file, bytes = file.toByteArray(charset("windows-1252")))
    }

    @Test
    fun `NatWest, RBS and Ulster Bank`() = check(
        "NatWest",
        "Date,Type,Description,Value,Balance,Account Name,Account Number\n13 Jan 2027,S/O,\"RENT, JANUARY\",-1234.56,100.00,CURRENT,600000-12345678\n08 Jan 2027,BAC,\"SHOP WAGES\",1420.50,1334.56,CURRENT,600000-12345678\n" +
            "05 Jan 2027,POS,\"4805 04JAN27 , TESCO STORES , PURLEY GB\",-42.10,-85.94,CURRENT,600000-12345678\n04 Jan 2027,D/D,\"NETFLIX.COM\",-12.99,-43.84,CURRENT,600000-12345678\n",
    )

    @Test
    fun `HSBC, with no headings at all`() = check(
        "HSBC", "13/01/2027,RENT SO,\"-1,234.56\"\n08/01/2027,SHOP WAGES CR,\"1,420.50\"\n05/01/2027,TESCO STORES 3066 PURLEY VIS,-42.10\n04/01/2027,NETFLIX.COM LONDON VIS,-12.99\n",
    )

    @Test
    fun `first direct and M and S`() = check("first direct", "Date,Description,Amount,Balance\n13/01/2027,RENT,-1234.56,100.00\n08/01/2027,SHOP WAGES,1420.50,1334.56\n05/01/2027,TESCO,-42.10,-85.94\n04/01/2027,NETFLIX.COM,-12.99,-43.84\n")

    @Test
    fun `Santander, with semicolons`() = check(
        "Santander",
        "Date;Type;Merchant/Description;Debit/Credit;Balance;\n13/01/2027;STANDING ORDER;RENT;-£1,234.56;+£100.00;\n08/01/2027;CREDIT;SHOP WAGES;+£1,420.50;+£1,334.56;\n05/01/2027;CARD;CARD PAYMENT TO TESCO ON 04-01-2027;-£42.10;-£85.94;\n" +
            "04/01/2027;DIRECT DEBIT;DIRECT DEBIT PAYMENT TO NETFLIX REF 123, MANDATE NO 0001;-£12.99;-£43.84;\n",
    )

    @Test
    fun `Monzo, which gives the amount three times`() = check(
        "Monzo",
        "Transaction ID,Date,Time,Type,Name,Emoji,Category,Amount,Currency,Local amount,Local currency,Notes and #tags,Address,Receipt,Description,Category split,Money Out,Money In\n" +
            "tx_1,04/01/2027,06:00:01,Card payment,Netflix,\uD83C\uDFAC,Entertainment,-12.99,GBP,-12.99,GBP,\"Films, mostly\",,,NETFLIX.COM,,-12.99,\n" +
            "tx_2,05/01/2027,18:24:00,Card payment,Tesco,\uD83D\uDED2,Groceries,-42.10,GBP,-42.10,GBP,,,,TESCO STORES,,-42.10,\n" +
            "tx_3,08/01/2027,02:00:00,Faster payment,Shop,,Income,1420.50,GBP,1420.50,GBP,,,,WAGES,,,1420.50\ntx_4,13/01/2027,02:00:00,Faster payment,Landlord,,Bills,-1234.56,GBP,-1234.56,GBP,Rent,,,RENT,,-1234.56,\n",
    )

    @Test
    fun `Monzo's older layout`() = check(
        "Monzo old",
        "id,created,amount,currency,local_amount,local_currency,category,emoji,description,address,notes,receipt\ntx1,2027-01-04T14:35:41Z,-12.99,GBP,-12.99,GBP,x,,NETFLIX.COM,,,\ntx2,2027-01-05 14:35:41 +0000,-42.10,GBP,-42.10,GBP,x,,TESCO,,,\n" +
            "tx3,2027-01-08T02:00:00Z,1420.50,GBP,1420.50,GBP,x,,WAGES,,,\ntx4,2027-01-13T02:00:00Z,-1234.56,GBP,-1234.56,GBP,x,,RENT,,,\n",
    )

    @Test
    fun starling() = check(
        "Starling",
        "Date,Counter Party,Reference,Type,Amount (GBP),Balance (GBP),Spending Category,Notes\n04/01/2027,Netflix,NETFLIX.COM,ONLINE PAYMENT,-12.99,87.01,ENTERTAINMENT,\n05/01/2027,Tesco,TESCO,CONTACTLESS,-42.10,44.91,GROCERIES,\n" +
            "08/01/2027,Shop,WAGES,FASTER PAYMENT,1420.50,1465.41,INCOME,\n13/01/2027,Landlord,RENT,STANDING ORDER,-1234.56,230.85,HOME,\n",
    )

    @Test
    fun `Revolut leaves out payments that didn't go through`() = check(
        "Revolut",
        "Type,Product,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance\nCARD_PAYMENT,Current,2027-01-04 06:00:01,2027-01-05 09:00:00,Netflix,-12.99,0.00,GBP,COMPLETED,87.01\n" +
            "CARD_PAYMENT,Current,2027-01-05 07:00:00,,Tesco,-42.10,0.00,GBP,REVERTED,\nCARD_PAYMENT,Current,2027-01-05 07:01:00,2027-01-06 07:01:00,Tesco,-42.10,0.00,GBP,COMPLETED,44.91\n" +
            "TOPUP,Current,2027-01-08 02:00:00,2027-01-08 02:00:00,Wages,1420.50,0.00,GBP,COMPLETED,1465.41\nTRANSFER,Current,2027-01-13 02:00:00,2027-01-13 02:00:00,To Landlord,-1234.56,0.00,GBP,COMPLETED,230.85\n",
    )

    @Test
    fun `Co-op, Metro and Virgin use money in and money out`() {
        check("Co-op", "Date,Description,Type,Money In,Money Out,Balance\n2027-01-04,NETFLIX.COM,DD,,12.99,1\n2027-01-05,TESCO,VISA,,42.10,1\n2027-01-08,WAGES,CREDIT,1420.50,,1\n2027-01-13,RENT,SO,,1234.56,1\n")
        check("Metro", "Date,Reference,Transaction Type,Money In,Money Out,Balance\n04/01/2027,NETFLIX.COM,Direct Debit,0.00,12.99,1.00\n05/01/2027,TESCO,Card,0.00,42.10,1.00\n08/01/2027,WAGES,Inward,1420.50,0.00,1.00\n13/01/2027,RENT,SO,0.00,1234.56,1.00\n")
    }

    @Test
    fun `Wise writes dates with dashes`() = check(
        "Wise",
        "\"TransferWise ID\",Date,Amount,Currency,Description,\"Payment Reference\",\"Running Balance\"\nC1,04-01-2027,-12.99,GBP,Netflix,,1\nC2,05-01-2027,-42.10,GBP,Tesco,,1\nT3,08-01-2027,1420.50,GBP,Wages,,1\nT4,13-01-2027,-1234.56,GBP,Landlord,,1\n",
    )

    @Test
    fun `card statements that write spending as a plain number`() {
        check("Amex", "Date,Description,Amount\n04/01/2027,NETFLIX.COM,12.99\n05/01/2027,TESCO,42.10\n08/01/2027,PAYMENT RECEIVED - THANK YOU,-1420.50\n13/01/2027,TRAVEL AGENT,1234.56\n")
        check("Barclaycard", "04 Jan 27, NETFLIX.COM ,Visa,MR A PERSON,Leisure,,12.99\n05 Jan 27, TESCO ,Visa,MR A PERSON,Food,,42.10\n08 Jan 27, Payment By Direct Debit ,Visa,MR A PERSON,,1420.50,\n13 Jan 27, TRAVEL AGENT ,Visa,MR A PERSON,Travel,,1234.56\n")
    }

    @Test
    fun `American dates are noticed when a day gives them away`() {
        check("American", "Date,Description,Amount\n01/04/2027,NETFLIX.COM,-12.99\n01/05/2027,TESCO,-42.10\n01/08/2027,WAGES,1420.50\n01/13/2027,RENT,-1234.56\n")
        // Nothing to go on, so British.
        val rows = BankFile.rows("Date,Description,Amount\n01/04/2027,A,-1.00\n02/04/2027,B,-1.00\n")
        assertFalse(BankFile.columns(rows)!!.monthFirst)
    }

    @Test
    fun `awkward files`() {
        // Quotes in quotes, a line break inside a cell, a byte order mark, and totals at the end.
        val rows = BankFile.rows(BankFile.decode("\uFEFFDate,Description,Amount\n04/01/2027,\"The \"\"Big\"\" shop,\nLondon\",-1.00\n,Total,-1.00\n".toByteArray()))
        val lines = BankFile.lines(rows, BankFile.columns(rows)!!, "GBP")
        assertEquals("The \"Big\" shop, London", lines.single().name)
        for (bad in listOf("", "hello", "a,b,c\n1,2,3\n", "<html><body>Sign in</body></html>", "%PDF-1.4\n1 0 obj")) assertNull(BankFile.columns(BankFile.rows(bad)), bad)
    }

    @Test
    fun `amounts in every style`() {
        val same = mapOf("£1,234.56" to "1234.56", "-12.00" to "-12.00", "12.00-" to "-12.00", "(12.00)" to "-12.00", "12.00 DR" to "-12.00", "12.00 CR" to "12.00", "+ £5.00" to "5.00", "\u221212.00" to "-12.00", "1.234,56" to "1234.56", "GBP 7.50" to "7.50")
        for ((text, number) in same) assertEquals(number.toBigDecimal(), BankFile.number(text), text)
        for (text in listOf("", "abc", "12 Jan", "-")) assertNull(BankFile.number(text), text)
        assertEquals(LocalDate.parse("2027-01-04"), BankFile.date("Mon 4th January 2027", false))
        assertNull(BankFile.date("31/02/2027", false))
    }
}
