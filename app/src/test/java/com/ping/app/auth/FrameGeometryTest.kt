package com.ping.app.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The frame maths the landmarker depends on, checked without a device. */
class FrameGeometryTest {

    private fun assertClose(
        expected: Float,
        actual: Float,
    ) = assertTrue(kotlin.math.abs(expected - actual) < 1e-3f, "expected $expected but was $actual")

    /** Where the transform puts a point of the raw frame. */
    private fun FloatArray.map(
        x: Int,
        y: Int,
    ): Pair<Float, Float> = (this[0] * x + this[1] * y + this[2]) to (this[3] * x + this[4] * y + this[5])

    @Test
    fun `a quarter turn swaps the frame sides and a half turn does not`() {
        assertEquals(FrameGeometry.Size(100, 200), FrameGeometry.uprightSize(100, 200, 0))
        assertEquals(FrameGeometry.Size(100, 200), FrameGeometry.uprightSize(100, 200, 180))
        assertEquals(FrameGeometry.Size(200, 100), FrameGeometry.uprightSize(100, 200, 90))
        assertEquals(FrameGeometry.Size(200, 100), FrameGeometry.uprightSize(100, 200, 270))
        assertEquals(FrameGeometry.Size(100, 100), FrameGeometry.uprightSize(100, 100, 90))
        // Camera sensors report 0, 90, 180 or 270; anything else still lands in 0..359.
        assertEquals(FrameGeometry.Size(200, 100), FrameGeometry.uprightSize(100, 200, -90))
        assertEquals(FrameGeometry.Size(200, 100), FrameGeometry.uprightSize(100, 200, 450))
    }

    @Test
    fun `a buffer is reused only when both sides still match`() {
        assertTrue(FrameGeometry.reusable(640, 480, 640, 480))
        assertFalse(FrameGeometry.reusable(640, 480, 640, 481))
        assertFalse(FrameGeometry.reusable(640, 480, 641, 480))
        // A rotation change is a size change for a non-square frame: never reuse across it.
        val before = FrameGeometry.uprightSize(640, 480, 90)
        val after = FrameGeometry.uprightSize(640, 480, 0)
        assertFalse(FrameGeometry.reusable(before.width, before.height, after.width, after.height))
        assertFalse(FrameGeometry.reusable(null, null, 640, 480))
    }

    @Test
    fun `the transform mirrors x and lands every corner in a zero-based box`() {
        // 100x200 frame, no rotation: mirrored about the vertical axis, so x = 0 maps to x = 100.
        val m = FrameGeometry.transform(100, 200, 0)
        assertClose(-1f, m[0])
        assertClose(1f, m[4])
        assertClose(100f, m[2])
        assertClose(0f, m[5])

        for (rotation in intArrayOf(0, 90, 180, 270)) {
            val t = FrameGeometry.transform(100, 200, rotation)
            val size = FrameGeometry.uprightSize(100, 200, rotation)
            var maxX = 0f
            var maxY = 0f
            for (x in intArrayOf(0, 100)) {
                for (y in intArrayOf(0, 200)) {
                    val (px, py) = t.map(x, y)
                    assertTrue(px >= -0.5f && px <= size.width + 0.5f, "x $px out of ${size.width} at $rotation")
                    assertTrue(py >= -0.5f && py <= size.height + 0.5f, "y $py out of ${size.height} at $rotation")
                    maxX = maxOf(maxX, px)
                    maxY = maxOf(maxY, py)
                }
            }
            // The corners span the whole buffer: nothing is left undrawn, so no stale edge.
            assertClose(size.width.toFloat(), maxX)
            assertClose(size.height.toFloat(), maxY)
        }
    }

    @Test
    fun `mirroring can be turned off without changing the box`() {
        val mirrored = FrameGeometry.transform(100, 200, 180)
        val plain = FrameGeometry.transform(100, 200, 180, mirror = false)
        assertClose(1f, mirrored[0])
        assertClose(-1f, plain[0])
        // Both cover the same upright box; only the direction differs, never the buffer size.
        assertClose(FrameGeometry.uprightSize(100, 200, 180).width.toFloat(), mirrored.map(100, 200).first)
        assertClose(FrameGeometry.uprightSize(100, 200, 180).width.toFloat(), plain.map(100, 200).first + 100f)
        // Mirrored: raw x = 100 ends at 100; unmirrored: raw x = 0 starts there.
        assertClose(mirrored.map(100, 0).first, plain.map(0, 0).first)
    }
}
