// SPDX-License-Identifier: MIT
package com.ping.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The point of [PrefsAttemptBudget] is that it outlives the object that used it, so the test builds
 * one, spends guesses, then builds another over the same file — the same thing a force-stop and a
 * relaunch do.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AttemptBudgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun budget() = PrefsAttemptBudget(context.getSharedPreferences("ping_attempts_t", Context.MODE_PRIVATE))

    private val t0 = 1_700_000_000_000L

    @Test
    fun `a spent budget is still spent after the process restarts`() {
        val first = budget()
        repeat(3) { first.record(t0 + it) }
        // A new instance over the same prefs file is what a relaunched app sees.
        assertEquals(3, budget().failures(t0 + 10))
    }

    @Test
    fun `the budget resets by time, not by reinstalling`() {
        val b = budget()
        repeat(3) { b.record(t0) }
        val tenMinutes = 10 * 60_000L
        assertEquals(3, b.failures(t0 + tenMinutes - 1))
        assertEquals("the window has to expire", 0, b.failures(t0 + tenMinutes + 1))
        // The next failure after the cooldown starts a fresh window rather than adding to the old one.
        b.record(t0 + tenMinutes + 1)
        assertEquals(1, b.failures(t0 + tenMinutes + 2))
    }

    @Test
    fun `a clock that jumps backwards does not hand out a huge budget`() {
        val b = budget()
        b.record(t0)
        assertEquals(0, b.failures(t0 - 60_000))
        b.record(t0 - 60_000)
        assertEquals(1, b.failures(t0 - 59_999))
    }

    @Test
    fun `a completed swap clears what was spent`() {
        val b = budget()
        b.record(t0)
        b.record(t0 + 1)
        b.clear()
        assertEquals(0, b.failures(t0 + 2))
        // Clearing twice, or clearing a budget that was never spent, is not an error.
        b.clear()
        assertEquals(0, b.failures(t0 + 3))
    }
}
