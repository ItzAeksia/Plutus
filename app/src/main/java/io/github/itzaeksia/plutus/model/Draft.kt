package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.math.RoundingMode
import java.net.URI
import java.time.LocalDate

/** The part of a form that says when something is paid. */
data class ScheduleDraft(
    val type: ScheduleType = ScheduleType.EVERY,
    val unit: RepeatUnit = RepeatUnit.MONTH,
    val every: String = "1",
    /** Shows the boxes for any number of weeks, months or years. */
    val custom: Boolean = false,
    val date: LocalDate,
    val startsOnDate: Boolean = false,
    val weekday: Int = 5,
    val nth: Int = Schedule.LAST,
    val dayA: String = "15",
    val dayB: String = "31",
    val workingDays: String = "3",
    val weekend: WeekendRule = WeekendRule.NONE,
    val skipMonths: Int = 0,
) {
    val error: String?
        get() = when {
            type == ScheduleType.EVERY && number(every, 1..Repeat.MOST) == null -> "Use a number from 1 to ${Repeat.MOST}"
            type == ScheduleType.TWICE && number(dayA, 1..30) == null -> "The first day needs to be from 1 to 30"
            type == ScheduleType.TWICE && number(dayB, 2..31) == null -> "The second day needs to be from 2 to 31"
            type == ScheduleType.TWICE && dayA.trim().toInt() >= dayB.trim().toInt() -> "Put the earlier day first"
            type == ScheduleType.BEFORE_END && number(workingDays, 1..15) == null -> "Use a number from 1 to 15"
            type != ScheduleType.TYPED && build().yearly(Money(1_000_000)).isZero -> "Leave at least one month it's paid in"
            else -> null
        }

    fun toSchedule(): Schedule? = if (error == null) build() else null

    /** Whether weekends and bank holidays can matter. The others already land on working days, or are typed in. */
    val canShift: Boolean get() = type !in setOf(ScheduleType.LAST_WORKING_DAY, ScheduleType.BEFORE_END, ScheduleType.TYPED)

    private fun build() = Schedule(
        type = type,
        repeatUnit = if (type == ScheduleType.EVERY) unit else RepeatUnit.MONTH,
        repeatEvery = if (type == ScheduleType.EVERY) number(every, 1..Repeat.MOST) ?: 1 else 1,
        anchor = date,
        startsOnAnchor = startsOnDate && type != ScheduleType.TYPED,
        weekday = weekday,
        nth = nth,
        dayA = number(dayA, 1..30) ?: 15,
        dayB = number(dayB, 2..31) ?: 31,
        workingDays = number(workingDays, 1..15) ?: 3,
        weekend = if (canShift) weekend else WeekendRule.NONE,
        skipMonths = if (type == ScheduleType.TYPED) 0 else skipMonths,
    )

    private fun number(text: String, range: IntRange): Int? = text.trim().toIntOrNull()?.takeIf { it in range }

    companion object {
        /**
         * Shows the next date rather than the original anchor. An anchor on the 29th to 31st is kept when the
         * next date is in a shorter month, so editing in February doesn't turn the 31st into the 28th.
         */
        fun from(schedule: Schedule, today: LocalDate, region: HolidayRegion): ScheduleDraft {
            val keep = schedule.startsOnAnchor || schedule.type != ScheduleType.EVERY
            val next = if (keep) schedule.anchor else {
                val index = schedule.repeat.indexOnOrAfter(schedule.anchor, today)
                val date = schedule.repeat.date(schedule.anchor, index)
                if (schedule.repeatUnit != RepeatUnit.WEEK && date.dayOfMonth != schedule.anchor.dayOfMonth) schedule.anchor else date
            }
            return ScheduleDraft(
                type = schedule.type,
                unit = schedule.repeatUnit,
                every = schedule.repeatEvery.toString(),
                custom = schedule.type == ScheduleType.EVERY && schedule.repeat !in Repeat.common,
                date = next,
                startsOnDate = schedule.startsOnAnchor,
                weekday = schedule.weekday,
                nth = schedule.nth,
                dayA = schedule.dayA.toString(),
                dayB = schedule.dayB.toString(),
                workingDays = schedule.workingDays.toString(),
                weekend = schedule.weekend,
                skipMonths = schedule.skipMonths,
            )
        }
    }
}

/** The tabs across the top when adding something. */
enum class Adding(val label: String) { SUBSCRIPTION("Subscription"), BILL("Bill"), INCOME("Income"), RECEIPT("Receipt") }

/** What's typed into the add and edit form, before it has been checked. */
data class Draft(
    val id: Long = 0,
    val kind: Kind = Kind.SUBSCRIPTION,
    val name: String = "",
    val amount: String = "",
    val currency: String = Currencies.DEFAULT,
    val category: Category = Category.OTHER,
    /** Once someone picks a category themselves, a suggestion no longer changes it. */
    val categoryChosen: Boolean = false,
    val schedule: ScheduleDraft,
    val paymentMethod: String = "",
    val cancelLink: String = "",
    val notes: String = "",
    val remind: String = RemindRule.USUAL,
    val trialEnds: LocalDate? = null,
    val contractEnds: LocalDate? = null,
    val noticeDays: String = "30",
    val upgradeDays: String = "30",
    val shared: Boolean = false,
    /** Split equally between [shareWays], or a typed [shareAmount]. */
    val equalShare: Boolean = true,
    val shareWays: String = "2",
    val shareAmount: String = "",
    val paysAll: Boolean = true,
) {
    private val ways: Int? get() = shareWays.trim().toIntOrNull()?.takeIf { it in 2..50 }
    private val ownShare: Money? get() = Currencies.parse(shareAmount, currency)?.takeIf { !it.isNegative }

    val shareError: String?
        get() = when {
            !shared -> null
            equalShare -> if (ways == null) "Use a number of people from 2 to 50, you included" else null
            shareAmount.isBlank() || ownShare == null -> "Enter your share"
            money?.let { ownShare!! > it } == true -> "Your share can't be more than the price"
            else -> null
        }

    /** What it costs you once it's split, or the whole price. Null until the form makes sense. */
    val myCost: Money?
        get() {
            val price = money ?: return null
            return if (!shared) price else if (shareError != null) null else if (equalShare) price.div(ways!!, RoundingMode.HALF_UP) else ownShare
        }

    private fun days(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 0..365 }

    /** Charged for the first time when the trial ends, so the first payment follows that date. */
    fun withTrial(ends: LocalDate?): Draft =
        if (ends == null) copy(trialEnds = null) else copy(trialEnds = ends, schedule = schedule.copy(date = ends.plusDays(1), startsOnDate = true))

    val paidWithError: String? get() = if (looksLikeCardNumber(paymentMethod)) "Use a name, not the card number" else null
    val contractError: String? get() = if (contractEnds != null && (days(noticeDays) == null || days(upgradeDays) == null)) "Use a number of days from 0 to 365" else null

    val money: Money? get() = Currencies.parse(amount, currency)?.takeIf { it.isPositive }

    val nameError: String? get() = if (name.isBlank()) "Give it a name" else null
    val amountError: String?
        get() = when {
            amount.isBlank() -> "Enter the amount"
            money == null -> amountHint(currency)
            else -> null
        }
    val linkError: String? get() = if (cancelLink.isBlank() || webLink(cancelLink) != null) null else "That isn't a web address"

    val firstError: String? get() = nameError ?: amountError ?: schedule.error ?: shareError ?: contractError ?: paidWithError ?: linkError

    /** [original] keeps what the form doesn't show, such as whether the item is paused. Null if something needs fixing. */
    fun toItem(original: Item?): Item? {
        if (firstError != null) return null
        val schedule = schedule.toSchedule() ?: return null
        val money = money ?: return null
        return (original ?: Item(name = "", kind = kind, amount = 0, category = category, schedule = schedule)).copy(
            name = name.trim(),
            kind = kind,
            amount = money.pence,
            currency = currency,
            category = category,
            schedule = schedule,
            paymentMethod = paymentMethod.trim(),
            cancelLink = webLink(cancelLink).orEmpty(),
            notes = notes.trim(),
            remind = remind,
            trialEnds = trialEnds,
            contractEnds = contractEnds,
            noticeDays = days(noticeDays) ?: 30,
            upgradeDays = days(upgradeDays) ?: 30,
            shareWays = if (shared && equalShare) ways!! else 1,
            shareAmount = if (shared && !equalShare) ownShare!!.pence else null,
            paysAll = !shared || paysAll,
        )
    }

    companion object {
        fun from(entry: ItemWithEvents, today: LocalDate, region: HolidayRegion) = entry.item.let { item -> Draft(
            id = item.id,
            kind = item.kind,
            name = item.name,
            amount = Currencies.plain(entry.priceOn(today), item.currency),
            currency = item.currency,
            category = item.category,
            categoryChosen = true,
            schedule = ScheduleDraft.from(item.schedule, today, region),
            paymentMethod = item.paymentMethod,
            cancelLink = item.cancelLink,
            notes = item.notes,
            remind = item.remind,
            trialEnds = item.trialEnds,
            contractEnds = item.contractEnds,
            noticeDays = item.noticeDays.toString(),
            upgradeDays = item.upgradeDays.toString(),
            shared = item.isShared,
            equalShare = item.shareAmount == null,
            shareWays = item.shareWays.coerceAtLeast(2).toString(),
            shareAmount = item.shareAmount?.let { Currencies.plain(Money(it), item.currency) }.orEmpty(),
            paysAll = item.paysAll,
        ) }

        /** Card numbers have 12 digits or more. Plutus never needs one, so it won't store one. */
        fun looksLikeCardNumber(text: String) = text.count { it.isDigit() } >= 12

        fun amountHint(currency: String) = "Enter an amount such as ${if (Currencies.of(currency).digits == 0) "1500" else "9.99"}"

        /** Tidies a typed web address, or returns null if it isn't one. Only http and https are ever opened. */
        fun webLink(text: String): String? {
            val typed = text.trim()
            if (typed.isEmpty() || typed.any { it.isWhitespace() }) return null
            val full = if ("://" in typed) typed else "https://$typed"
            val uri = try {
                URI(full)
            } catch (e: Exception) {
                return null
            }
            val host = uri.host ?: return null
            return full.takeIf { uri.scheme.lowercase() in setOf("http", "https") && '.' in host }
        }
    }
}

/** The form for somewhere pay comes from. The amount can be left blank. */
data class IncomeDraft(
    val id: Long = 0,
    val name: String = "",
    val amount: String = "",
    val currency: String = Currencies.DEFAULT,
    val schedule: ScheduleDraft,
) {
    val nameError: String? get() = if (name.isBlank()) "Give it a name, such as where you work" else null
    val amountError: String? get() = if (amount.isBlank() || (Currencies.parse(amount, currency)?.isPositive == true)) null else Draft.amountHint(currency)
    val firstError: String? get() = nameError ?: amountError ?: schedule.error

    fun toIncome(original: Income?): Income? {
        if (firstError != null) return null
        val schedule = schedule.toSchedule() ?: return null
        return (original ?: Income(name = "", amount = null, schedule = schedule)).copy(
            name = name.trim(),
            amount = Currencies.parse(amount, currency)?.pence,
            currency = currency,
            schedule = schedule,
        )
    }

    companion object {
        fun from(income: Income, today: LocalDate, region: HolidayRegion) = IncomeDraft(
            id = income.id,
            name = income.name,
            amount = income.money?.let { Currencies.plain(it, income.currency) }.orEmpty(),
            currency = income.currency,
            schedule = ScheduleDraft.from(income.schedule, today, region),
        )
    }
}
