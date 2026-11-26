package com.ping.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Dynamic colour is the system's palette with the brand pinned on top. These are pure value tests:
 * no composition, no Activity, just the scheme the selector returns and the on-colours it derives.
 *
 * The hostile scheme uses mid-grey neutrals because that is the band where neither the ink token
 * nor white reaches 4.5:1, so it proves the fallback instead of assuming a friendly system palette.
 */
class DynamicColourTest {
    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val s = v.toDouble()
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    private fun ratio(
        a: Color,
        b: Color,
    ): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun assertFloor(
        what: String,
        fg: Color,
        bg: Color,
    ) {
        val r = ratio(fg, bg)
        assertTrue("$what: ${"%.2f".format(r)}:1, needs 4.5:1", r >= 4.5)
    }

    /** System neutrals a Material You device could plausibly emit, including the awkward greys. */
    private fun hostile(base: ColorScheme): ColorScheme =
        base.copy(
            background = Color(0xFF777777),
            surface = Color(0xFF808080),
            surfaceVariant = Color(0xFF777777),
            onBackground = Color(0xFF000000),
            onSurface = Color(0xFF000000),
            onSurfaceVariant = Color(0xFF000000),
            outline = Color(0xFF808080),
            primaryContainer = Color(0xFF777777),
            onPrimaryContainer = Color(0xFF777777),
            secondaryContainer = Color(0xFF808080),
            onSecondaryContainer = Color(0xFF808080),
            tertiaryContainer = Color(0xFF777777),
            onTertiaryContainer = Color(0xFF777777),
            errorContainer = Color(0xFF808080),
            onErrorContainer = Color(0xFF808080),
        )

    @Test
    fun `readableOn picks ink or white and always clears the floor`() {
        // The brand accents all take the ink token: white on the violet is 4.23:1.
        assertEquals(Ink, readableOn(PingViolet))
        assertEquals(Ink, readableOn(PingCyan))
        assertEquals(Ink, readableOn(PingMagenta))
        assertEquals(Ink, readableOn(ErrorRed))

        // #777777 is the band where ink is 4.40:1 and white is 4.48:1: both fail, so the fallback
        // has to be black (4.69:1) rather than the better of the two.
        listOf(
            Color(0xFF777777),
            Color(0xFF808080),
            Color(0xFF6B6B6B),
            Color(0xFF8B5CF6),
            Color(0xFF22E5FF),
            Color(0xFFD946EF),
            Color(0xFFFF6B8A),
        ).forEach { background ->
            assertFloor("readableOn($background)", readableOn(background), background)
        }
    }

    @Test
    fun `brandScheme keeps the brand on hostile neutrals`() {
        listOf("dark base" to hostile(darkColorScheme()), "light base" to hostile(lightColorScheme()))
            .forEach { (name, base) ->
                val branded = brandScheme(base)
                assertEquals("$name primary", PingViolet, branded.primary)
                assertEquals("$name secondary", PingCyan, branded.secondary)
                assertEquals("$name tertiary", PingMagenta, branded.tertiary)
                assertEquals("$name error", ErrorRed, branded.error)

                // Material You has to remain visible: the neutrals are the system's, untouched.
                assertEquals("$name background kept", base.background, branded.background)
                assertEquals("$name surface kept", base.surface, branded.surface)
                assertEquals("$name surfaceVariant kept", base.surfaceVariant, branded.surfaceVariant)
                assertEquals("$name outline kept", base.outline, branded.outline)
                assertEquals("$name onBackground kept", base.onBackground, branded.onBackground)
                assertEquals("$name onSurface kept", base.onSurface, branded.onSurface)
                assertEquals("$name onSurfaceVariant kept", base.onSurfaceVariant, branded.onSurfaceVariant)

                assertFloor("$name onPrimary", branded.onPrimary, branded.primary)
                assertFloor("$name onSecondary", branded.onSecondary, branded.secondary)
                assertFloor("$name onTertiary", branded.onTertiary, branded.tertiary)
                assertFloor("$name onError", branded.onError, branded.error)
                assertFloor(
                    "$name onPrimaryContainer",
                    branded.onPrimaryContainer,
                    branded.primaryContainer,
                )
                assertFloor(
                    "$name onSecondaryContainer",
                    branded.onSecondaryContainer,
                    branded.secondaryContainer,
                )
                assertFloor(
                    "$name onTertiaryContainer",
                    branded.onTertiaryContainer,
                    branded.tertiaryContainer,
                )
                assertFloor(
                    "$name onErrorContainer",
                    branded.onErrorContainer,
                    branded.errorContainer,
                )
            }
    }

    @Test
    fun `without dynamic colour the selector returns the shipped brand schemes`() {
        assertSame(PingColorScheme, pingColourScheme(darkTheme = true, dynamicBase = null))
        assertSame(PingLightColorScheme, pingColourScheme(darkTheme = false, dynamicBase = null))
    }

    @Test
    fun `with a dynamic base the selector brands it and keeps its neutrals`() {
        val base = darkColorScheme()
        val chosen = pingColourScheme(darkTheme = true, dynamicBase = base)
        assertEquals(PingViolet, chosen.primary)
        assertEquals(ErrorRed, chosen.error)
        assertEquals(base.background, chosen.background)
    }

    @Test
    fun `a light dynamic base gets the light accent set, not the dark one`() {
        // The dark cyan is 1.4:1 on a white surface: the accent set has to follow the base, not the
        // caller's darkTheme flag.
        val chosen = pingColourScheme(darkTheme = false, dynamicBase = lightColorScheme())
        assertEquals(PingLightAccents.accent, chosen.secondary)
        assertEquals(PingLightAccents.error, chosen.error)
        assertEquals(PingViolet, chosen.primary)
    }
}
