package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import java.time.LocalDate
import java.time.YearMonth

enum class DayKind(val label: String) { OUT("Going out"), IN("Coming in"), DATE("Dates to know"), SPENT("Spent") }

/** One thing on one day of the calendar. */
data class DayEntry(
    val date: LocalDate,
    val kind: DayKind,
    val title: String,
    val text: String,
    val money: Money? = null,
    val currency: String = "",
    val itemId: Long? = null,
    val spendingId: Long? = null,
)

/** Everything Plutus knows about a month, by day. */
fun calendar(
    month: YearMonth,
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    cards: List<PayCard>,
    spending: List<Spending>,
    region: HolidayRegion,
): Map<LocalDate, List<DayEntry>> {
    val from = month.atDay(1)
    val to = month.atEndOfMonth()
    val found = mutableListOf<DayEntry>()
    for (entry in items) {
        val item = entry.item
        for (payment in entry.payments(from, to, region)) {
            // Set to nothing means it was skipped.
            if (payment.amount!!.isZero) continue
            found += DayEntry(payment.date, DayKind.OUT, item.name, if (payment.paid) "Paid" else item.category.label, payment.amount, item.currency, item.id)
        }
        if (item.status != Status.ACTIVE) continue
        fun date(on: LocalDate, text: String) { found += DayEntry(on, DayKind.DATE, item.name, text, itemId = item.id) }
        item.trialEnds?.let { date(it, "Last day to cancel the free trial") }
        item.contractEnds?.let { ends ->
            if (item.upgradeDays > 0) date(ends.minusDays(item.upgradeDays.toLong()), "You can upgrade from today")
            if (item.noticeDays > 0) date(ends.minusDays(item.noticeDays.toLong()), "Last day to say you're leaving")
            date(ends, "Contract ends")
        }
        for (price in entry.prices) date(price.start, "Price changes")
    }
    for (source in incomes) for (payday in source.paydays(from, to, region)) {
        if (payday.isPaid) found += DayEntry(payday.date, DayKind.IN, source.income.name, "Payday", payday.amount, source.income.currency)
    }
    for (card in cards) found += DayEntry(card.expires, DayKind.DATE, card.name, "This card runs out")
    for (bought in spending) {
        found += DayEntry(bought.date, DayKind.SPENT, bought.shop, if (bought.refund) "Refund" else "Spent", bought.net, bought.currency, spendingId = bought.id)
        if (bought.refund || bought.remaining(spending).isZero) continue
        bought.returnBy?.let { found += DayEntry(it, DayKind.DATE, bought.shop, "Last day to return it", spendingId = bought.id) }
        bought.warrantyEnds?.let { found += DayEntry(it, DayKind.DATE, bought.shop, "Warranty ends", spendingId = bought.id) }
    }
    return found.filter { it.date in from..to }.sortedWith(compareBy<DayEntry>({ it.date }, { it.kind }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }).groupBy { it.date }
}
