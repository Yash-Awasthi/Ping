package com.ping.app.ui.practice

// Hold-steady feedback for the live pose and the per-gesture verdict shown before a real swap.
// Plain Kotlin, so both can be proven without a camera or an Android runtime.

/** Latest evidence for one gesture. The word is always shown, never colour alone. */
enum class GestureVerdict {
    PASS,
    FAIL,
    NOT_TRIED,
}

/**
 * One gesture's record: how many attempts it has, how many were accepted, and the verdict those
 * attempts produce. [passRate] is 0 for a gesture without attempts instead of dividing by zero.
 */
data class PracticeScoreRow(
    val gesture: String,
    val label: String,
    val attempts: Int,
    val passes: Int,
    val verdict: GestureVerdict,
) {
    val passRate: Float
        get() = if (attempts == 0) 0f else passes.toFloat() / attempts
}

/**
 * Counts how many consecutive camera frames have shown the same fingerprint code, against a
 * half-second target.
 *
 * The camera analyses about 30 frames a second: [com.ping.app.auth.GestureLock.COMMIT_FRAMES]
 * documents six frames as about 0.2 s, so one frame is about 33 ms and 15 frames are about 0.5 s.
 * The screen feeds one [onFrame] per analysis frame it already receives, and a frame without a
 * hand resets the count. Frames arrive on the analysis thread and a reset can arrive from main, so
 * both entry points are synchronized. Nothing here touches [com.ping.app.auth.GestureCamera].
 */
class HoldSteady {
    private var code: String? = null
    private var frames = 0

    /** What the hold line should say after one frame has been fed. */
    sealed interface Phase {
        /** No hand, or a hold that was just reset. */
        data object NoPose : Phase

        /** The code changed, so the hand is still moving into the pose. */
        data object Changing : Phase

        /** The same code is repeating; [frames] is how many times in a row. */
        data class Filling(
            val frames: Int,
        ) : Phase

        /** The same code reached [HOLD_FRAMES]. */
        data class Held(
            val frames: Int,
        ) : Phase
    }

    /** Feeds one frame's pose code, or null when the frame had no hand. */
    @Synchronized
    fun onFrame(code: String?): Phase {
        if (code.isNullOrBlank()) return reset()
        val previous = this.code
        if (previous == code) {
            frames++
        } else {
            this.code = code
            frames = 1
            // The first code after a reset starts a fresh hold; a different code is a change.
            if (previous != null) return Phase.Changing
        }
        return if (frames >= HOLD_FRAMES) Phase.Held(frames) else Phase.Filling(frames)
    }

    /** Forgets the current hold, for a pose that left the frame. */
    @Synchronized
    fun reset(): Phase {
        code = null
        frames = 0
        return Phase.NoPose
    }

    companion object {
        /** Frame interval implied by the camera: six frames are about 0.2 s at 30 fps. */
        const val FRAME_MILLIS = 33

        /** How long one pose should be held before it counts: about half a second. */
        const val HOLD_MILLIS = 500

        /** Frames the same code must repeat to reach [HOLD_MILLIS]. */
        const val HOLD_FRAMES = 15

        /** How far a hold has filled, in percent, for a hold in progress. */
        fun percent(frames: Int): Int = (frames * 100 / HOLD_FRAMES).coerceIn(0, 100)
    }
}

/**
 * Turns the drill's recorded attempts into per-gesture verdicts. Deterministic: the same attempts
 * always give the same rows, ready gestures first, and both built-in poses and saved gestures are
 * covered by the ids and labels already stored on the attempts.
 */
object PracticeScore {
    /** Trailing attempts in the short rule. */
    private const val LAST_TWO = 2

    /** Trailing attempts in the wide rule, and how many of them must be accepted. */
    private const val WINDOW = 5

    private const val PASSES_IN_WINDOW = 3

    /**
     * PASS needs repeatable evidence: the last two attempts accepted, or three of the last five.
     * NOT_TRIED is an empty history. Every other history is FAIL, which covers the rejection after
     * an earlier pass that the drill looks for and a lone accepted attempt that has not repeated.
     */
    fun verdictOf(outcomes: List<Boolean>): GestureVerdict {
        if (outcomes.isEmpty()) return GestureVerdict.NOT_TRIED
        val lastTwo = outcomes.takeLast(LAST_TWO)
        if (lastTwo.size == LAST_TWO && lastTwo.all { it }) return GestureVerdict.PASS
        val window = outcomes.takeLast(WINDOW)
        if (window.size == WINDOW && window.count { it } >= PASSES_IN_WINDOW) return GestureVerdict.PASS
        return GestureVerdict.FAIL
    }

    /** One row per expected gesture id, PASS before FAIL before NOT_TRIED, then most attempted. */
    fun rows(attempts: List<PracticeAttempt>): List<PracticeScoreRow> =
        attempts
            .filter { it.expected.isNotBlank() }
            .groupBy { it.expected.trim() }
            .map { (gesture, history) ->
                PracticeScoreRow(
                    gesture = gesture,
                    label = history.lastOrNull { it.expectedLabel.isNotBlank() }?.expectedLabel ?: gesture,
                    attempts = history.size,
                    passes = history.count { it.accepted },
                    verdict = verdictOf(history.map { it.accepted }),
                )
            }.sortedWith(
                // The enum is declared strongest first, so the ordinal keeps ready rows on top.
                compareBy<PracticeScoreRow> { it.verdict.ordinal }
                    .thenByDescending { it.attempts }
                    .thenBy { it.gesture },
            )

    /** The verdict for one gesture id; NOT_TRIED when it has no recorded attempt. */
    fun verdictFor(
        attempts: List<PracticeAttempt>,
        gesture: String,
    ): GestureVerdict =
        verdictOf(
            attempts
                .filter { it.expected.trim() == gesture.trim() }
                .map { it.accepted },
        )
}
