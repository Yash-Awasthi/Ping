package com.ping.app.ui.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * True when the platform asks for no animation. Compose scales its own animations through
 * `MotionDurationScale`, but `rememberInfiniteTransition` loops forever regardless, which is what the
 * connection indicator uses; reading the same setting here is the only way those loops can stop.
 */
internal fun reducedMotionFrom(animatorScale: Float): Boolean = animatorScale <= 0f

internal fun reducedMotionOf(resolver: ContentResolver): Boolean =
    reducedMotionFrom(
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
    )

/** The reduced-motion answer for the composition, so a screen never reads the setting twice. */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    // Observed, not sampled once: the animator scale can be flipped from Developer options while the
    // app is on screen.
    val state =
        produceState(initialValue = reducedMotionOf(resolver), resolver) {
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        value = reducedMotionOf(resolver)
                    }
                }
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
            value = reducedMotionOf(resolver)
            awaitDispose { resolver.unregisterContentObserver(observer) }
        }
    return state.value
}
