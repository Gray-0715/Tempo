package com.azhan.tempo

import android.Manifest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.azhan.tempo.timer.RestTimerService
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The arena, on a real device.
 *
 * These two tests exist because the JVM suite structurally cannot cover them. `SynapseViewModelTest`
 * drives `onFrame` by hand, so it proves the ENGINE is correct but says nothing about whether
 * anything is calling it — the screen could simply never start the VSYNC loop and every engine
 * test would still pass while the app sat there frozen. (That is not hypothetical: it shipped into
 * a build, and only an on-device run caught it.) So this file asserts the *wiring*: that the frame
 * loop ticks, and that the round finds its way to the summary and back to the rest timer.
 */
@RunWith(AndroidJUnit4::class)
class SynapseFlowTest {

    /** Granted up front so the runtime permission dialog never steals focus. */
    @get:Rule(order = 0)
    val notifications: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @After
    fun stopAnyRunningTimer() {
        runCatching { RestTimerService.silence(ApplicationProvider.getApplicationContext()) }
    }

    /** Dashboard -> new session -> the mini-game icon -> the start line. */
    private fun openTheArena() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("DASHBOARD").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("DASHBOARD")[0].performClick()

        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("NEW SESSION").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("NEW SESSION")[0].performClick()

        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithContentDescription("Synapse mini-game").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Synapse mini-game").performClick()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("TAP TO START").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The session countdown as the HUD renders it, e.g. "48s". */
    private fun countdownSeconds(): Int? {
        rule.onAllNodesWithText("s", substring = true).fetchSemanticsNodes().forEach { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") ?: return@forEach
            Regex("^(\\d+)s$").find(text)?.let { return it.groupValues[1].toInt() }
        }
        return null
    }

    @Test
    fun theFrameLoopTicksSoTheBannerLiftsAndTheClockMoves() {
        openTheArena()
        rule.onNodeWithText("TAP TO START").performClick()

        // The opening banner is raised by the engine on its first tick.
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("RULE").fetchSemanticsNodes().isNotEmpty()
        }

        // Only the frame loop can lift it again. If nothing is calling `onFrame`, the arena sits
        // empty under this banner until the user leaves — the exact failure this guards.
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("RULE").fetchSemanticsNodes().isEmpty()
        }

        val seconds = countdownSeconds()
        assertTrue(
            "the session clock should be counting down, saw ${seconds ?: "nothing"}",
            seconds != null && seconds in 10..90
        )
    }

    @Test
    fun theRoundEndsWithTheSummaryAndHandsBackToTheTimer() {
        openTheArena()
        rule.onNodeWithText("TAP TO START").performClick()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("SCORE").fetchSemanticsNodes().isNotEmpty()
        }

        // Back ends the round the way a user would end it: freeze, keep the numbers, summarise.
        Espresso.pressBack()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("RESUME REST TIMER").fetchSemanticsNodes().isNotEmpty()
        }

        // The four contract metrics are on the summary.
        listOf("ACCURACY", "INHIBITION", "REACTION", "CONSISTENCY").forEach { label ->
            rule.onNodeWithText(label).assertExists()
        }

        rule.onNodeWithText("RESUME REST TIMER").performClick()

        // And we are back on the timer screen, with the rest exactly as it was.
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("+1 SET").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("SETS DONE").assertIsDisplayed()
    }

    @Test
    fun theRestReachingZeroTakesTheRoundAway() {
        openTheArena()

        // A six second rest through the app's own service — the same path the play button uses,
        // and far shorter than the round budget, so the only thing that can end this round is the
        // rest itself reaching zero.
        RestTimerService.start(
            context = ApplicationProvider.getApplicationContext(),
            sessionId = -1L,
            durationMs = 6_000L,
            sessionStartedAt = 0L
        )

        rule.onNodeWithText("TAP TO START").performClick()

        // The forced stop: the ordinary summary is replaced by the time's-up framing.
        rule.waitUntil(timeoutMillis = 25_000) {
            rule.onAllNodesWithText("TIME'S UP").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("TIME'S UP").assertExists()

        // ...and the only way out of it is back to the workout.
        rule.onNode(hasText("BACK TO WORKOUT") and hasClickAction()).performClick()

        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("+1 SET").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("SETS DONE").assertIsDisplayed()
    }
}
