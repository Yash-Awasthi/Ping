package com.ping.app.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records what the app does in its first seconds and asks Android to compile exactly that.
 *
 * Only startup work belongs in a baseline profile: the profile is applied at install and is shared
 * by every user, so anything recorded here is paid for in install size whether or not it is used.
 * The two journeys below are the ones every session starts with — the home screen, and the swap
 * screen a shortcut opens — plus the list scroll, because a janky first scroll is the most common
 * complaint a list app gets.
 *
 * Regenerate with `./gradlew :app:generateBaselineProfile` on a device, then commit the file under
 * `app/src/release/generated/baselineProfiles/` so the change is reviewable.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:org.junit.Rule
    val rule = BaselineProfileRule()

    private val packageName = "com.ping.app"

    @Test
    fun startupAndScroll() =
        rule.collect(packageName = packageName) {
            pressHome()
            startActivityAndWait()

            // The list is the first interactive surface: scrolling it exercises row composition and
            // the paging path, which is where a missing profile shows up as dropped frames.
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            repeat(2) {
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
}
