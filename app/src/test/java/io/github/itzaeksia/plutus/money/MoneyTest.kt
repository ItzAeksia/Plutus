package io.github.itzaeksia.plutus.money

import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoneyTest {

    @Test
    fun `basic arithmetic is exact`() {
        val a = Money.ofPence(10)
        val b = Money.ofPence(20)
        assertEquals(Money.ofPence(30), a + b)
        assertEquals(Money.ofPence(-10), a - b)
        assertEquals(Money.ofPence(60), b * 3)
        assertEquals(Money.ofPence(-20), -b)
    }

    @Test
    fun `the classic floating point trap does not exist`() {
        // 0.1 + 0.2 != 0.3 in floating point; it must be exact here.
        val sum = Money.fromPounds(BigDecimal("0.10")) + Money.fromPounds(BigDecimal("0.20"))
        assertEquals(Money.fromPounds(BigDecimal("0.30")), sum)
    }

    @Test
    fun `overflow throws instead of wrapping`() {
        assertFailsWith<ArithmeticException> { Money.ofPence(Long.MAX_VALUE) + Money.ofPence(1) }
        assertFailsWith<ArithmeticException> { Money.ofPence(Long.MIN_VALUE) - Money.ofPence(1) }
        assertFailsWith<ArithmeticException> { -Money.ofPence(Long.MIN_VALUE) }
        assertFailsWith<ArithmeticException> { Money.ofPence(Long.MAX_VALUE) * 2 }
    }

    @Test
    fun `fromPounds rejects fractions of a penny unless rounding is explicit`() {
        assertFailsWith<IllegalArgumentException> { Money.fromPounds(BigDecimal("1.005")) }
        assertEquals(Money.ofPence(100), Money.fromPounds(BigDecimal("1.005"), RoundingMode.DOWN))
        assertEquals(Money.ofPence(101), Money.fromPounds(BigDecimal("1.005"), RoundingMode.HALF_UP))
        assertEquals(Money.ofPence(100), Money.fromPounds(BigDecimal("1.005"), RoundingMode.HALF_EVEN))
        assertEquals(Money.ofPence(150), Money.fromPounds(BigDecimal("1.5")))
    }

    @Test
    fun `percent rounds explicitly`() {
        val gross = Money.ofPence(123_457) // £1,234.57
        // 20% = 246.914 -> truncated to 246.91
        assertEquals(Money.ofPence(24_691), gross.percent(BigDecimal("20"), RoundingMode.DOWN))
        assertEquals(Money.ofPence(24_691), gross.percent(BigDecimal("20"), RoundingMode.HALF_UP))
        // 8% = 98.7656
        assertEquals(Money.ofPence(9_876), gross.percent(BigDecimal("8"), RoundingMode.DOWN))
        assertEquals(Money.ofPence(9_877), gross.percent(BigDecimal("8"), RoundingMode.HALF_UP))
    }

    @Test
    fun `division requires explicit rounding`() {
        val annual = Money.ofPounds(12_570)
        assertEquals(Money.ofPence(104_750), annual.div(12, RoundingMode.DOWN))
        assertEquals(Money.ofPence(24_173), annual.div(52, RoundingMode.DOWN)) // 241.7307...
        assertEquals(Money.ofPence(24_174), annual.div(52, RoundingMode.UP))
        assertFailsWith<IllegalArgumentException> { annual.div(0, RoundingMode.DOWN) }
    }

    @Test
    fun `whole pound truncation`() {
        assertEquals(Money.ofPence(4_100), Money.ofPence(4_199).truncatedToWholePounds())
        assertEquals(41, Money.ofPence(4_199).wholePounds())
        assertEquals(Money.ofPence(-4_100), Money.ofPence(-4_199).truncatedToWholePounds())
    }

    @Test
    fun `toString never reveals the amount`() {
        val text = Money.ofPence(24_130).toString()
        assertFalse(text.contains("241"))
        assertFalse(text.contains("30"))
    }

    @Test
    fun `sum and ordering`() {
        val list = listOf(Money.ofPence(5), Money.ofPence(-3), Money.ofPence(10))
        assertEquals(Money.ofPence(12), list.sum())
        assertEquals(Money.ofPence(10), list.max())
        assertTrue(Money.ofPence(1) > Money.ZERO)
        assertEquals(Money.ZERO, emptyList<Money>().sum())
    }

    @Test
    fun `formats UK style`() {
        listOf(
            0L to "£0.00",
            1L to "£0.01",
            99L to "£0.99",
            100L to "£1.00",
            24130L to "£241.30",
            123456L to "£1,234.56",
            100000000L to "£1,000,000.00",
            -1200L to "−£12.00",
            -5L to "−£0.05",
        ).forEach { (pence, expected) ->
            assertEquals(expected, MoneyFormat.format(Money.ofPence(pence)))
        }
    }

    @Test
    fun `plus sign is optional`() {
        assertEquals("+£5.00", MoneyFormat.format(Money.ofPence(500), showPlusSign = true))
        assertEquals("£0.00", MoneyFormat.format(Money.ZERO, showPlusSign = true))
    }

    @Test
    fun `spoken form for screen readers`() {
        listOf(
            24130L to "241 pounds 30",
            100L to "1 pound",
            101L to "1 pound 1",
            1L to "1 penny",
            45L to "45 pence",
            0L to "0 pounds",
            -1200L to "minus 12 pounds",
        ).forEach { (pence, expected) ->
            assertEquals(expected, MoneyFormat.spoken(Money.ofPence(pence)))
        }
    }

    @Test
    fun `whole pound display rounds half up`() {
        assertEquals("£1,235", MoneyFormat.formatWholePounds(Money.ofPence(123_450)))
        assertEquals("£1,234", MoneyFormat.formatWholePounds(Money.ofPence(123_449)))
        assertEquals("−£2", MoneyFormat.formatWholePounds(Money.ofPence(-150)))
    }

    @Test
    fun `parses valid input`() {
        listOf(
            "1234.56" to 123456L,
            "£1,234.56" to 123456L,
            "£ 1,234.5" to 123450L,
            "12" to 1200L,
            "-12.30" to -1230L,
            "−£12.30" to -1230L,
            "£-12.30" to -1230L,
            "0.01" to 1L,
            "  241.30  " to 24130L,
        ).forEach { (input, expectedPence) ->
            assertEquals(Money.ofPence(expectedPence), MoneyFormat.parseOrNull(input))
        }
    }

    @Test
    fun `rejects invalid input`() {
        listOf(
            "",
            "abc",
            "1.234",
            "1,23.45",
            "12,34",
            "1e5",
            "£",
            "1 234.00",
            "--5",
            ".50",
        ).forEach { input ->
            assertEquals(null, MoneyFormat.parseOrNull(input))
        }
    }

    @Test
    fun `format and parse round trip`() {
        listOf(0L, 1L, 99L, 24_130L, -1_200L, 987_654_321L).forEach { pence ->
            val m = Money.ofPence(pence)
            assertEquals(m, MoneyFormat.parseOrNull(MoneyFormat.format(m)))
        }
    }
}
