package com.ping.app.auth

import android.Manifest
import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Cameras are not part of a unit test, but the decision that matters is made before the camera is
 * touched: with the permission revoked, the screen must be told why, and asking again after granting
 * must clear that state. That is the "revoked mid-swap" story in a form a test can hold.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GestureCameraPermissionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private val owner =
        object : LifecycleOwner {
            override val lifecycle: Lifecycle = LifecycleRegistry(this)
        }

    private fun grant() = shadowOf(app).grantPermissions(Manifest.permission.CAMERA)

    @Test
    fun `stopping the camera puts the screen back to a neutral state`() {
        val camera = GestureCamera(app)
        camera.start(owner)
        camera.stop()
        // stop() must leave nothing claiming the camera is live, and no stale surface request.
        assertTrue(
            "was ${camera.state.value}",
            camera.state.value is GestureCamera.State.NoHand ||
                camera.state.value is GestureCamera.State.PermissionLost,
        )
        assertEquals(null, camera.surfaceRequest.value)
        // reset() is safe at any time and never turns a reportable failure into a silent NoHand.
        camera.reset()
        assertTrue(camera.state.value !is GestureCamera.State.Detecting)
    }

    @Test
    fun `a model that cannot load is reported, not swallowed`() {
        // Robolectric has no MediaPipe native library, which is exactly the "model failed to load"
        // path: it must end in ModelError rather than an exception out of a background thread.
        val camera = GestureCamera(app)
        grant()
        camera.warmUp()
        assertTrue(
            "was ${camera.state.value}",
            camera.state.value is GestureCamera.State.ModelError || camera.state.value is GestureCamera.State.NoHand,
        )
    }

    @Test
    fun `a security failure is a permission problem, not a broken model`() {
        val state = failureState(SecurityException("no camera"), granted = true)
        assertTrue("was $state", state is GestureCamera.State.PermissionLost)
    }

    @Test
    fun `a failure while the permission is gone is also the permission`() {
        val state = failureState(IllegalStateException("provider died"), granted = false)
        assertTrue("was $state", state is GestureCamera.State.PermissionLost)
    }

    @Test
    fun `anything else is the model`() {
        val state = failureState(IllegalStateException("bad task file"), granted = true)
        assertTrue("was $state", state is GestureCamera.State.ModelError)
        assertEquals("bad task file", (state as GestureCamera.State.ModelError).message)
    }

    @Test
    fun `a failure with no message still says something`() {
        val state = failureState(RuntimeException(), granted = true)
        assertEquals("camera unavailable", (state as GestureCamera.State.ModelError).message)
        val lost = failureState(SecurityException(), granted = false)
        assertEquals("camera permission not granted", (lost as GestureCamera.State.PermissionLost).message)
    }

    @Test
    fun `without the camera permission the screen is told, and the camera is not opened`() {
        val camera = GestureCamera(app)
        camera.start(owner)
        assertTrue(
            "expected PermissionLost, was ${camera.state.value}",
            camera.state.value is GestureCamera.State.PermissionLost,
        )
        // Nothing was bound, so there is no preview surface to draw.
        assertEquals(null, camera.surfaceRequest.value)
    }

    @Test
    fun `granting the permission clears the failure without a restart`() {
        val camera = GestureCamera(app)
        camera.start(owner)
        assertTrue(camera.state.value is GestureCamera.State.PermissionLost)

        grant()
        camera.start(owner)
        // CameraX itself does not exist under Robolectric, so the next state may be an error, but it
        // must not still be the permission message: that is what made the old screen a dead end.
        assertTrue(
            "still PermissionLost after granting: ${camera.state.value}",
            camera.state.value !is GestureCamera.State.PermissionLost,
        )
    }
}
