package com.azhan.tempo.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Light haptics. The enabled flag is a cached copy of the DataStore preference so that
 * callers on the UI thread never have to suspend to find out whether to buzz.
 *
 * [enable] is written by TempoApp whenever the preference flow emits.
 *
 * The EFFECT_* constants are inlined at compile time and each call site is guarded by an
 * SDK_INT check, which is what the InlinedApi suppression records.
 */
@SuppressLint("InlinedApi")
object Haptics {

    @Volatile
    var enabled: Boolean = true

    @Volatile
    var timerVibrateEnabled: Boolean = true

    private var vibrator: Vibrator? = null

    fun init(context: Context) {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun predefined(effectId: Int, fallbackMs: Long) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(effectId))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(fallbackMs)
            }
        }
    }

    /** Feather-light. Used for chip taps and the UNDO control. */
    fun tick() = predefined(VibrationEffect.EFFECT_TICK, 12L)

    /** Standard button press. */
    fun press() = predefined(VibrationEffect.EFFECT_CLICK, 18L)

    /** Set logged / session finished. */
    fun confirm() = predefined(VibrationEffect.EFFECT_DOUBLE_CLICK, 32L)

    /** Heavier thud — used when the rest alarm is acknowledged. */
    fun heavy() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(60L)
            }
        }
    }

    /**
     * A harsh, unmistakable negative: two quick buzzes with a gap between them.
     *
     * Used by the mini-game when a No-Go is tapped or a Go is missed. The point is to break the
     * flow state rather than to be polite - the flow state is what produced the error - so this
     * is deliberately the least pleasant thing the app can do to a hand.
     */
    fun reject() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 28L, 60L, 28L), -1))
        }
    }

    /**
     * The mini-game's "your rest is over" alarm: three heavy pulses, the heaviest thing in the app.
     *
     * Deliberately longer and louder than [reject]: a reject is a mistake inside the game, this is
     * the game being taken away, and the user has to feel it through a thumb that is mid-tap.
     */
    fun alert() {
        if (!timerVibrateEnabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 140L, 90L, 140L, 90L, 260L), -1))
        }
    }
}
