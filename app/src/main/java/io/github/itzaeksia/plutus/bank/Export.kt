package io.github.itzaeksia.plutus.bank

import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.SpendingWithPhotos
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.time.LocalDate

/** Plain CSV files for a spreadsheet. */
object Export {
    fun bills(items: List<ItemWithEvents>, today: LocalDate, region: HolidayRegion): String = table(
        listOf("Name", "Kind", "Category", "Status", "Price", "Your share", "Currency", "How often", "Next payment", "A year for you", "Paid with", "Notes"),
        items.map { entry ->
            val item = entry.item
            fun plain(money: Money) = Currencies.plain(money, item.currency)
            val price = entry.priceOn(today)
            listOf(
                item.name, item.kind.label, item.category.label, item.status.label, plain(price), plain(item.myShare(price)), item.currency, item.schedule.label,
                entry.nextPayment(today, region)?.date?.toString().orEmpty(), plain(entry.yearly(today)), item.paymentMethod, item.notes,
            )
        },
    )

    /** A split receipt takes a line for each part, so adding up the column still gives the right total. */
    fun spending(entries: List<SpendingWithPhotos>): String = table(
        listOf("Date", "Shop", "Category", "Amount", "Currency", "Refund", "Paid with", "Notes"),
        entries.flatMap { entry ->
            val bought = entry.spending
            entry.parts.filter { !it.second.isZero }.map { (category, money) ->
                listOf(bought.date.toString(), bought.shop, category.label, Currencies.plain(money, bought.currency), bought.currency, if (bought.refund) "Yes" else "", bought.paymentMethod, bought.notes)
            }
        },
    )

    private fun table(headings: List<String>, rows: List<List<String>>) =
        // The mark at the start tells Excel it's UTF-8. Without it, pound signs in notes are garbled.
        "\uFEFF" + (listOf(headings) + rows).joinToString("") { row -> row.joinToString(",", postfix = "\r\n", transform = ::cell) }

    private fun cell(text: String): String {
        // A spreadsheet would run a name starting with one of these as a formula. Amounts are left as numbers.
        val safe = if (text.isNotEmpty() && text[0] in "=+-@\t\r" && text.toBigDecimalOrNull() == null) "'$text" else text
        return if (safe.any { it in ",\"\r\n" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
