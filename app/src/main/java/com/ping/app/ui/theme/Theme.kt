package com.ping.app.ui.theme

import android.app.Activity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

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

/** The one shipped palette; `internal` so ContrastTest measures exactly what ships. */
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

@Composable
fun PingTheme(content: @Composable () -> Unit) {
    val view = LocalView.current

    if (!view.isInEditMode) {
        LaunchedEffect(Unit) {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = PingColorScheme,
        shapes = PingShapes,
        typography = PingTypography,
        content = content,
    )
}
