package com.azhan.tempo.game

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The whole game, on the JVM, with a synthetic frame clock.
 *
 * This is the payoff for keeping the engine free of Compose plumbing: the spawner, the
 * staircase, the rule shift, the precision grading and the session clock can all be driven a
 * frame at a time with no device, no emulator and no waiting. The "hardware" here is a `Long`,
 * which is also how the reaction times are measured in the real thing.
 */
class SynapseViewModelTest {

    private val ms = 1_000_000L

    /** A realistic VSYNC cadence, so the loop is exercised the way it actually runs. */
    private val vsync = 8L * 1_000_000L

    /** Non-zero on purpose: zero is the engine's "timelines not pinned yet" sentinel. */
    private val origin = 1_000_000_000L

    private val arena = Arena(widthPx = 1080f, heightPx = 2160f, density = 3f)

    @After
    fun tearDown() {
        SynapseDebug.SeedStaticTargets = false
    }

    private fun started(seed: Long = 7L, sessionMs: Long = DEFAULT_SESSION_MS): SynapseViewModel =
        SynapseViewModel().apply {
            seedRandom(seed)
            start(arena, sessionMs)
        }

    /** Drive the loop for [durationMs] of simulated time, VSYNC by VSYNC. */
    private fun SynapseViewModel.tickFor(fromNanos: Long, durationMs: Long): Long {
        var t = fromNanos
        val until = fromNanos + durationMs * ms
        while (t < until) {
            onFrame(t)
            t += vsync
        }
        return t
    }

    /* ------------------------------------------------------------------------ the cadence */

    @Test
    fun theOpeningBannerHoldsTheArenaEmptyAndSwallowsTaps() {
        val vm = started()

        var t = vm.tickFor(origin, OPENING_BANNER_MS - 200)
        assertTrue("nothing spawns under the rule banner", vm.frame.value.targets.isEmpty())
        assertNull("taps during the banner are ignored", vm.onTap(540f, 1080f, t))

        t = vm.tickFor(t, 400)
        assertTrue("shapes appear once the rule has been announced", vm.frame.value.targets.isNotEmpty())
    }

    @Test
    fun theRuleShiftsOnItsDeadlineAndClearsTheArena() {
        val vm = started()

        var t = vm.tickFor(origin, RULE_SHIFT_MS - 300)
        val before = vm.frame.value.rule
        assertTrue(vm.frame.value.targets.isNotEmpty())

        vm.tickFor(t, 500)
        val after = vm.frame.value

        assertEquals(
            "the arena is wiped: every shape on it was born under the old rule",
            0,
            after.targets.size
        )
        assertTrue("and the shift announces itself", after.bannerUp)
        assertNotEquals(before, after.rule)
        assertTrue(
            "a shift moves one attribute, never all three",
            after.rule.distanceTo(before) <= 2
        )
    }

    @Test
    fun theShiftHandsBackToAnEmptyArenaRatherThanPausing() {
        val vm = started()

        vm.tickFor(origin, RULE_SHIFT_MS + SHIFT_BANNER_MS + 200)
        assertTrue("spawning resumes the moment the banner lifts", vm.frame.value.targets.isNotEmpty())
        assertTrue(!vm.frame.value.bannerUp)
    }

    /* ------------------------------------------------------------------------- the grading */

    @Test
    fun aCentreTapIsABullseyeAndStartsTheStreak() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }

        val outcome = vm.onTap(go.xPx, go.yPx, t + 120 * ms)

        assertNotNull(outcome)
        assertEquals(Judgement.Bullseye, outcome!!.judgement)
        assertTrue("a bullseye pays", outcome.points > 0)
        assertNotNull("the reaction time is measured, not guessed", outcome.reactionNanos)
        assertTrue("and it is a plausible one", outcome.reactionNanos!! in 1L..2_000L * ms)
        assertEquals(1, vm.frame.value.streak)
        assertEquals(1, vm.frame.value.hits)
        assertTrue("the hit leaves a flash behind", vm.frame.value.effects.isNotEmpty())
    }

    @Test
    fun theRimPaysLessThanTheCentre() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }
        val rim = go.visualRadiusAt(t) * 0.9f

        val edge = vm.onTap(go.xPx + rim, go.yPx, t + 120 * ms)

        assertEquals(Judgement.Edge, edge!!.judgement)
        assertTrue("an edge hit still pays, just less", edge.points > 0)
        assertEquals("and it keeps the streak", 1, vm.frame.value.streak)
    }

    @Test
    fun tappingANoGoIsAFalseAlarmAndBreaksTheStreak() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }
        val trap = vm.frame.value.targets.first { !it.isGo }

        vm.onTap(go.xPx, go.yPx, t + 100 * ms)
        assertEquals(1, vm.frame.value.streak)

        val outcome = vm.onTap(trap.xPx, trap.yPx, t + 200 * ms)

        assertEquals(Judgement.FalseAlarm, outcome!!.judgement)
        assertTrue(outcome.points < 0)
        assertEquals("the rule was not being held, so the streak goes", 0, vm.frame.value.streak)
        assertEquals(1, vm.frame.value.falseAlarms)
    }

    @Test
    fun tappingEmptySpaceCostsPointsButNotTheStreak() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }

        vm.onTap(go.xPx, go.yPx, t + 100 * ms)
        val streak = vm.frame.value.streak

        val outcome = vm.onTap(8f, 8f, t + 200 * ms)

        assertEquals(Judgement.Whiff, outcome!!.judgement)
        assertTrue(outcome.points < 0)
        assertEquals("a slipped thumb must not end a run", streak, vm.frame.value.streak)
        assertEquals(1, vm.frame.value.whiffs)
    }

    @Test
    fun aNoGoIsInertForItsFirstMoment() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val trap = vm.frame.value.targets.first { !it.isGo }

        // A thumb already travelling when the trap appeared: the tap must not be graded as
        // impulsivity, or the game punishes reaction time instead of measuring it.
        val outcome = vm.onTap(trap.xPx, trap.yPx, trap.spawnNanos + 40 * ms)

        assertEquals(Judgement.Whiff, outcome!!.judgement)
        assertEquals(0, vm.frame.value.falseAlarms)
    }

    @Test
    fun anUntouchedGoBecomesAnOmission() {
        val vm = started()

        // Eight seconds of deliberately doing nothing, with the real spawner running.
        vm.tickFor(origin, OPENING_BANNER_MS + 8_000)

        val f = vm.frame.value
        assertTrue("waiting must never be a winning strategy", f.misses > 0)
        assertEquals(0, f.streak)
        assertEquals(Judgement.Omission, f.lastJudgement)
        assertTrue("and it is charged for", f.score < 0)
    }

    /* ------------------------------------------------------------------------- the session */

    @Test
    fun theSessionEndsOnItsOwnClock() {
        val vm = started(sessionMs = 5_000L)

        vm.tickFor(origin, 6_000)

        assertEquals(SynapsePhase.Results, vm.phase)
        val result = vm.result
        assertNotNull(result)
        assertEquals(EndReason.TimeUp, result!!.endedBy)
        assertTrue("the arena is cleared for the summary", vm.frame.value.targets.isEmpty())
        assertTrue("and the session is timed", result.playedMs >= 4_000L)
    }

    @Test
    fun quittingKeepsTheNumbersEarnedSoFar() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }
        vm.onTap(go.xPx, go.yPx, t + 100 * ms)

        vm.finish(EndReason.Quit)

        assertEquals(SynapsePhase.Results, vm.phase)
        assertEquals(1, vm.result!!.hits)
        assertEquals(0, vm.result!!.whiffs)
        assertTrue("a reaction time survives into the summary", vm.result!!.meanReactionNanos > 0L)
    }

    @Test
    fun startingAgainWipesTheLastSession() {
        val vm = started(sessionMs = 3_000L)
        vm.tickFor(origin, 4_000)
        assertEquals(SynapsePhase.Results, vm.phase)

        vm.start(arena, 3_000L)

        assertEquals(SynapsePhase.Running, vm.phase)
        assertNull(vm.result)
        assertEquals(0, vm.frame.value.score)
        assertEquals(0, vm.frame.value.targets.size)
        assertEquals(0L, vm.frame.value.startedAtNanos)
    }

    @Test
    fun theHudTracksTheFrameWithoutBeingTheFrame() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        assertEquals("the rule is on the HUD from the start", vm.frame.value.rule.label, vm.hud.ruleLabel)
        assertTrue(!vm.hud.bannerUp)

        val go = vm.frame.value.targets.first { it.isGo }
        vm.onTap(go.xPx, go.yPx, t + 120 * ms)

        assertEquals(1, vm.hud.streak)
        assertTrue("the score follows the hit", vm.hud.score > 0)
        assertEquals(Judgement.Bullseye, vm.hud.lastJudgement)
    }

    @Test
    fun anOmissionRaisesTheCounterThatDrivesTheBuzzer() {
        val vm = started()

        vm.tickFor(origin, OPENING_BANNER_MS + 8_000)

        assertTrue(
            "the omission buzz keys on a counter, so two in a row are two events",
            vm.hud.omissions > 0
        )
    }

    /* ------------------------------------------------------- step 5: the rest contract */

    @Test
    fun aRestExpiringEndsTheRoundAndKeepsTheNumbers() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started()

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }
        vm.onTap(go.xPx, go.yPx, t + 120 * ms)

        // The rest timer stops underneath the round.
        vm.finish(EndReason.RestOver)

        assertEquals(SynapsePhase.Results, vm.phase)
        val result = vm.result
        assertNotNull(result)
        assertEquals(EndReason.RestOver, result!!.endedBy)
        assertEquals("the hit survived the interruption", 1, result.hits)
        assertTrue("and so did its reaction time", result.meanReactionTimeMs > 0L)
    }

    @Test
    fun theRestRuleEndsTheRoundOnTheMomentTheRestReachesZero() {
        // Opening the arena with a finished alarm already on screen must not end the round before
        // it starts: the first emission is the state we opened in, not an event.
        val openedOnAFinishedRest = SynapseViewModel.RestWatch()
        assertTrue(!openedOnAFinishedRest.onRestFinished(true))
        assertTrue(!openedOnAFinishedRest.onRestFinished(true))

        // And the case the user actually hit: the round starts while the clock is idle (armed or
        // paused), so the first thing the watcher sees is "not finished" — and it still has to cut
        // the round off when that clock later reaches zero.
        val startedIdle = SynapseViewModel.RestWatch()
        assertTrue(!startedIdle.onRestFinished(false))
        assertTrue("the rest reached zero, so the round is over", startedIdle.onRestFinished(true))

        // Idempotent: it does not keep firing while the rest stays finished.
        assertTrue(!startedIdle.onRestFinished(true))

        // A second rest reaching zero ends the round again: the watcher tracks transitions, so a
        // rest that was cancelled and restarted in between cannot fool it.
        val secondRest = SynapseViewModel.RestWatch()
        assertTrue(!secondRest.onRestFinished(false))
        assertTrue(secondRest.onRestFinished(true))
        assertTrue(!secondRest.onRestFinished(true))
        assertTrue(!secondRest.onRestFinished(false))
        assertTrue("and it fires again on the next zero", secondRest.onRestFinished(true))
    }

    @Test
    fun resettingForgetsEverythingExceptTheWatch() {
        SynapseDebug.SeedStaticTargets = true
        val vm = started(sessionMs = 3_000L)

        val t = vm.tickFor(origin, OPENING_BANNER_MS + 100)
        val go = vm.frame.value.targets.first { it.isGo }
        vm.onTap(go.xPx, go.yPx, t + 120 * ms)
        assertTrue(vm.frame.value.score > 0)

        vm.reset()

        assertEquals(SynapsePhase.Ready, vm.phase)
        assertNull(vm.result)
        assertEquals(0, vm.frame.value.score)
        assertEquals(0, vm.frame.value.targets.size)
        assertEquals(0, vm.hud.score)
        assertEquals(0, vm.hud.streak)
        assertEquals("a fresh round must not be haunted by the last one's omissions", 0, vm.hud.omissions)

        // And the next round starts clean.
        vm.start(arena, 3_000L)
        vm.tickFor(origin + 20_000 * ms, OPENING_BANNER_MS + 200)
        assertEquals(SynapsePhase.Running, vm.phase)
        assertEquals(0, vm.frame.value.score)
    }
}
