package io.github.itzaeksia.plutus.model

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.money.sum
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Somewhere pay comes from. The amount is only ever what was typed in; blank means unknown. */
@Entity(tableName = "incomes")
data class Income(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amount: Long?,
    val currency: String = Currencies.DEFAULT,
    @Embedded val schedule: Schedule,
    /** Its paydays start a new pay period. */
    val isMain: Boolean = false,
) {
    val money: Money? get() = amount?.let(::Money)
}

/** One payment or payday moved, or given another amount. For irregular pay, this is the payday itself. */
@Entity(
    tableName = "changes",
    foreignKeys = [
        ForeignKey(entity = Item::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Income::class, parentColumns = ["id"], childColumns = ["incomeId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("itemId", "nominal", unique = true), Index("incomeId", "nominal", unique = true)],
)
data class Change(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long? = null,
    val incomeId: Long? = null,
    /** The date in the schedule that this replaces. */
    val nominal: LocalDate,
    val date: LocalDate,
    /** Null keeps the usual amount. */
    val amount: Long? = null,
) {
    val money: Money? get() = amount?.let(::Money)
}

/** What's in the bank on a day, typed in to correct "left after bills". There's only ever one. */
@Entity(tableName = "balance")
data class Balance(
    @PrimaryKey val id: Int = 1,
    val amount: Long,
    val currency: String,
    val date: LocalDate,
    /** When it was typed, so bills already marked as paid by then aren't taken off twice. */
    @ColumnInfo(defaultValue = "0") val at: Long = 0,
)

data class IncomeWithChanges(
    @Embedded val income: Income,
    @Relation(parentColumn = "id", entityColumn = "incomeId") val changes: List<Change>,
) {
    fun paydays(from: LocalDate, to: LocalDate, region: HolidayRegion): List<Payment> =
        income.schedule.payments(from, to, income.money, changes, region)

    fun upcoming(from: LocalDate, count: Int, region: HolidayRegion): List<Payment> =
        income.schedule.upcoming(from, count, income.money, changes, region)

    /** The next day something is really paid. A payday set to zero doesn't count. */
    fun nextPaid(from: LocalDate, region: HolidayRegion): Payment? =
        income.schedule.upcoming(from, 1, income.money, changes, region) { it.isPaid }.firstOrNull()
}

val Payment.isPaid: Boolean get() = amount?.isZero != true

data class Leaving(val currency: String, val amount: Money, val count: Int)

/** Money left in a pay period once its bills are out. */
data class LeftOver(
    val amount: Money,
    val currency: String,
    /** The next main payday, when the period ends. */
    val until: LocalDate,
    /** Pay that's counted but hasn't arrived yet. */
    val stillToCome: Money,
    /** Sources paid in this period with no amount entered, so not counted. */
    val uncounted: List<String>,
    /** What's been spent in the period, less refunds, already taken off. */
    val spent: Money = Money.ZERO,
    /** Set when it starts from a typed balance rather than from payday. */
    val balanceDate: LocalDate?,
)

data class Outlook(
    /** The next payday from any source, after today, and who pays then. */
    val nextPayday: LocalDate?,
    val paidBy: List<String>,
    val paidToday: List<String>,
    /** Every source with its own next payday, soonest first. Null when no more are known. */
    val sources: List<Pair<String, LocalDate?>>,
    /** Payments from today up to the day before [nextPayday], one line for each currency. */
    val leaving: List<Leaving>,
    val leftOver: LeftOver?,
)

/** With one source, that one starts each period. With several, the one chosen does. */
fun mainSource(incomes: List<IncomeWithChanges>): IncomeWithChanges? =
    incomes.firstOrNull { it.income.isMain } ?: incomes.minByOrNull { it.income.id }

/** Null until there's somewhere pay comes from. */
fun outlook(
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    balance: Balance?,
    today: LocalDate,
    region: HolidayRegion,
    spending: List<Spending> = emptyList(),
): Outlook? {
    val main = mainSource(incomes) ?: return null
    val tomorrow = today.plusDays(1)
    val sources = incomes.map { it.income.name to it.nextPaid(tomorrow, region)?.date }.sortedBy { it.second ?: LocalDate.MAX }
    val nexts = sources.mapNotNull { (name, date) -> date?.let { it to name } }
    val next = nexts.minOfOrNull { it.first }
    val leaving = if (next == null) emptyList() else items
        .flatMap { entry -> entry.payments(today, next.minusDays(1), region).filter { !it.paid }.map { entry.item.currency to it.amount!! } }
        .groupBy({ it.first }, { it.second })
        .map { (currency, amounts) -> Leaving(currency, amounts.sum(), amounts.size) }
        .sortedWith(compareByDescending<Leaving> { it.currency == main.income.currency }.thenBy { it.currency })
    return Outlook(
        nextPayday = next,
        paidBy = nexts.filter { it.first == next }.map { it.second },
        paidToday = incomes.filter { source -> source.paydays(today, today, region).any { it.isPaid } }.map { it.income.name },
        sources = sources,
        leaving = leaving,
        leftOver = leftOver(items, incomes, main, balance, today, region, spending),
    )
}

private fun leftOver(
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    main: IncomeWithChanges,
    balance: Balance?,
    today: LocalDate,
    region: HolidayRegion,
    spending: List<Spending>,
): LeftOver? {
    val currency = main.income.currency
    val end = main.nextPaid(today.plusDays(1), region)?.date ?: return null
    // Yearly pay is the longest gap worth looking back over.
    val start = main.paydays(today.minusMonths(13), today, region).lastOrNull { it.isPaid }?.date
    val typed = balance?.takeIf { it.currency == currency && it.date <= today && (start == null || it.date >= start) }
    val from = typed?.date ?: start ?: return null
    val lastDay = end.minusDays(1)
    // Pay on the day of a typed balance is taken to be in it already. Bills that day are taken to be still to leave.
    val pay = incomes.filter { it.income.currency == currency }.flatMap { source ->
        source.paydays(if (typed != null) from.plusDays(1) else from, lastDay, region).filter { it.isPaid }.map { source.income.name to it }
    }
    val known = pay.mapNotNull { (_, payday) -> payday.amount?.let { payday.date to it } }
    if (typed == null && known.isEmpty()) return null
    val bills = items.filter { it.item.currency == currency }.flatMap { entry ->
        val gone = entry.paid.filter { typed != null && it.at <= typed.at }.map { it.nominal }
        entry.payments(from, lastDay, region).filter { it.nominal !in gone }
    }.map { it.amount!! }.sum()
    // Something bought before a balance was typed has already left the account, so only later ones come off it.
    val spent = spending.filter { it.currency == currency && it.date in from..lastDay && (typed == null || it.addedAt > typed.at) }.map { it.net }.sum()
    return LeftOver(
        amount = (typed?.let { Money(it.amount) } ?: Money.ZERO) + known.map { it.second }.sum() - bills - spent,
        currency = currency,
        until = end,
        stillToCome = known.filter { it.first > today }.map { it.second }.sum(),
        spent = spent,
        uncounted = pay.filter { it.second.amount == null }.map { it.first }.distinct(),
        balanceDate = typed?.date,
    )
}

/** Spending since the last payday, beside the same number of days after the one before. */
data class PeriodSpending(
    val currency: String,
    val since: LocalDate,
    /** 1 on payday itself. */
    val day: Int,
    val spent: Money,
    /** Null until there's spending from last time to compare with. */
    val before: Money?,
)

fun periodSpending(incomes: List<IncomeWithChanges>, spending: List<Spending>, today: LocalDate, region: HolidayRegion): PeriodSpending? {
    val main = mainSource(incomes) ?: return null
    val currency = main.income.currency
    val starts = main.paydays(today.minusMonths(26), today, region).filter { it.isPaid }.map { it.date }.distinct().takeLast(2)
    val start = starts.lastOrNull() ?: return null
    val days = ChronoUnit.DAYS.between(start, today)
    val own = spending.filter { it.currency == currency }
    fun between(from: LocalDate, to: LocalDate) = own.filter { it.date in from..to }.map { it.net }.sum()
    val previous = starts.first().takeIf { starts.size == 2 }
    val before = previous?.let { from ->
        val to = minOf(from.plusDays(days), start.minusDays(1))
        // Nothing entered by then means Plutus wasn't in use yet, not that nothing was spent.
        if (own.any { it.date <= to }) between(from, to) else null
    }
    return PeriodSpending(currency, start, days.toInt() + 1, between(start, today), before)
}
