package io.github.itzaeksia.plutus.model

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
) {
    val money: Money get() = Money(amount)
}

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
)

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
) {
    enum class Part(val label: String) { SHOP("shop"), AMOUNT("total"), DATE("date") }

    val money: Money? get() = Currencies.parse(amount, currency)?.takeIf { it.isPositive }
    val shopError: String? get() = if (shop.isBlank()) "Say where it was" else null
    val amountError: String?
        get() = when {
            amount.isBlank() -> "Enter the total"
            money == null -> Draft.amountHint(currency)
            else -> null
        }
    val paidWithError: String? get() = if (Draft.looksLikeCardNumber(paymentMethod)) "Use a name, not the card number" else null
    val firstError: String? get() = shopError ?: amountError ?: paidWithError

    fun toSpending(original: Spending?, now: Long): Spending? {
        val money = money
        if (firstError != null || money == null) return null
        return Spending(
            id = id, shop = shop.trim(), amount = money.pence, currency = currency, category = category, date = date,
            paymentMethod = paymentMethod.trim(), notes = notes.trim(), addedAt = original?.addedAt ?: now,
        )
    }

    fun withShop(name: String, past: List<Spending>): SpendingDraft =
        copy(shop = name, category = if (categoryChosen) category else usualCategory(name, past) ?: category, read = read - Part.SHOP, unsure = unsure - Part.SHOP, missing = missing - Part.SHOP)

    fun withAmount(typed: String) = copy(amount = typed, read = read - Part.AMOUNT, unsure = unsure - Part.AMOUNT, missing = missing - Part.AMOUNT)

    fun withDate(chosen: LocalDate) = copy(date = chosen, dateChosen = true, read = read - Part.DATE, unsure = unsure - Part.DATE, missing = missing - Part.DATE)

    companion object {
        fun from(entry: SpendingWithPhotos) = entry.spending.let {
            SpendingDraft(
                it.id, it.shop, Currencies.plain(it.money, it.currency), it.currency, it.category, true, it.date, true,
                it.paymentMethod, it.notes, entry.photos.sortedBy { photo -> photo.place },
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
    return past.firstOrNull { it.id != id && it.amount == pence && it.currency == currency && it.date == date && it.shop.trim().equals(shop.trim(), ignoreCase = true) }
}

/** What was spent in a month, one total for each currency, [main] first. */
fun spentIn(month: YearMonth, spending: List<Spending>, main: String): List<Pair<String, Money>> =
    spending.filter { YearMonth.from(it.date) == month }.groupBy { it.currency }.map { (currency, list) -> currency to list.map { it.money }.sum() }
        .sortedWith(compareByDescending<Pair<String, Money>> { it.first == main }.thenBy { it.first })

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
