package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.money.sum
import io.github.itzaeksia.plutus.money.sumOfMoney
import java.time.LocalDate
import java.time.YearMonth

data class CategoryTotal(val category: Category, val monthly: Money, val yearly: Money, val count: Int)

/** Everything paid in one currency. Shared things count as your share. */
data class CurrencyTotals(
    val currency: String,
    /** Every payment dated in this calendar month, already gone or not. */
    val thisMonth: Money,
    /** The part of [thisMonth] dated today or later and not marked as paid. */
    val stillToLeave: Money,
    val monthly: Money,
    val yearly: Money,
    /** Largest first. */
    val categories: List<CategoryTotal>,
    val activeCount: Int,
)

/** Totals for each currency, never added together. [main] comes first, then the largest yearly cost. */
fun totals(items: List<ItemWithEvents>, today: LocalDate, main: String, region: HolidayRegion): List<CurrencyTotals> {
    val month = YearMonth.from(today)
    return items.groupBy { it.item.currency }.map { (currency, group) ->
        val payments = group.flatMap { entry ->
            entry.payments(month.atDay(1), month.atEndOfMonth(), region).map { it.copy(amount = entry.mine(it.amount!!)) }
        }
        val active = group.filter { it.item.status == Status.ACTIVE }
        CurrencyTotals(
            currency = currency,
            thisMonth = payments.map { it.amount!! }.sum(),
            stillToLeave = payments.filter { it.date >= today && !it.paid }.map { it.amount!! }.sum(),
            monthly = active.sumOfMoney { it.monthly(today) },
            yearly = active.sumOfMoney { it.yearly(today) },
            categories = active.groupBy { it.item.category }.map { (category, list) ->
                CategoryTotal(
                    category,
                    list.sumOfMoney { it.monthly(today) },
                    list.sumOfMoney { it.yearly(today) },
                    list.size,
                )
            }.sortedWith(compareByDescending<CategoryTotal> { it.yearly }.thenBy { it.category }),
            activeCount = active.size,
        )
    }.filter { it.activeCount > 0 || it.thisMonth.isPositive }
        .sortedWith(compareByDescending<CurrencyTotals> { it.currency == main }.thenByDescending { it.yearly }.thenBy { it.currency })
}
