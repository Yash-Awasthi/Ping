package com.ping.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Brand palette, shared with the launcher icon: indigo depth, violet body, magenta glow, cyan beacon.

/** The smallest a control may be and still be hit by a finger. */
val MinimumTouchTarget = 48.dp

val PingViolet = Color(0xFF8B5CF6)
val PingIndigo = Color(0xFF2A1B8F)
val PingMagenta = Color(0xFFD946EF)
val PingCyan = Color(0xFF22E5FF)
val PingCyanDark = Color(0xFF0891B2)

val Ink = Color(0xFF0D0A1F)
val Card = Color(0xFF1A1636)
val CardHigh = Color(0xFF241F47)
val Muted = Color(0xFFA9A5C9)
val ErrorRed = Color(0xFFFF6B8A)
val SuccessGreen = Color(0xFF34D399)

/**
 * Success on a light card. [SuccessGreen] is 1.60:1 there, so the light scheme pairs its own token:
 * same green hue, dark enough for body text (4.58:1 on the light card, 5.12:1 on the background).
 */
internal val SuccessGreenLight = Color(0xFF047857)

// Light neutrals are tuned, not inverted: an off-white with the brand violet's chroma retained, a
// lavender card that still separates from it, and ink text that keeps 16:1.

private val PingBackgroundLight = Color(0xFFF8F6FF)
private val PingSurfaceLight = Color(0xFFFFFDFF)
private val PingSurfaceVariantLight = Color(0xFFEDE8FA)
private val PingSurfaceContainerLight = Color(0xFFF0ECFC)
private val PingSurfaceContainerHighLight = Color(0xFFE6E0F5)
private val PingMutedLight = Color(0xFF4E4875)
private val PingOutlineLight = Color(0xFF6D6694)
private val PingOutlineVariantLight = Color(0xFFD5CEEB)
private val PingPrimaryContainerLight = Color(0xFFDCD2FF)
private val PingCyanLight = Color(0xFF0C6A82)
private val PingSecondaryContainerLight = Color(0xFFC9EEF6)
private val PingTertiaryContainerLight = Color(0xFFF9D8FF)
private val PingOnTertiaryContainerLight = Color(0xFF4A0052)
private val PingErrorLight = Color(0xFFC2185B)
private val PingErrorContainerLight = Color(0xFFFFD9E0)
private val PingOnErrorContainerLight = Color(0xFF3B0014)

private val PingOnPrimaryContainer = Color(0xFFE4DBFF)
private val PingOnSecondary = Color(0xFF00363D)
private val PingSecondaryContainer = Color(0xFF3B2F7A)
private val PingOnSurface = Color(0xFFF3F0FF)
private val PingOutline = Color(0xFF7A73B5)
private val PingOutlineVariant = Color(0xFF322D5A)
private val PingOnError = Color(0xFF3B0014)

/** Diagonal brand gradient used for hero buttons and avatars. */
val BrandBrush: Brush = Brush.linearGradient(listOf(PingIndigo, PingViolet, PingMagenta))

/** Spacing steps in dp; layout gaps should come from here rather than raw numbers. */
object PingSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
    val Xxl = 32.dp
}

/** Corner radii in dp, the single source for the shape set below. */
object PingRadius {
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
    val Xxl = 32.dp
}

/** Motion timings: durations in milliseconds and the curve shared by animated changes. */
object PingMotion {
    val Fast = 150
    val Base = 250
    val Slow = 400
    val StandardEasing = FastOutSlowInEasing
}

/** Colours outside the Material scheme: connection status, file kinds, and the warm rate amber. */
object PingColors {
    val StatusScanning = Color(0xFF2196F3)
    val StatusConnecting = Color(0xFFFFA000)
    val StatusPaired = Color(0xFF4CAF50)
    val StatusError = Color(0xFFF44336)
    val StatusIdle = Color(0xFF9E9E9E)
    val FileVideo = Color(0xFFF472B6)
    val FileDocument = Color(0xFF60A5FA)
    val FileArchive = Color(0xFFA78BFA)
    val FileUnknown = Color(0xFF94A3B8)

    /** Audio files and the roll-call rate ring share this amber. */
    val Amber = Color(0xFFFBBF24)
}

/**
 * Accent colours the Material scheme cannot carry: success, warning, connection state and file
 * kinds. Each scheme installs its own set, because a green tuned for the dark card is 1.60:1 on the
 * light one; `ContrastTest` measures both sets against the card they sit on.
 */
@Immutable
data class PingAccents(
    val accent: Color,
    val success: Color,
    val error: Color,
    val warning: Color,
    /** Opaque fills for status tiles and the on-colour that sits on them. */
    val successFill: Color,
    val onSuccessFill: Color,
    val errorFill: Color,
    val onErrorFill: Color,
    /** Brand magenta, kept for the practice tile's icon so the three modes stay distinguishable. */
    val magenta: Color,
    val scanning: Color,
    val connecting: Color,
    val paired: Color,
    val idle: Color,
    val fileImage: Color,
    val fileAudio: Color,
    val fileVideo: Color,
    val fileDocument: Color,
    val fileArchive: Color,
    val fileUnknown: Color,
)

internal val PingDarkAccents =
    PingAccents(
        accent = PingCyan,
        success = SuccessGreen,
        error = ErrorRed,
        warning = PingColors.Amber,
        successFill = SuccessGreen,
        onSuccessFill = Ink,
        errorFill = Color(0xFF5A2440),
        onErrorFill = PingOnSurface,
        magenta = PingMagenta,
        scanning = PingColors.StatusScanning,
        connecting = PingColors.StatusConnecting,
        paired = PingColors.StatusPaired,
        idle = PingColors.StatusIdle,
        fileImage = SuccessGreen,
        fileAudio = PingColors.Amber,
        fileVideo = PingColors.FileVideo,
        fileDocument = PingColors.FileDocument,
        fileArchive = PingColors.FileArchive,
        fileUnknown = PingColors.FileUnknown,
    )

/** Same hues as [PingDarkAccents], darkened until each clears 4.5:1 as text on the light card. */
internal val PingLightAccents =
    PingAccents(
        accent = Color(0xFF0C6A82),
        success = Color(0xFF047857),
        error = Color(0xFFB3261E),
        warning = Color(0xFF8A4B00),
        successFill = Color(0xFFA7F3D0),
        onSuccessFill = Ink,
        errorFill = Color(0xFFFFE4E6),
        onErrorFill = Ink,
        magenta = Color(0xFFA21CAF),
        scanning = Color(0xFF1565C0),
        connecting = Color(0xFF8A5A00),
        paired = Color(0xFF1B5E20),
        idle = Color(0xFF5F5F5F),
        fileImage = Color(0xFF047857),
        fileAudio = Color(0xFF8A4B00),
        fileVideo = Color(0xFFB4176B),
        fileDocument = Color(0xFF1D4ED8),
        fileArchive = Color(0xFF6D28D9),
        fileUnknown = Color(0xFF475569),
    )

/** The accents for the scheme in force; screens read this instead of a literal colour. */
val LocalPingAccents = staticCompositionLocalOf { PingDarkAccents }

/**
 * The dark palette, shipped by default; `internal` so ContrastTest measures exactly what ships.
 * The light counterpart is [PingLightColorScheme].
 */
internal val PingColorScheme =
    darkColorScheme(
        primary = PingViolet,
        // Ink on the brand violet: white on #8B5CF6 is 4.23:1, below the 4.5:1 floor for body text.
        onPrimary = Ink,
        primaryContainer = PingIndigo,
        onPrimaryContainer = PingOnPrimaryContainer,
        secondary = PingCyan,
        onSecondary = PingOnSecondary,
        secondaryContainer = PingSecondaryContainer,
        onSecondaryContainer = Color.White,
        tertiary = PingMagenta,
        background = Ink,
        onBackground = PingOnSurface,
        surface = Ink,
        onSurface = PingOnSurface,
        surfaceVariant = Card,
        onSurfaceVariant = Muted,
        surfaceContainer = Card,
        surfaceContainerHigh = CardHigh,
        // Light enough to be seen as a border/divider: #4B4577 was 2.24:1 on the background.
        outline = PingOutline,
        outlineVariant = PingOutlineVariant,
        error = ErrorRed,
        onError = PingOnError,
    )

/**
 * The light palette. Measured with the same floors as the dark one: the violet stays the primary
 * fill, cyan and magenta stay recognisable but darken where they carry text, and the branded error
 * pink becomes a crimson that clears 4.5:1 on the light card.
 */
internal val PingLightColorScheme =
    lightColorScheme(
        primary = PingViolet,
        // Ink on the brand violet is 4.59:1; white is 4.23:1 and is not an option here.
        onPrimary = Ink,
        primaryContainer = PingPrimaryContainerLight,
        onPrimaryContainer = PingIndigo,
        secondary = PingCyanLight,
        onSecondary = Color.White,
        secondaryContainer = PingSecondaryContainerLight,
        onSecondaryContainer = PingOnSecondary,
        tertiary = PingMagenta,
        onTertiary = Ink,
        tertiaryContainer = PingTertiaryContainerLight,
        onTertiaryContainer = PingOnTertiaryContainerLight,
        background = PingBackgroundLight,
        onBackground = Ink,
        surface = PingSurfaceLight,
        onSurface = Ink,
        surfaceVariant = PingSurfaceVariantLight,
        onSurfaceVariant = PingMutedLight,
        surfaceContainer = PingSurfaceContainerLight,
        surfaceContainerHigh = PingSurfaceContainerHighLight,
        outline = PingOutlineLight,
        outlineVariant = PingOutlineVariantLight,
        error = PingErrorLight,
        onError = Color.White,
        errorContainer = PingErrorContainerLight,
        onErrorContainer = PingOnErrorContainerLight,
    )

private val PingShapes =
    Shapes(
        extraSmall = RoundedCornerShape(PingRadius.Sm),
        small = RoundedCornerShape(PingRadius.Md),
        medium = RoundedCornerShape(PingRadius.Lg),
        large = RoundedCornerShape(PingRadius.Xl),
        extraLarge = RoundedCornerShape(PingRadius.Xxl),
    )

private val PingTypography =
    Typography(
        headlineMedium =
            TextStyle(
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            ),
        headlineSmall =
            TextStyle(
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            ),
        titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleMedium =
            TextStyle(
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
            ),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge =
            TextStyle(
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
            ),
        labelMedium =
            TextStyle(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp,
            ),
    )

/** WCAG 2.2 relative luminance of an opaque colour. */
private fun relativeLuminance(c: Color): Double {
    fun channel(v: Float): Double {
        val s = v.toDouble()
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
}

private fun contrastRatio(
    a: Color,
    b: Color,
): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

/**
 * On-colour for [background]: the dark ink token or white, whichever measures higher. Around the
 * mid-grey band (luminance near 0.19) neither reaches 4.5:1, so black is the fallback; the result
 * therefore always clears the body-text floor. Pure, so the test can call it without Compose.
 */
internal fun readableOn(background: Color): Color {
    val inkRatio = contrastRatio(Ink, background)
    val whiteRatio = contrastRatio(Color.White, background)
    val best = if (inkRatio >= whiteRatio) Ink else Color.White
    return if (contrastRatio(best, background) >= 4.5) best else Color.Black
}

/**
 * Dynamic colour with the brand kept: the four accents are pinned to the set that suits the base's
 * lightness, each on-colour is re-derived from its container, and the system neutrals are left
 * alone so Material You still shows through. Pure (no Compose context), so a test can hand it a
 * hostile scheme.
 */
internal fun brandScheme(base: ColorScheme): ColorScheme {
    val accents = if (relativeLuminance(base.background) > 0.5) PingLightAccents else PingDarkAccents
    return base.copy(
        primary = PingViolet,
        onPrimary = readableOn(PingViolet),
        primaryContainer = base.primaryContainer,
        onPrimaryContainer = readableOn(base.primaryContainer),
        secondary = accents.accent,
        onSecondary = readableOn(accents.accent),
        secondaryContainer = base.secondaryContainer,
        onSecondaryContainer = readableOn(base.secondaryContainer),
        tertiary = PingMagenta,
        onTertiary = readableOn(PingMagenta),
        tertiaryContainer = base.tertiaryContainer,
        onTertiaryContainer = readableOn(base.tertiaryContainer),
        error = accents.error,
        onError = readableOn(accents.error),
        errorContainer = base.errorContainer,
        onErrorContainer = readableOn(base.errorContainer),
    )
}

/**
 * The one place that decides which scheme [PingTheme] installs. A non-null [dynamicBase] means the
 * system supplied a scheme; it is branded, never used raw. Pure, so the choice is testable.
 */
internal fun pingColourScheme(
    darkTheme: Boolean,
    dynamicBase: ColorScheme?,
): ColorScheme =
    when {
        dynamicBase != null -> brandScheme(dynamicBase)
        darkTheme -> PingColorScheme
        else -> PingLightColorScheme
    }

/**
 * Defaults stay dark and non-dynamic on purpose: ScreenshotTest and Robolectric capture the default
 * render, so changing either would rewrite every baseline. MainActivity opts in to the system theme
 * and to dynamic colour on Android 12+.
 */
@Composable
fun PingTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dynamicBase =
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            null
        }
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()

    if (!view.isInEditMode) {
        LaunchedEffect(darkTheme) {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = pingColourScheme(darkTheme, dynamicBase),
        shapes = PingShapes,
        typography = PingTypography,
    ) {
        CompositionLocalProvider(
            LocalPingAccents provides if (darkTheme) PingDarkAccents else PingLightAccents,
            LocalReducedMotion provides reducedMotion,
            content = content,
        )
    }
}
