package com.ping.app.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The breakpoint table and the cap it drives; phones must stay uncapped. */
class AdaptiveTest {
    @Test
    fun `window width follows the material breakpoints`() {
        assertEquals(WindowWidth.COMPACT, windowWidthOf(320))
        assertEquals(WindowWidth.COMPACT, windowWidthOf(599))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(600))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(839))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(840))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(1280))
    }

    @Test
    fun `compact content is unbounded so a phone is not capped`() {
        val cap = contentMaxWidth(WindowWidth.COMPACT)
        assertNull(cap)
        assertTrue((cap ?: Dp.Infinity) > 411.dp, "compact must not cap a 411dp phone")
    }

    @Test
    fun `wider classes cap wider, and every cap is finite`() {
        val medium = contentMaxWidth(WindowWidth.MEDIUM) ?: error("medium must be capped")
        val expanded = contentMaxWidth(WindowWidth.EXPANDED) ?: error("expanded must be capped")
        assertTrue(medium.value.isFinite() && expanded.value.isFinite())
        assertTrue(medium >= 600.dp, "medium must leave a 600dp window room to fill")
        assertTrue(expanded > medium, "expanded cap must not shrink below medium")
    }
}
