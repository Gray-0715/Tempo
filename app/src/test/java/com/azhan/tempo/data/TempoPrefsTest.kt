package com.azhan.tempo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

/**
 * The rest-day bit mask is the piece of state most likely to be silently wrong, so every
 * bit is pinned down here.
 */
class TempoPrefsTest {

    @Test
    fun defaultsMatchTheUsersActualRestDays() {
        val prefs = TempoPrefs()
        assertTrue(prefs.isRestDay(DayOfWeek.SUNDAY))
        assertTrue(prefs.isRestDay(DayOfWeek.THURSDAY))

        assertFalse(prefs.isRestDay(DayOfWeek.MONDAY))
        assertFalse(prefs.isRestDay(DayOfWeek.TUESDAY))
        assertFalse(prefs.isRestDay(DayOfWeek.WEDNESDAY))
        assertFalse(prefs.isRestDay(DayOfWeek.FRIDAY))
        assertFalse(prefs.isRestDay(DayOfWeek.SATURDAY))
    }

    @Test
    fun defaultMaskIsSundayPlusThursday() {
        assertEquals(17, DEFAULT_REST_DAY_MASK) // bit 0 (Sun) + bit 4 (Thu)
        assertEquals(17, TempoPrefs().restDayMask)
    }

    @Test
    fun settingsChipsAreIndexedMondayFirst() {
        val prefs = TempoPrefs()
        assertFalse(prefs.isRestDayIndex(0)) // Monday
        assertFalse(prefs.isRestDayIndex(1)) // Tuesday
        assertFalse(prefs.isRestDayIndex(2)) // Wednesday
        assertTrue(prefs.isRestDayIndex(3))  // Thursday
        assertFalse(prefs.isRestDayIndex(4)) // Friday
        assertFalse(prefs.isRestDayIndex(5)) // Saturday
        assertTrue(prefs.isRestDayIndex(6))  // Sunday
    }

    @Test
    fun selectingADayFlipsExactlyOneBit() {
        val prefs = TempoPrefs()
        val withMonday = prefs.withRestDay(0, true)
        assertEquals(prefs.restDayMask or 2, withMonday) // Monday is bit 1
        assertTrue(TempoPrefs(restDayMask = withMonday).isRestDay(DayOfWeek.MONDAY))
        // Nothing else moved.
        assertTrue(TempoPrefs(restDayMask = withMonday).isRestDay(DayOfWeek.THURSDAY))
    }

    @Test
    fun deselectingADayClearsExactlyOneBit() {
        val prefs = TempoPrefs()
        val withoutSunday = prefs.withRestDay(6, false)
        assertEquals(16, withoutSunday)
        val restored = TempoPrefs(restDayMask = withoutSunday)
        assertFalse(restored.isRestDay(DayOfWeek.SUNDAY))
        assertTrue(restored.isRestDay(DayOfWeek.THURSDAY))
    }

    @Test
    fun selectingAndDeselectingIsSymmetric() {
        val prefs = TempoPrefs()
        val roundTrip = prefs.withRestDay(2, true).let { TempoPrefs(restDayMask = it) }.withRestDay(2, false)
        assertEquals(prefs.restDayMask, roundTrip)
    }

    @Test
    fun noRestDaysIsRepresentable() {
        val prefs = TempoPrefs(restDayMask = 0)
        DayOfWeek.entries.forEach { assertFalse(prefs.isRestDay(it)) }
    }

    @Test
    fun weeklyGoalIsTheCeilingOfMonthlyOverFour() {
        assertEquals(5, TempoPrefs(monthlyGoal = 18).weeklyGoal)
        assertEquals(5, TempoPrefs(monthlyGoal = 20).weeklyGoal)
        assertEquals(4, TempoPrefs(monthlyGoal = 16).weeklyGoal)
        assertEquals(1, TempoPrefs(monthlyGoal = 1).weeklyGoal)
        assertEquals(7, TempoPrefs(monthlyGoal = 25).weeklyGoal)
        assertEquals(15, TempoPrefs(monthlyGoal = 60).weeklyGoal)
    }

    @Test
    fun defaultsAreTheDocumentedValues() {
        val prefs = TempoPrefs()
        assertEquals(90, prefs.restSeconds)
        assertEquals(18, prefs.monthlyGoal)
        assertTrue(prefs.haptics)
        assertTrue(prefs.keepAwake)
        assertTrue(prefs.timerSound)
        assertTrue(prefs.timerVibrate)
        assertEquals(null, prefs.timerSoundUri)
        assertEquals(null, prefs.timerSoundName)
        assertTrue(prefs.insistentAlarm)
        assertFalse(prefs.dynamicAccent)
        assertEquals(null, prefs.scheduleImageUri)
        assertEquals(0, prefs.synapseBestScore)
        assertEquals(0L, prefs.synapseBestReactionMs)
    }
}
