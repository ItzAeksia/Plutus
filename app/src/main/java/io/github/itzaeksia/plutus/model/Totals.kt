package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.money.sum
import io.github.itzaeksia.plutus.money.sumOfMoney
import java.time.LocalDate
import java.time.YearMonth

data class CategoryTotal(val category: Category, val monthly: Money, val yearly: Money, val count: Int)

/** Everything paid in one currency. */
data class CurrencyTotals(
    val currency: String,
    /** Every payment dated in this calendar month, already gone or not. */
    val thisMonth: Money,
    /** The part of [thisMonth] dated today or later. */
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
            entry.payments(month.atDay(1), month.atEndOfMonth(), region).map { it.date to it.amount!! }
        }
        val active = group.filter { it.item.status == Status.ACTIVE }.map { it.item }
        CurrencyTotals(
            currency = currency,
            thisMonth = payments.map { it.second }.sum(),
            stillToLeave = payments.filter { it.first >= today }.map { it.second }.sum(),
            monthly = active.sumOfMoney { it.schedule.monthly(it.money) },
            yearly = active.sumOfMoney { it.schedule.yearly(it.money) },
            categories = active.groupBy { it.category }.map { (category, list) ->
                CategoryTotal(
                    category,
                    list.sumOfMoney { it.schedule.monthly(it.money) },
                    list.sumOfMoney { it.schedule.yearly(it.money) },
                    list.size,
                )
            }.sortedWith(compareByDescending<CategoryTotal> { it.yearly }.thenBy { it.category }),
            activeCount = active.size,
        )
    }.filter { it.activeCount > 0 || it.thisMonth.isPositive }
        .sortedWith(compareByDescending<CurrencyTotals> { it.currency == main }.thenByDescending { it.yearly }.thenBy { it.currency })
}
