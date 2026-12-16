package com.fitbitruncoach.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

object CoachPalette {
    val ObsidianBg = Color(0xFF070B12)
    val SurfaceDark = Color(0xFF101725)
    val CardSurface = Color(0xFF151E30)
    val CardHighlight = Color(0xFF1B2740)
    val CardBorder = Color(0xFF263450)

    val VoltGreen = Color(0xFF00E5A0)
    val VoltDark = Color(0xFF03281E)
    val CrimsonPulse = Color(0xFFFF4D6D)
    val ElectricSky = Color(0xFF38BDF8)
    val AmberWarm = Color(0xFFFFB020)
    val IndigoCalm = Color(0xFFA78BFA)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

val BoldCoachColorScheme = darkColorScheme(
    primary = CoachPalette.VoltGreen,
    onPrimary = CoachPalette.VoltDark,
    primaryContainer = Color(0xFF0D3B32),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = CoachPalette.CrimsonPulse,
    onSecondary = Color(0xFF2B050E),
    tertiary = CoachPalette.ElectricSky,
    background = CoachPalette.ObsidianBg,
    surface = CoachPalette.SurfaceDark,
    surfaceVariant = CoachPalette.CardSurface,
    outline = CoachPalette.CardBorder,
    outlineVariant = CoachPalette.CardBorder,
    onBackground = CoachPalette.TextPrimary,
    onSurface = CoachPalette.TextPrimary,
    onSurfaceVariant = CoachPalette.TextSecondary,
    error = CoachPalette.CrimsonPulse,
    onError = Color.White
)
