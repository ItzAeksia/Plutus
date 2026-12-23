package io.github.itzaeksia.plutus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.Adding
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.Change
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.IncomeDraft
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.Payment
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.model.isPaid
import io.github.itzaeksia.plutus.model.mainSource
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.model.away
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate

@Composable
fun PayScreen(
    incomes: List<IncomeWithChanges>,
    today: LocalDate,
    region: HolidayRegion,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (IncomeWithChanges) -> Unit,
    onMain: (Long) -> Unit,
    onChange: (Change) -> Unit,
    onReset: (Change) -> Unit,
) {
    val shades = LocalShades.current
    val main = mainSource(incomes)
    var changing by remember { mutableStateOf<Pair<IncomeWithChanges, Payment?>?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Income", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (incomes.isEmpty()) {
                EmptyScreen(
                    "When are you paid?",
                    "Add where your pay comes from, and Plutus shows what's leaving before each payday. You can leave the amount blank.",
                    "Add your income",
                    onAdd,
                )
            } else {
                QuietButton("Add another income", Modifier.fillMaxWidth(), Glyph.PLUS, onClick = onAdd)
                for (source in incomes) {
                    SourceCard(
                        source, today, region,
                        chosen = if (incomes.size > 1) source == main else null,
                        onEdit = { onEdit(source) },
                        onMain = { onMain(source.income.id) },
                        onPayday = { changing = source to it },
                    )
                }
                if (incomes.size > 1) Text(
                    "Your main income starts each period. Money from anywhere else is added to the period it lands in.",
                    Modifier.padding(horizontal = 6.dp), color = shades.muted, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    changing?.let { (source, payment) ->
        ChangeDialog(
            title = if (payment == null) "Add a payday" else source.income.name,
            payment = payment,
            usual = source.income.money,
            currency = source.income.currency,
            today = today,
            resetLabel = if (source.income.schedule.type == ScheduleType.TYPED) "Remove this payday" else "Back to normal",
            hint = if (payment == null) null else "Use 0 if nothing is paid this time",
            onReset = { source.changes.firstOrNull { it.nominal == payment?.nominal }?.let(onReset) },
            onClose = { changing = null },
        ) { date, amount ->
            onChange(Change(incomeId = source.income.id, nominal = payment?.nominal ?: date, date = date, amount = amount?.pence))
        }
    }
}

@Composable
private fun SourceCard(
    source: IncomeWithChanges,
    today: LocalDate,
    region: HolidayRegion,
    chosen: Boolean?,
    onEdit: () -> Unit,
    onMain: () -> Unit,
    onPayday: (Payment?) -> Unit,
) {
    val shades = LocalShades.current
    val income = source.income
    val next = remember(source, today, region) { source.upcoming(today, 4, region) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(income.name, color = shades.text, style = MaterialTheme.typography.headlineSmall)
                Text(income.money?.let { Currencies.format(it, income.currency) } ?: "No amount entered", color = shades.muted, style = MaterialTheme.typography.bodyLarge)
            }
            RoundButton(Glyph.EDIT, "Edit ${income.name}", onClick = onEdit)
        }
        Text(
            income.schedule.label + when (income.schedule.weekend) {
                WeekendRule.NONE -> ""
                WeekendRule.BEFORE -> ", or the working day before"
                WeekendRule.AFTER -> ", or the working day after"
            },
            Modifier.padding(top = 4.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium,
        )
        if (chosen != null) Pill(if (chosen) "Main income" else "Make this my main income", chosen, Modifier.padding(top = 8.dp), if (chosen) Glyph.CHECK else null, onClick = onMain)
        PaymentRows(next, income.currency, today, "No paydays coming", showAmounts = false, onPick = onPayday)
        if (income.schedule.type == ScheduleType.TYPED) QuietButton("Add a payday", Modifier.padding(top = 8.dp).fillMaxWidth(), Glyph.PLUS) { onPayday(null) }
    }
}

/** Upcoming dates, each of which can be tapped to change that one alone. */
@Composable
fun PaymentRows(payments: List<Payment>, currency: String, today: LocalDate, none: String, showAmounts: Boolean, onPick: (Payment) -> Unit) {
    val shades = LocalShades.current
    Column(Modifier.padding(top = 8.dp)) {
        if (payments.isEmpty()) Text(none, Modifier.padding(vertical = 6.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        payments.forEachIndexed { index, payment ->
            Row(
                Modifier.fillMaxWidth().clip(TileShape).clickable(onClickLabel = "Change this one") { onPick(payment) }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(payment.date.short(today), color = shades.text, style = if (index == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                    if (payment.paid) Text("Paid", color = shades.main, style = MaterialTheme.typography.bodySmall)
                    else if (payment.changed || showAmounts) {
                        val amount = payment.amount?.let { if (payment.isPaid) Currencies.format(it, currency) else "Nothing this time" }
                        Text(
                            if (payment.changed) listOfNotNull("Changed", amount?.replaceFirstChar { it.lowercase() }).joinToString(", ") else amount.orEmpty(),
                            color = if (payment.changed) shades.warn else shades.muted, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                val away = payment.date.away(today)
                if (away != payment.date.short(today)) Text(away, color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                GlyphIcon(Glyph.CHEVRON, shades.muted, Modifier.padding(start = 6.dp), size = 16.dp)
            }
        }
    }
}

/** Moves one payment or payday, or gives it another amount. A null [payment] adds one. */
@Composable
fun ChangeDialog(
    title: String,
    payment: Payment?,
    usual: Money?,
    currency: String,
    today: LocalDate,
    resetLabel: String,
    hint: String?,
    onReset: () -> Unit,
    onClose: () -> Unit,
    needsAmount: Boolean = false,
    /** Only for bills: ticks this payment off, or takes the tick away. */
    onPaid: ((Boolean) -> Unit)? = null,
    onSave: (LocalDate, Money?) -> Unit,
) {
    val shades = LocalShades.current
    var date by remember { mutableStateOf(payment?.date ?: today) }
    var amount by remember { mutableStateOf((payment?.amount ?: usual)?.let { Currencies.plain(it, currency) }.orEmpty()) }
    var pickingDate by remember { mutableStateOf(false) }
    val typed = Currencies.parse(amount, currency)
    val wrong = amount.isNotBlank() && typed == null
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(enabled = !wrong && !(needsAmount && typed?.isPositive != true), onClick = {
                onSave(date, typed.takeIf { it != usual })
                onClose()
            }) { Text("Save", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (payment != null) Text("Only this one changes. The rest stay as they are.", style = MaterialTheme.typography.bodyMedium)
                DateRow(date, today) { pickingDate = true }
                Field("Amount", amount, { amount = it }, error = if (wrong) Draft.amountHint(currency) else null, hint = hint, keyboard = KeyboardType.Decimal)
                if (payment != null && onPaid != null) QuietButton(if (payment.paid) "It isn't paid yet" else "Mark as paid", Modifier.fillMaxWidth(), if (payment.paid) null else Glyph.CHECK) {
                    onPaid(!payment.paid)
                    onClose()
                }
                if (payment?.changed == true) QuietButton(resetLabel, Modifier.fillMaxWidth()) {
                    onReset()
                    onClose()
                }
            }
        },
        containerColor = shades.bg,
        titleContentColor = shades.text,
        textContentColor = shades.muted,
    )
    if (pickingDate) PickDate(date, { pickingDate = false }) { date = it }
}

@Composable
fun BalanceDialog(balance: Balance?, currency: String, today: LocalDate, onClose: () -> Unit, onSave: (Balance?) -> Unit) {
    val shades = LocalShades.current
    var text by remember { mutableStateOf("") }
    // An overdrawn account is the one place a minus makes sense.
    val clean = text.trim().replace('−', '-')
    val size = Currencies.parse(clean.removePrefix("-"), currency)
    val typed = if (clean.startsWith("-")) size?.let { -it } else size
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(enabled = typed != null, onClick = {
                typed?.let { onSave(Balance(amount = it.pence, currency = currency, date = today, at = System.currentTimeMillis())) }
                onClose()
            }) { Text("Save", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        title = { Text("What's in your account?", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Plutus takes off the bills still to come, starting with today's. If one of today's has already gone, add it back on. Lasts until your next main payday.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Field(
                    "Balance in $currency", text, { text = it },
                    error = if (text.isNotBlank() && typed == null) Draft.amountHint(currency) else null,
                    hint = "Start with - if you're overdrawn", keyboard = KeyboardType.Text,
                )
                if (balance != null) QuietButton("Count from payday instead", Modifier.fillMaxWidth()) {
                    onSave(null)
                    onClose()
                }
            }
        },
        containerColor = shades.bg,
        titleContentColor = shades.text,
        textContentColor = shades.muted,
    )
}

@Composable
fun EditPayScreen(
    draft: IncomeDraft,
    changed: Boolean,
    today: LocalDate,
    region: HolidayRegion,
    /** True when this is already irregular pay with its own list of dates. */
    alreadyTyped: Boolean,
    onChange: (IncomeDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    onTab: (Adding) -> Unit,
) {
    val shades = LocalShades.current
    var tried by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }
    val close = { if (changed) leaving = true else onClose() }
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(if (draft.id == 0L) "Add an income" else "Edit income", close)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (draft.id == 0L) AddTabs(Adding.INCOME, onTab)
            Field("Where it's from", draft.name, { onChange(draft.copy(name = it)) }, error = draft.nameError.takeIf { tried }, capitals = KeyboardCapitalization.Words)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Field(
                    "Amount (optional)", draft.amount, { onChange(draft.copy(amount = it)) }, Modifier.weight(1f),
                    error = draft.amountError.takeIf { tried }, hint = "What usually reaches your account", keyboard = KeyboardType.Decimal,
                )
                Column(Modifier.padding(top = 8.dp)) {
                    QuietButton(draft.currency, Modifier.heightIn(min = 56.dp), Glyph.DOWN) { pickingCurrency = true }
                }
            }
            ScheduleEditor(draft.schedule, today, region, forPay = true, askTypedDate = !alreadyTyped) { onChange(draft.copy(schedule = it)) }
            if (draft.id != 0L) QuietButton("Delete", Modifier.fillMaxWidth(), Glyph.DELETE, shades.bad) { deleting = true }
            Box(Modifier.padding(bottom = 4.dp))
        }
        Column(Modifier.fillMaxWidth().background(shades.bg).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val error = draft.firstError
            if (tried && error != null) Text(error, color = shades.bad, style = MaterialTheme.typography.labelLarge)
            BigButton("Save", Modifier.fillMaxWidth(), Glyph.CHECK) {
                tried = true
                if (error == null) onSave()
            }
        }
    }
    if (leaving) Ask("Leave without saving?", "What you've typed will be lost.", "Leave", "Keep editing", { leaving = false }) {
        leaving = false
        onClose()
    }
    if (deleting) Ask("Delete ${draft.name.ifBlank { "this" }}?", "Its paydays go too. Your bills aren't touched.", "Delete", "Keep it", { deleting = false }) {
        deleting = false
        onDelete()
    }
    if (pickingCurrency) PickCurrency(draft.currency, { pickingCurrency = false }) { onChange(draft.copy(currency = it)) }
}
