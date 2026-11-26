// SPDX-License-Identifier: MIT
package com.ping.app.service

import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * How many gesture guesses this phone has spent, remembered across process death.
 *
 * The in-memory [ExchangeEngine.MAX_ATTEMPTS] counter alone is not a budget: anyone holding the
 * phone can force-stop Ping and start again for three fresh guesses, which turns "three guesses"
 * into "as many as you like, three at a time". A budget that survives a restart is what makes the
 * number mean something. It is deliberately not a lockout with a code or an account: it is a
 * cooldown, so a forgetful owner waits instead of being bricked.
 *
 * The room path has the same gap, so a host seeds its per-room counter from a store of the same
 * kind: a room starts with the failures this phone already spent in the cooldown, and refuses to
 * advertise once that is enough, so a restart does not buy another five knocks.
 */
interface AttemptBudget {
    /** Failures still counted as of [nowMs]; 0 once the cooldown has passed. */
    fun failures(nowMs: Long): Int

    /** One more failed guess at [nowMs]. */
    fun record(nowMs: Long)

    /** A completed swap: the budget is spent on the person, not on the phone. */
    fun clear()

    /** No persistence: used by tests and by any caller that has no store. */
    object None : AttemptBudget {
        override fun failures(nowMs: Long) = 0

        override fun record(nowMs: Long) = Unit

        override fun clear() = Unit
    }
}

/**
 * [AttemptBudget] over one [SharedPreferences] file: a count plus the time the first failure in this
 * window happened. A window older than [cooldownMs] is forgotten rather than accumulated, so the
 * budget resets by time, not by reinstalling the app.
 */
class PrefsAttemptBudget(
    private val prefs: SharedPreferences,
    private val cooldownMs: Long = COOLDOWN_MS,
) : AttemptBudget {
    override fun failures(nowMs: Long): Int {
        val start = prefs.getLong(KEY_START, 0L)
        if (start == 0L || nowMs - start > cooldownMs || nowMs < start) return 0
        return prefs.getInt(KEY_COUNT, 0)
    }

    override fun record(nowMs: Long) {
        val start = prefs.getLong(KEY_START, 0L)
        val fresh = start == 0L || nowMs - start > cooldownMs || nowMs < start
        prefs.edit {
            putLong(KEY_START, if (fresh) nowMs else start)
            putInt(KEY_COUNT, if (fresh) 1 else prefs.getInt(KEY_COUNT, 0) + 1)
        }
    }

    override fun clear() {
        prefs.edit {
            remove(KEY_COUNT)
            remove(KEY_START)
        }
    }

    private companion object {
        const val KEY_COUNT = "failures"
        const val KEY_START = "first_failure_ms"
        const val COOLDOWN_MS = 10 * 60_000L
    }
}
