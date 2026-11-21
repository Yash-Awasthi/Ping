package com.ping.app.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ping.app.ui.theme.MinimumTouchTarget

/**
 * An icon-only button with a real touch target.
 *
 * Material3's [IconButton] is 40 dp: the spec calls that a "small container", and a finger does not
 * agree. Every icon button in Ping goes through this so the size is decided once, and
 * `TouchTargetTest` measures it.
 */
@Composable
fun PingIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(MinimumTouchTarget),
        enabled = enabled,
        content = content,
    )
}
