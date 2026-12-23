package io.github.itzaeksia.plutus.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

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
