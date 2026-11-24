package com.ping.app.service

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ping.app.model.ExchangeSession
import com.ping.app.room.RoomHubService
import com.ping.app.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Both foreground services, driven from the app's own process: start, live through a minute in the
 * background, and stop without leaving a notification or a running service behind. A service that
 * dies takes the test process with it, so this cannot pass by accident.
 */
@RunWith(AndroidJUnit4::class)
class ForegroundServiceTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        // Without this the service still starts but posts nothing, and the check proves less.
        val grant =
            InstrumentationRegistry
                .getInstrumentation()
                .uiAutomation
                .executeShellCommand("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        ParcelFileDescriptor.AutoCloseInputStream(grant).use { it.readBytes() }
    }

    @Test
    fun swapServiceHoldsThroughItsPairingWindowInTheBackgroundThenEndsItself() {
        withScreen { screen ->
            NearbyExchangeService.start(context, SWAP_GESTURE)
            await("swap service running") { running(NearbyExchangeService::class.java) }
            await("swap notification shown") { notified(SWAP_NOTIFICATION) }

            // Home screen: the activity stops, the service must not.
            screen.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(SWAP_BACKGROUND_MS)

            assertTrue("swap service died inside its pairing window", running(NearbyExchangeService::class.java))
            assertTrue("swap notification vanished inside its pairing window", notified(SWAP_NOTIFICATION))

            // The engine's own contract: the pairing window elapses, the screen is told, and the
            // service stops itself. A swap has no reason to outlive its window.
            await("swap service ends when the pairing window elapses", WINDOW_MS + 20_000) {
                !running(NearbyExchangeService::class.java)
            }
            await("swap notification cleared") { !notified(SWAP_NOTIFICATION) }
            assertEquals(
                "the window ended without telling the screen",
                ExchangeSession.State.NO_MATCH,
                NearbyExchangeService.session.value?.state,
            )
        }
    }

    @Test
    fun roomServiceSurvivesSixtySecondsInTheBackgroundAndStopsCleanly() {
        withScreen { screen ->
            RoomHubService.start(context)
            await("room service running") { running(RoomHubService::class.java) }
            await("room notification shown") { notified(ROOM_NOTIFICATION) }

            screen.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(ROOM_BACKGROUND_MS)

            assertTrue("room service died while backgrounded", running(RoomHubService::class.java))
            assertTrue("room notification vanished", notified(ROOM_NOTIFICATION))

            RoomHubService.stop(context)
            await("room service stopped") { !running(RoomHubService::class.java) }
            await("room notification cleared") { !notified(ROOM_NOTIFICATION) }
        }
    }

    /**
     * Launches the screen, runs [block], and closes the activity whatever happens.
     *
     * [ActivityScenario.close] itself throws `Current state was null unexpectedly` when the
     * activity is mid-transition — a system-driven recreation, not a fact about the services this
     * test proves — so the close is retried and never allowed to mask a passed assertion.
     */
    private fun withScreen(block: (ActivityScenario<MainActivity>) -> Unit) {
        val screen = ActivityScenario.launch(MainActivity::class.java)
        try {
            block(screen)
        } finally {
            repeat(5) { attempt ->
                if (runCatching { screen.close() }.isSuccess) return@withScreen
                Thread.sleep(250L * (attempt + 1))
            }
        }
    }

    /** Only the caller's own services are reported on API 26+, which is exactly what this checks. */
    @Suppress("DEPRECATION")
    private fun running(cls: Class<*>): Boolean =
        context
            .getSystemService(ActivityManager::class.java)
            .getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == cls.name }

    private fun notified(id: Int): Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id }

    private fun await(
        what: String,
        ms: Long = 10_000,
        cond: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            if (System.currentTimeMillis() > end) throw AssertionError("timed out waiting for $what")
            Thread.sleep(50)
        }
    }

    private companion object {
        const val SWAP_BACKGROUND_MS = 20_000L
        const val ROOM_BACKGROUND_MS = 60_000L
        const val SWAP_GESTURE = "FAA7"
        const val WINDOW_MS = NearbyExchangeService.WINDOW_SECONDS * 1000L
        const val SWAP_NOTIFICATION = 42
        const val ROOM_NOTIFICATION = 43
    }
}
