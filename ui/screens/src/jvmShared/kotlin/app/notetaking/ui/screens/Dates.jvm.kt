package app.notetaking.ui.screens

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private fun day(ms: Long): LocalDate = LocalDate.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

actual fun relativeDay(ms: Long, nowMs: Long): String {
    val d = day(ms)
    return when (ChronoUnit.DAYS.between(d, day(nowMs))) {
        // The other device's clock can be a little ahead.
        in -1L..0L -> "today"; 1L -> "yesterday"; in 2L..6L -> WEEKDAY.format(d); in 7L..13L -> "last week"; else -> DATE.format(d)
    }
}

actual fun clock(ms: Long): String = CLOCK.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

actual fun dayDate(ms: Long): String = DATE.format(day(ms))
actual fun monthStart(ms: Long): Long = day(ms).withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
actual fun zoneMinutes(ms: Long): Int = java.util.TimeZone.getDefault().getOffset(ms) / 60_000

actual fun exactly(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", java.util.Locale.ENGLISH))
