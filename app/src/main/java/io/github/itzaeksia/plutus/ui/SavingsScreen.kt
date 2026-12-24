package io.github.itzaeksia.plutus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.outlook
import io.github.itzaeksia.plutus.model.savedTotals
import io.github.itzaeksia.plutus.model.savings
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.model.whatIf
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate

private fun listed(sums: List<Pair<String, Money>>) = sums.joinToString(" + ") { (currency, sum) -> Currencies.format(sum, currency) }

/** The way in, on the page that lists everything. */
@Composable
fun SavingsRow(items: List<ItemWithEvents>, today: LocalDate, mainCurrency: String, region: HolidayRegion, onClick: () -> Unit) {
    val shades = LocalShades.current
    val saved = remember(items, today, mainCurrency, region) { savedTotals(savings(items, today, region), mainCurrency) }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(CardShape).border(1.dp, shades.line, CardShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(46.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) { GlyphIcon(Glyph.PIGGY, shades.main) }
        Column(Modifier.weight(1f)) {
            Text(if (saved.isEmpty()) "What if I cancelled?" else "${listed(saved)} saved by cancelling", color = shades.text, style = MaterialTheme.typography.titleMedium)
            Text(if (saved.isEmpty()) "Tick a few and see what you'd save" else "See what cancelling more would save", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
        GlyphIcon(Glyph.CHEVRON, shades.muted, size = 20.dp)
    }
}

/** What cancelling has saved already, and what it could save. */
@Composable
fun SavingsScreen(
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    today: LocalDate,
    mainCurrency: String,
    region: HolidayRegion,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val shades = LocalShades.current
    val saved = remember(items, today, region) { savings(items, today, region) }
    val active = remember(items) { items.filter { it.item.status == Status.ACTIVE }.sortedWith(compareBy<ItemWithEvents> { it.item.kind }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.item.name }) }
    var ticked by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val payday = remember(incomes, today, region) { outlook(emptyList(), incomes, null, today, region)?.nextPayday }
    val found = remember(items, ticked, today, payday) { whatIf(active.filter { it.item.id in ticked }, today, payday, mainCurrency, region) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Savings", onBack)
        LazyColumn(Modifier.weight(1f)) {
            if (saved.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.shadedGradient).padding(22.dp)) {
                        Text("Saved by cancelling", color = Color.White.copy(alpha = 0.94f), style = MaterialTheme.typography.bodyLarge)
                        Text(listed(savedTotals(saved, mainCurrency)), color = Color.White, style = MaterialTheme.typography.displaySmall)
                        Text("Counts payments you no longer make, for up to a year after cancelling each one.", Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.94f), style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(saved, key = { "saved ${it.first.item.id}" }) { (entry, amount) ->
                    Row(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(TileShape).clickable(onClickLabel = "Open") { onOpen(entry.item.id) }.padding(horizontal = 6.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(entry.item.name, Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Currencies.format(amount, entry.item.currency), color = shades.text, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)) {
                    SectionTitle("What if I cancelled these?")
                    Text(if (active.isEmpty()) "Nothing is active, so there's nothing to cancel." else "Tick any to see. Nothing is cancelled.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(active, key = { it.item.id }) { entry ->
                val item = entry.item
                val on = item.id in ticked
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(CardShape).background(shades.surface)
                        .border(if (on) 2.dp else 1.dp, if (on) shades.main else shades.line, CardShape)
                        .toggleable(on, role = Role.Checkbox) { ticked = if (it) ticked + item.id else ticked - item.id }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) shades.main else shades.raised).border(1.dp, if (on) shades.main else shades.muted, CircleShape), contentAlignment = Alignment.Center) {
                        if (on) GlyphIcon(Glyph.CHECK, shades.onAccent, size = 18.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val contract = item.contractEnds?.takeIf { it >= today }
                        if (contract != null) Text("In contract until ${contract.short(today)}, so leaving may cost you", color = shades.warn, style = MaterialTheme.typography.bodySmall)
                        else if (item.isShared) Text("Your share", color = shades.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("${Currencies.format(entry.monthly(today), item.currency)} a month", color = shades.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { Box(Modifier.height(16.dp)) }
        }
        Column(Modifier.fillMaxWidth().background(shades.raised).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
            if (found.isEmpty()) Text("Tick something to see what you'd save", color = shades.muted, style = MaterialTheme.typography.bodyLarge)
            for (one in found) {
                Text("${Currencies.format(one.yearly, one.currency)} a year", color = shades.text, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${Currencies.format(one.monthly, one.currency)} a month" + (one.beforePayday?.takeIf { it.isPositive }?.let { ", and ${Currencies.format(it, one.currency)} before you're next paid" } ?: ""),
                    color = shades.muted, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
