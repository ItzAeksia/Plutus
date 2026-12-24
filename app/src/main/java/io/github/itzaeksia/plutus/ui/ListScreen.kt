package io.github.itzaeksia.plutus.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate

enum class Filter(val label: String, val emptyText: String, val keeps: (ItemWithEvents) -> Boolean) {
    ACTIVE("Active", "Nothing active yet.", { it.item.status == Status.ACTIVE }),
    SUBSCRIPTIONS("Subscriptions", "No active subscriptions.", { it.item.status == Status.ACTIVE && it.item.kind == Kind.SUBSCRIPTION }),
    BILLS("Bills", "No active bills.", { it.item.status == Status.ACTIVE && it.item.kind == Kind.BILL }),
    PAUSED("Paused", "Nothing is paused.", { it.item.status == Status.PAUSED && !it.item.archived }),
    CANCELLED("Cancelled", "Nothing is cancelled.", { it.item.status == Status.CANCELLED && !it.item.archived }),
    ARCHIVED("Archived", "The archive is empty. Paused and cancelled items can be moved here to tidy them away.", { it.item.archived }),
}

enum class Order(val label: String) { NEXT("Next first"), COST("Dearest first"), NAME("A to Z") }

/** Dearest compares yearly cost. Currencies aren't converted, so each one is kept together. */
fun arrange(items: List<ItemWithEvents>, filter: Filter, order: Order, today: LocalDate, region: HolidayRegion): List<ItemWithEvents> {
    val name = compareBy(String.CASE_INSENSITIVE_ORDER) { entry: ItemWithEvents -> entry.item.name }
    return items.filter(filter.keeps).sortedWith(
        when (order) {
            Order.NEXT -> compareBy<ItemWithEvents> { it.nextPayment(today, region)?.date ?: LocalDate.MAX }.then(name)
            Order.COST -> compareBy<ItemWithEvents> { it.item.currency }.thenByDescending { it.yearly(today) }.then(name)
            Order.NAME -> name
        },
    )
}

@Composable
fun ListScreen(items: List<ItemWithEvents>, today: LocalDate, region: HolidayRegion, bottomSpace: PaddingValues, onOpen: (Long) -> Unit, onAdd: () -> Unit, mainCurrency: String = "GBP", onSavings: () -> Unit = {}) {
    val shades = LocalShades.current
    var filter by rememberSaveable { mutableStateOf(Filter.ACTIVE) }
    var order by rememberSaveable { mutableStateOf(Order.NEXT) }
    val shown = remember(items, filter, order, today, region) { arrange(items, filter, order, today, region) }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = bottomSpace) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Everything", Modifier.weight(1f).padding(vertical = 6.dp).semantics { heading() }, color = shades.text, style = MaterialTheme.typography.headlineLarge)
                // Each tap moves to the next order.
                QuietButton(order.label, glyph = Glyph.DOWN) { order = Order.entries[(order.ordinal + 1) % Order.entries.size] }
            }
        }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in Filter.entries) {
                    val count = items.count(option.keeps)
                    Pill(if (count > 0) "${option.label} $count" else option.label, option == filter) { filter = option }
                }
            }
        }
        if (items.isNotEmpty()) item(key = "savings") { SavingsRow(items, today, mainCurrency, region, onSavings) }
        if (items.isEmpty()) {
            item { EmptyScreen("Nothing here yet", "Everything you add is listed here.", "Add the first one", onAdd) }
        } else if (shown.isEmpty()) {
            item { Text(filter.emptyText, Modifier.padding(28.dp), color = shades.muted, style = MaterialTheme.typography.bodyLarge) }
        }
        items(shown, key = { it.item.id }) { entry ->
            ItemRow(entry, today, region, Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp)) { onOpen(entry.item.id) }
        }
    }
}
