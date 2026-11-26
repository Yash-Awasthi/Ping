// SPDX-License-Identifier: MIT
package com.ping.app.model

import androidx.annotation.StringRes

/**
 * A single live swap session.
 *
 * Flow: SEARCHING (advertising + discovering for a matching gesture code) →
 * CONNECTING (gesture check) → EXCHANGING → COMPLETED, or CANCELLED / NO_MATCH / ERROR.
 */
data class ExchangeSession(
    val gestureCode: String,
    val state: State = State.SEARCHING,
    val receivedContact: Contact? = null,
    @StringRes val errorRes: Int? = null,
    /** Why the session ended as NO_MATCH. */
    val reason: Reason? = null,
    /** Ping phones in range advertising a different gesture, so a mismatch is not silent. */
    val othersNearby: Int = 0,
    /** Protocol version of a phone in range this build cannot swap with; null when none such. */
    val peerProtocol: Int? = null,

    /** The route that started this session; it never changes mid-session. */
    val route: Route = Route.GESTURE,

    /** Hold route only: this phone held, and the phone of the peer said its person held. */
    val holdThisPhone: Boolean = false,
    val holdOtherPhone: Boolean = false,
) {
    enum class State {
        /** Advertising our gesture code and scanning for a peer with the same one. */
        SEARCHING,

        /** A candidate peer was found; connecting and proving the same gesture. */
        CONNECTING,

        /** The peer proved the same gesture; swapping encrypted cards. */
        EXCHANGING,

        /** Card received and saved. */
        COMPLETED,

        /** No peer proved the same gesture within the window or the attempt limit. */
        NO_MATCH,

        /** User cancelled. */
        CANCELLED,

        /** Unrecoverable error. */
        ERROR,
    }

    enum class Reason {
        /** The pairing window closed before any peer proved the gesture. */
        TIMEOUT,

        /** Every peer tried within the attempt limit held a different gesture. */
        GESTURE_MISMATCH,
    }

    /**
     * How the session was started. A hold session is always weaker: its code is public, so only
     * the name on screen and a fresh hold on each phone protect it.
     */
    enum class Route {
        GESTURE,
        HOLD,
    }
}
