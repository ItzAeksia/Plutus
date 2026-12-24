package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.money.sum
import io.github.itzaeksia.plutus.money.sumOfMoney
import java.time.LocalDate

/** Everything cancelled that has saved something so far, the most first. */
fun savings(items: List<ItemWithEvents>, today: LocalDate, region: HolidayRegion): List<Pair<ItemWithEvents, Money>> =
    items.map { it to it.saved(today, region) }.filter { it.second.isPositive }
        .sortedWith(compareBy<Pair<ItemWithEvents, Money>> { it.first.item.currency }.thenByDescending { it.second })

/** One total for each currency, [main] first. */
fun savedTotals(saved: List<Pair<ItemWithEvents, Money>>, main: String): List<Pair<String, Money>> =
    saved.groupBy { it.first.item.currency }.map { (currency, list) -> currency to list.map { it.second }.sum() }
        .sortedWith(compareByDescending<Pair<String, Money>> { it.first == main }.thenBy { it.first })

data class WhatIf(
    val currency: String,
    /** Your share, on average. */
    val monthly: Money,
    val yearly: Money,
    /** What would stay in your account before the next payday. Null when there isn't one. */
    val beforePayday: Money?,
)

/** What cancelling [chosen] today would save. Nothing is changed. */
fun whatIf(chosen: List<ItemWithEvents>, today: LocalDate, nextPayday: LocalDate?, main: String, region: HolidayRegion): List<WhatIf> =
    chosen.groupBy { it.item.currency }.map { (currency, list) ->
        WhatIf(
            currency, list.sumOfMoney { it.monthly(today) }, list.sumOfMoney { it.yearly(today) },
            nextPayday?.let { next -> list.flatMap { it.payments(today, next.minusDays(1), region) }.filter { !it.paid }.map { it.amount!! }.sum() },
        )
    }.sortedWith(compareByDescending<WhatIf> { it.currency == main }.thenBy { it.currency })
