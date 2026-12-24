package io.github.itzaeksia.plutus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.Adding
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Services
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(
    draft: Draft,
    changed: Boolean,
    today: LocalDate,
    region: HolidayRegion,
    usedPaymentMethods: List<String>,
    onChange: (Draft) -> Unit,
    /** True when a new price only counts from today. */
    onSave: (Boolean) -> Unit,
    onClose: () -> Unit,
    /** Null leaves the tabs out. */
    onTab: ((Adding) -> Unit)?,
    /** The price in use now, when editing. Null for something new. */
    priceNow: Money? = null,
    usualReminders: String = "1",
    exactAllowed: Boolean = true,
    onAllowExact: () -> Unit = {},
    onBank: (() -> Unit)? = null,
) {
    val shades = LocalShades.current
    var tried by rememberSaveable { mutableStateOf(false) }
    val startCurrency = rememberSaveable { draft.currency }
    var askingWhen by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }
    val close = { if (changed) leaving = true else onClose() }
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(if (draft.id == 0L) "Add a ${draft.kind.label.lowercase()}" else "Edit ${draft.kind.label.lowercase()}", close)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (draft.id == 0L && onTab != null) AddTabs(if (draft.kind == Kind.BILL) Adding.BILL else Adding.SUBSCRIPTION, onTab)
            else Switcher(Kind.entries.map { it to it.label }, draft.kind, Modifier.fillMaxWidth()) { onChange(draft.copy(kind = it)) }

            if (draft.id == 0L && onBank != null && draft.name.isEmpty()) QuietButton("Find them in a bank file", Modifier.fillMaxWidth(), Glyph.CARD, onClick = onBank)
            Column {
                Field("Name", draft.name, { onChange(draft.copy(name = it)) }, error = draft.nameError.takeIf { tried }, capitals = KeyboardCapitalization.Words)
                val suggestions = remember(draft.name) { Services.suggest(draft.name) }
                AnimatedVisibility(suggestions.isNotEmpty() && draft.id == 0L) {
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (service in suggestions) Pill(service.name, false, glyph = service.category.glyph) {
                            onChange(
                                draft.copy(
                                    name = service.name,
                                    kind = service.kind,
                                    category = if (draft.categoryChosen) draft.category else service.category,
                                ),
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Field(
                    "Amount", draft.amount, { onChange(draft.copy(amount = it)) }, Modifier.weight(1f),
                    error = draft.amountError.takeIf { tried }, keyboard = KeyboardType.Decimal,
                )
                Column(Modifier.padding(top = 8.dp)) {
                    QuietButton(draft.currency, Modifier.heightIn(min = 56.dp), Glyph.DOWN) { pickingCurrency = true }
                }
            }

            ScheduleEditor(draft.schedule, today, region, forPay = false) { onChange(draft.copy(schedule = it)) }

            val money = draft.myCost
            val schedule = draft.schedule.toSchedule()
            AnimatedVisibility(money != null && schedule != null) {
                if (money != null && schedule != null) Card {
                    Text("${Currencies.format(schedule.yearly(money), draft.currency)} a year" + if (draft.shared) " for you" else "", color = shades.text, style = MaterialTheme.typography.titleLarge)
                    Text("${Currencies.format(schedule.monthly(money), draft.currency)} a month on average", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }

            ShareEditor(draft, onChange)

            Extras(draft, today, usualReminders, exactAllowed, onAllowExact, onChange)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Category")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (category in Category.entries.filter { !it.everyday || it == draft.category }) Pill(category.label, category == draft.category, glyph = category.glyph) {
                        onChange(draft.copy(category = category, categoryChosen = true))
                    }
                }
            }

            Column {
                Field("Paid with (optional)", draft.paymentMethod, { onChange(draft.copy(paymentMethod = it)) }, error = draft.paidWithError, hint = "Such as Monzo card. Don't type the full number.", capitals = KeyboardCapitalization.Sentences)
                val others = usedPaymentMethods.filter { it != draft.paymentMethod.trim() }
                if (others.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (method in others) Pill(method, false, glyph = Glyph.CARD) { onChange(draft.copy(paymentMethod = method)) }
                }
            }
            Field("Where to cancel (optional)", draft.cancelLink, { onChange(draft.copy(cancelLink = it)) }, error = draft.linkError.takeIf { tried }, hint = "A web page, opened in your browser", keyboard = KeyboardType.Uri)
            Field("Notes (optional)", draft.notes, { onChange(draft.copy(notes = it)) }, lines = 3, capitals = KeyboardCapitalization.Sentences)
            Box(Modifier.padding(bottom = 4.dp))
        }
        Column(Modifier.fillMaxWidth().background(shades.bg).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val error = draft.firstError
            if (tried && error != null) Text(error, color = shades.bad, style = MaterialTheme.typography.labelLarge)
            BigButton("Save", Modifier.fillMaxWidth(), Glyph.CHECK) {
                tried = true
                if (error == null) {
                    if (priceNow != null && draft.money != priceNow && draft.currency == startCurrency) askingWhen = true else onSave(false)
                }
            }
        }
    }

    if (askingWhen) Ask(
        "When did the price change?",
        "From today keeps earlier payments at the old price. To pick another date, use Price change on the last page instead.",
        "From today", "It was always this", { askingWhen = false; onSave(false) }, danger = false, onDismiss = { askingWhen = false },
    ) {
        askingWhen = false
        onSave(true)
    }
    if (leaving) Ask("Leave without saving?", "What you've typed will be lost.", "Leave", "Keep editing", { leaving = false }) {
        leaving = false
        onClose()
    }
    if (pickingCurrency) PickCurrency(draft.currency, { pickingCurrency = false }) { onChange(draft.copy(currency = it)) }
}

/** Everything that can be added starts from the same button. Two by two, so the names fit even in large text. */
@Composable
fun AddTabs(chosen: Adding, onTab: (Adding) -> Unit) {
    val shades = LocalShades.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in Adding.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (tab in pair) {
                val on = tab == chosen
                val front = if (on) shades.onAccent else shades.text
                Row(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(TileShape).background(if (on) shades.main else shades.surface)
                        .border(1.dp, if (on) shades.main else shades.line, TileShape)
                        .selectable(on, role = Role.Tab) { onTab(tab) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlyphIcon(
                        when (tab) {
                            Adding.SUBSCRIPTION -> Glyph.REPEAT
                            Adding.BILL -> Glyph.NOTE
                            Adding.INCOME -> Glyph.CALENDAR
                            Adding.RECEIPT -> Glyph.RECEIPT
                        },
                        front, size = 20.dp,
                    )
                    Text(tab.label, color = front, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Splitting a bill with other people. */
@Composable
private fun ShareEditor(draft: Draft, onChange: (Draft) -> Unit) {
    val shades = LocalShades.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchRow("I share the cost", "Only your part counts in your totals", draft.shared) { onChange(draft.copy(shared = it)) }
        if (!draft.shared) return@Column
        Switcher(listOf(true to "Equally", false to "My amount"), draft.equalShare, Modifier.fillMaxWidth()) { onChange(draft.copy(equalShare = it)) }
        if (draft.equalShare) Field("People, you included", draft.shareWays, { onChange(draft.copy(shareWays = it)) }, keyboard = KeyboardType.Number)
        else Field("My share", draft.shareAmount, { onChange(draft.copy(shareAmount = it)) }, keyboard = KeyboardType.Decimal, hint = "It stays the same if the price changes")
        val mine = draft.myCost
        if (mine != null) Text("Your share is ${Currencies.format(mine, draft.currency)}", color = shades.main, style = MaterialTheme.typography.titleSmall)
        else if (draft.money != null) draft.shareError?.let { Text(it, color = shades.bad, style = MaterialTheme.typography.labelLarge) }
        Label("Who pays the company?")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("I pay it all", draft.paysAll) { onChange(draft.copy(paysAll = true)) }
            Pill("Only my share", !draft.paysAll) { onChange(draft.copy(paysAll = false)) }
        }
        Text(
            if (draft.paysAll) "The whole price leaves your account, so that's what counts before payday." else "Only your share leaves your account.",
            color = shades.muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun Label(text: String) {
    Text(text, color = LocalShades.current.muted, style = MaterialTheme.typography.labelMedium)
}

@Composable
fun Field(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitals: KeyboardCapitalization = KeyboardCapitalization.None,
    lines: Int = 1,
    /** Something to check, shown in yellow. */
    warn: String? = null,
    /** Shown as dots. */
    secret: Boolean = false,
) {
    val shades = LocalShades.current
    val below = error ?: warn ?: hint
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        supportingText = if (below != null) ({ Text(below, color = if (error == null && warn != null) shades.warn else Color.Unspecified) }) else null,
        isError = error != null,
        singleLine = lines == 1,
        minLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = TileShape,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(capitalization = capitals, keyboardType = if (secret) KeyboardType.Password else keyboard, imeAction = if (lines == 1) ImeAction.Next else ImeAction.Default),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = shades.bg, unfocusedContainerColor = shades.bg, errorContainerColor = shades.bg,
            unfocusedBorderColor = if (warn != null) shades.warn else shades.line,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(date: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    val shades = LocalShades.current
    val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    val colours = DatePickerDefaults.colors(containerColor = shades.surface)
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onClose()
            }) { Text("Use this date", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        colors = colours,
    ) { DatePicker(state, colors = colours, showModeToggle = false, title = null) }
}
