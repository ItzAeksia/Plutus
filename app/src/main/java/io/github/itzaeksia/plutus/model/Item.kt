package io.github.itzaeksia.plutus.model

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.time.LocalDate

enum class Kind(val label: String) { SUBSCRIPTION("Subscription"), BILL("Bill") }

enum class Status(val label: String) { ACTIVE("Active"), PAUSED("Paused"), CANCELLED("Cancelled") }

enum class Category(val label: String) {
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
    OTHER("Other"),
}

/** A subscription or bill. */
@Entity(tableName = "items")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: Kind,
    /** In the currency's smallest unit, such as pence. */
    val amount: Long,
    val currency: String = Currencies.DEFAULT,
    val category: Category,
    @Embedded val schedule: Schedule,
    val paymentMethod: String = "",
    val cancelLink: String = "",
    val notes: String = "",
    val status: Status = Status.ACTIVE,
    val archived: Boolean = false,
) {
    val money: Money get() = Money(amount)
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
        item.schedule.payments(from, to, item.money, changes, region).filter { activeOn(it.date) }

    /** The next few payments. None while it's paused or cancelled. */
    fun upcoming(today: LocalDate, count: Int, region: HolidayRegion): List<Payment> =
        if (item.status == Status.ACTIVE) item.schedule.upcoming(today, count, item.money, changes, region) else emptyList()

    fun nextPayment(today: LocalDate, region: HolidayRegion): Payment? = upcoming(today, 1, region).firstOrNull()

    private companion object {
        val SWITCHES = setOf(EventType.PAUSED, EventType.RESUMED, EventType.CANCELLED, EventType.RESTARTED)
    }
}
