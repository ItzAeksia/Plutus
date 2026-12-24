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
import java.math.RoundingMode
import java.time.LocalDate

enum class Kind(val label: String) { SUBSCRIPTION("Subscription"), BILL("Bill") }

enum class Status(val label: String) { ACTIVE("Active"), PAUSED("Paused"), CANCELLED("Cancelled") }

/** [everyday] ones are for receipts and one-off spending, so bills don't offer them. */
enum class Category(val label: String, val everyday: Boolean = false) {
    HOUSING("Rent & mortgage"),
    COUNCIL_TAX("Council tax"),
    ENERGY("Energy"),
    WATER("Water"),
    PHONE_INTERNET("Phone & internet"),
    TV("TV & streaming"),
    MUSIC("Music & audio"),
    GAMES("Games"),
    SOFTWARE("Apps & storage"),
    READING("News & reading"),
    SHOPPING("Shopping & delivery"),
    FITNESS("Health & fitness"),
    TRANSPORT("Transport"),
    INSURANCE("Insurance"),
    LOANS("Loans & credit"),
    PETS_FAMILY("Family & pets"),
    CHARITY("Charity"),
    GROCERIES("Groceries", everyday = true),
    EATING_OUT("Eating out", everyday = true),
    CLOTHES("Clothes & beauty", everyday = true),
    HOME("Home & garden", everyday = true),
    FUN("Fun & hobbies", everyday = true),
    OTHER("Other"),
}

/** A subscription or bill. */
@Entity(tableName = "items")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: Kind,
    /** The first price, in the currency's smallest unit, such as pence. Later ones are [Price]s. */
    val amount: Long,
    val currency: String = Currencies.DEFAULT,
    val category: Category,
    @Embedded val schedule: Schedule,
    val paymentMethod: String = "",
    val cancelLink: String = "",
    val notes: String = "",
    val status: Status = Status.ACTIVE,
    val archived: Boolean = false,
    /** Which reminders it gets. See [RemindRule]. */
    @ColumnInfo(defaultValue = RemindRule.USUAL) val remind: String = RemindRule.USUAL,
    /** The last day a free trial can be cancelled without paying. */
    val trialEnds: LocalDate? = null,
    val contractEnds: LocalDate? = null,
    /** How long before the end they need telling. */
    @ColumnInfo(defaultValue = "30") val noticeDays: Int = 30,
    /** How long before the end they'll let you upgrade or renew. Zero when they don't. */
    @ColumnInfo(defaultValue = "30") val upgradeDays: Int = 30,
    /** How many people split it equally, you included. */
    @ColumnInfo(defaultValue = "1") val shareWays: Int = 1,
    /** Your share when it isn't an equal one. */
    val shareAmount: Long? = null,
    /** You pay the whole price and are paid back, rather than only ever paying your share. */
    @ColumnInfo(defaultValue = "1") val paysAll: Boolean = true,
) {
    val money: Money get() = Money(amount)

    val isShared: Boolean get() = shareWays > 1 || shareAmount != null

    /** Your part of a price. A share typed as an amount stays the same when the price goes up. */
    fun myShare(price: Money): Money = shareAmount?.let { minOf(Money(it), price) } ?: price.div(shareWays, RoundingMode.HALF_UP)

    val upgradeFrom: LocalDate? get() = contractEnds?.minusDays(upgradeDays.toLong())?.takeIf { upgradeDays > 0 }

    /** The last day to say you're leaving and still leave when the contract ends. */
    val noticeBy: LocalDate? get() = contractEnds?.minusDays(noticeDays.toLong())
}

enum class EventType(val label: String) {
    ADDED("Added"),
    PAUSED("Paused"),
    RESUMED("Resumed"),
    CANCELLED("Cancelled"),
    RESTARTED("Restarted"),
    ARCHIVED("Archived"),
    UNARCHIVED("Moved out of the archive"),
}

/** One line of an item's history. Kept for as long as the item is, so pausing or cancelling loses nothing. */
@Entity(
    tableName = "events",
    foreignKeys = [ForeignKey(entity = Item::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("itemId")],
)
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val type: EventType,
    val date: LocalDate,
)

data class ItemWithEvents(
    @Embedded val item: Item,
    @Relation(parentColumn = "id", entityColumn = "itemId") val events: List<Event>,
    @Relation(parentColumn = "id", entityColumn = "itemId") val changes: List<Change> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "itemId") val prices: List<Price> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "itemId") val paid: List<Paid> = emptyList(),
) {
    /**
     * Whether payments were still being taken on [date]. A payment due on the day something is paused or
     * cancelled doesn't count; one due on the day it's resumed does.
     */
    fun activeOn(date: LocalDate): Boolean {
        val last = events
            .filter { it.type in SWITCHES && it.date <= date }
            .maxWithOrNull(compareBy({ it.date }, { it.id }))
        return last == null || last.type == EventType.RESUMED || last.type == EventType.RESTARTED
    }

    /** Payments between two dates, both included, leaving out any that fell while it was paused or cancelled. */
    fun payments(from: LocalDate, to: LocalDate, region: HolidayRegion): List<Payment> =
        item.schedule.payments(from, to, null, changes, region).filter { activeOn(it.date) }.map(::priced)

    /** The next few payments. None while it's paused or cancelled. */
    fun upcoming(today: LocalDate, count: Int, region: HolidayRegion): List<Payment> =
        if (item.status == Status.ACTIVE) item.schedule.upcoming(today, count, null, changes, region).map(::priced) else emptyList()

    fun nextPayment(today: LocalDate, region: HolidayRegion): Payment? = upcoming(today, 1, region).firstOrNull()

    /** Fills in what leaves the account on the day, unless this one payment was given its own amount. */
    private fun priced(payment: Payment) =
        payment.copy(amount = payment.amount ?: leavesOn(payment.date), paid = paid.any { it.nominal == payment.nominal })

    private fun priceRow(date: LocalDate): Price? = prices.filter { it.start <= date }.maxByOrNull { it.start }

    fun priceOn(date: LocalDate): Money = Money(priceRow(date)?.amount ?: item.amount)

    /** What really leaves your account: the whole price, or only your share if that's all you pay. */
    fun leavesOn(date: LocalDate): Money = priceOn(date).let { if (item.paysAll) it else item.myShare(it) }

    /** Your part of money that left, once anyone who shares it has paid you back. */
    fun mine(left: Money): Money = if (item.paysAll) item.myShare(left) else left

    /**
     * Payments that would have gone out since it was cancelled, counted for a year. Any longer and something
     * cancelled long ago would claim more than anyone would really have spent.
     */
    fun saved(today: LocalDate, region: HolidayRegion): Money {
        val spans = mutableListOf<Pair<LocalDate, LocalDate>>()
        var start: LocalDate? = null
        for (event in events.filter { it.type in SWITCHES }.sortedWith(compareBy({ it.date }, { it.id }))) {
            if (event.type == EventType.CANCELLED) start = start ?: event.date
            else start?.let { spans += it to event.date.minusDays(1); start = null }
        }
        start?.let { spans += it to today }
        val counted = paid.map { it.nominal }.toSet()
        return spans.flatMap { (from, to) ->
            val last = minOf(to, from.plusYears(1).minusDays(1), today)
            if (last < from) emptyList() else item.schedule.payments(from, last, null, changes, region).filter { it.nominal !in counted }
        }.map { mine(it.amount ?: leavesOn(it.date)) }.sum()
    }

    fun nextPrice(today: LocalDate): Price? = prices.filter { it.start > today }.minByOrNull { it.start }

    /** Your share, averaged over a year. */
    fun monthly(today: LocalDate): Money = item.schedule.monthly(item.myShare(priceOn(today)))

    fun yearly(today: LocalDate): Money = item.schedule.yearly(item.myShare(priceOn(today)))

    /**
     * What to save after the form is changed. If the price is different, it either starts today, leaving
     * earlier payments alone, or corrects the price that's been in use.
     */
    fun edited(new: Item, today: LocalDate, fromToday: Boolean): Pair<Item, Price?> {
        val same = new.amount == priceOn(today).pence && new.currency == item.currency
        val row = priceRow(today)
        return when {
            same -> new.copy(amount = item.amount) to null
            new.currency != item.currency -> new to null
            fromToday -> new.copy(amount = item.amount) to Price(itemId = item.id, start = today, amount = new.amount)
            row != null -> new.copy(amount = item.amount) to row.copy(amount = new.amount)
            else -> new to null
        }
    }

    private companion object {
        val SWITCHES = setOf(EventType.PAUSED, EventType.RESUMED, EventType.CANCELLED, EventType.RESTARTED)
    }
}
