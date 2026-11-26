package com.ping.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ping.app.R
import com.ping.app.ui.theme.LocalPingAccents

/**
 * Connection state for the indicator.
 */
enum class ConnectionState {
    /** Scanning for nearby devices via BLE. */
    SCANNING,

    /** Attempting to connect to a matched peer. */
    CONNECTING,

    /** Successfully paired and ready for exchange. */
    PAIRED,

    /** Connection failed or lost. */
    ERROR,

    /** Idle — not actively scanning. */
    IDLE,
}

/**
 * The tint for a [ConnectionState], read from the scheme's accent set so a light theme does not
 * paint status text with a dark-only literal.
 */
@Composable
private fun stateColour(state: ConnectionState): Color {
    val accents = LocalPingAccents.current
    return when (state) {
        ConnectionState.SCANNING -> accents.scanning
        ConnectionState.CONNECTING -> accents.connecting
        ConnectionState.PAIRED -> accents.paired
        ConnectionState.ERROR -> accents.error
        ConnectionState.IDLE -> accents.idle
    }
}

private val stateLabels =
    mapOf(
        ConnectionState.SCANNING to R.string.indicator_scanning,
        ConnectionState.CONNECTING to R.string.indicator_connecting,
        ConnectionState.PAIRED to R.string.indicator_paired,
        ConnectionState.ERROR to R.string.indicator_error,
        ConnectionState.IDLE to R.string.indicator_idle,
    )

/**
 * Animated connection status indicator.
 *
 * Shows a pulsing circle for scanning, spinning border for connecting,
 * solid green check for paired, and red X for error.
 *
 * @param state Current connection state
 * @param modifier Layout modifier
 * @param size Indicator diameter (default 48dp)
 */
@Composable
fun ConnectionStatusIndicator(
    state: ConnectionState,
    modifier: Modifier = Modifier,
    size: Int = 48,
) {
    val targetColor = stateColour(state)
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 400),
        label = "statusColor",
    )

    // Pulse animation for SCANNING
    val infiniteTransition = rememberInfiniteTransition(label = "status")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "pulse",
    )

    // Rotation for CONNECTING
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
            ),
        label = "rotation",
    )

    val scale =
        when (state) {
            ConnectionState.SCANNING -> pulseScale
            else -> 1f
        }

    val borderWidth =
        when (state) {
            ConnectionState.CONNECTING -> 3.dp
            else -> 2.dp
        }

    val label = stringResource(stateLabels.getValue(state))
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size((size + 16).dp),
        ) {
            // Outer ring — rotating for CONNECTING
            Box(
                modifier =
                    Modifier
                        .size(size.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .border(
                            width = borderWidth,
                            color = animatedColor.copy(alpha = 0.6f),
                            shape = CircleShape,
                        ).then(
                            if (state == ConnectionState.CONNECTING) {
                                Modifier.alpha(1f)
                            } else {
                                Modifier
                            },
                        ),
            )

            // Inner circle
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size((size - 8).dp)
                        .clip(CircleShape)
                        .background(animatedColor.copy(alpha = 0.15f))
                        .border(
                            width = 1.5.dp,
                            color = animatedColor,
                            shape = CircleShape,
                        ).clearAndSetSemantics { contentDescription = label },
            ) {
                Text(
                    text =
                        when (state) {
                            ConnectionState.SCANNING -> "📡"
                            ConnectionState.CONNECTING -> "⏳"
                            ConnectionState.PAIRED -> "✓"
                            ConnectionState.ERROR -> "✕"
                            ConnectionState.IDLE -> "—"
                        },
                    fontSize = (size / 3).sp,
                    color = animatedColor,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // Laid out below the rings, not offset past them, so it stays inside the indicator's bounds.
        Text(
            text = label,
            fontSize = 12.sp,
            color = animatedColor,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/**
 * Compact inline status badge — smaller version for list items.
 */
@Composable
fun ConnectionStatusBadge(
    state: ConnectionState,
    modifier: Modifier = Modifier,
) {
    val color = stateColour(state)
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(300),
        label = "badgeColor",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        Box(
            modifier =
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(animatedColor),
        )
        Text(
            text = stringResource(stateLabels.getValue(state)),
            fontSize = 12.sp,
            color = animatedColor,
            fontWeight = FontWeight.Medium,
        )
    }
}
