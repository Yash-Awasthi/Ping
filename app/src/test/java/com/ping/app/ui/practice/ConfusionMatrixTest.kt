package com.ping.app.ui.practice

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConfusionMatrixTest {
    private val known = setOf("fist", "peace", "palm", "ring")

    @Test
    fun `counts attempts per cell and totals only valid attempts`() {
        val matrix =
            ConfusionMatrix.from(
                listOf(
                    PracticeAttempt("fist", "fist", accepted = true),
                    PracticeAttempt("fist", "fist", accepted = true),
                    PracticeAttempt("fist", "peace", accepted = false),
                    PracticeAttempt("peace", "fist", accepted = false),
                    PracticeAttempt("peace", "peace", accepted = true),
                    PracticeAttempt("fist", " "),
                    PracticeAttempt("nope", "fist"),
                ),
                known,
            )

        assertEquals(5, matrix.total)
        assertEquals(2, matrix.count("fist", "fist"))
        assertEquals(1, matrix.count("fist", "peace"))
        assertEquals(1, matrix.count("peace", "fist"))
        assertEquals(1, matrix.count("peace", "peace"))
        assertEquals(0, matrix.count("fist", "palm"))
        assertEquals(0, matrix.count("nope", "fist"))
    }

    @Test
    fun `per gesture rows carry attempts, passes and a safe fail rate`() {
        val matrix =
            ConfusionMatrix.from(
                listOf(
                    PracticeAttempt("fist", "fist", accepted = true),
                    PracticeAttempt("fist", "fist", accepted = true),
                    PracticeAttempt("fist", "peace", accepted = false),
                    PracticeAttempt("peace", "peace", accepted = true),
                    PracticeAttempt("peace", "fist", accepted = false),
                ),
                known,
            )

        val rows = matrix.perGesture
        assertEquals(listOf("fist", "peace"), rows.map { it.gesture })
        assertEquals(3, rows[0].attempts)
        assertEquals(2, rows[0].passes)
        assertEquals(1f / 3f, rows[0].failRate, 0.0001f)
        assertEquals(2, rows[1].attempts)
        assertEquals(1, rows[1].passes)
        assertEquals(0.5f, rows[1].failRate, 0.0001f)
    }

    @Test
    fun `passes follow the accepted flag rather than the diagonal`() {
        // An accepted mismatch is still a pass for the expected gesture; the cell stays off-diagonal.
        val matrix = ConfusionMatrix.from(listOf(PracticeAttempt("fist", "peace", accepted = true)), known)

        assertEquals(1, matrix.count("fist", "peace"))
        assertEquals(1, matrix.perGesture.single().passes)
        assertEquals(0f, matrix.perGesture.single().failRate)
        assertEquals(0, matrix.count("fist", "fist"))
    }

    @Test
    fun `unknown and blank ids are ignored without throwing`() {
        val matrix =
            ConfusionMatrix.from(
                listOf(
                    PracticeAttempt("", "fist"),
                    PracticeAttempt("   ", "peace"),
                    PracticeAttempt("fist", ""),
                    PracticeAttempt("unknown", "fist"),
                    PracticeAttempt("fist", "unknown"),
                ),
                known,
            )

        assertTrue(matrix.isEmpty)
        assertEquals(0, matrix.total)
        assertTrue(matrix.perGesture.isEmpty())
        assertTrue(matrix.gestures.isEmpty())
        assertTrue(matrix.worstPairs(5).isEmpty())
        assertEquals(0, matrix.count("fist", "fist"))
    }

    @Test
    fun `an empty matrix is safe and reports no rows or pairs`() {
        val matrix = ConfusionMatrix.from(emptyList(), known)

        assertTrue(matrix.isEmpty)
        assertEquals(0, matrix.total)
        assertEquals(0, matrix.count("fist", "fist"))
        assertTrue(matrix.perGesture.isEmpty())
        assertTrue(matrix.worstPairs(0).isEmpty())
        assertTrue(matrix.worstPairs(10).isEmpty())
    }

    @Test
    fun `worst pairs sort by count then ids and respect the cap`() {
        val matrix =
            ConfusionMatrix.from(
                listOf(
                    PracticeAttempt("ring", "palm", accepted = false),
                    PracticeAttempt("ring", "palm", accepted = false),
                    PracticeAttempt("ring", "palm", accepted = false),
                    PracticeAttempt("fist", "peace", accepted = false),
                    PracticeAttempt("fist", "peace", accepted = false),
                    PracticeAttempt("peace", "fist", accepted = false),
                ),
                known,
            )

        assertEquals(
            listOf(ConfusedPair("ring", "palm", 3), ConfusedPair("fist", "peace", 2)),
            matrix.worstPairs(2),
        )
        assertEquals(listOf("fist", "peace"), matrix.worstPairs(4).drop(1).map { it.expected })
        assertEquals(3, matrix.worstPairs(1).single().count)
    }

    @Test
    fun `ties are broken by expected then actual id`() {
        val matrix =
            ConfusionMatrix.from(
                listOf(
                    PracticeAttempt("peace", "fist"),
                    PracticeAttempt("fist", "peace"),
                    PracticeAttempt("ring", "palm"),
                ),
                known,
            )

        assertEquals(
            listOf(
                ConfusedPair("fist", "peace", 1),
                ConfusedPair("peace", "fist", 1),
                ConfusedPair("ring", "palm", 1),
            ),
            matrix.worstPairs(3),
        )
    }

    @Test
    fun `gestures are ordered by attempts on the target, not raw appearances`() {
        val matrix =
            ConfusionMatrix.from(
                listOf(
                    PracticeAttempt("fist", "peace"),
                    PracticeAttempt("fist", "peace"),
                    PracticeAttempt("ring", "peace"),
                ),
                known,
            )

        // peace is seen most often but is never the target, so it sorts last.
        assertEquals(listOf("fist", "ring", "peace"), matrix.gestures)
    }

    @Test
    fun `the default vocabulary is the app's pose list and trims surrounding space`() {
        val matrix = ConfusionMatrix.from(listOf(PracticeAttempt(" fist ", "peace")))

        assertEquals(1, matrix.total)
        assertEquals(1, matrix.count("fist", "peace"))
        assertTrue(ConfusionMatrix.from(listOf(PracticeAttempt("nope", "fist"))).isEmpty)
        assertTrue(PracticeAttempt("fist", "fist").accepted)
        assertEquals(false, PracticeAttempt("fist", "peace").accepted)
    }
}
