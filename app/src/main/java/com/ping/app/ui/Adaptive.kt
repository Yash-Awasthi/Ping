package com.ping.app.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Width class of the window, from the current configuration. Mirrors the Material breakpoints. */
enum class WindowWidth { COMPACT, MEDIUM, EXPANDED }

fun windowWidthOf(screenWidthDp: Int): WindowWidth =
    when {
        screenWidthDp >= 840 -> WindowWidth.EXPANDED
        screenWidthDp >= 600 -> WindowWidth.MEDIUM
        else -> WindowWidth.COMPACT
    }

/**
 * Widest the content may get, or null when it should fill the window. Phones are unbounded so the
 * compact layout is untouched; tablets keep a readable column instead of stretching edge to edge.
 */
fun contentMaxWidth(width: WindowWidth): Dp? =
    when (width) {
        WindowWidth.COMPACT -> null
        WindowWidth.MEDIUM -> 840.dp
        WindowWidth.EXPANDED -> 1000.dp
    }

@Composable
fun rememberWindowWidth(): WindowWidth {
    // containerSize is the window, in pixels: it follows a resize or a fold without the rounding
    // and inset blind spots Configuration.screenWidthDp has.
    val widthPx = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    return windowWidthOf(with(density) { widthPx.toDp() }.value.toInt())
}

/**
 * Centres capped content on wide windows and is a no-op on compact ones, so the phone layout keeps
 * its exact measurements. Apply before padding so the padding sits inside the cap.
 */
@Composable
fun Modifier.adaptiveMaxWidth(): Modifier {
    val max = contentMaxWidth(rememberWindowWidth()) ?: return this
    return wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max)
}
