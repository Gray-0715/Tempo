package com.azhan.tempo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The geometry of a target and the semantics of a rule, on the JVM.
 *
 * These are the two places where a quiet mistake would be invisible on screen: a hitbox that
 * is subtly too small, or a rule that admits a shape it should not. Both are cheap to pin
 * down here and expensive to discover in the middle of a workout.
 */
class SynapseModelsTest {

    private val second = 1_000_000_000L

    private fun target(
        isGo: Boolean = true,
        radiusPx: Float = 40f,
        lifespanNanos: Long = second
    ) = Target(
        id = 1,
        stimulus = Stimulus(ShapeKind.Circle, StimColour.Cyan, hollow = false),
        isGo = isGo,
        xPx = 200f,
        yPx = 400f,
        radiusPx = radiusPx,
        hitRadiusPx = 96f,
        spawnNanos = 10 * second,
        lifespanNanos = lifespanNanos
    )

    @Test
    fun aTargetAgesFromZeroToOne() {
        val t = target()
        assertEquals(0f, t.progressAt(10 * second), 0.001f)
        assertEquals(0.5f, t.progressAt(10 * second + second / 2), 0.001f)
        assertEquals(1f, t.progressAt(11 * second), 0.001f)
        // Past its life it stays pinned at 1 rather than running away.
        assertEquals(1f, t.progressAt(30 * second), 0.001f)
    }

    @Test
    fun aTargetExpiresExactlyAtItsLifespan() {
        val t = target()
        assertFalse(t.isExpiredAt(10 * second + second - 1))
        assertTrue(t.isExpiredAt(11 * second))
    }

    @Test
    fun aTargetShrinksButNeverByMuch() {
        val t = target(radiusPx = 40f)
        assertEquals(40f, t.visualRadiusAt(10 * second), 0.001f)
        // The shrink is a cue, not a difficulty spike: at most 10% of the spawn radius.
        assertEquals(36f, t.visualRadiusAt(11 * second), 0.001f)
        assertTrue(t.visualRadiusAt(11 * second) >= 40f * Target.SHRINK_FLOOR - 0.001f)
    }

    @Test
    fun aTargetHoldsThenFades() {
        val t = target()
        assertEquals(1f, t.alphaAt(10 * second), 0.001f)
        assertEquals(1f, t.alphaAt(10 * second + (second * 0.7).toLong()), 0.001f)
        assertTrue("the fade must be visible by the end", t.alphaAt(11 * second) < 0.6f)
    }

    @Test
    fun offsetRatioIsZeroAtTheCentreAndOneOnTheRim() {
        val t = target()
        val now = 10 * second
        assertEquals(0f, t.offsetRatioAt(now, 200f, 400f), 0.001f)
        assertEquals(1f, t.offsetRatioAt(now, 240f, 400f), 0.001f)
        assertTrue("outside the shape but inside the slop", t.offsetRatioAt(now, 280f, 400f) > 1f)
    }

    @Test
    fun theSlopRingIsGenerousAndAlwaysAtLeastTheVisualSize() {
        val t = target(radiusPx = 20f)
        assertTrue("64dp across, whatever the shape does", t.hitRadiusPx >= t.radiusPx)
        assertTrue(t.catches(200f + t.hitRadiusPx, 400f))
        assertFalse(t.catches(200f + t.hitRadiusPx + 1f, 400f))
    }

    @Test
    fun theBullseyeZoneIsInsideTheShape() {
        val t = target(radiusPx = 40f)
        val bullseyeEdge = t.visualRadiusAt(10 * second) * BULLSEYE_RATIO
        assertTrue(t.offsetRatioAt(10 * second, 200f + bullseyeEdge - 1f, 400f) < BULLSEYE_RATIO)
        assertTrue(t.offsetRatioAt(10 * second, 200f + bullseyeEdge + 1f, 400f) > BULLSEYE_RATIO)
    }

    @Test
    fun theRuleMatchesItsOwnStimulusAndNothingElse() {
        val rule = Rule(ShapeKind.Circle, StimColour.Cyan, hollow = false)
        assertTrue(rule.matches(Stimulus(ShapeKind.Circle, StimColour.Cyan, hollow = false)))
        assertFalse("a hollow ring is not a solid disc", rule.matches(Stimulus(ShapeKind.Circle, StimColour.Cyan, hollow = true)))
        assertFalse(rule.matches(Stimulus(ShapeKind.Circle, StimColour.White, hollow = false)))
        assertFalse(rule.matches(Stimulus(ShapeKind.Square, StimColour.Cyan, hollow = false)))
    }

    @Test
    fun theRuleLabelReadsLikeAnInstruction() {
        assertEquals("SOLID CYAN CIRCLES", Rule(ShapeKind.Circle, StimColour.Cyan, hollow = false).label)
        assertEquals("HOLLOW WHITE SQUARES", Rule(ShapeKind.Square, StimColour.White, hollow = true).label)
    }

    @Test
    fun aShiftChangesTwoAttributesAndNeverAllThree() {
        val rule = Rule(ShapeKind.Circle, StimColour.Cyan, hollow = false)
        repeat(200) { seed ->
            val next = Rule.shifted(rule, kotlin.random.Random(seed))
            assertEquals(
                "two attributes move, so every shift is visible in the silhouette, the fill or both",
                2,
                next.distanceTo(rule)
            )
        }
    }

    @Test
    fun theStaircaseOnlyEverGetsHarder() {
        Staircase.zipWithNext { easier, harder ->
            assertTrue("targets shrink", harder.diameterDp < easier.diameterDp)
            assertTrue("windows shorten", harder.lifespanMs < easier.lifespanMs)
            assertTrue("more No-Gos", harder.noGoRate > easier.noGoRate)
            assertTrue("spawns spread out", harder.spread >= easier.spread)
        }
    }

    @Test
    fun noTierGoesBelowTheOneHandedFloor() {
        Staircase.forEach { tier ->
            assertTrue(
                "tier ${tier.tier} is ${tier.diameterDp}dp across, under the 48dp floor",
                tier.diameterDp >= 48f
            )
        }
    }

    @Test
    fun theArenaReportsTheHitRadiusInPixels() {
        val arena = Arena(widthPx = 1080f, heightPx = 2400f, density = 3f)
        // 64dp at 3x = 192px across, so a 96px radius.
        assertEquals(96f, arena.hitRadiusPx, 0.001f)
        assertEquals(540f, arena.centreX, 0.001f)
        // A 68dp shape is a 34dp radius, which is 102px at 3x.
        assertEquals(102f, arena.radiusPx(diameterDp = 68f), 0.001f)
    }

    @Test
    fun theFrameDerivesItsDifficultyFromItsTier() {
        assertEquals(Staircase[0], SynapseFrame(tier = 0).difficulty)
        assertEquals(Staircase[2], SynapseFrame(tier = 2).difficulty)
        // A tier out of range must not throw mid-game.
        assertEquals(Staircase[2], SynapseFrame(tier = 9).difficulty)
    }

    @Test
    fun theResultReportsInhibitionSeparatelyFromAccuracy() {
        val result = SynapseResult(
            score = 100,
            hits = 18,
            omissions = 2,
            falseAlarms = 5,
            rejects = 15,
            bestStreak = 9,
            peakTier = 1,
            meanReactionNanos = 380_400_000L,
            bestReactionNanos = 290_000_000L,
            reactionSpreadNanos = 40_500_000L,
            playedMs = 60_000L,
            endedBy = EndReason.TimeUp
        )
        // 18 hits out of 18 hits + 2 omissions + 5 false alarms.
        assertEquals(0.72f, result.accuracy, 0.001f)
        // Restraint is scored on the No-Go trials alone: 15 rejected of 20.
        assertEquals(0.75f, result.inhibitionRate, 0.001f)
        // The summary speaks milliseconds; the engine kept nanoseconds.
        assertEquals(380L, result.meanReactionTimeMs)
        assertEquals(290L, result.bestReactionTimeMs)
        assertEquals(40L, result.rtStandardDeviationMs)
        assertEquals(20, result.goTrials)
        assertEquals(20, result.noGoTrials)
    }

    @Test
    fun aResultWithNoTrialsDoesNotDivideByZero() {
        val empty = SynapseResult(
            score = 0,
            hits = 0,
            omissions = 0,
            falseAlarms = 0,
            rejects = 0,
            bestStreak = 0,
            peakTier = 0,
            meanReactionNanos = 0L,
            bestReactionNanos = 0L,
            reactionSpreadNanos = 0L,
            playedMs = 0L,
            endedBy = EndReason.Quit
        )
        assertEquals(0f, empty.accuracy, 0.001f)
        assertEquals("no No-Go trials is not a failure of restraint", 1f, empty.inhibitionRate, 0.001f)
    }
}
