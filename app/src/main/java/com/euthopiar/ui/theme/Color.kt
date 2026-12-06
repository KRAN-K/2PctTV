package com.euthopiar.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AppSurfaces(
    val scrim: Color,
    val glassTint: Color,
    val outline: Color,
    val isAmoled: Boolean,
)

val LocalAppSurfaces = staticCompositionLocalOf<AppSurfaces> {
    AppSurfaces(
        scrim = Color(0x99000000),
        glassTint = Color(0xD90E1118),
        outline = Color(0x1AFFFFFF),
        isAmoled = false
    )
}

// ============================================================================
// Semantic Color Tokens (Calm Dark Design System)
// ============================================================================

val Background = Color(0xFF000000)
val SurfaceLow = Color(0xFF141414)     // Cards, content rows, poster surfaces
val SurfaceMid = Color(0xFF1C1C1C)     // Bottom sheets, dialogs, search inputs
val SurfaceHigh = Color(0xFF2A2A2A)    // Selected pills, pressed surfaces
val OverlayScrim = Color(0x99000000)   // 60% black scrim
val Outline = Color(0xFF2E2E2E)        // Flick-style solid border
val BorderSubtle = Outline


val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFB3B3B3)  // WCAG AA on Background (>= 4.5:1)
val TextTertiary = Color(0xFF8A8A96)   // Captions, subtle metadata (>= 3:1)
val TextWhite96 = Color.White.copy(alpha = 0.96f)
val TextWhite72 = Color.White.copy(alpha = 0.72f)
val TextWhite54 = Color.White.copy(alpha = 0.54f)

val Accent = Color(0xFFE50914)         // Single vibrant accent for progress & active indicators
val Success = Color(0xFF34C759)
val Warning = Color(0xFFFF9F0A)
val Error = Color(0xFFFF453A)

// Signal Health & Player Modernization Tokens
val SignalGood = Color(0xFF3DDC97)
val SignalFair = Color(0xFFF5B83D)
val SignalPoor = Color(0xFFFF5A5F)
val GoldAccent = Color(0xFFD4AF37)

/**
 * Canonical centralized color palette across all Euthopiar surfaces, glass overlays, and sheets.
 * Per-feature token files should delegate here rather than declaring duplicate raw hex values.
 */
object EuthopiarColors {
    val Background = com.euthopiar.ui.theme.Background
    val AmoledBackground = Color(0xFF000000)
    val LcdBackground = Color(0xFF09090D)

    val SurfaceLow = com.euthopiar.ui.theme.SurfaceLow
    val SurfaceMid = com.euthopiar.ui.theme.SurfaceMid
    val SurfaceHigh = com.euthopiar.ui.theme.SurfaceHigh
    val SurfaceSubtle = Color.White.copy(alpha = 0.06f)
    val SurfaceElevated = Color.White.copy(alpha = 0.10f)
    val SurfacePressed = Color.White.copy(alpha = 0.12f)
    val SurfaceSelected = Color.White.copy(alpha = 0.14f)
    val SurfaceDisabled = Color.White.copy(alpha = 0.04f)

    // Calibrated frosted glass fills & opaque non-blur fallbacks
    val GlassBaseDark = Color(0xFF0F1219)
    val GlassAmoledBase = Color(0xFF06070A)
    val GlassFallbackDark = Color(0xFF0F1219).copy(alpha = 0.95f)
    val GlassFallbackAmoled = Color(0xFF050507).copy(alpha = 0.95f)

    // Hairline borders & dividers (quiet 6%-16% white light-refraction)
    val HairlineDividerSubtle = Color.White.copy(alpha = 0.08f)
    val HairlineDivider = Color.White.copy(alpha = 0.10f)
    val HairlineBorder = Color.White.copy(alpha = 0.16f)
    val HairlineBorderActive = Color.White.copy(alpha = 0.28f)
    val HairlineBorderBright = HairlineBorderActive
    val HairlineBorderStrong = HairlineBorderActive

    // Text contrast hierarchy
    val TextWhite96 = Color.White.copy(alpha = 0.96f)
    val TextWhite88 = Color.White.copy(alpha = 0.88f)
    val TextWhite82 = Color.White.copy(alpha = 0.82f)
    val TextWhite72 = Color.White.copy(alpha = 0.72f)
    val TextWhite54 = Color.White.copy(alpha = 0.54f)
    val TextWhite45 = Color.White.copy(alpha = 0.45f)
    val TextWhite42 = Color.White.copy(alpha = 0.42f)
    val TextWhite38 = Color.White.copy(alpha = 0.38f)
    val TextMuted = com.euthopiar.ui.theme.TextTertiary
    val TextDark = com.euthopiar.ui.theme.Background

    // Semantic status & subtle pill backgrounds
    val Success = com.euthopiar.ui.theme.Success
    val Warning = com.euthopiar.ui.theme.Warning
    val Error = com.euthopiar.ui.theme.Error
    val DestructiveText = Color(0xFFFF6B6B)
    val DestructiveSurface = Error.copy(alpha = 0.14f)
    val SuccessSurface = Success.copy(alpha = 0.14f)
    val WarningSurface = Warning.copy(alpha = 0.14f)

    // Ambient backdrop washes (low-saturation atmospheric tint, <=14% max alpha in composables)
    val AmbientIndigo = Color(0xFF1E243B)
    val AmbientViolet = Color(0xFF28213D)
    val AmbientTeal = Color(0xFF162C33)
    val AmbientRose = Color(0xFF331B26)
}

val SpecularBorderBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.22f),
        Color.White.copy(alpha = 0.04f)
    )
)

// Skeleton Loading Tokens
val SkeletonBase = Color(0xFF0F1318)
val SkeletonHighlight = Color(0xFF1B222B)

// Brand Rating Tokens
val ImdbGold = Color(0xFFF5C518)
val RottenTomatoesFresh = Color(0xFFFA320A)
val RottenTomatoesRotten = Color(0xFF00B020)


// Overlays (Glass/blur reserved only for floating navigation, player HUD, sheets over video)
val GlassSurfaceNavbar = Color(0xD90E1118)
val GlassBorder = Outline
val RefractiveGlassBorder = Outline

// ============================================================================
// Deprecated Legacy Aliases (Supported during incremental screen migrations)
// ============================================================================
@Deprecated("Use Background instead", ReplaceWith("Background"))
val VelvetBlack = Background

@Deprecated("Use SurfaceLow instead", ReplaceWith("SurfaceLow"))
val ObsidianDark = SurfaceLow

@Deprecated("Use SurfaceLow instead", ReplaceWith("SurfaceLow"))
val GlassSurface = SurfaceLow

@Deprecated("Use SurfaceHigh instead", ReplaceWith("SurfaceHigh"))
val GlassSurfacePill = SurfaceHigh

@Deprecated("Use TextPrimary instead", ReplaceWith("TextPrimary"))
val PureWhite = TextPrimary

@Deprecated("Use Background instead", ReplaceWith("Background"))
val PureBlack = Color(0xFF000000)

@Deprecated("Use TextTertiary instead", ReplaceWith("TextTertiary"))
val TextMuted = TextTertiary

@Deprecated("Use Warning or TextPrimary instead", ReplaceWith("Warning"))
val StarGold = Color(0xFFFFD700)

@Deprecated("Use Background instead", ReplaceWith("Background"))
val BackgroundDark = Background

@Deprecated("Use SurfaceLow instead", ReplaceWith("SurfaceLow"))
val SurfaceDark = SurfaceLow

@Deprecated("Use SurfaceMid instead", ReplaceWith("SurfaceMid"))
val SurfaceGlass = SurfaceMid

@Deprecated("Use Outline instead", ReplaceWith("Outline"))
val SurfaceGlassBorder = Outline

@Deprecated("Use Error instead", ReplaceWith("Error"))
val CrimsonAlert = Error

@Deprecated("Use Success instead", ReplaceWith("Success"))
val EmeraldGreen = Success
