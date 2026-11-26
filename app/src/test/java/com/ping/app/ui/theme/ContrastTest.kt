package com.ping.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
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
 * text and non-text UI. The pairs below are the ones the theme actually pairs: a colour scheme that
 * looks fine in a mock can still fail on the one label that matters.
 *
 * Both shipped schemes are measured with the same floors. The status tokens are per scheme because
 * a green tuned for the dark card is 1.60:1 on the light one; the screen accents in
 * [PingAccents] are the same colours the screens now read, so what ships is what is measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContrastTest {
    private data class Palette(
        val name: String,
        val scheme: ColorScheme,
        val accents: PingAccents,
    )

    private val palettes =
        listOf(
            Palette("dark", PingColorScheme, PingDarkAccents),
            Palette("light", PingLightColorScheme, PingLightAccents),
        )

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
    fun `body text pairs clear 4_5 to 1 in both schemes`() {
        palettes.forEach { palette ->
            val s = palette.scheme
            val tag = "${palette.name} "
            assertRatio("${tag}onBackground/background", s.onBackground, s.background, 4.5)
            assertRatio("${tag}onSurface/surface", s.onSurface, s.surface, 4.5)
            assertRatio("${tag}onSurfaceVariant/surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, 4.5)
            assertRatio("${tag}onSurfaceVariant/surface", s.onSurfaceVariant, s.surface, 4.5)
            assertRatio("${tag}onPrimary/primary", s.onPrimary, s.primary, 4.5)
            assertRatio("${tag}onSecondary/secondary", s.onSecondary, s.secondary, 4.5)
            assertRatio("${tag}onError/error", s.onError, s.error, 4.5)
            assertRatio(
                "${tag}onPrimaryContainer/primaryContainer",
                s.onPrimaryContainer,
                s.primaryContainer,
                4.5,
            )
            assertRatio(
                "${tag}onSecondaryContainer/secondaryContainer",
                s.onSecondaryContainer,
                s.secondaryContainer,
                4.5,
            )
        }
    }

    @Test
    fun `status colours on the card surface clear 4_5 to 1 in both schemes`() {
        // The error and success pills sit on the card, not on the background: that is the pair a
        // failed transfer or a present student actually uses.
        palettes.forEach { palette ->
            val s = palette.scheme
            val tag = "${palette.name} "
            assertRatio("${tag}error on card", s.error, s.surfaceVariant, 4.5)
            assertRatio("${tag}success on card", palette.accents.success, s.surfaceVariant, 4.5)
            // The brand violet is a fill and an icon tint, never body text: 3:1 is the floor it has
            // to clear, and if a label is ever coloured with it this assertion is the thing to
            // change.
            assertRatio("${tag}primary on card (icon/graphic only)", s.primary, s.surfaceVariant, 3.0)
            assertRatio("${tag}secondary on card", s.secondary, s.surfaceVariant, 4.5)
        }
    }

    @Test
    fun `screen accent text clears 4_5 to 1 in both schemes`() {
        // Home labels, contact rows and roll-call rows colour text with these tokens directly, on
        // both the background and a card, so both pairs are measured.
        palettes.forEach { palette ->
            val s = palette.scheme
            val accents = palette.accents
            listOf(
                "accent" to accents.accent,
                "success" to accents.success,
                "error" to accents.error,
                "warning" to accents.warning,
            ).forEach { (name, colour) ->
                assertRatio("${palette.name} $name on background", colour, s.background, 4.5)
                assertRatio("${palette.name} $name on card", colour, s.surfaceVariant, 4.5)
            }
        }
    }

    @Test
    fun `connection graphics clear 3 to 1 and the magenta icon tint too`() {
        palettes.forEach { palette ->
            val s = palette.scheme
            val accents = palette.accents
            listOf(
                "scanning" to accents.scanning,
                "connecting" to accents.connecting,
                "paired" to accents.paired,
                "idle" to accents.idle,
                "magenta" to accents.magenta,
            ).forEach { (name, colour) ->
                assertRatio("${palette.name} $name on background", colour, s.background, 3.0)
                assertRatio("${palette.name} $name on card", colour, s.surfaceVariant, 3.0)
            }
        }
    }

    @Test
    fun `file-kind labels clear 4_5 to 1 in both schemes`() {
        // FileBadge prints an 11sp extension in the kind colour on a 20% tint of that same colour,
        // so the card is the closest opaque pair and the text floor applies.
        palettes.forEach { palette ->
            val s = palette.scheme
            val accents = palette.accents
            listOf(
                "fileImage" to accents.fileImage,
                "fileAudio" to accents.fileAudio,
                "fileVideo" to accents.fileVideo,
                "fileDocument" to accents.fileDocument,
                "fileArchive" to accents.fileArchive,
                "fileUnknown" to accents.fileUnknown,
            ).forEach { (name, colour) ->
                assertRatio("${palette.name} $name on background", colour, s.background, 4.5)
                assertRatio("${palette.name} $name on card", colour, s.surfaceVariant, 4.5)
            }
        }
    }

    @Test
    fun `seat fills carry their own text colour at 4_5 to 1 in both schemes`() {
        palettes.forEach { palette ->
            val a = palette.accents
            assertRatio("${palette.name} onSuccessFill/successFill", a.onSuccessFill, a.successFill, 4.5)
            assertRatio("${palette.name} onErrorFill/errorFill", a.onErrorFill, a.errorFill, 4.5)
        }
    }

    @Test
    fun `large text and outlines clear 3 to 1 in both schemes`() {
        palettes.forEach { palette ->
            val s = palette.scheme
            val tag = "${palette.name} "
            assertRatio("${tag}outline/background", s.outline, s.background, 3.0)
            assertRatio("${tag}outline/surfaceVariant", s.outline, s.surfaceVariant, 3.0)
            assertRatio("${tag}secondary/background (hero large text)", s.secondary, s.background, 3.0)
        }
    }

    @Test
    fun `the palettes this measures are the ones that ship, and both are opaque`() {
        // PingTheme() defaults to dark and non-dynamic; MainActivity asks for the system theme. The
        // pure selector is asserted by reference so neither scheme can drift away from what ships.
        assertSame(PingColorScheme, pingColourScheme(darkTheme = true, dynamicBase = null))
        assertSame(PingLightColorScheme, pingColourScheme(darkTheme = false, dynamicBase = null))
        palettes.forEach { palette ->
            listOf(palette.scheme.background, palette.scheme.surface, palette.scheme.onSurface, palette.scheme.primary)
                .forEach {
                    assertTrue("${palette.name}: a shipped colour is transparent", it.alpha == 1f)
                }
        }
    }

    @Test
    fun `brandScheme pins the brand accents and derives legible on-colours for both bases`() {
        listOf(
            Triple("dark", PingColorScheme, PingDarkAccents),
            Triple("light", PingLightColorScheme, PingLightAccents),
        ).forEach { (name, base, accents) ->
            val branded = brandScheme(base)
            assertEquals("$name primary", PingViolet, branded.primary)
            assertEquals("$name secondary", accents.accent, branded.secondary)
            assertEquals("$name tertiary", PingMagenta, branded.tertiary)
            assertEquals("$name error", accents.error, branded.error)
            assertEquals("$name keeps the system background", base.background, branded.background)
            assertEquals("$name keeps the system surface", base.surface, branded.surface)
            assertEquals("$name keeps the system onSurface", base.onSurface, branded.onSurface)

            val pairs =
                listOf(
                    "onPrimary/primary" to (branded.onPrimary to branded.primary),
                    "onSecondary/secondary" to (branded.onSecondary to branded.secondary),
                    "onTertiary/tertiary" to (branded.onTertiary to branded.tertiary),
                    "onError/error" to (branded.onError to branded.error),
                    "onPrimaryContainer/primaryContainer" to
                        (branded.onPrimaryContainer to branded.primaryContainer),
                    "onSecondaryContainer/secondaryContainer" to
                        (branded.onSecondaryContainer to branded.secondaryContainer),
                    "onTertiaryContainer/tertiaryContainer" to
                        (branded.onTertiaryContainer to branded.tertiaryContainer),
                    "onErrorContainer/errorContainer" to
                        (branded.onErrorContainer to branded.errorContainer),
                )
            pairs.forEach { (what, pair) ->
                assertRatio("$name dynamic $what", pair.first, pair.second, 4.5)
            }
        }
    }
}
