package app.notetaking.ui.screens

/** "today", "yesterday", "Monday", "last week", "last month" or a date. */
expect fun relativeDay(ms: Long, nowMs: Long): String
/** "20:31" */
expect fun clock(ms: Long): String
/** "Mon 4 Jan, 18:20", where the exact day matters. */
expect fun exactly(ms: Long): String
/** "today, 20:31" */
fun dayAndClock(ms: Long, nowMs: Long) = "${relativeDay(ms, nowMs)}, ${clock(ms)}"

fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n $word${if (word.endsWith('x')) "es" else "s"}"

/** "45 min", "1 h 5 min" or "20 s" */
fun duration(ms: Long): String { val s = ms / 1000; return if (s < 60) "$s s" else if (s < 3600) "${(s + 30) / 60} min" else "${s / 3600} h ${s % 3600 / 60} min" }
fun size(bytes: Long): String = when { bytes < 1_000_000 -> "${(bytes + 999) / 1000} KB"; bytes < 1_000_000_000 -> "${bytes / 1_000_000} MB"; else -> "${bytes / 100_000_000 / 10.0} GB" }

/** Minutes ahead of UTC where the device is, at a moment. Study days begin at 4:00 there. */
expect fun zoneMinutes(ms: Long): Int
/** The study day right now, from 4:00 to 4:00. */
fun studyDay(): Int = kotlin.time.Clock.System.now().toEpochMilliseconds().let { app.notetaking.domain.study.StudyDay.of(it, zoneMinutes(it)) }
/** "31 Dec 2026" */
expect fun dayDate(ms: Long): String
/** When the month of a moment began. */
expect fun monthStart(ms: Long): Long
