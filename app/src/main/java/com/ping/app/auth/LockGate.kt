package com.ping.app.auth

/**
 * Decides what a locked gesture is worth when the detector was unsure.
 *
 * A low-confidence lock is asked for once more; a second one in the same capture is refused,
 * because pairing two reads that are both shaky would hand the peer a code neither phone can trust.
 */
class LockGate(
    private val minConfidence: Float = MIN_CONFIDENCE,
) {
    sealed interface Decision {
        data class Locked(
            val fingerprint: GestureFingerprint,
        ) : Decision

        data class AskAgain(
            val fingerprint: GestureFingerprint,
        ) : Decision

        data class Refused(
            val fingerprint: GestureFingerprint,
        ) : Decision
    }

    /** True once a capture has been asked for a second hold and has not produced a confident one. */
    private var asked = false

    fun decide(
        locked: GestureFingerprint,
        confidence: Float,
    ): Decision =
        when {
            confidence >= minConfidence -> {
                asked = false
                Decision.Locked(locked)
            }
            !asked -> {
                asked = true
                Decision.AskAgain(locked)
            }
            else -> Decision.Refused(locked)
        }

    /** Forgets the ask, so a fresh capture gets its own second chance. */
    fun clear() {
        asked = false
    }

    companion object {
        /** Handedness below this is too weak to trust a pairing code. */
        const val MIN_CONFIDENCE = 0.7f
    }
}
