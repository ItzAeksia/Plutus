package io.github.itzaeksia.plutus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.DayEntry
import io.github.itzaeksia.plutus.model.DayKind
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.model.calendar
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.money.sumOfMoney
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val dayName = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

@Composable
private fun colourOf(kind: DayKind): Color = LocalShades.current.let { shades ->
    when (kind) {
        DayKind.OUT -> shades.main
        DayKind.IN -> shades.link
        DayKind.DATE -> shades.warn
        DayKind.SPENT -> shades.pop
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    items: List<ItemWithEvents>,
    incomes: List<IncomeWithChanges>,
    cards: List<PayCard>,
    spending: List<Spending>,
    today: LocalDate,
    mainCurrency: String,
    region: HolidayRegion,
    onBack: () -> Unit,
    onOpen: (DayEntry) -> Unit,
) {
    val shades = LocalShades.current
    // A whole number of days, which can be kept when the phone is turned round.
    var picked by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val day = LocalDate.ofEpochDay(picked)
    val month = YearMonth.from(day)
    val found = remember(items, incomes, cards, spending, month, region) { calendar(month, items, incomes, cards, spending, region) }
    fun go(months: Long) {
        val to = month.plusMonths(months)
        picked = (if (YearMonth.from(today) == to) today else to.atDay(1)).toEpochDay()
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Calendar", onBack) { if (day != today) QuietButton("Today") { picked = today.toEpochDay() } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Glyph.PREVIOUS, "Month before") { go(-1) }
                Text(month.format(monthName), Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                RoundButton(Glyph.CHEVRON, "Month after") { go(1) }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                for (weekday in DayOfWeek.entries) Text(
                    weekday.getDisplayName(TextStyle.SHORT, Locale.UK).take(2), Modifier.weight(1f).says(weekday.getDisplayName(TextStyle.FULL, Locale.UK)),
                    color = shades.muted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                )
            }
            val blanks = month.atDay(1).dayOfWeek.value - 1
            for (week in 0 until (blanks + month.lengthOfMonth() + 6) / 7) Row(Modifier.fillMaxWidth()) {
                for (column in 0..6) {
                    val number = week * 7 + column - blanks + 1
                    if (number !in 1..month.lengthOfMonth()) Box(Modifier.weight(1f)) else {
                        val date = month.atDay(number)
                        DayCell(date, date == day, date == today, found[date].orEmpty(), Modifier.weight(1f)) { picked = date.toEpochDay() }
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
                for (kind in DayKind.entries) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colourOf(kind)))
                    Text(kind.label, color = shades.muted, style = MaterialTheme.typography.bodySmall)
                }
            }

            SectionTitle(if (day == today) "Today" else day.format(dayName), Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp))
            val entries = found[day].orEmpty()
            if (entries.isEmpty()) Text("Nothing on this day", Modifier.padding(horizontal = 8.dp), color = shades.muted, style = MaterialTheme.typography.bodyLarge)
            for (entry in entries) EntryRow(entry) { onOpen(entry) }

            fun sum(kind: DayKind): Money = found.values.flatten().filter { it.kind == kind && it.currency == mainCurrency }.sumOfMoney { it.money ?: Money.ZERO }
            Column(Modifier.padding(top = 18.dp).fillMaxWidth().clip(CardShape).background(shades.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("All of ${month.format(monthName)}", color = shades.text, style = MaterialTheme.typography.titleMedium)
                for (kind in listOf(DayKind.IN, DayKind.OUT, DayKind.SPENT)) Row(Modifier.fillMaxWidth()) {
                    Text(kind.label, Modifier.weight(1f), color = shades.muted, style = MaterialTheme.typography.bodyLarge)
                    Text(Currencies.format(sum(kind), mainCurrency), color = shades.text, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, on: Boolean, isToday: Boolean, entries: List<DayEntry>, modifier: Modifier, onClick: () -> Unit) {
    val shades = LocalShades.current
    val kinds = entries.map { it.kind }.distinct()
    Column(
        modifier.padding(2.dp).heightIn(min = 52.dp).clip(TileShape).background(if (on) shades.raised else Color.Transparent)
            .border(if (on) 2.dp else 1.dp, if (on) shades.main else if (isToday) shades.muted else Color.Transparent, TileShape)
            .selectable(on, role = Role.Button, onClick = onClick)
            .says(date.format(dayName) + if (entries.isEmpty()) "" else ", ${entries.joinToString(", ") { it.title }}")
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("${date.dayOfMonth}", color = if (isToday) shades.main else shades.text, style = if (entries.isEmpty()) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { for (kind in kinds) Box(Modifier.size(6.dp).clip(CircleShape).background(colourOf(kind))) }
    }
}

@Composable
private fun EntryRow(entry: DayEntry, onClick: () -> Unit) {
    val shades = LocalShades.current
    Row(
        Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(CardShape).background(shades.surface).clickable(onClickLabel = "Open", onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(colourOf(entry.kind)))
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.text, color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
        entry.money?.let { Text((if (entry.kind == DayKind.IN || it.isNegative) "+" else "") + Currencies.format(it.abs(), entry.currency), color = shades.text, style = MaterialTheme.typography.titleMedium) }
    }
}
