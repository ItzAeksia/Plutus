package io.github.itzaeksia.plutus.model

import java.time.LocalDate

enum class HolidayRegion(val label: String) { ENGLAND_WALES("England and Wales"), SCOTLAND("Scotland"), NORTHERN_IRELAND("Northern Ireland") }

/** GOV.UK bank-holidays, checked 2026-10-07. Bundled for offline use; no inference outside coverage. */
object BankHolidays {
    val years = 2025..2028
    const val SOURCE = "https://www.gov.uk/bank-holidays"
    fun on(date: LocalDate, region: HolidayRegion): String? = dates(region)[date]
    fun covered(date: LocalDate) = date.year in years
    private val common = mapOf(
        2025 to "01-01 New Year’s Day|04-18 Good Friday|05-05 Early May bank holiday|05-26 Spring bank holiday|12-25 Christmas Day|12-26 Boxing Day",
        2026 to "01-01 New Year’s Day|04-03 Good Friday|05-04 Early May bank holiday|05-25 Spring bank holiday|12-25 Christmas Day|12-28 Boxing Day (substitute)",
        2027 to "01-01 New Year’s Day|03-26 Good Friday|05-03 Early May bank holiday|05-31 Spring bank holiday|12-27 Christmas Day (substitute)|12-28 Boxing Day (substitute)",
        2028 to "01-03 New Year’s Day (substitute)|04-14 Good Friday|05-01 Early May bank holiday|05-29 Spring bank holiday|12-25 Christmas Day|12-26 Boxing Day",
    )
    private val england = mapOf(2025 to "04-21 Easter Monday|08-25 Summer bank holiday", 2026 to "04-06 Easter Monday|08-31 Summer bank holiday", 2027 to "03-29 Easter Monday|08-30 Summer bank holiday", 2028 to "04-17 Easter Monday|08-28 Summer bank holiday")
    private val scotland = mapOf(2025 to "01-02 2 January|08-04 Summer bank holiday|12-01 St Andrew’s Day (substitute)", 2026 to "01-02 2 January|06-15 World Cup bank holiday|08-03 Summer bank holiday|11-30 St Andrew’s Day", 2027 to "01-04 2 January (substitute)|08-02 Summer bank holiday|11-30 St Andrew’s Day", 2028 to "01-04 2 January (substitute)|08-07 Summer bank holiday|11-30 St Andrew’s Day")
    private val northernIreland = mapOf(2025 to "03-17 St Patrick’s Day|07-14 Battle of the Boyne (substitute)", 2026 to "03-17 St Patrick’s Day|07-13 Battle of the Boyne (substitute)", 2027 to "03-17 St Patrick’s Day|07-12 Battle of the Boyne", 2028 to "03-17 St Patrick’s Day|07-12 Battle of the Boyne")
    private val calendars = HolidayRegion.entries.associateWith { region ->
        buildMap<LocalDate, String> {
            fun add(values: Map<Int, String>) = values.forEach { (year, rows) -> rows.split('|').forEach { put(LocalDate.parse("$year-${it.take(5)}"), it.drop(6)) } }
            add(common)
            if (region == HolidayRegion.SCOTLAND) add(scotland) else add(england)
            if (region == HolidayRegion.NORTHERN_IRELAND) add(northernIreland)
        }
    }
    fun dates(region: HolidayRegion): Map<LocalDate, String> = calendars.getValue(region)
}
