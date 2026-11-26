package com.ping.app.ui.practice

import com.ping.app.auth.GestureLibrary

/**
 * One recorded practice attempt: which gesture the user meant, which one Ping saw, how sure the
 * reading was, and whether the attempt passed. [expected] and [actual] are gesture ids; blank or
 * ids outside the vocabulary are ignored by [ConfusionMatrix.from]. [expectedLabel] and
 * [actualLabel] are only for display, because a wrong reading has no library name.
 */
data class PracticeAttempt(
    val expected: String,
    val actual: String,
    val confidence: Float = 0f,
    val accepted: Boolean = expected == actual,
    val expectedLabel: String = "",
    val actualLabel: String = "",
)

/** One expected gesture's totals. [failRate] is 0 for a gesture with no attempts, never a division by zero. */
data class GestureScore(
    val gesture: String,
    val attempts: Int,
    val passes: Int,
) {
    val failRate: Float
        get() = if (attempts == 0) 0f else (attempts - passes).toFloat() / attempts
}

/** A counted off-diagonal cell: the user meant [expected] and Ping read [actual] [count] times. */
data class ConfusedPair(
    val expected: String,
    val actual: String,
    val count: Int,
)

/**
 * Attempts counted by (expected, actual). The diagonal is correct; every other cell is a confusion.
 * Immutable and free of Android calls, so the practice screen can rebuild it from a plain list.
 */
class ConfusionMatrix private constructor(
    private val cells: Map<Pair<String, String>, Int>,
    private val expectedAttempts: Map<String, Int>,
    private val expectedPasses: Map<String, Int>,
    private val appearances: Map<String, Int>,
    val total: Int,
) {
    /** Attempts where [expected] was the target and [actual] was read. */
    fun count(
        expected: String,
        actual: String,
    ): Int = cells[expected.trim() to actual.trim()] ?: 0

    val isEmpty: Boolean get() = total == 0

    /** Row totals for every expected gesture, most-attempted first; ties are ordered by id. */
    val perGesture: List<GestureScore>
        get() =
            expectedAttempts.entries
                .map { GestureScore(it.key, it.value, expectedPasses[it.key] ?: 0) }
                .sortedWith(compareByDescending<GestureScore> { it.attempts }.thenBy { it.gesture })

    /**
     * Every gesture id that appears, most attempted as a target first, then most seen; ties are
     * ordered by id. The practice view caps this list so the grid fits a phone screen.
     */
    val gestures: List<String>
        get() =
            appearances.keys.sortedWith(
                compareByDescending<String> { expectedAttempts[it] ?: 0 }
                    .thenByDescending { appearances[it] ?: 0 }
                    .thenBy { it },
            )

    /**
     * Off-diagonal cells with the highest count, ties broken by expected id and then actual id, so
     * the same attempts always produce the same list.
     */
    fun worstPairs(limit: Int): List<ConfusedPair> {
        if (limit <= 0) return emptyList()
        val ranked =
            cells.entries
                .asSequence()
                .filter { (pair, count) -> count > 0 && pair.first != pair.second }
                .map { (pair, count) -> ConfusedPair(pair.first, pair.second, count) }
                .sortedWith(
                    compareByDescending<ConfusedPair> { it.count }
                        .thenBy { it.expected }
                        .thenBy { it.actual },
                ).toList()
        return ranked.take(limit)
    }

    companion object {
        /** Pose ids Ping tells apart; anything else in an attempt is ignored rather than shown. */
        val knownGestures: Set<String> = GestureLibrary.poses.map { it.id }.toSet()

        fun from(
            attempts: List<PracticeAttempt>,
            known: Set<String> = knownGestures,
        ): ConfusionMatrix {
            val cells = mutableMapOf<Pair<String, String>, Int>()
            val expectedAttempts = mutableMapOf<String, Int>()
            val expectedPasses = mutableMapOf<String, Int>()
            val appearances = mutableMapOf<String, Int>()
            var total = 0
            for (attempt in attempts) {
                val expected = attempt.expected.trim()
                val actual = attempt.actual.trim()
                if (expected.isEmpty() || actual.isEmpty()) continue
                if (expected !in known || actual !in known) continue
                cells[expected to actual] = (cells[expected to actual] ?: 0) + 1
                expectedAttempts[expected] = (expectedAttempts[expected] ?: 0) + 1
                if (attempt.accepted) expectedPasses[expected] = (expectedPasses[expected] ?: 0) + 1
                appearances[expected] = (appearances[expected] ?: 0) + 1
                appearances[actual] = (appearances[actual] ?: 0) + 1
                total++
            }
            val matrix =
                ConfusionMatrix(
                    cells.toMap(),
                    expectedAttempts.toMap(),
                    expectedPasses.toMap(),
                    appearances.toMap(),
                    total,
                )
            return matrix
        }
    }
}
