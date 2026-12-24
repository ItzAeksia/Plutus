package io.github.itzaeksia.plutus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.bank.BankLine
import io.github.itzaeksia.plutus.bank.Columns
import io.github.itzaeksia.plutus.bank.Findings
import io.github.itzaeksia.plutus.bank.Found
import io.github.itzaeksia.plutus.model.listed
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate

/** What the backup page is doing, or how it went. */
data class DataNews(val text: String, val working: Boolean = false, val good: Boolean = true)

/** Backup, spreadsheets and bank files. */
@Composable
fun DataScreen(
    news: DataNews?,
    /** The name of a backup that's been chosen and is waiting for its password. */
    chosen: String?,
    onSave: (password: String, withPhotos: Boolean) -> Unit,
    onChoose: () -> Unit,
    onRestore: (password: String) -> Unit,
    onBills: () -> Unit,
    onSpending: () -> Unit,
    onBank: () -> Unit,
    onBack: () -> Unit,
) {
    val shades = LocalShades.current
    val working = news?.working == true
    // Not kept if the phone closes the app: a password shouldn't be written anywhere.
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var withPhotos by rememberSaveable { mutableStateOf(true) }
    var tried by remember { mutableStateOf(false) }
    var old by remember(chosen) { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    val problem = when {
        password.length < 8 -> "Use at least 8 characters"
        password != again -> "The two don't match"
        else -> null
    }
    // Leaving half way through could cut a backup short.
    BackHandler(enabled = working) {}

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar("Your data", { if (!working) onBack() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (news != null) Card {
                Text(news.text, color = if (news.good) shades.text else shades.warn, style = MaterialTheme.typography.titleSmall)
                if (working) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = shades.main, trackColor = shades.raised)
            }

            SectionTitle("Back up")
            Text("One locked file with everything in it. Save it off this phone, such as in Drive or on a computer.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            Field("Password", password, { password = it }, secret = true, error = problem.takeIf { tried && password.length < 8 })
            Field("Password again", again, { again = it }, secret = true, error = problem.takeIf { tried && password.length >= 8 })
            Text("Keep it somewhere safe. Without it the file can't be opened, not even by Plutus.", color = shades.warn, style = MaterialTheme.typography.bodyMedium)
            SwitchRow("Include receipt photos", "Makes the file much bigger", withPhotos) { withPhotos = it }
            BigButton("Save a backup", Modifier.fillMaxWidth(), Glyph.LOCK) {
                tried = true
                if (problem == null && !working) onSave(password, withPhotos)
            }

            SectionTitle("Put a backup back", Modifier.padding(top = 14.dp))
            if (chosen == null) QuietButton("Choose a backup", Modifier.fillMaxWidth(), Glyph.ARCHIVE) { if (!working) onChoose() }
            else {
                Text(chosen, color = shades.text, style = MaterialTheme.typography.titleSmall)
                Field("The backup's password", old, { old = it }, secret = true)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton("Another file", Modifier.weight(1f)) { if (!working) onChoose() }
                    BigButton("Put it back", Modifier.weight(1f)) { if (!working && old.isNotEmpty()) asking = true }
                }
            }

            SectionTitle("Use a bank file", Modifier.padding(top = 14.dp))
            Text("Finds payments that repeat in a CSV file from your bank. Works with any bank that offers one.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            QuietButton("Choose a bank file", Modifier.fillMaxWidth(), Glyph.CARD, onClick = onBank)

            SectionTitle("Spreadsheets", Modifier.padding(top = 14.dp))
            Text("Plain CSV files that anyone who gets hold of them can read.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuietButton("Bills", Modifier.weight(1f), Glyph.LIST, onClick = onBills)
                QuietButton("Spending", Modifier.weight(1f), Glyph.RECEIPT, onClick = onSpending)
            }
        }
    }
    if (asking) Ask("Replace everything?", "What's in Plutus now is removed, and the backup takes its place. The app lock isn't changed.", "Replace it", "Not now", { asking = false }) {
        asking = false
        onRestore(old)
    }
}

/** A bank file as it's being looked at. Kept in memory only, and forgotten when the page closes. */
data class BankLook(
    val rows: List<List<String>>,
    val columns: Columns,
    /** False when the columns are only a starting point for the person to correct. */
    val understood: Boolean,
    val lines: List<BankLine>,
    val findings: Findings,
)

@Composable
fun BankScreen(
    look: BankLook?,
    failed: Boolean,
    today: LocalDate,
    onChoose: () -> Unit,
    onColumns: (Columns) -> Unit,
    onAdd: (List<Found>) -> Unit,
    onBack: () -> Unit,
) {
    val shades = LocalShades.current
    var ticked by remember(look?.findings) { mutableStateOf(emptySet<Int>()) }
    var fixing by rememberSaveable(look?.understood) { mutableStateOf(look?.understood == false) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Bank file", onBack)
        if (look == null) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (failed) Text("That file couldn't be read. Make sure it's the CSV one, not a PDF.", color = shades.warn, style = MaterialTheme.typography.titleSmall)
                Text("In your bank's website or app, look for \"Export\" or \"Download transactions\", and pick CSV. Six months or more finds the most.", color = shades.text, style = MaterialTheme.typography.bodyLarge)
                Text("It's read on this phone and not kept. Some banks only offer CSV on their website, and a few only do PDF, which won't work here.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                BigButton("Choose the file", Modifier.fillMaxWidth(), Glyph.CARD, onClick = onChoose)
            }
            return@Column
        }
        val found = look.findings.found
        LazyColumn(Modifier.weight(1f)) {
            item { HowRead(look, today, fixing, { fixing = !fixing }, onColumns) }
            // With nothing read, there's nothing to say about it yet.
            if (look.lines.isNotEmpty()) item {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionTitle(if (found.isEmpty()) "Nothing new that repeats" else if (found.size == 1) "1 payment that repeats" else "${found.size} payments that repeat")
                    if (found.isNotEmpty()) Text("Tick the ones to add. You can change them afterwards.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                    if (look.findings.already.isNotEmpty()) Text("Already in Plutus: ${listed(look.findings.already)}", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                    val likely = found.indices.filter { found[it].likely && !found[it].stillCharged }
                    if (likely.size > 1 && !ticked.containsAll(likely)) QuietButton("Tick the ${likely.size} likely ones", glyph = Glyph.CHECK) { ticked = ticked + likely }
                }
            }
            itemsIndexed(found) { i, one -> FoundRow(one, i in ticked, today) { ticked = if (it) ticked + i else ticked - i } }
            item { Box(Modifier.size(20.dp)) }
        }
        Column(Modifier.fillMaxWidth().background(shades.bg).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (ticked.isEmpty()) QuietButton("Choose another file", Modifier.fillMaxWidth(), Glyph.CARD, onClick = onChoose)
            else BigButton(if (ticked.size == 1) "Add 1" else "Add ${ticked.size}", Modifier.fillMaxWidth(), Glyph.PLUS) { onAdd(ticked.sorted().map { found[it] }) }
        }
    }
}

@Composable
private fun FoundRow(found: Found, on: Boolean, today: LocalDate, onTick: (Boolean) -> Unit) {
    val shades = LocalShades.current
    val draft = remember(found) { found.toDraft() }
    val base = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(CardShape).background(shades.surface)
        .border(if (on) 2.dp else 1.dp, if (on) shades.main else if (found.stillCharged) shades.warn else shades.line, CardShape)
    Row(
        // Something marked cancelled is a warning, not something to add again.
        (if (found.stillCharged) base else base.toggleable(on, role = Role.Checkbox, onValueChange = onTick)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (found.stillCharged) GlyphIcon(Glyph.ALARM, shades.warn, size = 26.dp)
        else Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) shades.main else shades.raised).border(1.dp, if (on) shades.main else shades.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (on) GlyphIcon(Glyph.CHECK, shades.onAccent, size = 18.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(found.payee.name, color = shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (found.stillCharged) Text("You marked this cancelled, but it was still charged on ${found.last.short(today)}", color = shades.warn, style = MaterialTheme.typography.bodyMedium)
            else Text(
                listOfNotNull(draft.schedule.toSchedule()?.label, "seen ${if (found.times == 2) "twice" else "${found.times} times"}", "the amount changes".takeIf { found.varies }).joinToString(", "),
                color = shades.muted, style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(Currencies.format(found.money, found.currency), color = shades.text, style = MaterialTheme.typography.titleMedium)
    }
}

private enum class Pick(val label: String) { DATE("Date"), NAME("Who it's to"), OUT("Amount, or money out"), IN("Money in") }

/** Shows what was made of the file, and lets the person put it right. */
@Composable
private fun HowRead(look: BankLook, today: LocalDate, open: Boolean, onOpen: () -> Unit, onColumns: (Columns) -> Unit) {
    val shades = LocalShades.current
    val columns = look.columns
    var picking by remember { mutableStateOf<Pick?>(null) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val first = look.lines.minOfOrNull { it.date }
        val last = look.lines.maxOfOrNull { it.date }
        Text(
            if (first == null || last == null) "Plutus couldn't work this file out. Pick the right columns below." else "${look.lines.size} payments, ${first.short(today)} to ${last.short(today)}",
            color = if (first == null) shades.warn else shades.text, style = MaterialTheme.typography.titleMedium,
        )
        for (line in look.lines.take(3)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(line.name, color = shades.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(line.date.short(today), color = shades.muted, style = MaterialTheme.typography.bodySmall)
            }
            Text((if (line.money.isNegative) "Out " else "In ") + Currencies.format(line.money.abs(), line.currency), color = shades.text, style = MaterialTheme.typography.bodyMedium)
        }
        QuietButton(if (open) "Hide" else "Not right?", glyph = Glyph.EDIT, onClick = onOpen)
        if (open) {
            for (pick in Pick.entries) {
                val at = when (pick) {
                    Pick.DATE -> columns.date
                    Pick.NAME -> columns.name
                    Pick.OUT -> columns.amount ?: columns.moneyOut
                    Pick.IN -> columns.moneyIn
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(pick.label, Modifier.weight(1f), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
                    QuietButton(at?.let { heading(look, it) } ?: "None", Modifier.weight(1.2f), Glyph.DOWN) { picking = pick }
                }
            }
            SwitchRow("Month comes first", "For dates like 12/31/2026", columns.monthFirst) { onColumns(columns.copy(monthFirst = it)) }
            if (columns.amount != null) SwitchRow("Swap money in and out", "If spending shows as money in", columns.outIsPositive) { onColumns(columns.copy(outIsPositive = it)) }
        }
    }
    picking?.let { pick ->
        val width = look.rows.maxOf { it.size }
        AlertDialog(
            onDismissRequest = { picking = null },
            confirmButton = { TextButton(onClick = { picking = null }) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
            title = { Text(pick.label, style = MaterialTheme.typography.headlineSmall) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    if (pick == Pick.IN) item {
                        Text("None, one column has both", Modifier.fillMaxWidth().clickable { onColumns(columns.copy(amount = columns.amount ?: columns.moneyOut, moneyOut = null, moneyIn = null)); picking = null }.padding(vertical = 14.dp), color = shades.text, style = MaterialTheme.typography.bodyLarge)
                    }
                    items(width) { i ->
                        Column(Modifier.fillMaxWidth().clickable {
                            onColumns(
                                when (pick) {
                                    Pick.DATE -> columns.copy(date = i)
                                    Pick.NAME -> columns.copy(name = i)
                                    Pick.OUT -> if (columns.moneyIn != null) columns.copy(moneyOut = i) else columns.copy(amount = i)
                                    Pick.IN -> columns.copy(amount = null, moneyOut = columns.amount ?: columns.moneyOut, moneyIn = i, outIsPositive = false)
                                },
                            )
                            picking = null
                        }.padding(vertical = 10.dp)) {
                            Text(heading(look, i), color = shades.text, style = MaterialTheme.typography.bodyLarge)
                            val example = look.rows.drop(columns.firstRow).firstNotNullOfOrNull { row -> row.getOrNull(i)?.takeIf { it.isNotBlank() } }
                            Text(example ?: "Empty", color = shades.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            containerColor = shades.surface,
            titleContentColor = shades.text,
        )
    }
}

private fun heading(look: BankLook, column: Int): String =
    look.rows.getOrNull(look.columns.firstRow - 1)?.getOrNull(column)?.takeIf { it.isNotBlank() } ?: "Column ${column + 1}"
