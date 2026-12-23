package io.github.itzaeksia.plutus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.RemindRule
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.remind.Health
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The ways out to Android's own settings, which only the activity can open. */
class Fixes(val notifications: () -> Unit, val exact: () -> Unit, val battery: () -> Unit)

private val dayChoices = listOf(0 to "On the day", 1 to "1 day before", 2 to "2 days", 3 to "3 days", 7 to "A week", 14 to "2 weeks")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayPills(rule: String, onChange: (String) -> Unit) {
    val days = RemindRule.days(rule, RemindRule.NONE)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((day, label) in dayChoices) Pill(label, day in days, tick = true) { onChange(RemindRule.toggle(rule, day)) }
    }
}

@Composable
fun RemindersScreen(
    settings: Settings,
    health: Health,
    fixes: Fixes,
    onChange: ((Settings) -> Settings) -> Unit,
    onBack: () -> Unit,
    onTest: () -> Unit,
    onTestLoud: () -> Unit,
) {
    val shades = LocalShades.current
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Reminders", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!health.notifications) FixCard("Notifications are off", "Plutus can't remind you of anything until you allow them.", "Allow notifications", fixes.notifications)
            if (!health.exact) FixCard("The trial alarm may be late", "Android needs your say-so before an app can sound an alarm at an exact time.", "Allow exact alarms", fixes.exact)
            if (!health.battery) FixCard(
                "Your phone may hold reminders back", "Some phones put apps to sleep if you don't open them often. Tap Battery, then choose Unrestricted.", "Open app settings", fixes.battery,
            )
            if (health.good) Card {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlyphIcon(Glyph.CHECK, shades.main)
                    Text("Your phone will let reminders through", color = shades.text, style = MaterialTheme.typography.titleMedium)
                }
            }

            SectionTitle("Payments", Modifier.padding(top = 10.dp))
            DayPills(settings.remind) { rule -> onChange { it.copy(remind = rule) } }
            Text("Used for everything, unless you give something its own.", color = shades.muted, style = MaterialTheme.typography.bodySmall)
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(shades.surface).clickable(role = Role.Button) { pickingTime = true }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Time of day", Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.titleMedium)
                Text(settings.remindTime.toString(), color = shades.main, style = MaterialTheme.typography.titleMedium)
            }

            SectionTitle("Always on", Modifier.padding(top = 10.dp))
            Card {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Fixed(Glyph.ALARM, "Free trials", "3 days before, a loud alarm the day before, and the last day")
                    Fixed(Glyph.NOTE, "Contracts", "When you can upgrade, a week and a day before you have to tell them, and a week before the end")
                    Fixed(Glyph.CARD, "Cards", "A month before one runs out")
                    Fixed(Glyph.REPEAT, "Price changes", "A week before")
                }
            }

            SectionTitle("Try it", Modifier.padding(top = 10.dp))
            Text("Tap the first one, then lock your phone and wait. It goes the same way as a real reminder.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            QuietButton(if (sent) "On its way, give it two minutes" else "Send one in a minute", Modifier.fillMaxWidth(), Glyph.BELL) {
                sent = true
                onTest()
            }
            QuietButton("Sound the trial alarm now", Modifier.fillMaxWidth(), Glyph.ALARM, onClick = onTestLoud)
        }
    }
    if (pickingTime) PickTime(settings.remindAt, { pickingTime = false }) { minutes -> onChange { it.copy(remindAt = minutes) } }
}

@Composable
private fun Fixed(glyph: Glyph, title: String, about: String) {
    val shades = LocalShades.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GlyphIcon(glyph, shades.main, Modifier.padding(top = 2.dp), size = 20.dp)
        Column {
            Text(title, color = shades.text, style = MaterialTheme.typography.titleSmall)
            Text(about, color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FixCard(title: String, about: String, fix: String, onFix: () -> Unit) {
    val shades = LocalShades.current
    Card {
        Text(title, color = shades.warn, style = MaterialTheme.typography.titleMedium)
        Text(about, Modifier.padding(top = 4.dp, bottom = 12.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        QuietButton(fix, Modifier.fillMaxWidth(), onClick = onFix)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickTime(minutes: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    val shades = LocalShades.current
    val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                onPick(state.hour * 60 + state.minute)
                onClose()
            }) { Text("Use this time", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimePicker(state) } },
        containerColor = shades.bg,
    )
}

private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

@Composable
fun CardsScreen(
    cards: List<PayCard>,
    items: List<ItemWithEvents>,
    today: LocalDate,
    region: HolidayRegion,
    onBack: () -> Unit,
    onSave: (PayCard) -> Unit,
    onDelete: (PayCard) -> Unit,
    onOpen: (Long) -> Unit,
) {
    val shades = LocalShades.current
    var editing by remember { mutableStateOf<PayCard?>(null) }
    val fresh = PayCard(name = "", expires = today)
    // Names already typed under "paid with" that have no expiry date yet.
    val known = remember(items, cards) {
        items.map { it.item.paymentMethod.trim() }.filter { name -> name.isNotBlank() && cards.none { it.name.trim().equals(name, ignoreCase = true) } }
            .distinctBy { it.lowercase() }.take(6)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Cards", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Add when a card runs out, and Plutus lists everything that will stop working. It only needs a name and a date, never the card number.",
                Modifier.padding(horizontal = 4.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium,
            )
            QuietButton("Add a card", Modifier.fillMaxWidth(), Glyph.PLUS) { editing = fresh }
            for (name in known) QuietButton("Add a date for $name", Modifier.fillMaxWidth(), Glyph.CARD) { editing = fresh.copy(name = name) }
            for (card in cards) {
                val affected = remember(card, items, region) { card.affected(items, region) }
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(card.name, color = shades.text, style = MaterialTheme.typography.headlineSmall)
                            val gone = card.expires < today
                            Text(
                                if (gone) "Ran out at the end of ${card.expires.format(monthYear)}" else "Runs out at the end of ${card.expires.format(monthYear)}",
                                color = if (gone || card.expires < today.plusMonths(1)) shades.warn else shades.muted, style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        RoundButton(Glyph.EDIT, "Edit ${card.name}") { editing = card }
                    }
                    Text(
                        if (affected.isEmpty()) "Nothing is due on it after that." else "These will fail unless you update them:",
                        Modifier.padding(top = 10.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium,
                    )
                    for (entry in affected) Row(
                        Modifier.fillMaxWidth().clip(TileShape).clickable(onClickLabel = "Open") { onOpen(entry.item.id) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        InitialsTile(entry.item, 36.dp)
                        Text(entry.item.name, Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.titleSmall)
                        GlyphIcon(Glyph.CHEVRON, shades.muted, size = 16.dp)
                    }
                }
            }
        }
    }
    editing?.let { card ->
        CardDialog(card, isNew = card.id == 0L, onClose = { editing = null }, onDelete = { onDelete(card) }, onSave = onSave)
    }
}

@Composable
fun CardDialog(card: PayCard, isNew: Boolean, onClose: () -> Unit, onDelete: () -> Unit, onSave: (PayCard) -> Unit) {
    val shades = LocalShades.current
    var name by remember { mutableStateOf(card.name) }
    var month by remember { mutableStateOf(if (isNew) "" else card.expires.monthValue.toString()) }
    var year by remember { mutableStateOf(if (isNew) "" else (card.expires.year % 100).toString().padStart(2, '0')) }
    val expires = cardExpiry(month, year)
    val number = Draft.looksLikeCardNumber(name)
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !number && expires != null, onClick = {
                expires?.let { onSave(card.copy(name = name.trim(), expires = it)) }
                onClose()
            }) { Text("Save", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        title = { Text(if (isNew) "Add a card" else "Edit card", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Name", name, { name = it }, error = if (number) "Use a name, not the card number" else null, hint = "Such as Monzo card", capitals = KeyboardCapitalization.Sentences)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("Month", month, { month = it }, Modifier.weight(1f), hint = "Such as 03", keyboard = KeyboardType.Number)
                    Field("Year", year, { year = it }, Modifier.weight(1f), hint = "Such as 28", keyboard = KeyboardType.Number)
                }
                if (!isNew) QuietButton("Delete card", Modifier.fillMaxWidth(), Glyph.DELETE, shades.bad) {
                    onDelete()
                    onClose()
                }
            }
        },
        containerColor = shades.bg,
        titleContentColor = shades.text,
        textContentColor = shades.muted,
    )
}

/** A card works until the last day of the month printed on it. */
fun cardExpiry(month: String, year: String): LocalDate? {
    val m = month.trim().toIntOrNull()?.takeIf { it in 1..12 } ?: return null
    val y = year.trim().toIntOrNull()?.let { if (it in 0..99) 2000 + it else it }?.takeIf { it in 2020..2099 } ?: return null
    return YearMonth.of(y, m).atEndOfMonth()
}

/** The trial, contract and reminder parts of the form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Extras(draft: Draft, today: LocalDate, usual: String, exactAllowed: Boolean, onAllowExact: () -> Unit, onChange: (Draft) -> Unit) {
    val shades = LocalShades.current
    var pickingTrial by rememberSaveable { mutableStateOf(false) }
    var pickingContract by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val trial = draft.trialEnds
        SwitchRow("It's a free trial", "Get a loud alarm before it starts charging", trial != null) { onChange(draft.withTrial(if (it) today.plusDays(7) else null)) }
        if (trial != null) {
            Label("Last day to cancel")
            DateRow(trial, today) { pickingTrial = true }
            Text("The first payment is set to the day after. Change it above if it's different.", color = shades.muted, style = MaterialTheme.typography.bodySmall)
            if (!exactAllowed) QuietButton("Allow the alarm to be on time", Modifier.fillMaxWidth(), Glyph.ALARM, onClick = onAllowExact)
        }

        val ends = draft.contractEnds
        SwitchRow("It has a contract", "Know when to upgrade, and when to say you're leaving", ends != null) { onChange(draft.copy(contractEnds = if (it) today.plusYears(1) else null)) }
        if (ends != null) {
            Label("Contract ends")
            DateRow(ends, today) { pickingContract = true }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Upgrade early by", draft.upgradeDays, { onChange(draft.copy(upgradeDays = it)) }, Modifier.weight(1f), hint = "Days. 0 if you can't", keyboard = KeyboardType.Number)
                Field("Notice to leave", draft.noticeDays, { onChange(draft.copy(noticeDays = it)) }, Modifier.weight(1f), hint = "Days. 0 if none", keyboard = KeyboardType.Number)
            }
            val error = draft.contractError
            if (error != null) Text(error, color = shades.bad, style = MaterialTheme.typography.labelLarge)
            else ContractDates(ends, draft.upgradeDays.trim().toLong(), draft.noticeDays.trim().toLong(), today)
            Text("30 days is common for both, but it varies. Your contract says.", color = shades.muted, style = MaterialTheme.typography.bodySmall)
        }

        Label("Remind me")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("The usual", draft.remind == RemindRule.USUAL) { onChange(draft.copy(remind = RemindRule.USUAL)) }
            Pill("Pick days", draft.remind != RemindRule.USUAL) { if (draft.remind == RemindRule.USUAL) onChange(draft.copy(remind = usual)) }
        }
        if (draft.remind != RemindRule.USUAL) DayPills(draft.remind) { onChange(draft.copy(remind = it)) }
        Text(RemindRule.describe(RemindRule.days(draft.remind, usual)), color = shades.muted, style = MaterialTheme.typography.bodySmall)
    }
    if (pickingTrial && draft.trialEnds != null) PickDate(draft.trialEnds, { pickingTrial = false }) { onChange(draft.withTrial(it)) }
    if (pickingContract && draft.contractEnds != null) PickDate(draft.contractEnds, { pickingContract = false }) { onChange(draft.copy(contractEnds = it)) }
}

/** The dates that matter, in order, with the ones that have gone faded. */
@Composable
fun ContractDates(ends: LocalDate, upgradeDays: Long, noticeDays: Long, today: LocalDate) {
    val shades = LocalShades.current
    val dates = listOfNotNull(
        ("You can upgrade from" to ends.minusDays(upgradeDays)).takeIf { upgradeDays > 0 },
        ("Leaving? Tell them by" to ends.minusDays(noticeDays)).takeIf { noticeDays > 0 },
        "Contract ends" to ends,
    ).sortedBy { it.second }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, date) in dates) {
            val gone = date < today
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(8.dp).clip(TileShape).background(if (gone) shades.line else shades.main))
                Text(label, Modifier.weight(1f), color = if (gone) shades.muted else shades.text, style = MaterialTheme.typography.bodyLarge)
                Text(date.short(today), color = if (gone) shades.muted else shades.text, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
