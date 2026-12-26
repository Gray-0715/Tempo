package com.azhan.tempo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The scoring trade-offs, pinned down.
 *
 * If these numbers move, the game has quietly changed what it rewards — which is the kind of
 * change nobody notices on screen but which decides whether a session trains precision or just
 * trains tapping.
 */
class SynapseScoringTest {

    private fun hit(
        judgement: Judgement = Judgement.Bullseye,
        offset: Float = 0f,
        reactionMs: Long = 300L,
        lifespanMs: Long = 1_000L,
        tier: Int = 0,
        streak: Int = 0
    ) = SynapseScoring.hit(
        judgement = judgement,
        offsetRatio = offset,
        reactionNanos = reactionMs * 1_000_000L,
        lifespanNanos = lifespanMs * 1_000_000L,
        tier = tier,
        streak = streak
    )

    @Test
    fun precisionOutranksSpeed() {
        val deadCentreAtTheLastMoment = hit(Judgement.Bullseye, offset = 0f, reactionMs = 1_000L)
        val grazingButInstant = hit(Judgement.Edge, offset = 1f, reactionMs = 100L)

        assertTrue(
            "a bullseye taken late must still beat a graze taken instantly, or the game is a" +
                " reaction timer with decoration",
            deadCentreAtTheLastMoment > grazingButInstant
        )
    }

    @Test
    fun theEdgeDecaysFromTheBullseyeBoundaryToTheRim() {
        assertTrue(hit(Judgement.Edge, offset = BULLSEYE_RATIO) > hit(Judgement.Edge, offset = 1f))
    }

    @Test
    fun theSlopRingBarelyPays() {
        assertTrue(hit(Judgement.Graze, offset = 1.4f) < hit(Judgement.Edge, offset = 1f))
    }

    @Test
    fun speedIsWorthChasing() {
        assertTrue("the same hit, quicker, pays more", hit(reactionMs = 150L) > hit(reactionMs = 950L))
    }

    @Test
    fun theStreakMultiplies() {
        assertTrue(hit(streak = 20) > hit(streak = 0))
    }

    @Test
    fun harderTiersPayMore() {
        assertTrue(hit(tier = 2) > hit(tier = 0))
    }

    @Test
    fun mistakesNeverPay() {
        assertEquals(0, hit(Judgement.FalseAlarm))
        assertEquals(0, hit(Judgement.Omission))
        assertEquals(0, hit(Judgement.Whiff))
    }

    @Test
    fun theLadderClimbsWithAStreak() {
        // The first step is early on purpose: four clean answers already proves the rule is held,
        // and a skilled player should not spend half the round queueing for the hard tier.
        assertEquals(0, SynapseScoring.tierFor(3))
        assertEquals(1, SynapseScoring.tierFor(4))
        assertEquals(1, SynapseScoring.tierFor(11))
        assertEquals(2, SynapseScoring.tierFor(12))
    }

    @Test
    fun penaltiesScaleWithTheTierButStayOrdered() {
        assertTrue(SynapseScoring.falseAlarmPenalty(2) > SynapseScoring.falseAlarmPenalty(0))
        assertTrue(
            "a whiff is the cheapest mistake, so a slipped thumb never outranks a real error",
            SynapseScoring.WHIFF_PENALTY < SynapseScoring.OMISSION_PENALTY
        )
        assertTrue(SynapseScoring.OMISSION_PENALTY < SynapseScoring.falseAlarmPenalty(0))
    }
}
