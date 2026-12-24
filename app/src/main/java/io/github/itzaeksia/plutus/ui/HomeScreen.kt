package io.github.itzaeksia.plutus.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.CurrencyTotals
import io.github.itzaeksia.plutus.model.Deadline
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.LeftOver
import io.github.itzaeksia.plutus.model.Outlook
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.SpendingWithPhotos
import io.github.itzaeksia.plutus.model.deadlines
import io.github.itzaeksia.plutus.model.mainSource
import io.github.itzaeksia.plutus.model.outlook
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.model.spentIn
import io.github.itzaeksia.plutus.model.totals
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    balance: Balance?,
    today: LocalDate,
    mainCurrency: String,
    region: HolidayRegion,
    bottomSpace: PaddingValues,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onSeeAll: () -> Unit,
    onPay: () -> Unit,
    onBalance: (Balance?) -> Unit,
    cards: List<PayCard> = emptyList(),
    onCards: () -> Unit = {},
    offerReminders: Boolean = false,
    onReminders: () -> Unit = {},
    onNoReminders: () -> Unit = {},
    spending: List<SpendingWithPhotos> = emptyList(),
    onSpending: () -> Unit = {},
    onReceipt: (SpendingWithPhotos) -> Unit = {},
    onCalendar: () -> Unit = {},
) {
    val shades = LocalShades.current
    val all = remember(items, today, mainCurrency, region) { totals(items, today, mainCurrency, region) }
    val payday = remember(items, incomes, balance, today, region, spending) { outlook(items, incomes, balance, today, region, spending.map { it.spending }) }
    val upcoming = remember(items, today, region) {
        items.mapNotNull { entry -> entry.nextPayment(today, region)?.let { it.date to entry } }.sortedBy { it.first }.take(5)
    }
    val dates = remember(items, cards, today, region, spending) { deadlines(items, cards, today, region, spending.map { it.spending }) }
    var typingBalance by rememberSaveable { mutableStateOf(false) }
    var yearly by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = bottomSpace,
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Plutus", Modifier.weight(1f).semantics { heading() }, color = shades.text, style = MaterialTheme.typography.headlineLarge)
                RoundButton(Glyph.CALENDAR, "Calendar", onClick = onCalendar)
                RoundButton(Glyph.SETTINGS, "Settings", onClick = onSettings)
            }
        }
        if (items.isEmpty() && spending.isEmpty()) {
            item {
                EmptyScreen(
                    "See what's going out",
                    "Add your subscriptions and bills, and Plutus works out what they cost you each month and year.",
                    "Add the first one",
                    onAdd,
                )
            }
            return@LazyColumn
        }
        if (all.isEmpty() && spending.isEmpty()) {
            item { EmptyScreen("Nothing going out", "Everything you've added is paused or cancelled.", "Add another", onAdd) }
            return@LazyColumn
        }
        if (payday != null) item(key = "payday") {
            PaydayCard(payday, mainSource(incomes)?.income?.currency ?: mainCurrency, today, onPay) { typingBalance = true }
        }
        items(all, key = { "total " + it.currency }) { MonthCard(it, today, quiet = payday != null) }
        if (payday == null) item(key = "pay prompt") { PayPrompt(onPay) }
        if (offerReminders) item(key = "offer") { ReminderOffer(onReminders, onNoReminders) }
        if (dates.isNotEmpty()) {
            item { SectionTitle("Don't miss", Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp)) }
            items(dates, key = { "date ${it.itemId} ${it.cardId} ${it.spendingId} ${it.date}" }) { DeadlineRow(it, today) {
                val bought = spending.firstOrNull { entry -> entry.spending.id == it.spendingId }
                if (bought != null) onReceipt(bought) else it.itemId?.let(onOpen) ?: onCards()
            } }
        }
        if (upcoming.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Coming up", Modifier.weight(1f))
                    Box(Modifier.clip(CircleShape).clickable(onClick = onSeeAll).padding(horizontal = 12.dp, vertical = 14.dp)) {
                        Text("See all", color = shades.link, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            items(upcoming, key = { "next " + it.second.item.id }) { (_, entry) ->
                ItemRow(entry, today, region, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { onOpen(entry.item.id) }
            }
        }
        if (spending.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionTitle("Spending")
                        val sums = spentIn(YearMonth.from(today), spending.map { it.spending }, mainCurrency)
                        Text(
                            (if (sums.isEmpty()) "Nothing" else sums.joinToString(" + ") { (currency, sum) -> Currencies.format(sum, currency) }) + " this month",
                            color = shades.muted, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Box(Modifier.clip(CircleShape).clickable(onClick = onSpending).padding(horizontal = 12.dp, vertical = 14.dp)) {
                        Text("All spending", color = shades.link, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            items(spending.take(3), key = { "spent ${it.spending.id}" }) { entry -> SpendingRow(entry, today, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { onReceipt(entry) } }
        }
        if (all.any { it.activeCount > 0 }) {
            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionTitle("Where it goes")
                    Switcher(listOf(false to "An average month", true to "A year"), yearly) { yearly = it }
                }
            }
            items(all.filter { it.activeCount > 0 }, key = { "where " + it.currency }) { Breakdown(it, yearly, showCurrency = all.size > 1) }
        }
    }

    if (typingBalance) BalanceDialog(balance, mainSource(incomes)?.income?.currency ?: mainCurrency, today, { typingBalance = false }, onBalance)
}

/** This month, and how much of it is still to come. [quiet] once the payday card is the headline. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthCard(total: CurrencyTotals, today: LocalDate, quiet: Boolean) {
    val shades = LocalShades.current
    fun money(amount: Money) = Currencies.format(amount, total.currency)
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.UK)
    val gone = total.thisMonth - total.stillToLeave
    val target = if (total.thisMonth.isZero) 0f else (gone.pence.toDouble() / total.thisMonth.pence).toFloat()
    val part = grow(target)
    val strong = if (quiet) shades.text else Color.White
    val soft = if (quiet) shades.muted else Color.White.copy(alpha = 0.94f)
    val back = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape)
    Column((if (quiet) back.background(shades.surface) else back.background(shades.shadedGradient)).padding(if (quiet) 18.dp else 22.dp)) {
        Column(Modifier.says("Going out in $month, ${money(total.thisMonth)}. ${money(total.stillToLeave)} still to leave.")) {
            Text("Going out in $month", color = soft, style = MaterialTheme.typography.bodyLarge)
            Text(
                money(total.thisMonth),
                color = strong,
                style = if (quiet || money(total.thisMonth).length > 10) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(if (quiet) shades.raised else Color.White.copy(alpha = 0.28f))) {
                val filled = Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape)
                Box(if (quiet) filled.background(shades.bars) else filled.background(Color.White))
            }
            Spacer(Modifier.height(10.dp))
            // Goes onto two lines when large text or large amounts need it.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${money(gone)} gone", Modifier.padding(end = 16.dp), color = soft, style = MaterialTheme.typography.bodyMedium)
                Text("${money(total.stillToLeave)} still to leave", color = strong, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The headline once pay is set up: what goes before the next payday, and what that leaves. */
@Composable
private fun PaydayCard(outlook: Outlook, currency: String, today: LocalDate, onPay: () -> Unit, onBalance: () -> Unit) {
    val shades = LocalShades.current
    val soft = Color.White.copy(alpha = 0.94f)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.shadedGradient)) {
        val next = outlook.nextPayday
        if (next == null) {
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open income", onClick = onPay).padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("When are you next paid?", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text("Add your next payday to see what's leaving before it.", color = soft, style = MaterialTheme.typography.bodyLarge)
            }
            return@Column
        }
        val amount = Currencies.format(outlook.leaving.firstOrNull { it.currency == currency }?.amount ?: Money.ZERO, currency)
        val others = outlook.leaving.filter { it.currency != currency }.joinToString(" and ") { Currencies.format(it.amount, it.currency) }
        Column(
            Modifier.fillMaxWidth().says("Leaving before payday, $amount${if (others.isEmpty()) "" else " and $others"}.")
                .padding(start = 22.dp, end = 22.dp, top = 22.dp),
        ) {
            Text("Leaving before payday", color = soft, style = MaterialTheme.typography.bodyLarge)
            Text(
                amount, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = if (amount.length > 10) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge,
            )
            if (others.isNotEmpty()) Text("and $others", color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (outlook.paidToday.isNotEmpty()) Text("Payday today: ${outlook.paidToday.joinToString(" and ")}", color = Color.White, style = MaterialTheme.typography.labelLarge)
            for ((name, date) in outlook.sources) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(name, Modifier.weight(1f), color = soft, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(date?.short(today) ?: "No date yet", color = if (date == next) Color.White else soft, style = if (date == next) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge)
            }
            Row(
                Modifier.padding(top = 8.dp).heightIn(min = 48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.16f))
                    .clickable(role = Role.Button, onClick = onPay).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlyphIcon(Glyph.CALENDAR, Color.White, size = 18.dp)
                Text("Manage income", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
        outlook.leftOver?.let { LeftRow(it, today, onBalance) }
    }
}

@Composable
private fun LeftRow(left: LeftOver, today: LocalDate, onClick: () -> Unit) {
    fun money(amount: Money) = Currencies.format(amount, left.currency)
    val soft = Color.White.copy(alpha = 0.94f)
    val label = when {
        left.amount.isNegative -> "Short"
        !left.spent.isZero -> "Left to spend"
        else -> "Left after bills"
    }
    val notes = listOfNotNull(
        "Until ${left.until.short(today)}",
        left.balanceDate?.let { "from your balance on ${it.short(today)}" },
        "after bills and ${money(left.spent)} spent".takeIf { left.spent.isPositive },
        "with ${money(left.spent.abs())} back from refunds".takeIf { left.spent.isNegative },
        "counting ${money(left.stillToCome)} still to come in".takeIf { left.stillToCome.isPositive },
        "not counting ${left.uncounted.joinToString(" or ")}, which has no amount".takeIf { left.uncounted.isNotEmpty() },
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.16f)).clickable(onClickLabel = "Enter your balance", onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = soft, style = MaterialTheme.typography.bodyMedium)
            Text(money(left.amount.abs()), color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Text(notes, color = soft, style = MaterialTheme.typography.bodySmall)
        }
        GlyphIcon(Glyph.EDIT, Color.White, size = 20.dp)
    }
}

@Composable
private fun DeadlineRow(deadline: Deadline, today: LocalDate, onClick: () -> Unit) {
    val shades = LocalShades.current
    val close = deadline.date <= today.plusDays(7)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(CardShape).background(shades.surface)
            .border(1.dp, if (close) shades.warn else shades.line, CardShape).clickable(onClickLabel = "Open", onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) {
            GlyphIcon(if (deadline.spendingId != null) Glyph.RECEIPT else if (deadline.cardId != null) Glyph.CARD else Glyph.ALARM, if (close) shades.warn else shades.main, size = 22.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(deadline.title, color = shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(deadline.text, color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ReminderOffer(onYes: () -> Unit, onNo: () -> Unit) {
    val shades = LocalShades.current
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.surface).clickable(onClick = onYes)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) { GlyphIcon(Glyph.BELL, shades.main, size = 22.dp) }
        Column(Modifier.weight(1f)) {
            Text("Turn on reminders", color = shades.text, style = MaterialTheme.typography.titleMedium)
            Text("Know before money leaves", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
        RoundButton(Glyph.CLOSE, "Not now", onClick = onNo)
    }
}

@Composable
private fun PayPrompt(onClick: () -> Unit) {
    val shades = LocalShades.current
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.surface)
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) { GlyphIcon(Glyph.CALENDAR, shades.main, size = 22.dp) }
        Column(Modifier.weight(1f)) {
            Text("When are you paid?", color = shades.text, style = MaterialTheme.typography.titleMedium)
            Text("See what's leaving before payday", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
        GlyphIcon(Glyph.CHEVRON, shades.muted, size = 20.dp)
    }
}

@Composable
private fun Breakdown(total: CurrencyTotals, yearly: Boolean, showCurrency: Boolean) {
    val shades = LocalShades.current
    val sum = if (yearly) total.yearly else total.monthly
    val most = total.categories.maxOf { if (yearly) it.yearly.pence else it.monthly.pence }.coerceAtLeast(1)
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.surface).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text(Currencies.format(sum, total.currency), color = shades.text, style = MaterialTheme.typography.displaySmall)
            Text(
                (if (total.activeCount == 1) "1 payment set up" else "${total.activeCount} payments set up") + if (showCurrency) " in ${total.currency}" else "",
                color = shades.muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        for (row in total.categories) CategoryRow(row.category, total.currency, if (yearly) row.yearly else row.monthly, most)
    }
}

@Composable
fun CategoryRow(category: Category, currency: String, amount: Money, most: Long) {
    val shades = LocalShades.current
    val part = grow((amount.pence.toDouble() / most).toFloat())
    Row(
        Modifier.says("${category.label}, ${Currencies.format(amount, currency)}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) {
            GlyphIcon(category.glyph, shades.main, size = 22.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row {
                Text(category.label, Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Currencies.format(amount, currency), color = shades.text, style = MaterialTheme.typography.titleSmall)
            }
            Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(shades.raised)) {
                Box(Modifier.fillMaxWidth(part.coerceAtLeast(0.02f)).fillMaxHeight().clip(CircleShape).background(shades.bars))
            }
        }
    }
}

/** Grows from nothing the first time, then glides between values. */
@Composable
private fun grow(target: Float): Float {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val value by animateFloatAsState(if (shown) target else 0f, tween(800), label = "bar")
    return value.coerceIn(0f, 1f)
}
