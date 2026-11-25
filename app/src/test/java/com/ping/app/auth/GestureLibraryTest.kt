package com.ping.app.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The library is the browseable face of the gesture space: every named pose the matcher can tell
 * apart, each with a one-frame demo, and the three filters the plan asks for.
 */
class GestureLibraryTest {

    @Test
    fun `the library holds around forty named poses`() {
        assertTrue(GestureLibrary.poses.size >= 40, "only ${GestureLibrary.poses.size} poses")
    }

    @Test
    fun `every pose has a unique id, a demo frame and a name`() {
        val ids = GestureLibrary.poses.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "duplicate pose ids")
        GestureLibrary.poses.forEach { pose ->
            assertTrue(pose.emoji.isNotBlank(), "${pose.id} has no demo frame")
            assertTrue(pose.name != 0, "${pose.id} has no name")
        }
    }

    @Test
    fun `one-hand, two-hand and motion are all browseable`() {
        PoseKind.entries.forEach { kind ->
            assertTrue(GestureLibrary.browse(kind).isNotEmpty(), "no poses for $kind")
        }
    }

    @Test
    fun `browse filters and never mixes kinds`() {
        assertEquals(GestureLibrary.poses, GestureLibrary.browse(null))
        PoseKind.entries.forEach { kind ->
            assertTrue(GestureLibrary.browse(kind).all { it.kind == kind }, "$kind filter mixed kinds")
        }
        val split = PoseKind.entries.sumOf { GestureLibrary.browse(it).size }
        assertEquals(GestureLibrary.poses.size, split, "filters do not cover every pose exactly once")
    }

    @Test
    fun `motions come with a motion name and two-hand poses need both hands`() {
        val motions = GestureLibrary.browse(PoseKind.MOTION).map { it.id }
        assertTrue("wave" in motions && "circle_cw" in motions && "swipe_left" in motions, motions.toString())
        val both = GestureLibrary.browse(PoseKind.TWO_HAND).map { it.id }
        assertTrue("clap" in both && "handshake" in both, both.toString())
    }
}
