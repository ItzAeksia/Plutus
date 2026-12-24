package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The few words on the home screen widget. */
data class WidgetState(val label: String, val amount: String, val line: String, val left: String) {
    /** Names stay, since they say nothing about how much. */
    fun hidden() = copy(amount = DOTS, line = line.replace(MONEY, DOTS), left = if (left.isEmpty()) "" else "Tap to show amounts")

    companion object {
        const val DOTS = "\u2022\u2022\u2022"
        private val MONEY = Regex("""-?(?:[A-Z]{3} |\p{Sc})[\d,]+(?:\.\d+)?""")
    }
}

fun widgetState(
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    balance: Balance?,
    spending: List<Spending>,
    today: LocalDate,
    main: String,
    region: HolidayRegion,
): WidgetState {
    val next = items.mapNotNull { entry -> entry.nextPayment(today, region)?.takeIf { !it.paid }?.let { it to entry.item } }.minByOrNull { it.first.date }
    val line = next?.let { (payment, item) -> "${item.name} ${Currencies.format(payment.amount!!, item.currency)}, ${payment.date.away(today).replaceFirstChar { it.lowercase() }}" }.orEmpty()
    val pay = outlook(items, incomes, balance, today, region, spending)
    if (pay?.nextPayday != null) {
        val currency = mainSource(incomes)!!.income.currency
        val leaving = pay.leaving.firstOrNull { it.currency == currency }?.amount ?: Money.ZERO
        val left = pay.leftOver?.let { (if (it.amount.isNegative) "Short by " else "Left: ") + Currencies.format(it.amount.abs(), it.currency) }.orEmpty()
        return WidgetState("Leaving before payday", Currencies.format(leaving, currency), line, left)
    }
    val month = totals(items, today, main, region).firstOrNull() ?: return WidgetState("Plutus", "", "Add a bill or subscription to see it here", "")
    return WidgetState("Still to leave in ${today.month.getDisplayName(TextStyle.FULL, Locale.UK)}", Currencies.format(month.stillToLeave, month.currency), line, "")
}
