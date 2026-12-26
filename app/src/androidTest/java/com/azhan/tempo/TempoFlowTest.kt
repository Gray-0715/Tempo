package com.azhan.tempo

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.azhan.tempo.timer.RestTimerService
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the real app on a device. The first test covers the thing the whole product exists
 * for: one tap on LOG SET must bump the counter *and* take over the screen with the timer.
 */
@RunWith(AndroidJUnit4::class)
class TempoFlowTest {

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

    @Test
    fun manualSetCorrectionDoesNotStartTheTimerAndPlayDoes() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("TIMER").fetchSemanticsNodes().isNotEmpty()
        }

        // The dashboard opens the takeover; the sets are handled from inside it.
        rule.onAllNodesWithText("TIMER")[0].performClick()

        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("+1 SET").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("SETS DONE").assertIsDisplayed()

        // Correcting the count by hand must NOT start a rest.
        rule.onNodeWithText("+1 SET").performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("+30S").fetchSemanticsNodes().isEmpty()
        }

        // Play is what starts the clock.
        rule.onNodeWithContentDescription("Start timer").performClick()
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("+30S").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("+30S").assertIsDisplayed()

        // Focus mode takes over completely: the bottom nav is gone.
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("TODAY").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun theDashboardOffersBothTimersAndNoSetCounter() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("REST TIMER").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("STOPWATCH").assertExists()
        rule.onNodeWithText("VIEW LOG").assertExists()

        // The set counter lives in the timer screen now, not on the dashboard.
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("+1 SET").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun bottomNavReachesTheYearCalendar() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("LOG").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("LOG")[0].performClick()

        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithText("JAN").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("JAN").assertIsDisplayed()
        rule.onNodeWithText("FEB").assertIsDisplayed()
    }

    @Test
    fun settingsScreenRendersEveryGroup() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("SETTINGS").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("SETTINGS")[0].performClick()

        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithText("WORKOUT").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("Keep screen awake").assertExists()
        rule.onNodeWithText("Haptics").assertExists()
        rule.onNodeWithText("Insistent alarm").assertExists()
        rule.onNodeWithText("Rest days").assertExists()
        rule.onNodeWithText("Monthly goal").assertExists()
        rule.onNodeWithText("Dynamic accent").assertExists()
        rule.onNodeWithText("Accent in use").assertExists()
        rule.onNodeWithText("ABOUT").assertExists()
    }

    @Test
    fun exerciseLibraryIsReachableFromHome() {
        rule.waitUntil(timeoutMillis = 20_000) {
            rule.onAllNodesWithText("TEMPO").fetchSemanticsNodes().isNotEmpty()
        }

        // The fitness icon in the header opens the Library.
        rule.onNodeWithContentDescription("Exercise library").performClick()

        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithText("LIBRARY").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Exercises").assertExists()
        rule.onNodeWithText("Nothing here yet.").assertExists()
    }
}
