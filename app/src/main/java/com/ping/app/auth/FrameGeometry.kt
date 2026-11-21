package com.ping.app.auth

/**
 * Geometry of the frame the gesture landmarker sees: the camera frame turned upright and mirrored
 * like the preview, so "up" and "right" mean what the user sees on any phone.
 *
 * Pure Kotlin on purpose — no Bitmap, Matrix or ImageProxy — so the maths and the buffer-reuse rule
 * can be checked off-device. [FrameCopier] applies it to real pixels.
 */
internal object FrameGeometry {

    /** A frame size. */
    data class Size(
        val width: Int,
        val height: Int,
    )

    /** Size of the frame once [rotationDegrees], a multiple of 90, is applied. */
    fun uprightSize(
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ): Size {
        val quarter = ((rotationDegrees % 360) + 360) % 360
        return if (quarter == 90 || quarter == 270) Size(height, width) else Size(width, height)
    }

    /**
     * Can a bitmap allocated for [currentWidth]x[currentHeight] take a frame of [width]x[height]?
     * Only when both sides match exactly: a reused buffer of the wrong size is how a stale edge of
     * the previous frame ends up in the next one.
     */
    fun reusable(
        currentWidth: Int?,
        currentHeight: Int?,
        width: Int,
        height: Int,
    ): Boolean = currentWidth == width && currentHeight == height

    /**
     * The affine transform as 3x3 row-major floats, for `Matrix.setValues`: mirror about the vertical
     * axis after rotating by [rotationDegrees] clockwise, then move the result to a 0-based box of
     * [uprightSize]. Matches what the preview shows, so a mirrored gesture reads the same everywhere.
     */
    fun transform(
        width: Int,
        height: Int,
        rotationDegrees: Int,
        mirror: Boolean = true,
    ): FloatArray {
        val rad = Math.toRadians((((rotationDegrees % 360) + 360) % 360).toDouble())
        // Android's y axis points down, so these are the standard cos/sin terms seen as clockwise.
        val cos = Math.round(Math.cos(rad) * 1_000_000) / 1_000_000.0
        val sin = Math.round(Math.sin(rad) * 1_000_000) / 1_000_000.0
        val sx = if (mirror) -1.0 else 1.0
        // Mirrored-then-rotated: postScale after postRotate in Android multiplies on the left.
        val a = sx * cos
        val b = -sx * sin
        val c = sin
        val d = cos
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        for (x in doubleArrayOf(0.0, width.toDouble())) {
            for (y in doubleArrayOf(0.0, height.toDouble())) {
                minX = minOf(minX, a * x + b * y)
                minY = minOf(minY, c * x + d * y)
            }
        }
        return floatArrayOf(
            a.toFloat(),
            b.toFloat(),
            (-minX).toFloat(),
            c.toFloat(),
            d.toFloat(),
            (-minY).toFloat(),
            0f,
            0f,
            1f,
        )
    }
}
