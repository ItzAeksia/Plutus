package io.github.itzaeksia.plutus.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.Repeat
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.ScheduleDraft
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.model.upcoming
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

private val monthly = listOf(
    ScheduleType.LAST_WORKING_DAY to "Last working day",
    ScheduleType.LAST_DAY to "Last day of the month",
    ScheduleType.WEEKDAY to "A weekday, like last Friday",
    ScheduleType.BEFORE_END to "Working days before the end",
    ScheduleType.TWICE to "Twice a month",
)

/** Everything about when something is paid. The same for bills and pay, apart from irregular dates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleEditor(
    draft: ScheduleDraft,
    today: LocalDate,
    region: HolidayRegion,
    forPay: Boolean,
    /** False once irregular pay is set up, since its dates are then kept on the Pay page. */
    askTypedDate: Boolean = true,
    onChange: (ScheduleDraft) -> Unit,
) {
    val shades = LocalShades.current
    val special = draft.type != ScheduleType.EVERY || draft.custom
    var more by rememberSaveable { mutableStateOf(special) }
    var months by rememberSaveable { mutableStateOf(draft.skipMonths != 0) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("How often")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (repeat in Repeat.common) {
                    val on = draft.type == ScheduleType.EVERY && !draft.custom && draft.unit == repeat.unit && draft.every == repeat.every.toString()
                    Pill(repeat.label, on) {
                        onChange(draft.copy(type = ScheduleType.EVERY, unit = repeat.unit, every = repeat.every.toString(), custom = false))
                    }
                }
                if (more || special) {
                    for ((type, label) in monthly) Pill(label, draft.type == type) { onChange(draft.copy(type = type, custom = false)) }
                    Pill("Any number of weeks or months", draft.custom) { onChange(draft.copy(type = ScheduleType.EVERY, custom = true)) }
                    if (forPay) Pill("Irregular", draft.type == ScheduleType.TYPED) { onChange(draft.copy(type = ScheduleType.TYPED, custom = false)) }
                } else {
                    Pill("More ways", false, glyph = Glyph.DOWN) { more = true }
                }
            }
        }

        if (draft.custom) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Every", draft.every, { onChange(draft.copy(every = it)) }, Modifier.width(96.dp), keyboard = KeyboardType.Number)
            Switcher(RepeatUnit.entries.map { it to it.many }, draft.unit, Modifier.weight(1f)) { onChange(draft.copy(unit = it)) }
        }
        when (draft.type) {
            ScheduleType.WEEKDAY -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Which one")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (nth in 1..Schedule.LAST) Pill(Schedule.nthName(nth), draft.nth == nth) { onChange(draft.copy(nth = nth)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (day in 1..7) Pill(Schedule.dayName(day), draft.weekday == day) { onChange(draft.copy(weekday = day)) }
                }
            }
            ScheduleType.BEFORE_END -> Field(
                "Working days before the last one", draft.workingDays, { onChange(draft.copy(workingDays = it)) },
                hint = "Counted back from the month's last working day", keyboard = KeyboardType.Number,
            )
            ScheduleType.TWICE -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("First day", draft.dayA, { onChange(draft.copy(dayA = it)) }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                Field("Second day", draft.dayB, { onChange(draft.copy(dayB = it)) }, Modifier.weight(1f), hint = "31 is always the last day", keyboard = KeyboardType.Number)
            }
            else -> Unit
        }

        val counted = draft.type == ScheduleType.EVERY
        val typed = draft.type == ScheduleType.TYPED
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (counted || draft.startsOnDate && !typed || typed && askTypedDate) {
                Label(if (typed) "Next payday" else if (!counted) "Starts from" else if (forPay) "A real payday" else "Payment date")
                DateRow(draft.date, today) { pickingDate = true }
            }
            if (counted) {
                val which = when {
                    draft.weekend == WeekendRule.NONE -> "Pick any one that's right. The rest are counted from it."
                    else -> "Pick the usual date, before any move for a weekend or bank holiday."
                }
                Text(which, color = shades.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (typed) Text(
                if (askTypedDate) "You can add more paydays afterwards." else "Add and change paydays on the Income page.",
                color = shades.muted, style = MaterialTheme.typography.bodySmall,
            ) else SwitchRow(
                if (counted) (if (forPay) "This is the first payday" else "This is the first payment") else "It hasn't started yet",
                "Turn on for something new, so nothing earlier is counted.",
                draft.startsOnDate,
            ) { onChange(draft.copy(startsOnDate = it)) }
        }

        if (draft.canShift) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("If it lands on a weekend or bank holiday")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (rule in WeekendRule.entries) Pill(rule.label, draft.weekend == rule) { onChange(draft.copy(weekend = rule)) }
            }
        }

        if (!typed) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SwitchRow("Skip some months", if (forPay) "For months you aren't paid" else "Such as council tax paid over 10 months", months) {
                months = it
                if (!it) onChange(draft.copy(skipMonths = 0))
            }
            AnimatedVisibility(months) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label("Tap the months with nothing to ${if (forPay) "come in" else "pay"}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (month in Month.entries) {
                            val bit = 1 shl (month.value - 1)
                            Pill(month.getDisplayName(TextStyle.SHORT, Locale.UK), draft.skipMonths and bit != 0, tick = true) {
                                onChange(draft.copy(skipMonths = draft.skipMonths xor bit))
                            }
                        }
                    }
                }
            }
        }

        val error = draft.error
        if (error != null) Text(error, color = shades.bad, style = MaterialTheme.typography.labelLarge)
        else if (!typed) {
            val next = remember(draft, today, region) { draft.toSchedule()?.upcoming(today, 3, null, emptyList(), region).orEmpty() }
            Column(Modifier.fillMaxWidth().clip(TileShape).background(shades.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(if (forPay) "Next paydays" else "Next payments")
                Text(next.joinToString(",  ") { it.date.short(today) }, color = shades.text, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    if (pickingDate) PickDate(draft.date, { pickingDate = false }) { onChange(draft.copy(date = it)) }
}

@Composable
fun DateRow(date: LocalDate, today: LocalDate, warn: Boolean = false, onClick: () -> Unit) {
    val shades = LocalShades.current
    Row(
        Modifier.fillMaxWidth().clip(TileShape).border(if (warn) 2.dp else 1.dp, if (warn) shades.warn else shades.line, TileShape).background(shades.surface)
            .clickable(onClickLabel = "Change the date", onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlyphIcon(Glyph.CALENDAR, shades.main, size = 22.dp)
        Text(date.short(today), color = shades.text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun SwitchRow(title: String, about: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val shades = LocalShades.current
    Row(
        Modifier.fillMaxWidth().clip(TileShape).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = shades.text, style = MaterialTheme.typography.bodyLarge)
            Text(about, color = shades.muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, onCheckedChange = null)
    }
}
