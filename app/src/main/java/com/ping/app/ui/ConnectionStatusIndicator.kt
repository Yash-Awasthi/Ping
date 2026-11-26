package com.ping.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ping.app.R
import com.ping.app.ui.theme.LocalPingAccents
import com.ping.app.ui.theme.LocalReducedMotion
import com.ping.app.ui.theme.PingAccents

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

/** The one motion a state runs; the indicator animates nothing else. */
internal enum class StatusMotion { NONE, PULSE, SPIN }

/**
 * Everything the indicator says and draws for one state: the label, the glyph and the accent are
 * read from this table, so a state cannot show one name in the badge and another in the ring.
 */
internal data class StatusStyle(
    val label: Int,
    val glyph: String,
    val accent: (PingAccents) -> Color,
    val motion: StatusMotion,
)

internal val statusStyles: Map<ConnectionState, StatusStyle> =
    mapOf(
        ConnectionState.SCANNING to
            StatusStyle(
                label = R.string.indicator_scanning,
                glyph = "📡",
                accent = { it.scanning },
                motion = StatusMotion.PULSE,
            ),
        ConnectionState.CONNECTING to
            StatusStyle(
                label = R.string.indicator_connecting,
                glyph = "⏳",
                accent = { it.connecting },
                motion = StatusMotion.SPIN,
            ),
        ConnectionState.PAIRED to
            StatusStyle(
                label = R.string.indicator_paired,
                glyph = "✓",
                accent = { it.paired },
                motion = StatusMotion.NONE,
            ),
        ConnectionState.ERROR to
            StatusStyle(
                label = R.string.indicator_error,
                glyph = "✕",
                accent = { it.error },
                motion = StatusMotion.NONE,
            ),
        ConnectionState.IDLE to
            StatusStyle(
                label = R.string.indicator_idle,
                glyph = "—",
                accent = { it.idle },
                motion = StatusMotion.NONE,
            ),
    )

internal fun styleOf(state: ConnectionState): StatusStyle = statusStyles.getValue(state)

/**
 * One animation frame, resolved from the state, the phase of the single loop and the reduced-motion
 * setting. Pure, so the motion is asserted directly instead of inferred from a rendered pixel.
 *
 * [sweep] is the drawn arc in degrees: a closed ring for a still state, a quarter arc while spinning.
 */
internal data class StatusFrame(
    val scale: Float,
    val rotation: Float,
    val sweep: Float,
)

internal fun statusFrame(
    state: ConnectionState,
    reducedMotion: Boolean,
    phase: Float,
): StatusFrame =
    when {
        reducedMotion -> StatusFrame(scale = 1f, rotation = 0f, sweep = 360f)
        styleOf(state).motion == StatusMotion.PULSE ->
            StatusFrame(scale = 0.8f + 0.4f * phase.coerceIn(0f, 1f), rotation = 0f, sweep = 360f)
        styleOf(state).motion == StatusMotion.SPIN ->
            StatusFrame(scale = 1f, rotation = 360f * phase.coerceIn(0f, 1f), sweep = 90f)
        else -> StatusFrame(scale = 1f, rotation = 0f, sweep = 360f)
    }

/**
 * Animated connection status indicator.
 *
 * Shows a pulsing circle for scanning, a rotating arc for connecting, a solid check for paired and a
 * cross for error. The loop stops when the platform's animator scale is off.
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
    val style = styleOf(state)
    val accents = LocalPingAccents.current
    val reduced = LocalReducedMotion.current
    val targetColor = style.accent(accents)
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = if (reduced) snap() else tween(durationMillis = 400),
        label = "statusColor",
    )

    val phase =
        if (reduced || style.motion == StatusMotion.NONE) {
            0f
        } else {
            val spec =
                if (style.motion == StatusMotion.SPIN) {
                    infiniteRepeatable<Float>(animation = tween(1200, easing = LinearEasing))
                } else {
                    infiniteRepeatable<Float>(
                        animation = tween(800, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    )
                }
            val transition = rememberInfiniteTransition(label = "status")
            val value by
                transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = spec,
                    label = "phase",
                )
            value
        }

    val frame = statusFrame(state, reduced, phase)
    val borderWidth =
        when (style.motion) {
            StatusMotion.SPIN -> 3.dp
            else -> 2.dp
        }

    val label = stringResource(style.label)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size((size + 16).dp),
        ) {
            // Outer ring: a closed border when still, a rotating quarter arc while connecting.
            Box(
                modifier =
                    Modifier
                        .size(size.dp)
                        .scale(frame.scale)
                        .drawBehind {
                            val width = borderWidth.toPx()
                            // Same geometry as the `border` it replaces: stroked inside the bounds.
                            val radius = this.size.minDimension / 2f - width / 2f
                            if (frame.sweep >= 360f) {
                                drawCircle(animatedColor.copy(alpha = 0.6f), radius, style = Stroke(width))
                            } else {
                                drawCircle(animatedColor.copy(alpha = 0.2f), radius, style = Stroke(width))
                                rotate(frame.rotation) {
                                    drawArc(
                                        color = animatedColor,
                                        startAngle = 0f,
                                        sweepAngle = frame.sweep,
                                        useCenter = false,
                                        topLeft = Offset(center.x - radius, center.y - radius),
                                        size = Size(radius * 2, radius * 2),
                                        style = Stroke(width = width, cap = StrokeCap.Round),
                                    )
                                }
                            }
                        },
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
                    text = style.glyph,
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
    val style = styleOf(state)
    val color = style.accent(LocalPingAccents.current)
    val reduced = LocalReducedMotion.current
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = if (reduced) snap() else tween(300),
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
            text = stringResource(style.label),
            fontSize = 12.sp,
            color = animatedColor,
            fontWeight = FontWeight.Medium,
        )
    }
}
