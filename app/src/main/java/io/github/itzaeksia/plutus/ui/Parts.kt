package io.github.itzaeksia.plutus.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

val CardShape = RoundedCornerShape(22.dp)
val TileShape = RoundedCornerShape(14.dp)

private val dayMonth = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
private val dayMonthYear = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

/** "Fri 2 Jan", with the year added when it isn't this one. */
fun LocalDate.short(today: LocalDate): String = format(if (year == today.year) dayMonth else dayMonthYear)

fun LocalDate.away(today: LocalDate): String = when (val days = ChronoUnit.DAYS.between(today, this)) {
    0L -> "Today"
    1L -> "Tomorrow"
    in 2L..60L -> "In $days days"
    else -> short(today)
}

@Composable
fun GlyphIcon(glyph: Glyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, says: String? = null) {
    Icon(glyph.image, contentDescription = says, tint = tint, modifier = modifier.size(size))
}

@Composable
fun RoundButton(glyph: Glyph, says: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shades = LocalShades.current
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, shades.text, says = says) }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(Glyph.BACK, "Back", onClick = onBack)
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() },
            color = LocalShades.current.text,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.semantics { heading() },
        color = LocalShades.current.text,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Each category keeps one of the theme's three colours, so a list is easy to scan. */
@Composable
fun tileColour(item: Item): Color {
    val shades = LocalShades.current
    return when (item.category.ordinal % 3) {
        0 -> shades.main
        1 -> shades.link
        else -> shades.pop
    }
}

fun initials(name: String): String {
    val words = name.split(' ', '-', '&').filter { it.firstOrNull()?.isLetterOrDigit() == true }
    return when {
        words.isEmpty() -> name.trim().take(1).uppercase()
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/** Coloured initials instead of a company's logo. */
@Composable
fun InitialsTile(item: Item, size: Dp = 46.dp) {
    val colour = if (item.status == Status.ACTIVE) tileColour(item) else LocalShades.current.muted
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(colour.copy(alpha = 0.17f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials(item.name),
            color = colour,
            style = if (size > 60.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
    }
}

@Composable
fun ItemRow(entry: ItemWithEvents, today: LocalDate, region: HolidayRegion, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shades = LocalShades.current
    val item = entry.item
    val payment = remember(entry, today, region) { entry.nextPayment(today, region) }
    val next = payment?.date
    val soon = next != null && ChronoUnit.DAYS.between(today, next) <= 3
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(shades.surface)
            .clickable(onClickLabel = "Open", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        InitialsTile(item)
        Column(Modifier.weight(1f)) {
            Text(item.name, color = shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                next?.away(today) ?: if (item.archived) "${item.status.label}, archived" else if (item.status == Status.ACTIVE) "No payments coming" else item.status.label,
                color = if (soon) shades.warn else shades.muted,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Currencies.format(payment?.amount ?: item.money, item.currency),
                color = if (next != null) shades.text else shades.muted,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
            Text(item.schedule.shortLabel, color = shades.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

/** A pill that can be on or off. With [tick], several in a group can be on at once. */
@Composable
fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, glyph: Glyph? = null, tick: Boolean = false, onClick: () -> Unit) {
    val shades = LocalShades.current
    val back by animateColorAsState(if (on) shades.main else shades.surface, label = "pill")
    val front by animateColorAsState(if (on) shades.onAccent else shades.text, label = "pill text")
    Row(
        modifier.heightIn(min = 48.dp).padding(vertical = 3.dp).clip(CircleShape).background(back)
            .border(1.dp, if (on) shades.main else shades.line, CircleShape)
            .then(
                if (tick) Modifier.toggleable(on, role = Role.Checkbox) { onClick() }
                else Modifier.selectable(selected = on, role = Role.RadioButton, onClick = onClick),
            )
            .padding(horizontal = 15.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        if (glyph != null) GlyphIcon(glyph, front, size = 18.dp)
        Text(text, color = front, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Two or three choices sharing one track. */
@Composable
fun <T> Switcher(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val shades = LocalShades.current
    Row(modifier.clip(CircleShape).background(shades.raised).padding(4.dp)) {
        for ((option, label) in options) {
            val on = option == chosen
            val back by animateColorAsState(if (on) shades.main else shades.raised, label = "switcher")
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape).background(back)
                    .selectable(selected = on, role = Role.RadioButton) { onChoose(option) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) shades.onAccent else shades.text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, glyph: Glyph? = null, onClick: () -> Unit) {
    val shades = LocalShades.current
    Row(
        modifier.heightIn(min = 54.dp).widthIn(min = 160.dp).clip(CircleShape).background(shades.main)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) GlyphIcon(glyph, shades.onAccent, size = 20.dp)
        Text(text, color = shades.onAccent, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, glyph: Glyph? = null, colour: Color = LocalShades.current.text, onClick: () -> Unit) {
    val shades = LocalShades.current
    Row(
        modifier.heightIn(min = 50.dp).clip(CircleShape).border(1.dp, shades.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) GlyphIcon(glyph, colour, size = 20.dp)
        Text(text, color = colour, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** An amount read out in one go, with what it is first. */
fun Modifier.says(text: String): Modifier = semantics(mergeDescendants = true) { contentDescription = text }
