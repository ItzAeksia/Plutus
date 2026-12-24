package io.github.itzaeksia.plutus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.Change
import io.github.itzaeksia.plutus.model.Event
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Payment
import io.github.itzaeksia.plutus.model.Price
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.away
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate

@Composable
fun DetailScreen(
    entry: ItemWithEvents,
    today: LocalDate,
    region: HolidayRegion,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onStatus: (Status) -> Unit,
    onArchive: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onLink: (String) -> Unit,
    onChange: (Change) -> Unit,
    onReset: (Change) -> Unit,
    onPrice: (Price) -> Unit,
    onRemovePrice: (Price) -> Unit,
    onPaid: (Payment, Boolean) -> Unit,
) {
    val shades = LocalShades.current
    val item = entry.item
    val next = remember(entry, today, region) { entry.upcoming(today, 3, region) }
    var changing by remember { mutableStateOf<Payment?>(null) }
    var pricing by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(item.kind.label, onBack) { RoundButton(Glyph.EDIT, "Edit", onClick = onEdit) }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                InitialsTile(item, 72.dp)
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = shades.text, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlyphIcon(item.category.glyph, shades.muted, size = 16.dp)
                        Text(item.category.label, color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Card {
                val now = entry.priceOn(today)
                Text(Currencies.format(now, item.currency), color = shades.text, style = MaterialTheme.typography.displayMedium)
                if (item.isShared) Text(
                    "Your share is ${Currencies.format(item.myShare(now), item.currency)}. " + if (item.paysAll) "You pay it all and get the rest back." else "That's all you pay.",
                    color = shades.main, style = MaterialTheme.typography.titleSmall,
                )
                Text(item.schedule.label, color = shades.muted, style = MaterialTheme.typography.bodyLarge)
                Text(
                    (if (entry.yearly(today) == item.myShare(now) * 12) "" else "${Currencies.format(entry.monthly(today), item.currency)} a month on average, ") +
                        "${Currencies.format(entry.yearly(today), item.currency)} a year" + if (item.isShared) " for you" else "",
                    Modifier.padding(top = 8.dp),
                    color = shades.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                for (price in entry.prices.filter { it.start > today }.sortedBy { it.start }) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${Currencies.format(Money(price.amount), item.currency)} from ${price.start.short(today)}",
                        Modifier.weight(1f), color = shades.warn, style = MaterialTheme.typography.titleSmall,
                    )
                    RoundButton(Glyph.CLOSE, "Remove this price change") { onRemovePrice(price) }
                }
                QuietButton("Price change", Modifier.padding(top = 12.dp).fillMaxWidth(), Glyph.REPEAT) { pricing = true }
            }

            val trial = item.trialEnds
            if (trial != null && trial >= today && item.status == Status.ACTIVE) Card {
                CardTitle(Glyph.ALARM, "Free trial")
                Text("Cancel by ${trial.short(today)}", Modifier.padding(top = 8.dp), color = shades.warn, style = MaterialTheme.typography.headlineSmall)
                Text("${trial.away(today)}. After that you'll be charged ${Currencies.format(entry.leavesOn(trial.plusDays(1)), item.currency)}.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            }
            val contract = item.contractEnds
            if (contract != null) Card {
                CardTitle(Glyph.NOTE, if (contract < today) "Out of contract" else "Contract")
                Spacer(Modifier.height(10.dp))
                ContractDates(contract, item.upgradeDays.toLong(), item.noticeDays.toLong(), today)
                if (contract < today) Text("You can usually leave or switch now, and a new deal may be cheaper.", Modifier.padding(top = 8.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            }

            Card {
                if (item.status == Status.ACTIVE) {
                    CardTitle(Glyph.CALENDAR, "Next payments")
                    PaymentRows(next, item.currency, today, "No payments coming", showAmounts = next.map { it.amount }.distinct().size > 1) { changing = it }
                    Text("Tap a date to mark it paid, move it or change its amount.", Modifier.padding(top = 6.dp), color = shades.muted, style = MaterialTheme.typography.bodySmall)
                } else {
                    CardTitle(if (item.status == Status.PAUSED) Glyph.PAUSE else Glyph.STOP, item.status.label)
                    Text("It isn't counted in your totals. Its details and history are kept.", Modifier.padding(top = 8.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                    val saved = remember(entry, today, region) { entry.saved(today, region) }
                    if (saved.isPositive) Text("${Currencies.format(saved, item.currency)} saved since you cancelled", Modifier.padding(top = 8.dp), color = shades.main, style = MaterialTheme.typography.titleSmall)
                }
            }

            if (item.paymentMethod.isNotBlank() || item.cancelLink.isNotBlank() || item.notes.isNotBlank()) Card {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (item.paymentMethod.isNotBlank()) Fact(Glyph.CARD, "Paid with", item.paymentMethod)
                    if (item.cancelLink.isNotBlank()) Fact(Glyph.LINK, "Where to cancel", item.cancelLink) { onLink(item.cancelLink) }
                    if (item.notes.isNotBlank()) Fact(Glyph.NOTE, "Notes", item.notes)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (item.status) {
                    Status.ACTIVE -> {
                        QuietButton("Pause", Modifier.weight(1f), Glyph.PAUSE) { onStatus(Status.PAUSED) }
                        QuietButton("Mark cancelled", Modifier.weight(1.35f), Glyph.STOP) { onStatus(Status.CANCELLED) }
                    }
                    Status.PAUSED -> {
                        BigButton("Resume", Modifier.weight(1f), Glyph.PLAY) { onStatus(Status.ACTIVE) }
                        QuietButton("Mark cancelled", Modifier.weight(1.1f), Glyph.STOP) { onStatus(Status.CANCELLED) }
                    }
                    Status.CANCELLED -> BigButton("Start it again", Modifier.weight(1f), Glyph.PLAY) { onStatus(Status.ACTIVE) }
                }
            }
            if (item.status == Status.ACTIVE) Text(
                "This only changes Plutus. Cancel with the company too, or they'll keep charging you.",
                Modifier.padding(horizontal = 6.dp),
                color = shades.muted,
                style = MaterialTheme.typography.bodySmall,
            )

            Card {
                CardTitle(Glyph.REPEAT, "History")
                for (event in entry.events.sortedWith(compareByDescending<Event> { it.date }.thenByDescending { it.id })) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(shades.main))
                        Text(event.type.label, Modifier.weight(1f).padding(start = 12.dp), color = shades.text, style = MaterialTheme.typography.bodyLarge)
                        Text(event.date.short(today), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.archived) QuietButton("Take out of archive", Modifier.weight(1.5f), Glyph.ARCHIVE) { onArchive(false) }
                else if (item.status != Status.ACTIVE) QuietButton("Archive", Modifier.weight(1f), Glyph.ARCHIVE) { onArchive(true) }
                QuietButton("Delete", Modifier.weight(1f), Glyph.DELETE, shades.bad) { asking = true }
            }
        }
    }

    changing?.let { payment ->
        ChangeDialog(
            title = item.name,
            payment = payment,
            usual = entry.leavesOn(payment.date),
            currency = item.currency,
            today = today,
            resetLabel = "Back to normal",
            hint = if (item.paysAll) "Use 0 to skip this one" else "What you pay yourself. Use 0 to skip this one",
            onReset = { entry.changes.firstOrNull { it.nominal == payment.nominal }?.let(onReset) },
            onClose = { changing = null },
            onPaid = { onPaid(payment, it) },
        ) { date, amount -> onChange(Change(itemId = item.id, nominal = payment.nominal, date = date, amount = amount?.pence)) }
    }

    if (pricing) ChangeDialog(
        title = "Price change", payment = null, usual = null, currency = item.currency, today = today, resetLabel = "", hint = "The new price from that date",
        onReset = {}, onClose = { pricing = false }, needsAmount = true,
    ) { date, amount -> if (amount != null) onPrice(Price(itemId = item.id, start = date, amount = amount.pence)) }

    if (asking) Ask(
        title = "Delete ${item.name}?",
        about = "Its history goes too, and this can't be undone. To keep the history, mark it cancelled and archive it instead.",
        yes = "Delete",
        no = "Keep it",
        onNo = { asking = false },
    ) {
        asking = false
        onDelete()
    }
}

@Composable
fun Ask(title: String, about: String, yes: String, no: String, onNo: () -> Unit, danger: Boolean = true, onDismiss: () -> Unit = onNo, onYes: () -> Unit) {
    val shades = LocalShades.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = if (danger) shades.bad else shades.main, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onClick = onNo) { Text(no, color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(about, style = MaterialTheme.typography.bodyLarge) },
        containerColor = shades.surface,
        titleContentColor = shades.text,
        textContentColor = shades.muted,
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(CardShape).background(LocalShades.current.surface).padding(18.dp)) { content() }
}

@Composable
private fun CardTitle(glyph: Glyph, text: String) {
    val shades = LocalShades.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlyphIcon(glyph, shades.main, size = 20.dp)
        Text(text, color = shades.text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Fact(glyph: Glyph, label: String, text: String, onClick: (() -> Unit)? = null) {
    val shades = LocalShades.current
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clip(TileShape).clickable(onClickLabel = "Open in your browser", onClick = onClick) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GlyphIcon(glyph, shades.main, Modifier.padding(top = 2.dp), size = 20.dp)
        Column {
            Text(label, color = shades.muted, style = MaterialTheme.typography.bodySmall)
            Text(text, color = if (onClick != null) shades.link else shades.text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
