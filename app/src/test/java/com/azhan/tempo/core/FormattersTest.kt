package com.azhan.tempo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * Pure JVM tests for the display formatters. These are the numbers the user stares at,
 * so the rounding rules are pinned down explicitly.
 */
class FormattersTest {

    // ------------------------------------------------------------------ countdown

    @Test
    fun countdownRoundsUpSoItNeverShowsZeroEarly() {
        assertEquals("01:31", Fmt.countdown(91_000L))
        assertEquals("01:30", Fmt.countdown(90_000L))
        // 89.5s still reads 01:30 because we round up.
        assertEquals("01:30", Fmt.countdown(89_500L))
        assertEquals("00:01", Fmt.countdown(1L))
    }

    @Test
    fun countdownClampsAtZero() {
        assertEquals("00:00", Fmt.countdown(0L))
        assertEquals("00:00", Fmt.countdown(-5_000L))
    }

    @Test
    fun countdownSwitchesToHoursPastAnHour() {
        assertEquals("59:59", Fmt.countdown(3_599_000L))
        assertEquals("1:00:00", Fmt.countdown(3_600_000L))
        assertEquals("1:01:05", Fmt.countdown(3_665_000L))
    }

    // ------------------------------------------------------------------ stopwatch

    @Test
    fun stopwatchShowsTenthsUnderAnHour() {
        assertEquals("00:00.0", Fmt.stopwatch(0L))
        assertEquals("00:01.5", Fmt.stopwatch(1_500L))
        assertEquals("01:01.0", Fmt.stopwatch(61_000L))
    }

    @Test
    fun stopwatchDropsTenthsPastAnHour() {
        assertEquals("1:01:01", Fmt.stopwatch(3_661_000L))
    }

    // ------------------------------------------------------------------- duration

    @Test
    fun durationNeverSaysZeroMinutes() {
        assertEquals("<1 min", Fmt.duration(0L))
        assertEquals("<1 min", Fmt.duration(59_000L))
        assertEquals("1 min", Fmt.duration(60_000L))
    }

    @Test
    fun durationRollsIntoHours() {
        assertEquals("1h", Fmt.duration(3_600_000L))
        assertEquals("1h 5m", Fmt.duration(3_900_000L))
    }

    @Test
    fun durationShortIsSafeForDenseRows() {
        assertEquals("1m", Fmt.durationShort(0L))
        assertEquals("1m", Fmt.durationShort(59_000L))
        assertEquals("52m", Fmt.durationShort(52L * 60_000L))
        assertEquals("1h 0m", Fmt.durationShort(3_600_000L))
    }

    // --------------------------------------------------------------------- presets

    @Test
    fun presetsReadAsSecondsBelowTwoMinutesThenAsMinutes() {
        assertEquals("30s", Fmt.preset(30))
        assertEquals("35s", Fmt.preset(35))
        assertEquals("60s", Fmt.preset(60))
        assertEquals("90s", Fmt.preset(90))
        assertEquals("2m", Fmt.preset(120))
        assertEquals("3m", Fmt.preset(180))
        assertEquals("5m", Fmt.preset(300))
        assertEquals("2m 30s", Fmt.preset(150))
    }

    // ------------------------------------------------------------------ time fields

    @Test
    fun clockReadsAsTwelveHourTime() {
        val day = LocalDate.of(2026, 9, 15)
        assertEquals("12:00 AM", Fmt.clockField(Fmt.startOfDay(day)))
        assertEquals("7:04 AM", Fmt.clockField(Fmt.startOfDay(day) + 7 * 3_600_000L + 4 * 60_000L))
        assertEquals("6:04 PM", Fmt.clockField(Fmt.startOfDay(day) + 18 * 3_600_000L + 4 * 60_000L))
        assertEquals("11:59 PM", Fmt.clockField(Fmt.endOfDay(day)))
    }

    @Test
    fun parseClockAcceptsAmAndPm() {
        val day = LocalDate.of(2026, 9, 15)
        assertEquals("6:04 PM", Fmt.clockField(Fmt.parseClock("6:04 PM", day)!!))
        assertEquals("6:04 PM", Fmt.clockField(Fmt.parseClock("6:04pm", day)!!))
        assertEquals("6:04 PM", Fmt.clockField(Fmt.parseClock("6:04 p", day)!!))
        assertEquals("7:00 AM", Fmt.clockField(Fmt.parseClock("7 am", day)!!))
        assertEquals("12:30 AM", Fmt.clockField(Fmt.parseClock("12:30 AM", day)!!))
        assertEquals("12:30 PM", Fmt.clockField(Fmt.parseClock("12:30 PM", day)!!))
        assertEquals("6:00 PM", Fmt.clockField(Fmt.parseClock("6 PM", day)!!))
    }

    @Test
    fun parseClockStillAcceptsTwentyFourHourInput() {
        val day = LocalDate.of(2026, 9, 15)
        assertEquals("7:04 PM", Fmt.clockField(Fmt.parseClock("19:04", day)!!))
        assertEquals("7:04 PM", Fmt.clockField(Fmt.parseClock("1904", day)!!))
        assertEquals("9:04 AM", Fmt.clockField(Fmt.parseClock("904", day)!!))
        assertEquals("6:00 PM", Fmt.clockField(Fmt.parseClock(" 18:00 ", day)!!))
    }

    @Test
    fun parseClockRejectsNonsense() {
        val day = LocalDate.of(2026, 9, 15)
        assertNull(Fmt.parseClock("", day))
        assertNull(Fmt.parseClock("abc", day))
        assertNull(Fmt.parseClock("25:00", day))
        assertNull(Fmt.parseClock("12:60", day))
        assertNull(Fmt.parseClock("18-00", day))
        assertNull(Fmt.parseClock("13 pm", day))
    }

    // --------------------------------------------------------------------- day math

    @Test
    fun startOfDayRoundTripsThroughDate() {
        val day = LocalDate.of(2026, 9, 15)
        assertEquals(day, Fmt.date(Fmt.startOfDay(day)))
        assertEquals(day, Fmt.date(Fmt.endOfDay(day)))
    }

    @Test
    fun endOfDayIsJustBeforeTheNextStartOfDay() {
        val day = LocalDate.of(2026, 9, 15)
        assertEquals(Fmt.startOfDay(day.plusDays(1)) - 1L, Fmt.endOfDay(day))
    }

    // ------------------------------------------------------------------------- text

    @Test
    fun greetingFollowsTheClock() {
        assertEquals("Good Morning", Fmt.greeting(0))
        assertEquals("Good Morning", Fmt.greeting(11))
        assertEquals("Good Afternoon", Fmt.greeting(12))
        assertEquals("Good Afternoon", Fmt.greeting(16))
        assertEquals("Good Evening", Fmt.greeting(17))
        assertEquals("Good Evening", Fmt.greeting(23))
    }

    @Test
    fun pluralsAreSingularAtOne() {
        assertEquals("1 workout", Fmt.pluralWorkouts(1))
        assertEquals("0 workouts", Fmt.pluralWorkouts(0))
        assertEquals("4 workouts", Fmt.pluralWorkouts(4))
        assertEquals("1 set", Fmt.pluralSets(1))
        assertEquals("6 sets", Fmt.pluralSets(6))
    }

    @Test
    fun weekdayLettersStartOnMonday() {
        assertEquals("M", Fmt.weekdayLetter(0))
        assertEquals("T", Fmt.weekdayLetter(1))
        assertEquals("W", Fmt.weekdayLetter(2))
        assertEquals("T", Fmt.weekdayLetter(3))
        assertEquals("F", Fmt.weekdayLetter(4))
        assertEquals("S", Fmt.weekdayLetter(5))
        assertEquals("S", Fmt.weekdayLetter(6))
    }

    @Test
    fun monthTitleIsUppercaseWithYear() {
        assertEquals("SEPTEMBER 2026", Fmt.monthTitle(2026, 9))
        assertEquals("JANUARY 2024", Fmt.monthTitle(2024, 1))
    }
}
