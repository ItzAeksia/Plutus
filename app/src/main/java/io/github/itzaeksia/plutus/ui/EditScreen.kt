package io.github.itzaeksia.plutus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Repeat
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Services
import io.github.itzaeksia.plutus.money.Currencies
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
    usedPaymentMethods: List<String>,
    onChange: (Draft) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val shades = LocalShades.current
    var tried by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }
    val close = { if (changed) leaving = true else onClose() }
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(if (draft.id == 0L) "Add a ${draft.kind.label.lowercase()}" else "Edit ${draft.kind.label.lowercase()}", close)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Switcher(Kind.entries.map { it to it.label }, draft.kind, Modifier.fillMaxWidth()) { onChange(draft.copy(kind = it)) }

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

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("How often")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (repeat in Repeat.common) {
                        Pill(repeat.label, !draft.customRepeat && draft.repeat == repeat) {
                            onChange(draft.copy(repeatUnit = repeat.unit, repeatEvery = repeat.every.toString(), customRepeat = false))
                        }
                    }
                    Pill("Something else", draft.customRepeat) { onChange(draft.copy(customRepeat = true)) }
                }
                AnimatedVisibility(draft.customRepeat) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field("Every", draft.repeatEvery, { onChange(draft.copy(repeatEvery = it)) }, Modifier.width(96.dp), error = draft.repeatError?.let { "1 to 99" }, keyboard = KeyboardType.Number)
                        Switcher(RepeatUnit.entries.map { it to it.many }, draft.repeatUnit, Modifier.weight(1f)) { onChange(draft.copy(repeatUnit = it)) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("Payment date")
                Row(
                    Modifier.fillMaxWidth().clip(TileShape).border(1.dp, shades.line, TileShape).background(shades.surface)
                        .clickable(onClickLabel = "Change the date") { pickingDate = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlyphIcon(Glyph.CALENDAR, shades.main, size = 22.dp)
                    Text(draft.date.short(today), color = shades.text, style = MaterialTheme.typography.titleMedium)
                }
                Text("Pick any day it's really taken. The rest are counted from it.", color = shades.muted, style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.fillMaxWidth().clip(TileShape)
                        .toggleable(draft.startsOnDate, role = Role.Switch) { onChange(draft.copy(startsOnDate = it)) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("This is the first payment", color = shades.text, style = MaterialTheme.typography.bodyLarge)
                        Text("Turn on for something new, so nothing earlier is counted.", color = shades.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(draft.startsOnDate, onCheckedChange = null)
                }
            }

            val money = draft.money
            val repeat = draft.repeat
            AnimatedVisibility(money != null && repeat != null) {
                if (money != null && repeat != null) Card {
                    Text("${Currencies.format(repeat.yearly(money), draft.currency)} a year", color = shades.text, style = MaterialTheme.typography.titleLarge)
                    Text("${Currencies.format(repeat.monthly(money), draft.currency)} a month on average", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Category")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (category in Category.entries) Pill(category.label, category == draft.category, glyph = category.glyph) {
                        onChange(draft.copy(category = category, categoryChosen = true))
                    }
                }
            }

            Column {
                Field("Paid with (optional)", draft.paymentMethod, { onChange(draft.copy(paymentMethod = it)) }, hint = "Such as Monzo card. Don't type the full number.", capitals = KeyboardCapitalization.Sentences)
                val others = usedPaymentMethods.filter { it != draft.paymentMethod.trim() }
                if (others.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (method in others) Pill(method, false, glyph = Glyph.CARD) { onChange(draft.copy(paymentMethod = method)) }
                }
            }
            Field("Where to cancel (optional)", draft.cancelLink, { onChange(draft.copy(cancelLink = it)) }, error = draft.linkError.takeIf { tried }, hint = "A web page, opened in your browser", keyboard = KeyboardType.Uri)
            Field("Notes (optional)", draft.notes, { onChange(draft.copy(notes = it)) }, lines = 3, capitals = KeyboardCapitalization.Sentences)
            if (tried && !draft.isValid) Text(
                listOfNotNull(draft.nameError, draft.amountError, draft.repeatError, draft.linkError).first(),
                color = shades.bad, style = MaterialTheme.typography.labelLarge,
            )
            Box(Modifier.padding(bottom = 4.dp))
        }
        Box(Modifier.fillMaxWidth().background(shades.bg).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            BigButton("Save", Modifier.fillMaxWidth(), Glyph.CHECK) {
                tried = true
                if (draft.isValid) onSave()
            }
        }
    }

    if (leaving) Ask("Leave without saving?", "What you've typed will be lost.", "Leave", "Keep editing", { leaving = false }) {
        leaving = false
        onClose()
    }
    if (pickingDate) PickDate(draft.date, { pickingDate = false }) { onChange(draft.copy(date = it)) }
    if (pickingCurrency) PickCurrency(draft.currency, { pickingCurrency = false }) { onChange(draft.copy(currency = it)) }
}

@Composable
private fun Label(text: String) {
    Text(text, color = LocalShades.current.muted, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Field(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitals: KeyboardCapitalization = KeyboardCapitalization.None,
    lines: Int = 1,
) {
    val shades = LocalShades.current
    val below = error ?: hint
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        supportingText = if (below != null) ({ Text(below) }) else null,
        isError = error != null,
        singleLine = lines == 1,
        minLines = lines,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = TileShape,
        keyboardOptions = KeyboardOptions(capitalization = capitals, keyboardType = keyboard, imeAction = if (lines == 1) ImeAction.Next else ImeAction.Default),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = shades.surface, unfocusedContainerColor = shades.surface, errorContainerColor = shades.surface,
            unfocusedBorderColor = shades.line,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDate(date: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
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
