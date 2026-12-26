package com.azhan.tempo.ui.game

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.azhan.tempo.core.Haptics
import com.azhan.tempo.game.Judgement

/**
 * The physical half of the feedback loop.
 *
 * Haptics are not decoration in this game. The thing being trained is an association — shape,
 * decision, consequence — and a tap that lands with no physical answer trains nothing at all.
 * Each judgement therefore gets its own distinct texture, so the thumb learns the grading
 * before the eyes get round to reading the score:
 *
 * | Judgement              | Feel                                              |
 * |------------------------|---------------------------------------------------|
 * | Bullseye               | a crisp clock tick — "exactly right"              |
 * | Edge                   | a soft keyboard tap — positive, but not a win     |
 * | Graze / Whiff          | a dull long-press thud — registered, not rewarded |
 * | False alarm / Omission | a harsh double buzz — the flow state has to break |
 *
 * Built on `HapticFeedbackConstants` rather than raw vibration because that is the system's own
 * vocabulary: it obeys the device's haptic strength, the system touch-feedback toggle, and it
 * needs no VIBRATE permission. Where a constant does not exist at this API level (`REJECT` is
 * API 30) the app's [Haptics] waveform is the fallback, so the mapping can never degrade into
 * silence on an older phone.
 *
 * `performHapticFeedback` returns false when nothing was played — silent mode, no vibrator, a
 * detached view — and only then do we fall back. A working device therefore never gets buzzed
 * twice for one tap.
 *
 * The whole thing is guarded by the app's own haptics preference, so a user who turned haptics
 * off in Settings is not ambushed by the game.
 */
@Composable
fun rememberSynapseHaptics(): (Judgement) -> Unit {
    val view = LocalView.current
    return remember(view) { { judgement -> view.play(judgement) } }
}

@SuppressLint("InlinedApi")
private fun View.play(judgement: Judgement) {
    if (!Haptics.enabled) return

    when (judgement) {
        Judgement.Bullseye ->
            if (!perform(HapticFeedbackConstants.CLOCK_TICK)) Haptics.tick()

        Judgement.Edge ->
            if (!perform(HapticFeedbackConstants.KEYBOARD_TAP)) Haptics.press()

        // Whiff is grouped with the graze on purpose: a slipped thumb is a near-miss, not an
        // error, and it already costs points — it does not need to feel like a failure.
        Judgement.Graze, Judgement.Whiff ->
            if (!perform(HapticFeedbackConstants.LONG_PRESS)) Haptics.heavy()

        Judgement.FalseAlarm, Judgement.Omission -> {
            val played = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                perform(HapticFeedbackConstants.REJECT)
            if (!played) Haptics.reject()
        }
    }
}

/** @return true when the system actually played the effect. */
private fun View.perform(constant: Int): Boolean =
    runCatching { performHapticFeedback(constant) }.getOrDefault(false)

/**
 * The "your rest is over" alert: a strong buzz, and nothing else.
 *
 * The game deliberately makes NO sound of its own. It used to fire the device's alarm tone, and
 * that was wrong twice over: an alarm tone is long enough to still be ringing when the user has
 * already reset the timer, and the rest service is already playing the notification sound and
 * posting the alarm notification at this exact moment. Doubling that was noise on top of noise.
 * The buzz is the part only the game can add — sound and notification belong to the timer.
 */
@Composable
fun rememberSynapseAlert(): () -> Unit = remember { { Haptics.alert() } }
