package com.azhan.tempo.core

import androidx.compose.ui.graphics.Color

/**
 * Tempo palette.
 *
 * Design rule: there is exactly one accent. Everything that is not the accent is a grey
 * on the near-black ramp. Nothing else is allowed a hue.
 */
object TempoColors {
    /** AMOLED-friendly true dark. Not grey-dark. */
    val Ink = Color(0xFF07080A)

    /** Charcoal card surface. */
    val Card = Color(0xFF111316)

    /** Slightly lifted surface, used for chips and inner wells. */
    val CardHi = Color(0xFF171A1E)

    /** 1px hairline border. */
    val Hairline = Color(0xFF262A2F)

    /** The one accent. Electric lime. */
    val Accent = Color(0xFFD8FF3E)

    /** Text on top of the accent. */
    val OnAccent = Color(0xFF07080A)

    val TextHi = Color(0xFFF2F4F7)
    val TextMid = Color(0xFF9BA1AA)
    val TextLow = Color(0xFF5C636D)

    /** 12% accent, used for calendar dots and selected surfaces. */
    val AccentSoft = Color(0x1FD8FF3E)

    /** 22% accent, used for the progress rail track. */
    val AccentRail = Color(0x38D8FF3E)

    val Danger = Color(0xFFFF6B6B)
}
