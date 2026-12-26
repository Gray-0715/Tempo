package com.azhan.tempo.core

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * The live accent colour. Either the fixed electric lime, or the Material You primary
 * when "Dynamic accent" is on. Surfaces stay near-black either way — only the accent moves.
 *
 * Every component that paints with the accent reads this — never [TempoColors.Accent]
 * directly — otherwise the "Dynamic accent" toggle looks broken because the big CTA and the
 * chips stay lime while everything else follows the wallpaper.
 */
val LocalTempoAccent = staticCompositionLocalOf { TempoColors.Accent }

/** The readable text colour for whatever [LocalTempoAccent] currently is. */
val LocalTempoOnAccent = staticCompositionLocalOf { TempoColors.OnAccent }

@Composable
fun TempoTheme(
    dynamicAccent: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    val accent = if (dynamicAccent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching { dynamicDarkColorScheme(context).primary }.getOrDefault(TempoColors.Accent)
    } else {
        TempoColors.Accent
    }

    // Keep contrast sane if a wallpaper hands us a very pale accent.
    val onAccent = if (accent.luminance() > 0.55f) TempoColors.Ink else TempoColors.OnAccent

    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accent.copy(alpha = 0.16f),
        onPrimaryContainer = accent,
        secondary = TempoColors.TextMid,
        onSecondary = TempoColors.Ink,
        background = TempoColors.Ink,
        onBackground = TempoColors.TextHi,
        surface = TempoColors.Card,
        onSurface = TempoColors.TextHi,
        surfaceVariant = TempoColors.CardHi,
        onSurfaceVariant = TempoColors.TextMid,
        surfaceContainer = TempoColors.Card,
        surfaceContainerHigh = TempoColors.CardHi,
        outline = TempoColors.Hairline,
        outlineVariant = TempoColors.Hairline,
        error = TempoColors.Danger,
        onError = TempoColors.Ink,
        scrim = Color(0xCC000000)
    )

    CompositionLocalProvider(
        LocalTempoAccent provides accent,
        LocalTempoOnAccent provides onAccent
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = TempoTypography,
            content = content
        )
    }
}

/** Rec. 709 relative luminance — good enough for a contrast decision. */
internal fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** Unused hook kept so callers can opt into system dark if we ever add a light mode. */
@Suppress("unused")
@Composable
internal fun systemWantsDark(): Boolean = isSystemInDarkTheme()
