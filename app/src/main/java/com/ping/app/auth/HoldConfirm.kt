// SPDX-License-Identifier: MIT
package com.ping.app.auth

/**
 * Accessible entry into pairing when a hand pose is not possible: both phones show the peer's
 * name, each person presses and holds to confirm, and the PAKE then runs on a fixed public code.
 *
 * The code is deliberately public: this route claims no secret, only that a human on each side saw
 * the other's name and held deliberately. That makes it weaker than a hand pose, and [strength]
 * says so in a form the UI can render, so this path is never presented as an equal.
 *
 * Times are passed in so the whole decision is testable without a clock.
 */
object HoldConfirm {

    /** The PAKE password both phones use; public on purpose, never treated as a secret. */
    const val CODE = "ping-hold-confirm-v1"

    /** A press shorter than this is a tap, not a confirmation. */
    const val MIN_HOLD_MS = 500L

    /** How long a confirmation stays fresh after the hold ends. */
    const val HOLD_TTL_MS = 10_000L

    /** Which phone's confirmation a call is about. */
    enum class Side { THIS_PHONE, OTHER_PHONE }

    /** Machine-readable claim the UI must show: this route is always weaker than a hand pose. */
    data class Strength(
        val weaker: Boolean,
        val reason: String,
    )

    /** Weaker by construction: only the peer's name and fresh holds on both phones protect it. */
    val strength = Strength(weaker = true, reason = "public-code")

    /** One pairing's confirmations. Pairing may proceed only while BOTH sides are fresh. */
    class Session {
        private val pressedAt = HashMap<Side, Long>()
        private val confirmedAt = HashMap<Side, Long>()

        /** The same password on both phones, so the PAKE stream is symmetric. */
        val password: String get() = CODE

        /** Starts a hold; it discards any earlier confirmation on that side. */
        fun press(
            side: Side,
            nowMs: Long,
        ) {
            pressedAt[side] = nowMs
            confirmedAt.remove(side)
        }

        /** Ends a hold; false when it was too short to count, so a tap cannot confirm. */
        fun release(
            side: Side,
            nowMs: Long,
        ): Boolean {
            val start = pressedAt.remove(side) ?: return false
            val held = nowMs - start >= MIN_HOLD_MS
            if (held) confirmedAt[side] = nowMs else confirmedAt.remove(side)
            return held
        }

        /** Records a hold the caller already timed, as the UI's long-press does. */
        fun confirm(
            side: Side,
            nowMs: Long,
        ) {
            pressedAt.remove(side)
            confirmedAt[side] = nowMs
        }

        /** True while [side]'s hold is recent enough to count. */
        fun isConfirmed(
            side: Side,
            nowMs: Long,
        ): Boolean {
            val at = confirmedAt[side] ?: return false
            return nowMs - at <= HOLD_TTL_MS
        }

        /** The decision the engine may act on: both sides fresh at the same moment. */
        fun mayProceed(nowMs: Long): Boolean = Side.entries.all { isConfirmed(it, nowMs) }

        fun reset() {
            pressedAt.clear()
            confirmedAt.clear()
        }
    }
}
