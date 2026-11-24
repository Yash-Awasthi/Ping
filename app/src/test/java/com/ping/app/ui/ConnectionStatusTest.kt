package com.ping.app.ui

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.ping.app.ui.theme.reducedMotionFrom
import com.ping.app.ui.theme.reducedMotionOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The status indicator has one table (label, glyph, tint) and one loop (stopped by the animator
 * scale). Both are asserted directly: a duplicate label would otherwise only show up as a screen
 * reader reading a different word than the eye.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConnectionStatusTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `every state has one label, one glyph and one tint`() {
        assertEquals(
            "a state without a style would crash the indicator",
            ConnectionState.entries.size,
            statusStyles.size,
        )
        val labels = mutableSetOf<Int>()
        ConnectionState.entries.forEach { state ->
            val style = styleOf(state)
            assertNotNull("$state has no label", style.label)
            assertTrue("$state has an empty glyph", style.glyph.isNotBlank())
            assertTrue("$state reuses another state's label", labels.add(style.label))
            assertTrue(
                "$state resolves to a blank label",
                context.getString(style.label).isNotBlank(),
            )
        }
    }

    @Test
    fun `the animator scale at zero is reduced motion`() {
        assertTrue("scale 0 must stop the loop", reducedMotionFrom(0f))
        assertFalse(reducedMotionFrom(0.5f))
        assertFalse(reducedMotionFrom(1f))
    }

    @Test
    fun `the setting is read through the resolver, not hard-coded`() {
        val resolver = context.contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(reducedMotionOf(resolver))
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertFalse(reducedMotionOf(resolver))
    }

    @Test
    fun `reduced motion holds every state still`() {
        ConnectionState.entries.forEach { state ->
            assertEquals(
                "$state still animates",
                StatusFrame(1f, 0f, 360f),
                statusFrame(state, reducedMotion = true, phase = 0.7f),
            )
        }
    }

    @Test
    fun `only scanning pulses and only connecting sweeps`() {
        val scanning = statusFrame(ConnectionState.SCANNING, reducedMotion = false, phase = 0.5f)
        assertEquals(1f, scanning.scale, 0.001f)
        assertEquals(0f, scanning.rotation, 0.001f)
        assertEquals(360f, scanning.sweep, 0.001f)
        assertEquals(
            0.8f,
            statusFrame(ConnectionState.SCANNING, reducedMotion = false, phase = 0f).scale,
            0.001f,
        )
        assertEquals(
            1.2f,
            statusFrame(ConnectionState.SCANNING, reducedMotion = false, phase = 1f).scale,
            0.001f,
        )

        val connecting = statusFrame(ConnectionState.CONNECTING, reducedMotion = false, phase = 0.25f)
        assertEquals(1f, connecting.scale, 0.001f)
        assertEquals(90f, connecting.rotation, 0.001f)
        assertEquals(90f, connecting.sweep, 0.001f)

        listOf(ConnectionState.PAIRED, ConnectionState.ERROR, ConnectionState.IDLE).forEach { state ->
            assertEquals(
                "$state pulses without a loop",
                StatusFrame(1f, 0f, 360f),
                statusFrame(state, reducedMotion = false, phase = 0.6f),
            )
        }
    }

    @Test
    fun `no screen names a status itself`() {
        val root = File("src/main/java")
        assertTrue("source tree not found from ${File(".").absolutePath}", root.isDirectory)
        val indicator = "ui/ConnectionStatusIndicator.kt"
        val offenders =
            root
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .filterNot { it.invariantSeparatorsPath.endsWith(indicator) }
                .flatMap { file ->
                    file
                        .readLines()
                        .withIndex()
                        .filter { (_, line) -> line.contains("R.string.indicator_") }
                        .map { (index, _) -> "${file.path}:${index + 1}" }
                }.toList()
        assertTrue(
            "status labels live in ConnectionStatusIndicator.statusStyles, not in a screen:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
