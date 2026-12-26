package com.azhan.tempo.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.azhan.tempo.core.Fmt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Exercises the real Room database (in memory) through [WorkoutRepository].
 *
 * This is the logic that decides what shows up in the calendar, so the stale-session
 * reconciler and the rest-day maths are covered explicitly.
 */
@RunWith(AndroidJUnit4::class)
class WorkoutRepositoryTest {

    private lateinit var db: TempoDatabase
    private lateinit var dao: WorkoutDao
    private lateinit var repo: WorkoutRepository
    private val second = 1_000L
    private val minute = 60_000L
    private val hour = 3_600_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TempoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.workoutDao()
        repo = WorkoutRepository(dao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ------------------------------------------------------------- session basics

    @Test
    fun loggingSetsIncrementsTheCount() {
        runBlocking {
            val id = repo.startSession(1_000L)
            assertEquals(1, repo.addSet(id))
            assertEquals(2, repo.addSet(id))
            assertEquals(3, repo.addSet(id))
            assertEquals(3, repo.setCount(id))
        }
    }

    @Test
    fun undoRemovesTheLastSetAndDeletesAnEmptiedSession() {
        runBlocking {
            val id = repo.startSession(System.currentTimeMillis())
            repo.addSet(id)
            repo.addSet(id)

            assertEquals(1, repo.undoSet(id))
            assertNotNull(dao.sessionById(id))

            assertEquals(0, repo.undoSet(id))
            assertNull("an emptied automatic session should not linger", dao.sessionById(id))
        }
    }

    @Test
    fun undoOnAnUnknownSessionIsHarmless() {
        runBlocking {
            assertEquals(0, repo.undoSet(-1L))
            assertEquals(0, repo.setCount(-1L))
        }
    }

    @Test
    fun closingAnEmptySessionRemovesIt() {
        runBlocking {
            val id = repo.startSession(System.currentTimeMillis())
            repo.closeSession(id)
            assertNull(dao.sessionById(id))
        }
    }

    @Test
    fun closingAWorkoutAfterALongBreakStillEndsWhenTheUserSays() {
        runBlocking {
            val start = System.currentTimeMillis() - 2 * hour
            val id = repo.startSession(start)

            // Last set an hour and a half before finish: still a workout that ends at finish.
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = start + 10 * minute))
            val finish = start + 100 * minute
            repo.closeSession(id, finish)

            assertEquals(finish, dao.sessionById(id)!!.endTime)
        }
    }

    @Test
    fun closingASessionLeftOvernightStampsTheLastSet() {
        runBlocking {
            val start = System.currentTimeMillis() - 20 * hour
            val lastSetAt = start + hour
            val id = repo.startSession(start)
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = lastSetAt))

            repo.closeSession(id, System.currentTimeMillis())

            // Nobody trained for twenty hours: the window stops where the work stopped.
            assertEquals(lastSetAt, dao.sessionById(id)!!.endTime)
        }
    }

    @Test
    fun closingASessionWithSetsKeepsItAndStampsTheEnd() {
        runBlocking {
            val start = System.currentTimeMillis() - hour
            val id = repo.startSession(start)
            repo.addSet(id)

            repo.closeSession(id, start + hour)

            val session = dao.sessionById(id)
            assertNotNull(session)
            assertEquals(start + hour, session!!.endTime!!)
        }
    }

    // ------------------------------------------------------------------ reconciler

    @Test
    fun reconcileDropsAnAbandonedEmptySession() {
        runBlocking {
            val now = System.currentTimeMillis()
            val stale = repo.startSession(now - 4 * hour)
            repo.reconcileStaleSessions(now)
            assertNull(dao.sessionById(stale))
        }
    }

    @Test
    fun reconcileClosesAStaleWorkoutInsteadOfDroppingIt() {
        runBlocking {
            val now = System.currentTimeMillis()
            val lastSetAt = now - 45 * minute
            val id = repo.startSession(now - 2 * hour)
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = now - hour))
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = lastSetAt))

            repo.reconcileStaleSessions(now)

            // Real training is never thrown away: the session is closed where the work stopped,
            // so the workout the user actually did still lands in the log.
            val session = dao.sessionById(id)
            assertNotNull(session)
            assertEquals(lastSetAt, session!!.endTime)
            assertEquals(2, dao.setCount(id))
        }
    }

    @Test
    fun reconcileDiscardsAForgottenTimer() {
        runBlocking {
            val now = System.currentTimeMillis()
            val id = repo.startSession(now - 40 * minute)
            // One rest that finished thirty seconds in. Sitting quiet for forty minutes after
            // that is a timer someone tapped and forgot, not a workout.
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = now - 39 * minute - 30 * second))

            repo.reconcileStaleSessions(now)

            assertNull(dao.sessionById(id))
        }
    }

    @Test
    fun reconcileKeepsASingleSetWorkoutThatRanLongEnough() {
        runBlocking {
            val now = System.currentTimeMillis()
            val lastSetAt = now - 35 * minute
            val id = repo.startSession(now - 80 * minute)
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = lastSetAt))

            repo.reconcileStaleSessions(now)

            val session = dao.sessionById(id)
            assertNotNull("an hour and twenty minutes is a real session", session)
            assertEquals(lastSetAt, session!!.endTime)
        }
    }

    @Test
    fun autoCloseWritesTheWorkoutEndingWhereItStopped() {
        runBlocking {
            val now = System.currentTimeMillis()
            val lastSetAt = now - 32 * minute
            val id = repo.startSession(now - hour)
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = now - 50 * minute))
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = lastSetAt))

            // The user walked away. Nobody pressed finish, and the log fills itself in anyway.
            assertTrue(repo.autoCloseIfIdle(id, now = now))

            val session = dao.sessionById(id)
            assertNotNull(session)
            assertEquals(
                "the workout ends at the last thing they actually did",
                lastSetAt,
                session!!.endTime
            )
            assertEquals(2, dao.setCount(id))
        }
    }

    @Test
    fun autoCloseStillDropsAForgottenTimer() {
        runBlocking {
            val now = System.currentTimeMillis()
            val id = repo.startSession(now - 40 * minute)
            // One rest that finished a minute in, then nothing for forty minutes. That is a
            // timer someone tapped and forgot, not a workout, and it must not reach the log.
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = now - 39 * minute))

            assertTrue(repo.autoCloseIfIdle(id, now = now))
            assertNull(dao.sessionById(id))
        }
    }

    @Test
    fun autoCloseLeavesARecentSetAlone() {
        runBlocking {
            val now = System.currentTimeMillis()
            val id = repo.startSession(now - 10 * minute)
            repo.addSet(id)

            assertTrue("ten quiet minutes is a rest, not an ending", !repo.autoCloseIfIdle(id, now = now))
            assertNull(dao.sessionById(id)!!.endTime)
        }
    }

    @Test
    fun aWorkoutFromYesterdayIsClosedAtItsLastSet() {
        runBlocking {
            val now = System.currentTimeMillis()
            val yesterday = now - 26 * hour
            val lastSetAt = yesterday + 50 * minute
            val id = repo.startSession(yesterday)
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = yesterday + 20 * minute))
            dao.insertSet(SetLogEntity(sessionId = id, timestamp = lastSetAt))

            // A new day ends the old workout, however quiet it looks: today's training must never
            // be merged into yesterday's start time.
            repo.reconcileStaleSessions(now)

            val session = dao.sessionById(id)
            assertNotNull(session)
            assertEquals(lastSetAt, session!!.endTime)
        }
    }

    @Test
    fun aLiveSessionIsNotAWorkoutUntilItIsFinished() {
        runBlocking {
            val day = LocalDate.of(2026, 9, 15)
            val start = Fmt.startOfDay(day) + 19 * hour
            val id = repo.startSession(start)
            repo.addSet(id)

            // Sets on the clock, but nothing in the log: starting a timer is not training.
            assertEquals(0, repo.monthData(2026, 9).stats.workouts)
            assertEquals(0, repo.yearWorkoutCount(2026))
            assertTrue(repo.yearHeat(2026).isEmpty())

            repo.closeSession(id, start + hour)

            assertEquals(1, repo.monthData(2026, 9).stats.workouts)
            assertEquals(1, repo.yearWorkoutCount(2026))
        }
    }

    @Test
    fun reconcileLeavesAFreshSessionOpen() {
        runBlocking {
            val now = System.currentTimeMillis()
            val id = repo.startSession(now - 10 * minute)
            repo.addSet(id)

            repo.reconcileStaleSessions(now)

            val session = dao.sessionById(id)
            assertNotNull(session)
            assertNull("a session from ten minutes ago is still in progress", session!!.endTime)
        }
    }

    // ---------------------------------------------------------------- manual edits

    @Test
    fun manualWorkoutsAreFlaggedAndCounted() {
        runBlocking {
            val day = LocalDate.of(2026, 9, 15)
            val start = Fmt.startOfDay(day) + 19 * hour

            val id = repo.addManualWorkout(start, start + hour, 4)

            assertTrue(dao.sessionById(id)!!.manual)
            val data = repo.monthData(2026, 9)
            assertEquals(1, data.stats.workouts)
            assertEquals(4, data.stats.sets)
        }
    }

    @Test
    fun updatingAWorkoutRewritesItsWindowAndSetCount() {
        runBlocking {
            val day = LocalDate.of(2026, 9, 15)
            val start = Fmt.startOfDay(day) + 18 * hour
            val id = repo.addManualWorkout(start, start + hour, 2)

            repo.updateWorkout(id, start + hour, start + 2 * hour, 7)

            val session = dao.sessionById(id)!!
            assertEquals(start + hour, session.startTime)
            assertEquals(start + 2 * hour, session.endTime!!)
            assertEquals(7, repo.setCount(id))
        }
    }

    @Test
    fun setSetCountGrowsAndShrinks() {
        runBlocking {
            val id = repo.startSession(System.currentTimeMillis())
            repo.setSetCount(id, 5)
            assertEquals(5, repo.setCount(id))
            repo.setSetCount(id, 2)
            assertEquals(2, repo.setCount(id))
            repo.setSetCount(id, 0)
            assertEquals(0, repo.setCount(id))
        }
    }

    @Test
    fun reschedulingAWorkoutKeepsItsLoggedSets() {
        runBlocking {
            val day = LocalDate.of(2026, 9, 15)
            val start = Fmt.startOfDay(day) + 18 * hour
            val id = repo.startSession(start)
            repeat(4) { repo.addSet(id) }
            repo.closeSession(id, start + hour)

            repo.rescheduleWorkout(id, start + 2 * hour, start + 3 * hour)

            val session = dao.sessionById(id)!!
            assertEquals(start + 2 * hour, session.startTime)
            assertEquals(start + 3 * hour, session.endTime!!)
            assertEquals("the sets belong to the workout, not to the clock", 4, repo.setCount(id))
            assertEquals(1, repo.monthData(2026, 9).stats.workouts)
        }
    }

    @Test
    fun deletingAWorkoutRemovesItsSetsToo() {
        runBlocking {
            val id = repo.startSession(System.currentTimeMillis())
            repo.setSetCount(id, 3)
            repo.deleteWorkout(id)
            assertNull(dao.sessionById(id))
            assertEquals(0, dao.setCount(id))
        }
    }

    // ------------------------------------------------------------------ aggregates

    @Test
    fun monthStatsAggregateWorkoutsSetsAndTime() {
        runBlocking {
            val d1 = Fmt.startOfDay(LocalDate.of(2026, 9, 10))
            val s1 = repo.startSession(d1 + 19 * hour)
            repeat(4) { repo.addSet(s1) }
            repo.closeSession(s1, d1 + 20 * hour) // 1 hour

            val d2 = Fmt.startOfDay(LocalDate.of(2026, 9, 12))
            val s2 = repo.startSession(d2 + 18 * hour)
            repeat(2) { repo.addSet(s2) }
            repo.closeSession(s2, d2 + 18 * hour + 30 * minute) // 30 minutes

            val stats = repo.monthData(2026, 9).stats
            assertEquals(2, stats.workouts)
            assertEquals(6, stats.sets)
            assertEquals(90 * minute, stats.totalMs)
            assertEquals(hour, stats.longestMs)
        }
    }

    @Test
    fun emptySessionsAreNotCountedAsWorkouts() {
        runBlocking {
            repo.startSession(Fmt.startOfDay(LocalDate.of(2026, 9, 10)) + 19 * hour)
            assertEquals(0, repo.monthData(2026, 9).stats.workouts)
        }
    }

    @Test
    fun yearHeatGroupsByCalendarDay() {
        runBlocking {
            val day = LocalDate.of(2026, 9, 15)
            val start = Fmt.startOfDay(day) + 19 * hour
            val id = repo.startSession(start)
            repeat(3) { repo.addSet(id) }
            repo.closeSession(id, start + hour)

            val heat = repo.yearHeat(2026)
            assertEquals(1, heat[day.toEpochDay()] ?: -1)
            assertEquals(1, repo.yearWorkoutCount(2026))
            assertEquals(1, repo.monthWorkoutCount(2026, 9))
        }
    }

    // ----------------------------------------------------------------- rest days

    @Test
    fun plannedDaysExcludeConfiguredRestDays() {
        // September 2026 has 30 days: 4 Thursdays and 4 Sundays are rest days.
        assertEquals(22, repo.plannedDaysInMonth(2026, 9, TempoPrefs()))
    }

    @Test
    fun plannedDaysCountsTheWholeMonthWhenThereAreNoRestDays() {
        assertEquals(30, repo.plannedDaysInMonth(2026, 9, TempoPrefs(restDayMask = 0)))
    }

    @Test
    fun plannedDaysCanBeCappedAtToday() {
        // Up to and including 15 Sep 2026: Thursday 3, 10 and Sunday 6, 13 are rest.
        val planned = repo.plannedDaysInMonth(
            year = 2026,
            month = 9,
            prefs = TempoPrefs(),
            upTo = LocalDate.of(2026, 9, 15)
        )
        assertEquals(11, planned)
    }

    // -------------------------------------------------------------------- streaks

    @Test
    fun weeksOnTargetCountsConsecutiveWeeksNotDays() {
        runBlocking {
            val today = LocalDate.of(2026, 9, 15) // Tuesday
            val goal = 5

            // Current week (Mon 14 Sep): on target.
            val thisMonday = LocalDate.of(2026, 9, 14)
            repeat(5) { i ->
                val start = Fmt.startOfDay(thisMonday) + i * hour
                val id = repo.startSession(start)
                repo.addSet(id)
                repo.closeSession(id, start + 30 * minute)
            }
            assertEquals(1, repo.weeksOnTarget(goal, today))

            // Previous week (Mon 7 Sep): also on target -> 2.
            val lastMonday = LocalDate.of(2026, 9, 7)
            repeat(5) { i ->
                val start = Fmt.startOfDay(lastMonday) + i * hour
                val id = repo.startSession(start)
                repo.addSet(id)
                repo.closeSession(id, start + 30 * minute)
            }
            assertEquals(2, repo.weeksOnTarget(goal, today))

            // The week before that only hit 4 -> the streak stops at 2.
            val missedMonday = LocalDate.of(2026, 8, 31)
            repeat(4) { i ->
                val start = Fmt.startOfDay(missedMonday) + i * hour
                val id = repo.startSession(start)
                repo.addSet(id)
                repo.closeSession(id, start + 30 * minute)
            }
            assertEquals(2, repo.weeksOnTarget(goal, today))
        }
    }
}
