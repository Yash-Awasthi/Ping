package com.ping.app.auth

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The gesture classifier is the product, and every MediaPipe bump risks two things the JVM tests
 * cannot see: the native library for this ABI, and whether this version can still read the
 * `hand_landmarker.task` file the build pins by SHA-256. Both are checked here, on a device, with the
 * same options production uses.
 *
 * The bitmap has no hand in it on purpose: the assertion is that the pipeline loads, runs and returns
 * a result, not that a synthetic picture is recognised. A real hand would only make the test slower
 * and dependent on a photo nobody can review.
 */
@RunWith(AndroidJUnit4::class)
class HandLandmarkerTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * MediaPipe's prebuilt JNI links against `aligned_alloc`, which libc only exports from API 28,
     * so on the play flavour's API 26 floor the library cannot load at all; production catches that
     * and reports `ModelError` instead of crashing. Below 28 there is no pipeline to exercise.
     */
    @Before
    fun needsAlignedAlloc() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
    }

    private fun landmarker(mode: RunningMode): HandLandmarker {
        val builder =
            HandLandmarker.HandLandmarkerOptions
                .builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                .setRunningMode(mode)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.6f)
                .setMinHandPresenceConfidence(0.6f)
                .setMinTrackingConfidence(0.6f)
        // LIVE_STREAM refuses to be built without a listener, which is why production sets `onResult`.
        if (mode == RunningMode.LIVE_STREAM) {
            builder.setResultListener { _, _ -> }
            builder.setErrorListener { }
        }
        return HandLandmarker.createFromOptions(context, builder.build())
    }

    @Test
    fun theModelLoadsAndRunsInImageMode() {
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }

        landmarker(RunningMode.IMAGE).use { detector ->
            val result = detector.detect(BitmapImageBuilder(bitmap).build())
            assertNotNull("inference returned nothing", result)
            assertEquals("a grey square is not a hand", 0, result.landmarks().size)
            assertTrue("more than the two hands asked for", result.landmarks().size <= 2)
        }
    }

    @Test
    fun theModelLoadsInLiveStreamModeAsProductionUseIt() {
        // Production runs LIVE_STREAM; creating it in that mode is what wires the listeners, and a
        // library change that renames or reorders them fails here rather than on a phone at a swap.
        landmarker(RunningMode.LIVE_STREAM).use { detector ->
            assertNotNull(detector)
        }
    }

    private companion object {
        /** The same asset name production loads; the build task pins its SHA-256. */
        const val MODEL = "hand_landmarker.task"
    }
}
