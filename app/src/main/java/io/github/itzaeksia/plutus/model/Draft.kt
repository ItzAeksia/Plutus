package io.github.itzaeksia.plutus.model

import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import java.net.URI
import java.time.LocalDate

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
    val repeatUnit: RepeatUnit = RepeatUnit.MONTH,
    val repeatEvery: String = "1",
    val customRepeat: Boolean = false,
    val date: LocalDate,
    val startsOnDate: Boolean = false,
    val paymentMethod: String = "",
    val cancelLink: String = "",
    val notes: String = "",
) {
    val money: Money? get() = Currencies.parse(amount, currency)?.takeIf { it.isPositive }
    val repeat: Repeat? get() = repeatEvery.trim().toIntOrNull()?.takeIf { it in 1..Repeat.MOST }?.let { Repeat(repeatUnit, it) }

    val nameError: String? get() = if (name.isBlank()) "Give it a name" else null
    val amountError: String?
        get() = when {
            amount.isBlank() -> "Enter the amount"
            money == null -> "Enter an amount such as ${if (Currencies.of(currency).digits == 0) "1500" else "9.99"}"
            else -> null
        }
    val repeatError: String? get() = if (repeat == null) "Use a number from 1 to ${Repeat.MOST}" else null
    val linkError: String? get() = if (cancelLink.isBlank() || webLink(cancelLink) != null) null else "That isn't a web address"

    val isValid: Boolean get() = nameError == null && amountError == null && repeatError == null && linkError == null

    /** [original] keeps what the form doesn't show, such as whether the item is paused. Null if something needs fixing. */
    fun toItem(original: Item?): Item? {
        if (!isValid) return null
        val repeat = repeat ?: return null
        val money = money ?: return null
        val fresh = Item(
            name = "", kind = kind, amount = 0, category = category, repeatUnit = repeat.unit, repeatEvery = repeat.every, anchor = date,
        )
        return (original ?: fresh).copy(
            name = name.trim(),
            kind = kind,
            amount = money.pence,
            currency = currency,
            category = category,
            repeatUnit = repeat.unit,
            repeatEvery = repeat.every,
            anchor = date,
            startsOnAnchor = startsOnDate,
            paymentMethod = paymentMethod.trim(),
            cancelLink = webLink(cancelLink).orEmpty(),
            notes = notes.trim(),
        )
    }

    companion object {
        /**
         * The form shows the next payment, not the original anchor. An anchor on the 29th to 31st is kept while
         * it's still ahead or lands on the same day, so editing in February doesn't turn the 31st into the 28th.
         */
        fun from(item: Item, today: LocalDate): Draft {
            val next = item.nextDate(today)
            val clamped = item.repeatUnit != RepeatUnit.WEEK && next.dayOfMonth != item.anchor.dayOfMonth
            return Draft(
                id = item.id,
                kind = item.kind,
                name = item.name,
                amount = Currencies.plain(item.money, item.currency),
                currency = item.currency,
                category = item.category,
                categoryChosen = true,
                repeatUnit = item.repeatUnit,
                repeatEvery = item.repeatEvery.toString(),
                customRepeat = item.repeat !in Repeat.common,
                date = if (clamped || item.startsOnAnchor) item.anchor else next,
                startsOnDate = item.startsOnAnchor,
                paymentMethod = item.paymentMethod,
                cancelLink = item.cancelLink,
                notes = item.notes,
            )
        }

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
