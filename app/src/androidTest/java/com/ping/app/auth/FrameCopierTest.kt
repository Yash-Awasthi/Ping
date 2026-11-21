package com.ping.app.auth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real pixels through [FrameCopier]: a reused buffer must never carry a stale edge of the previous
 * frame into the next one, whatever the rotation or resolution does between them.
 */
@RunWith(AndroidJUnit4::class)
@SmallTest
class FrameCopierTest {

    private fun frame(
        width: Int,
        height: Int,
        left: Int,
        right: Int,
    ): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
            val paint = Paint().apply { color = left }
            Canvas(bmp).drawRect(0f, 0f, width / 2f, height.toFloat(), paint)
            paint.color = right
            Canvas(bmp).drawRect(width / 2f, 0f, width.toFloat(), height.toFloat(), paint)
        }

    private fun pixels(bitmap: Bitmap): IntArray =
        IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        }

    private fun Bitmap.side(x: Int): Int = getPixel(x, height / 2)

    @Test
    fun a_reused_buffer_is_fully_redrawn_and_exactly_mirrored() {
        val copier = FrameCopier()
        // Two frames of the same size: the second must land in the very same buffer.
        val first = copier.upright(frame(64, 48, Color.RED, Color.BLUE), 0)
        val second = copier.upright(frame(64, 48, Color.GREEN, Color.YELLOW), 0)
        assertTrue("same size frames must reuse one buffer", first === second)
        assertEquals("the mirror puts the right half on the left", Color.YELLOW, second.side(1))
        assertEquals(Color.GREEN, second.side(62))
        // No pixel of the first frame survives anywhere in the reused buffer.
        val leftover = pixels(second).count { it == Color.RED || it == Color.BLUE }
        assertEquals("stale pixels from the previous frame", 0, leftover)
    }

    @Test
    fun a_quarter_turn_uses_a_swapped_buffer_and_drops_the_old_one() {
        val copier = FrameCopier()
        val upright = copier.upright(frame(64, 48, Color.RED, Color.BLUE), 0)
        assertEquals(64, upright.width)
        assertEquals(48, upright.height)

        // The same sensor frame, now reported as rotated 90: the buffer must be 48x64, not 64x48.
        val turned = copier.upright(frame(64, 48, Color.GREEN, Color.YELLOW), 90)
        assertNotEquals("a rotated frame must not reuse the old buffer", upright, turned)
        assertEquals(48, turned.width)
        assertEquals(64, turned.height)
        val stale = pixels(turned).count { it == Color.RED || it == Color.BLUE }
        assertEquals("stale pixels after a rotation change", 0, stale)
    }

    @Test
    fun a_resolution_change_allocates_a_new_buffer_of_the_new_size() {
        val copier = FrameCopier()
        copier.upright(frame(64, 48, Color.RED, Color.BLUE), 0)
        val wider = copier.upright(frame(96, 48, Color.GREEN, Color.YELLOW), 0)
        assertEquals(96, wider.width)
        assertEquals(48, wider.height)
        assertEquals(0, pixels(wider).count { it == Color.RED || it == Color.BLUE })
    }

    @Test
    fun the_same_frame_twice_hashes_the_same() {
        val copier = FrameCopier()
        val a = pixels(copier.upright(frame(32, 24, Color.RED, Color.BLUE), 0))
        val b = pixels(copier.upright(frame(32, 24, Color.RED, Color.BLUE), 0))
        assertArrayEquals("a reused buffer must reproduce the same frame", a, b)
    }
}
