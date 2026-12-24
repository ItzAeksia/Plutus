package io.github.itzaeksia.plutus.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** A price that starts on a day, such as "£12.99 from March". */
@Entity(
    tableName = "prices",
    foreignKeys = [ForeignKey(entity = Item::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("itemId", "start", unique = true)],
)
data class Price(@PrimaryKey(autoGenerate = true) val id: Long = 0, val itemId: Long, val start: LocalDate, val amount: Long)

/** One payment ticked off by hand. [at] is when, in milliseconds. */
@Entity(
    tableName = "paid",
    primaryKeys = ["itemId", "nominal"],
    foreignKeys = [ForeignKey(entity = Item::class, parentColumns = ["id"], childColumns = ["itemId"], onDelete = ForeignKey.CASCADE)],
)
data class Paid(val itemId: Long, val nominal: LocalDate, val at: Long)

/** A card's name and when it runs out. Everything whose "paid with" matches the name is on it. Never a number. */
@Entity(tableName = "cards")
data class PayCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** The last day of the month printed on it. */
    val expires: LocalDate,
) {
    fun pays(item: Item) = item.paymentMethod.trim().equals(name.trim(), ignoreCase = true)

    /** What will fail: active, on this card, and with a payment due after it runs out. */
    fun affected(items: List<ItemWithEvents>, region: HolidayRegion): List<ItemWithEvents> =
        items.filter { pays(it.item) && it.item.status == Status.ACTIVE && it.nextPayment(expires.plusDays(1), region) != null }
}

/** A reminder put off until later. [name] says which. */
@Entity(tableName = "snoozes")
data class Snooze(@PrimaryKey val name: String, val at: LocalDateTime)

/** Days before a payment, stored as text such as "7,1". Blank means none. */
object RemindRule {
    const val USUAL = "usual"
    const val NONE = ""

    fun days(rule: String, usual: String): List<Int> =
        (if (rule == USUAL) usual else rule).split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0..60 }.distinct().sortedDescending()

    fun toggle(rule: String, day: Int): String {
        val days = days(rule, NONE)
        return (if (day in days) days - day else days + day).sortedDescending().joinToString(",")
    }

    fun describe(days: List<Int>): String = when {
        days.isEmpty() -> "No reminders"
        else -> days.joinToString(" and ") { if (it == 0) "on the day" else if (it == 1) "the day before" else "$it days before" }.replaceFirstChar { it.uppercase() }
    }
}

enum class ReminderKind { PAYMENT, TRIAL_SOON, TRIAL_ALARM, TRIAL_LAST_DAY, UPGRADE, NOTICE, CONTRACT_END, CARD, PRICE, RETURN, WARRANTY }

data class Reminder(
    val kind: ReminderKind,
    val at: LocalDateTime,
    val title: String,
    val text: String,
    val itemId: Long? = null,
    val cardId: Long? = null,
    /** The payment this is about, for ticking it off. */
    val nominal: LocalDate? = null,
    /** What it's leading up to. After this day there's no point showing it. */
    val until: LocalDate,
    val spendingId: Long? = null,
) {
    /** Trials about to turn into charges get the alarm sound. */
    val loud: Boolean get() = kind == ReminderKind.TRIAL_ALARM

    /** The same every time it's worked out, so it can be snoozed or replaced. */
    val name: String get() = "$kind:${itemId ?: spendingId?.let { "spent$it" } ?: "card$cardId"}:$until:${at.toLocalDate()}"
}

/** Every reminder between two moments, the first left out and the last included, soonest first. */
fun reminders(
    items: List<ItemWithEvents>,
    cards: List<PayCard>,
    usual: String,
    time: LocalTime,
    after: LocalDateTime,
    upTo: LocalDateTime,
    region: HolidayRegion,
    spending: List<Spending> = emptyList(),
): List<Reminder> {
    val found = mutableListOf<Reminder>()
    fun add(kind: ReminderKind, day: LocalDate, title: String, text: String, until: LocalDate, item: Item? = null, card: PayCard? = null, nominal: LocalDate? = null, spent: Spending? = null) {
        val at = day.atTime(time)
        if (at > after && at <= upTo) found += Reminder(kind, at, title, text, item?.id, card?.id, nominal, until, spent?.id)
    }

    for (entry in items) {
        val item = entry.item
        if (item.status != Status.ACTIVE) continue
        val days = RemindRule.days(item.remind, usual)
        if (days.isNotEmpty()) {
            for (payment in entry.payments(after.toLocalDate(), upTo.toLocalDate().plusDays(days.first().toLong()), region)) {
                val amount = payment.amount ?: continue
                // The end of a trial has reminders of its own.
                if (amount.isZero || payment.paid || item.trialEnds?.let { payment.date <= it.plusDays(1) } == true) continue
                for (before in days) {
                    val day = payment.date.minusDays(before.toLong())
                    val using = if (item.paymentMethod.isBlank()) "" else ", from ${item.paymentMethod}"
                    add(
                        ReminderKind.PAYMENT, day, "${item.name}: ${Currencies.format(amount, item.currency)} ${soon(payment.date, day)}",
                        "Leaves on ${payment.date.short(day)}$using.", payment.date, item, nominal = payment.nominal,
                    )
                }
            }
        }

        item.trialEnds?.let { end ->
            val price = Currencies.format(entry.leavesOn(end.plusDays(1)), item.currency)
            fun trial(kind: ReminderKind, before: Long, title: String) =
                add(kind, end.minusDays(before), title, "Cancel by ${end.short(end.minusDays(before))}, or you'll be charged $price.", end, item)
            trial(ReminderKind.TRIAL_SOON, 3, "${item.name}: your free trial ends in 3 days")
            trial(ReminderKind.TRIAL_ALARM, 1, "Cancel ${item.name} by tomorrow")
            trial(ReminderKind.TRIAL_LAST_DAY, 0, "Last day to cancel ${item.name}")
        }

        val end = item.contractEnds
        val notice = item.noticeBy
        if (end != null && notice != null) {
            item.upgradeFrom?.let { from ->
                val leave = if (item.noticeDays > 0 && notice >= from) " If you'd rather leave, tell them by ${notice.short(from)}." else ""
                add(ReminderKind.UPGRADE, from, "${item.name}: you can upgrade now", "Your contract ends on ${end.short(from)}, so ask about a new deal.$leave", end, item)
            }
            if (item.noticeDays > 0) for (before in listOf(7L, 1L)) {
                val day = notice.minusDays(before)
                add(
                    ReminderKind.NOTICE, day, "${item.name}: tell them by ${notice.short(day)} if you're leaving",
                    "They need ${item.noticeDays} days' notice, and your contract ends on ${end.short(day)}.", notice, item,
                )
            }
            add(ReminderKind.CONTRACT_END, end.minusDays(7), "${item.name}: your contract ends in a week", "It ends on ${end.short(end.minusDays(7))}. The price often goes up after that, so check what you'll pay.", end, item)
        }

        for (price in entry.prices) {
            val day = price.start.minusDays(7)
            val old = entry.priceOn(price.start.minusDays(1))
            val new = Money(price.amount)
            if (old != new) add(
                ReminderKind.PRICE, day, "${item.name} goes ${if (new > old) "up" else "down"} to ${Currencies.format(new, item.currency)}",
                "From ${price.start.short(day)}. It's ${Currencies.format(old, item.currency)} now.", price.start, item,
            )
        }
    }

    for (card in cards) {
        val names = card.affected(items, region).map { it.item.name }
        if (names.isEmpty()) continue
        val day = card.expires.minusMonths(1)
        add(ReminderKind.CARD, day, "${card.name} runs out on ${card.expires.short(day)}", "Update it with ${listed(names)}, or the payment will fail.", card.expires, card = card)
    }
    for (bought in spending) {
        if (bought.refund || bought.remaining(spending).isZero) continue
        val amount = Currencies.format(bought.money, bought.currency)
        bought.returnBy?.let { by ->
            for (before in listOf(3L, 0L)) {
                val day = by.minusDays(before)
                if (day > bought.date) add(
                    ReminderKind.RETURN, day, if (before == 0L) "Last day to return things to ${bought.shop}" else "${bought.shop}: return by ${by.short(day)}",
                    "You spent $amount on ${bought.date.short(day)}. Take the receipt.", by, spent = bought,
                )
            }
        }
        bought.warrantyEnds?.let { ends ->
            val day = ends.minusDays(14)
            add(ReminderKind.WARRANTY, day, "${bought.shop}: a warranty ends on ${ends.short(day)}", "You spent $amount on ${bought.date.short(day)}. If anything's wrong with it, claim before then.", ends, spent = bought)
        }
    }
    return found.sortedWith(compareBy({ it.at }, { it.kind }, { it.title }))
}

private fun soon(date: LocalDate, from: LocalDate) = when (val days = ChronoUnit.DAYS.between(from, date)) {
    0L -> "today"
    1L -> "tomorrow"
    else -> "in $days days"
}

fun listed(names: List<String>, most: Int = 4): String = when {
    names.size == 1 -> names[0]
    names.size <= most -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    else -> names.take(most).joinToString(", ") + " and ${names.size - most} more"
}

/** Something on the home screen that has a date to beat. */
data class Deadline(val date: LocalDate, val title: String, val text: String, val itemId: Long?, val cardId: Long?, val spendingId: Long? = null)

/** Trials, contracts and cards with a date coming up in the next [within] days, soonest first. */
fun deadlines(items: List<ItemWithEvents>, cards: List<PayCard>, today: LocalDate, region: HolidayRegion, spending: List<Spending> = emptyList(), within: Long = 45): List<Deadline> {
    val found = mutableListOf<Deadline>()
    for (entry in items) {
        val item = entry.item
        if (item.status != Status.ACTIVE) continue
        item.trialEnds?.let { found += Deadline(it, item.name, "Free trial: cancel by ${it.short(today)}", item.id, null) }
        val end = item.contractEnds ?: continue
        val notice = item.noticeBy
        val upgrade = item.upgradeFrom
        val canUpgrade = if (upgrade != null && today >= upgrade && today <= end) "You can upgrade now. " else ""
        // Whichever date still needs something doing. Often it's the same day for both.
        if (upgrade != null && upgrade > today && upgrade == notice && item.noticeDays > 0) found += Deadline(notice, item.name, "Upgrade from ${upgrade.short(today)}, or tell them by then if you're leaving", item.id, null)
        else if (upgrade != null && upgrade > today && (notice == null || upgrade <= notice)) found += Deadline(upgrade, item.name, "You can upgrade from ${upgrade.short(today)}", item.id, null)
        else if (item.noticeDays > 0 && notice != null && notice >= today) found += Deadline(notice, item.name, "${canUpgrade}Tell them by ${notice.short(today)} to leave", item.id, null)
        else found += Deadline(end, item.name, "${canUpgrade}Contract ends ${end.short(today)}", item.id, null)
    }
    for (card in cards) {
        val names = card.affected(items, region).map { it.item.name }
        if (names.isNotEmpty()) found += Deadline(card.expires, "${card.name} runs out", "Update ${listed(names, 2)} by ${card.expires.short(today)}", null, card.id)
    }
    for (bought in spending) {
        if (bought.refund || bought.remaining(spending).isZero) continue
        // Only once they're close, or every shop with a returns policy would fill the page.
        bought.returnBy?.takeIf { it <= today.plusDays(7) }?.let { found += Deadline(it, bought.shop, "Return by ${it.short(today)}", null, null, bought.id) }
        bought.warrantyEnds?.takeIf { it <= today.plusDays(14) }?.let { found += Deadline(it, bought.shop, "Warranty ends ${it.short(today)}", null, null, bought.id) }
    }
    return found.filter { it.date >= today && it.date <= today.plusDays(within) }.sortedBy { it.date }
}

/** Three hours on, or the usual time tomorrow if that would be late at night. */
fun snoozeUntil(now: LocalDateTime, time: LocalTime): LocalDateTime {
    val later = now.plusHours(3)
    val tooLate = later.toLocalDate() != now.toLocalDate() || later.hour >= 22 || later.hour < 7
    if (!tooLate) return later
    val today = now.toLocalDate().atTime(time)
    return if (now.hour < 7 && today > now) today else today.plusDays(1)
}
