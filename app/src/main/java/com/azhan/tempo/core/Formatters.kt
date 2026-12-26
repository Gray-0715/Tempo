package com.azhan.tempo.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * All display formatting lives here so numbers look identical everywhere.
 * Everything is locale-stable on purpose — the app reads the same on every device.
 */
object Fmt {

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val clockFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    fun date(epochMs: Long): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    fun startOfDay(d: LocalDate): Long =
        d.atStartOfDay(zone).toInstant().toEpochMilli()

    fun endOfDay(d: LocalDate): Long =
        d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    /**
     * Rest countdown. Rounded *up* so the display only shows 00:00 at the instant the
     * timer actually completes — never a second early.
     */
    fun countdown(ms: Long): String {
        val secs = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val h = secs / 3600
        val m = (secs % 3600) / 60
        val s = secs % 60
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%02d:%02d".format(m, s)
        }
    }

    /** Stopwatch. Shows tenths under an hour, plain seconds above it. */
    fun stopwatch(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val h = t / 3_600_000L
        val m = (t % 3_600_000L) / 60_000L
        val s = (t % 60_000L) / 1000L
        val tenths = (t % 1000L) / 100L
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%02d:%02d.%d".format(m, s, tenths)
        }
    }

    /** Human duration for session rows and stat pills. Never returns "0 min". */
    fun duration(ms: Long): String {
        val mins = (ms.coerceAtLeast(0L) / 60_000L).toInt()
        return when {
            mins < 1 -> "<1 min"
            mins < 60 -> "$mins min"
            else -> {
                val h = mins / 60
                val m = mins % 60
                if (m == 0) "${h}h" else "${h}h ${m}m"
            }
        }
    }

    /** Short duration for dense rows, e.g. "52m". */
    fun durationShort(ms: Long): String {
        val mins = (ms.coerceAtLeast(0L) / 60_000L).toInt()
        return if (mins < 60) "${mins.coerceAtLeast(1)}m" else "${mins / 60}h ${mins % 60}m"
    }

    /** "7:04 PM" */
    fun clock(epochMs: Long): String =
        clockFmt.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** "7:04 PM – 8:12 PM" (en dash, no spaces around it beyond one each side). */
    fun clockRange(startMs: Long, endMs: Long): String =
        "${clock(startMs)} \u2013 ${clock(endMs)}"

    /** "Monday, 15 September" — used under the greeting. */
    fun fullDate(epochMs: Long): String {
        val d = date(epochMs)
        return "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}, " +
            "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
    }

    /** "Monday, 15 September 2026" */
    fun fullDateWithYear(epochMs: Long): String {
        val d = date(epochMs)
        return "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}, " +
            "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${d.year}"
    }

    /** "15 Sep" */
    fun shortDate(epochMs: Long): String {
        val d = date(epochMs)
        return "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"
    }

    /** "SEPTEMBER 2026" */
    fun monthTitle(year: Int, month: Int): String {
        val m = LocalDate.of(year, month, 1).month
        return "${m.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} $year".uppercase(Locale.ENGLISH)
    }

    /**
     * Rest preset chips. Sub-two-minute rests read as seconds because that is how lifters
     * say them out loud: 30s, 60s, 90s, then 2m, 3m, 5m.
     */
    fun preset(seconds: Int): String = when {
        seconds < 120 -> "${seconds}s"
        seconds % 60 == 0 -> "${seconds / 60}m"
        else -> "${seconds / 60}m ${seconds % 60}s"
    }

    /** "7:04 PM" — the editable text for a time-of-day field. */
    fun clockField(epochMs: Long): String = clock(epochMs)

    /**
     * Parses a time of day typed by the user onto [day].
     *
     * Accepts both 12-hour ("6:04 PM", "6:04pm", "6:04 p", "7 PM") and 24-hour
     * ("18:04", "1804", "804") input, so nobody has to unlearn 24-hour clocks to use
     * the app. Returns null when the text cannot be understood.
     */
    fun parseClock(text: String, day: LocalDate): Long? {
        val raw = text.trim().uppercase(Locale.ENGLISH).replace(".", "")
        if (raw.isEmpty()) return null

        val pm = raw.contains("PM") || raw.endsWith("P")
        val am = raw.contains("AM") || raw.endsWith("A")
        val body = raw
            .replace("AM", "")
            .replace("PM", "")
            .trimEnd('A', 'P')
            .replace(" ", "")
        if (body.isEmpty() || body.any { !it.isDigit() && it != ':' }) return null

        val normalized = when {
            body.contains(":") -> body
            body.length == 4 -> body.substring(0, 2) + ":" + body.substring(2)
            body.length == 3 -> body.substring(0, 1) + ":" + body.substring(1)
            body.length == 2 -> "$body:00"
            body.length == 1 -> "${body}:00"
            else -> return null
        }

        val parts = normalized.split(":")
        if (parts.size != 2) return null
        var h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (m !in 0..59) return null

        if (am || pm) {
            if (h !in 1..12) return null
            h = when {
                pm && h != 12 -> h + 12
                am && h == 12 -> 0
                else -> h
            }
        } else if (h !in 0..23) {
            return null
        }

        return LocalDate.of(day.year, day.monthValue, day.dayOfMonth)
            .atTime(LocalTime.of(h, m))
            .atZone(zone).toInstant().toEpochMilli()
    }

    /** Time-of-day greeting. */
    fun greeting(hour: Int): String = when {
        hour < 12 -> "Good Morning"
        hour < 17 -> "Good Afternoon"
        else -> "Good Evening"
    }

    fun nowHour(): Int = Instant.now().atZone(zone).hour

    /** "1 workout" / "4 workouts" */
    fun pluralWorkouts(n: Int): String = if (n == 1) "1 workout" else "$n workouts"

    fun pluralSets(n: Int): String = if (n == 1) "1 set" else "$n sets"

    /** Weekday short label for the rest-day chips, index 0 = Monday. */
    fun weekdayLetter(indexFromMonday: Int): String =
        listOf("M", "T", "W", "T", "F", "S", "S")[indexFromMonday.coerceIn(0, 6)]

    fun daysBetweenInclusive(a: LocalDate, b: LocalDate): Int =
        (abs(java.time.temporal.ChronoUnit.DAYS.between(a, b)).toInt()) + 1
}
