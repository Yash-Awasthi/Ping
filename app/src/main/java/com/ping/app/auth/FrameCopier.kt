package com.ping.app.auth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap

/**
 * Turns camera frames upright into reused bitmaps, so a 30 fps analysis loop does not allocate one
 * bitmap per frame. The landmarker copies the pixels before returning, so the buffers may be reused
 * for the next frame; [FrameGeometry] holds the maths and the reuse rule so both are testable.
 */
internal class FrameCopier {

    private var rawFrame: Bitmap? = null
    private var uprightFrame: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** A bitmap sized for a [width]x[height] camera frame, reused when the size is unchanged. */
    fun rawBuffer(
        width: Int,
        height: Int,
    ): Bitmap {
        val old = rawFrame
        return if (FrameGeometry.reusable(old?.width, old?.height, width, height)) {
            old!!
        } else {
            createBitmap(width, height).also { rawFrame = it }
        }
    }

    /** [raw] mirrored and turned upright by [rotationDegrees], into a reused buffer. */
    fun upright(
        raw: Bitmap,
        rotationDegrees: Int,
    ): Bitmap {
        val size = FrameGeometry.uprightSize(raw.width, raw.height, rotationDegrees)
        val old = uprightFrame
        val out =
            if (FrameGeometry.reusable(old?.width, old?.height, size.width, size.height)) {
                old!!
            } else {
                createBitmap(size.width, size.height).also { uprightFrame = it }
            }
        val matrix =
            Matrix().apply {
                setValues(FrameGeometry.transform(raw.width, raw.height, rotationDegrees))
            }
        // Every pixel is drawn on every frame: the matrix covers the whole buffer, so no stale edge.
        Canvas(out).drawBitmap(raw, matrix, paint)
        return out
    }
}
