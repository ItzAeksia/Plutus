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
import io.github.itzaeksia.plutus.model.SpendingDraft.Part
import io.github.itzaeksia.plutus.receipt.Read
import io.github.itzaeksia.plutus.receipt.ReceiptReading
import io.github.itzaeksia.plutus.receipt.Shops
import java.time.LocalDate
import java.time.YearMonth

/** Something bought once, with or without a receipt. */
@Entity(tableName = "spending", indices = [Index("date")])
data class Spending(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shop: String,
    /** In the currency's smallest unit, such as pence. */
    val amount: Long,
    val currency: String = Currencies.DEFAULT,
    val category: Category,
    val date: LocalDate,
    val paymentMethod: String = "",
    val notes: String = "",
    /** When it was entered, in milliseconds. */
    val addedAt: Long = 0,
    /** Money that came back, counted on the day it did. [amount] is still written as a plain amount. */
    @ColumnInfo(defaultValue = "0") val refund: Boolean = false,
    /** The entry it's a refund for, if it was made from one. */
    val refundOf: Long? = null,
    /** The last day it can be taken back. */
    val returnBy: LocalDate? = null,
    val warrantyEnds: LocalDate? = null,
) {
    val money: Money get() = Money(amount)

    /** What it adds to spending: less than nothing for a refund. */
    val net: Money get() = if (refund) -money else money

    /** What hasn't been refunded yet, leaving out the refund with the id [except]. */
    fun remaining(all: List<Spending>, except: Long = 0): Money =
        (money - all.filter { it.refundOf == id && it.id != except }.map { it.money }.sum()).let { if (it.isNegative) Money.ZERO else it }

    /** The same thing every month from now on. It starts next month, because this month's is already here. */
    fun toBill(today: LocalDate): Draft = Draft(
        kind = Kind.BILL, name = shop, amount = Currencies.plain(money, currency), currency = currency, category = category, categoryChosen = true,
        schedule = ScheduleDraft(date = generateSequence(1L) { it + 1 }.map { date.plusMonths(it) }.first { it >= today }, startsOnDate = true),
        paymentMethod = paymentMethod,
    )
}

/** Part of a receipt that goes under another category. What's left stays under the receipt's own. */
@Entity(
    tableName = "splits",
    primaryKeys = ["spendingId", "place"],
    foreignKeys = [ForeignKey(entity = Spending::class, parentColumns = ["id"], childColumns = ["spendingId"], onDelete = ForeignKey.CASCADE)],
)
data class Split(val spendingId: Long, val place: Int, val category: Category, val amount: Long)

/** A photo in the encrypted store. Each has a key of its own, kept here in the encrypted database. */
@Entity(
    tableName = "photos",
    foreignKeys = [ForeignKey(entity = Spending::class, parentColumns = ["id"], childColumns = ["spendingId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("spendingId")],
)
data class Photo(@PrimaryKey val file: String, val key: ByteArray, val spendingId: Long = 0, val place: Int = 0) {
    override fun equals(other: Any?) = other is Photo && other.file == file
    override fun hashCode() = file.hashCode()
    override fun toString() = "Photo($file)"
}

data class SpendingWithPhotos(
    @Embedded val spending: Spending,
    @Relation(parentColumn = "id", entityColumn = "spendingId") val photos: List<Photo> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "spendingId") val splits: List<Split> = emptyList(),
) {
    /** Where the money went. Always adds up to the whole amount. */
    val parts: List<Pair<Category, Money>>
        get() = listOf(spending.category to spending.net - splits.map { Money(it.amount) }.sum()) + splits.sortedBy { it.place }.map { it.category to Money(it.amount) }
}

data class SplitDraft(val category: Category = Category.OTHER, val amount: String = "")

/** What's typed or read into the receipt form. */
data class SpendingDraft(
    val id: Long = 0,
    val shop: String = "",
    val amount: String = "",
    val currency: String = Currencies.DEFAULT,
    val category: Category = Category.OTHER,
    val categoryChosen: Boolean = false,
    val date: LocalDate,
    val dateChosen: Boolean = false,
    val paymentMethod: String = "",
    val notes: String = "",
    val photos: List<Photo> = emptyList(),
    val keepPhotos: Boolean = true,
    /** Came from the photo and not typed, so reading a different photo replaces them. */
    val read: Set<Part> = emptySet(),
    /** Read from the photo but not certain, so shown for checking. Cleared as each is looked at or changed. */
    val unsure: Set<Part> = emptySet(),
    /** Photos were added but these couldn't be found on them. */
    val missing: Set<Part> = emptySet(),
    val blurry: Boolean = false,
    val refund: Boolean = false,
    val refundOf: Long? = null,
    /** The most that can still come back, for a refund made from a receipt. */
    val refundLimit: Money? = null,
    val splits: List<SplitDraft> = emptyList(),
    /** Counted from the date, so correcting the date moves it. A date picked by hand is in [returnBy] instead. */
    val returnDays: Int? = null,
    val returnBy: LocalDate? = null,
    val warrantyYears: Int? = null,
    val warrantyEnds: LocalDate? = null,
) {
    enum class Part(val label: String) { SHOP("shop"), AMOUNT("total"), DATE("date") }

    val money: Money? get() = Currencies.parse(amount, currency)?.takeIf { it.isPositive }
    val shopError: String? get() = if (shop.isBlank()) "Say where it was" else null
    val amountError: String?
        get() = when {
            amount.isBlank() -> "Enter the total"
            money == null -> Draft.amountHint(currency)
            refundLimit?.let { money!! > it } == true -> "Only ${Currencies.format(refundLimit!!, currency)} of that receipt is left to refund"
            else -> null
        }

    val lastReturn: LocalDate? get() = returnDays?.let { date.plusDays(it.toLong()) } ?: returnBy
    val warranty: LocalDate? get() = warrantyYears?.let { date.plusYears(it.toLong()) } ?: warrantyEnds

    private val splitMoney: List<Money?> get() = splits.map { split -> Currencies.parse(split.amount, currency)?.takeIf { it.isPositive } }

    /** What stays under the main category. Null until every part has an amount and they fit. */
    val unsplit: Money? get() {
        val whole = money ?: return null
        val parts = splitMoney
        if (parts.any { it == null }) return null
        return (whole - parts.filterNotNull().sum()).takeIf { !it.isNegative }
    }
    val splitError: String?
        get() = when {
            refund || splits.isEmpty() || money == null -> null
            splitMoney.any { it == null } -> "Enter an amount for each part of the split"
            unsplit == null -> "The split comes to more than the total"
            else -> null
        }
    val datesError: String? get() = if (!refund && listOfNotNull(lastReturn, warranty).any { it < date }) "The return or warranty date is before the receipt" else null
    val paidWithError: String? get() = if (Draft.looksLikeCardNumber(paymentMethod)) "Use a name, not the card number" else null
    val firstError: String? get() = shopError ?: amountError ?: splitError ?: datesError ?: paidWithError

    fun toSpending(original: Spending?, now: Long): Spending? {
        val money = money
        if (firstError != null || money == null) return null
        return Spending(
            id = id, shop = shop.trim(), amount = money.pence, currency = currency, category = category, date = date,
            paymentMethod = paymentMethod.trim(), notes = notes.trim(), addedAt = original?.addedAt ?: now,
            refund = refund, refundOf = refundOf.takeIf { refund }, returnBy = lastReturn.takeIf { !refund }, warrantyEnds = warranty.takeIf { !refund },
        )
    }

    fun toSplits(): List<Split> = if (refund) emptyList() else splits.zip(splitMoney).mapIndexedNotNull { i, (split, money) -> money?.let { Split(id, i, split.category, it.pence) } }

    fun withShop(name: String, past: List<Spending>): SpendingDraft =
        copy(shop = name, category = if (categoryChosen) category else usualCategory(name, past) ?: category, read = read - Part.SHOP, unsure = unsure - Part.SHOP, missing = missing - Part.SHOP)

    fun withAmount(typed: String) = copy(amount = typed, read = read - Part.AMOUNT, unsure = unsure - Part.AMOUNT, missing = missing - Part.AMOUNT)

    fun withDate(chosen: LocalDate) = copy(date = chosen, dateChosen = true, read = read - Part.DATE, unsure = unsure - Part.DATE, missing = missing - Part.DATE)

    companion object {
        /** Money back for all of a receipt, or what's left of it. The amount can be lowered for part of one. */
        fun refundFor(entry: SpendingWithPhotos, all: List<Spending>, today: LocalDate): SpendingDraft = entry.spending.let {
            val left = it.remaining(all)
            SpendingDraft(
                shop = it.shop, amount = Currencies.plain(left, it.currency), currency = it.currency, category = it.category, categoryChosen = true,
                date = today, dateChosen = true, paymentMethod = it.paymentMethod, refund = true, refundOf = it.id, refundLimit = left,
            )
        }

        fun from(entry: SpendingWithPhotos, all: List<Spending> = emptyList()) = entry.spending.let {
            SpendingDraft(
                it.id, it.shop, Currencies.plain(it.money, it.currency), it.currency, it.category, true, it.date, true,
                it.paymentMethod, it.notes, entry.photos.sortedBy { photo -> photo.place },
                refund = it.refund, refundOf = it.refundOf,
                refundLimit = all.firstOrNull { other -> it.refund && other.id == it.refundOf }?.remaining(all, except = it.id),
                splits = entry.splits.sortedBy { split -> split.place }.map { split -> SplitDraft(split.category, Currencies.plain(Money(split.amount), it.currency)) },
                returnBy = it.returnBy, warrantyEnds = it.warrantyEnds,
            )
        }

        /** Whatever this shop was put under last time, or what it's known for. */
        fun usualCategory(shop: String, past: List<Spending>): Category? =
            past.filter { it.shop.trim().equals(shop.trim(), ignoreCase = true) }.maxByOrNull { it.addedAt }?.category
                ?: Shops.category(shop)
    }
}

/** An entry with the same shop, day and amount, which is probably the same receipt. */
fun SpendingDraft.twin(past: List<Spending>): Spending? {
    val pence = money?.pence ?: return null
    return past.firstOrNull { it.id != id && it.refund == refund && it.amount == pence && it.currency == currency && it.date == date && it.shop.trim().equals(shop.trim(), ignoreCase = true) }
}

/** What was spent in a month less refunds, one total for each currency, [main] first. */
fun spentIn(month: YearMonth, spending: List<Spending>, main: String): List<Pair<String, Money>> =
    spending.filter { YearMonth.from(it.date) == month }.groupBy { it.currency }.map { (currency, list) -> currency to list.map { it.net }.sum() }
        .sortedWith(compareByDescending<Pair<String, Money>> { it.first == main }.thenBy { it.first })

/** A month's spending by category, the most first. A refund comes off the category it was bought under. */
fun spentOn(month: YearMonth, entries: List<SpendingWithPhotos>, currency: String): List<Pair<Category, Money>> =
    entries.filter { YearMonth.from(it.spending.date) == month && it.spending.currency == currency }.flatMap { it.parts }
        .groupBy({ it.first }, { it.second }).map { (category, parts) -> category to parts.sum() }.filter { !it.second.isZero }
        .sortedWith(compareByDescending<Pair<Category, Money>> { it.second }.thenBy { it.first })

/** Clears everything that came from a photo, leaving what was typed. */
fun SpendingDraft.withoutRead(today: LocalDate): SpendingDraft = copy(
    shop = if (Part.SHOP in read) "" else shop,
    category = if (Part.SHOP in read && !categoryChosen) Category.OTHER else category,
    amount = if (Part.AMOUNT in read) "" else amount,
    date = if (Part.DATE in read) today else date,
    read = emptySet(), unsure = emptySet(), missing = emptySet(), blurry = false,
)

/** Puts what was read into the form, replacing anything from an earlier photo but nothing that was typed. */
fun SpendingDraft.filledIn(found: ReceiptReading, past: List<Spending>, today: LocalDate): SpendingDraft {
    var next = withoutRead(today).copy(blurry = !found.clear)
    if (next.shop.isBlank()) next = next.with(Part.SHOP, found.shop) { withShop(it, past) }
    if (next.amount.isBlank()) next = next.with(Part.AMOUNT, found.total) { copy(amount = Currencies.plain(it, currency)) }
    if (!dateChosen) next = next.with(Part.DATE, found.date) { copy(date = it) }
    return next
}

private fun <T> SpendingDraft.with(part: Part, found: Read<T>?, fill: SpendingDraft.(T) -> SpendingDraft): SpendingDraft {
    if (found == null) return copy(missing = missing + part)
    val filled = fill(found.value)
    return filled.copy(read = filled.read + part, unsure = if (found.sure) filled.unsure else filled.unsure + part)
}
