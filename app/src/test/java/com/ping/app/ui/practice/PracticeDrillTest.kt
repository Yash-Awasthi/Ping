package com.ping.app.ui.practice

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PracticeDrillTest {
    private val fist = DrillTarget("fist", "Fist")
    private val custom = DrillTarget("custom:Grip", "Grip", listOf("F1A0", "F2A1"))

    @Test
    fun `no attempt before a target is chosen and the drill is started`() {
        val drill = PracticeDrill()

        assertNull(drill.onLocked("F0A0", "Fist"))
        assertFalse(drill.start())
        assertNull(drill.onLocked("F0A0", "Fist"))
        assertEquals(0, drill.recorded)
    }

    @Test
    fun `a named pose is calibrated by the first lock and then compared by code`() {
        val drill = PracticeDrill()
        drill.choose(fist)
        assertTrue(drill.start())

        val first = drill.onLocked("F0A0", "Fist")
        assertTrue(first?.accepted == true)
        assertEquals("fist", first?.expected)
        assertEquals("fist", first?.actual)
        assertEquals("Fist", first?.expectedLabel)

        val same = drill.onLocked("F0A0", "Fist")
        assertTrue(same?.accepted == true)

        val wrong = drill.onLocked("F2A1", "Peace up")
        assertFalse(wrong?.accepted == true)
        assertEquals("fist", wrong?.expected)
        assertEquals("F2A1", wrong?.actual)
        assertEquals("Peace up", wrong?.actualLabel)
        assertEquals(3, drill.recorded)
    }

    @Test
    fun `a saved gesture passes on any of its step codes and misses another pose`() {
        val drill = PracticeDrill()
        drill.choose(custom)
        drill.start()

        assertTrue(drill.onLocked("F1A0", "Grip")?.accepted == true)
        assertTrue(drill.onLocked("F2A1", "Grip")?.accepted == true)
        val miss = drill.onLocked("F3A0", "Rock on")
        assertFalse(miss?.accepted == true)
        assertEquals("custom:Grip", miss?.expected)
        assertEquals("F3A0", miss?.actual)
        assertEquals(3, drill.recorded)
    }

    @Test
    fun `stopping ends recording and starting again resets the count`() {
        val drill = PracticeDrill()
        drill.choose(fist)
        drill.start()
        drill.onLocked("F0A0", "Fist")
        drill.stop()

        assertNull(drill.onLocked("F0A0", "Fist"))
        assertEquals(1, drill.recorded)

        assertTrue(drill.start())
        assertEquals(0, drill.recorded)
        drill.onLocked("F0A0", "Fist")
        assertEquals(1, drill.recorded)
    }

    @Test
    fun `each locked pose makes exactly one attempt`() {
        val drill = PracticeDrill()
        drill.choose(fist)
        drill.start()

        repeat(5) { drill.onLocked("F0A0", "Fist") }

        assertEquals(5, drill.recorded)
    }

    @Test
    fun `the matrix built from drill attempts reports the worst pair`() {
        val drill = PracticeDrill()
        drill.choose(fist)
        drill.start()
        drill.onLocked("F0A0", "Fist")

        val attempts =
            listOfNotNull(
                drill.onLocked("F2A1", "Peace up"),
                drill.onLocked("F2A1", "Peace up"),
                drill.onLocked("F4A0", "Open palm"),
            )
        val known = attempts.flatMap { listOf(it.expected, it.actual) }.toSet()
        val matrix = ConfusionMatrix.from(attempts, known)

        assertEquals(ConfusedPair("fist", "F2A1", 2), matrix.worstPairs(1).single())
        assertEquals(3, matrix.perGesture.single().attempts)
        assertEquals(0, matrix.perGesture.single().passes)
    }
}
