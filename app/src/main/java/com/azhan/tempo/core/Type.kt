package com.azhan.tempo.core

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Uppercase micro-label with wide tracking — used for every section header in the app.
 * The rule: if a label can be tiny-and-uppercase instead of a big word, make it tiny.
 */
val MicroLabel = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 10.sp,
    letterSpacing = 1.8.sp,
    lineHeight = 14.sp
)

/** Slightly larger variant for dialog / screen titles. */
val MicroLabelBig = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    letterSpacing = 2.2.sp,
    lineHeight = 16.sp
)

/**
 * The giant countdown numeral. Light weight, tight tracking, tabular figures so the
 * digits do not jitter as they change.
 */
val TimerNumeral = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Light,
    fontSize = 96.sp,
    letterSpacing = (-5).sp,
    fontFeatureSettings = "tnum",
    lineHeight = 104.sp
)

/** The home-screen set counter numeral. */
val SetNumeral = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Light,
    fontSize = 78.sp,
    letterSpacing = (-4).sp,
    fontFeatureSettings = "tnum",
    lineHeight = 86.sp
)

val TempoTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 44.sp,
        letterSpacing = (-1.2).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        letterSpacing = (-0.6).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 1.2.sp
    ),
    labelSmall = MicroLabel
)
