package io.github.itzaeksia.plutus.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.CategoryTotal
import io.github.itzaeksia.plutus.model.CurrencyTotals
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.totals
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(
    items: List<ItemWithEvents>,
    today: LocalDate,
    mainCurrency: String,
    bottomSpace: PaddingValues,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onSeeAll: () -> Unit,
) {
    val shades = LocalShades.current
    val all = remember(items, today, mainCurrency) { totals(items, today, mainCurrency) }
    val upcoming = remember(items, today) {
        items.mapNotNull { entry -> entry.nextPayment(today)?.let { it to entry } }.sortedBy { it.first }.take(5)
    }
    var yearly by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = bottomSpace,
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Plutus", Modifier.weight(1f).semantics { heading() }, color = shades.text, style = MaterialTheme.typography.headlineLarge)
                RoundButton(Glyph.SETTINGS, "Settings", onClick = onSettings)
            }
        }
        if (items.isEmpty()) {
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
        if (all.isEmpty()) {
            item { EmptyScreen("Nothing going out", "Everything you've added is paused or cancelled.", "Add another", onAdd) }
            return@LazyColumn
        }
        items(all, key = { "total " + it.currency }) { MonthCard(it, today) }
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
                ItemRow(entry, today, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { onOpen(entry.item.id) }
            }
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
}

/** The headline: this month, and how much of it is still to come. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthCard(total: CurrencyTotals, today: LocalDate) {
    val shades = LocalShades.current
    fun money(amount: Money) = Currencies.format(amount, total.currency)
    val month = today.month.getDisplayName(TextStyle.FULL, Locale.UK)
    val gone = total.thisMonth - total.stillToLeave
    val target = if (total.thisMonth.isZero) 0f else (gone.pence.toDouble() / total.thisMonth.pence).toFloat()
    val part = grow(target)
    val soft = Color.White.copy(alpha = 0.94f)
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.shadedGradient).padding(22.dp),
    ) {
        Column(Modifier.says("Going out in $month, ${money(total.thisMonth)}. ${money(total.stillToLeave)} still to leave.")) {
            Text("Going out in $month", color = soft, style = MaterialTheme.typography.bodyLarge)
            Text(
                money(total.thisMonth),
                color = Color.White,
                style = if (money(total.thisMonth).length > 10) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).background(Color.White))
            }
            Spacer(Modifier.height(10.dp))
            // Goes onto two lines when large text or large amounts need it.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${money(gone)} gone", Modifier.padding(end = 16.dp), color = soft, style = MaterialTheme.typography.bodyMedium)
                Text("${money(total.stillToLeave)} still to leave", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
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
        for (row in total.categories) CategoryRow(row, total.currency, if (yearly) row.yearly else row.monthly, most)
    }
}

@Composable
private fun CategoryRow(row: CategoryTotal, currency: String, amount: Money, most: Long) {
    val shades = LocalShades.current
    val part = grow((amount.pence.toDouble() / most).toFloat())
    Row(
        Modifier.says("${row.category.label}, ${Currencies.format(amount, currency)}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) {
            GlyphIcon(row.category.glyph, shades.main, size = 22.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row {
                Text(row.category.label, Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
