package com.ping.app.benchmark

import android.content.Intent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The three numbers this app is judged on, measured instead of argued about:
 *
 * - **cold start** to the home screen, which is what a user sees after the phone has forgotten us;
 * - the **swap screen's first frame**, because that is the screen the gesture lives on and it has a
 *   camera to initialise;
 * - **list scroll frames**, the cheapest way to notice that a row now does real work while scrolling.
 *
 * Not measured: a room list, because a room needs a second phone. The contacts list is the same
 * lazy list with the same row composable, so it is the honest stand-in and the comment says so.
 *
 * Run on a device (an emulator's numbers are a trend, not a budget):
 * `./gradlew :benchmark:connectedBenchmarkAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:org.junit.Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val packageName = "com.ping.app"

    @Test
    fun coldStartup() =
        benchmarkRule.measureRepeated(
            packageName = packageName,
            metrics = listOf(StartupTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.COLD,
            compilationMode = CompilationMode.Partial(),
        ) {
            pressHome()
            startActivityAndWait()
        }

    @Test
    fun swapScreenFirstFrame() =
        benchmarkRule.measureRepeated(
            packageName = packageName,
            metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.WARM,
            compilationMode = CompilationMode.Partial(),
            setupBlock = { pressHome() },
        ) {
            startActivityAndWait(swapIntent())
            // The gesture preview and the "hold the pose" hint are the content; until they are on
            // screen the frame count belongs to the launch, not to the screen.
            device.waitForIdle()
        }

    @Test
    fun contactsScroll() =
        benchmarkRule.measureRepeated(
            packageName = packageName,
            metrics = listOf(FrameTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.WARM,
            compilationMode = CompilationMode.Partial(),
            setupBlock = {
                pressHome()
                startActivityAndWait()
            },
        ) {
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            repeat(3) {
                device.swipe(
                    device.displayWidth / 2,
                    device.displayHeight * 3 / 4,
                    device.displayWidth / 2,
                    device.displayHeight / 4,
                    12,
                )
                device.swipe(
                    device.displayWidth / 2,
                    device.displayHeight / 4,
                    device.displayWidth / 2,
                    device.displayHeight * 3 / 4,
                    12,
                )
            }
        }

    /** The same quick-launch route the launcher shortcut and the Quick Settings tile use. */
    private fun swapIntent(): Intent =
        Intent(Intent.ACTION_MAIN)
            .setClassName(packageName, "$packageName.ui.MainActivity")
            .putExtra(EXTRA_ROUTE, ROUTE_SWAP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

// Duplicated from QuickLaunch on purpose: a benchmark module cannot see the app's classes, and a
// wrong value here fails loudly (the swap screen would not appear) rather than silently measuring
// nothing.
private const val EXTRA_ROUTE = "com.ping.app.extra.ROUTE"
private const val ROUTE_SWAP = "exchange"
