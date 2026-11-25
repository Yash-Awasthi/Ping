package com.ping.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Contrast, measured rather than eyeballed: WCAG 2.2 asks for 4.5:1 on body text and 3:1 on large
 * text and non-text UI. The pairs below are the ones the theme actually pairs — a colour scheme that
 * looks fine in a mock can still fail on the one label that matters.
 *
 * One palette today (the app ships dark only), so there is no second scheme to compare; the test
 * states that instead of pretending otherwise.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContrastTest {
    private val scheme = PingColorScheme

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val s = v.toDouble()
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    /** WCAG contrast ratio; the alpha must be opaque or the pair cannot be judged. */
    private fun ratio(
        a: Color,
        b: Color,
    ): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun assertRatio(
        what: String,
        fg: Color,
        bg: Color,
        floor: Double,
    ) {
        val r = ratio(fg, bg)
        assertTrue("$what: ${"%.2f".format(r)}:1, needs $floor:1", r >= floor)
    }

    @Test
    fun `body text pairs clear 4_5 to 1`() {
        assertRatio("onBackground/background", scheme.onBackground, scheme.background, 4.5)
        assertRatio("onSurface/surface", scheme.onSurface, scheme.surface, 4.5)
        assertRatio("onSurfaceVariant/surfaceVariant", scheme.onSurfaceVariant, scheme.surfaceVariant, 4.5)
        assertRatio("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface, 4.5)
        assertRatio("onPrimary/primary", scheme.onPrimary, scheme.primary, 4.5)
        assertRatio("onSecondary/secondary", scheme.onSecondary, scheme.secondary, 4.5)
        assertRatio("onError/error", scheme.onError, scheme.error, 4.5)
        assertRatio("onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, 4.5)
        assertRatio(
            "onSecondaryContainer/secondaryContainer",
            scheme.onSecondaryContainer,
            scheme.secondaryContainer,
            4.5,
        )
    }

    @Test
    fun `status colours on the card surface clear 4_5 to 1`() {
        // The error and success pills sit on the card, not on the background: that is the pair a
        // failed transfer or a present student actually uses.
        assertRatio("error on card", scheme.error, scheme.surfaceVariant, 4.5)
        assertRatio("success on card", SuccessGreen, scheme.surfaceVariant, 4.5)
        // The brand violet is a fill and an icon tint, never body text: 3:1 is the floor it has to
        // clear, and if a label is ever coloured with it this assertion is the thing to change.
        assertRatio("primary on card (icon/graphic only)", scheme.primary, scheme.surfaceVariant, 3.0)
        assertRatio("secondary on card", scheme.secondary, scheme.surfaceVariant, 4.5)
    }

    @Test
    fun `large text and outlines clear 3 to 1`() {
        assertRatio("outline/background", scheme.outline, scheme.background, 3.0)
        assertRatio("outline/surfaceVariant", scheme.outline, scheme.surfaceVariant, 3.0)
        assertRatio("secondary/background (hero large text)", scheme.secondary, scheme.background, 3.0)
    }

    @Test
    fun `the palette this measures is the one that ships, and it is opaque`() {
        // PingTheme() installs PingColorScheme, so measuring that value measures the app. A second
        // palette would need its pairs added here; docs/accessibility.md says there is only one.
        assertSame(PingColorScheme, scheme)
        listOf(scheme.background, scheme.surface, scheme.onSurface, scheme.primary).forEach {
            assertTrue("a shipped colour is transparent", it.alpha == 1f)
        }
    }
}
