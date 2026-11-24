package com.ping.app.ui.practice

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PracticeScoreTest {
    @Test
    fun `a frame without a code reports no pose`() {
        val hold = HoldSteady()

        assertEquals(HoldSteady.Phase.NoPose, hold.onFrame(null))
        assertEquals(HoldSteady.Phase.NoPose, hold.onFrame(""))
    }

    @Test
    fun `a fresh code starts filling from the first frame`() {
        val hold = HoldSteady()

        assertEquals(HoldSteady.Phase.Filling(1), hold.onFrame("F0A0"))
        assertEquals(HoldSteady.Phase.Filling(2), hold.onFrame("F0A0"))
    }

    @Test
    fun `the same code is held at the target and stays held`() {
        val hold = HoldSteady()
        var phase: HoldSteady.Phase = hold.onFrame("F0A0")
        repeat(HoldSteady.HOLD_FRAMES - 1) { phase = hold.onFrame("F0A0") }

        assertEquals(HoldSteady.Phase.Held(HoldSteady.HOLD_FRAMES), phase)
        assertEquals(HoldSteady.Phase.Held(HoldSteady.HOLD_FRAMES + 1), hold.onFrame("F0A0"))
    }

    @Test
    fun `a changed code reports changing and restarts the fill`() {
        val hold = HoldSteady()
        repeat(6) { hold.onFrame("F0A0") }

        assertEquals(HoldSteady.Phase.Changing, hold.onFrame("F1A2"))
        assertEquals(HoldSteady.Phase.Filling(2), hold.onFrame("F1A2"))
    }

    @Test
    fun `a missing frame resets the hold`() {
        val hold = HoldSteady()
        repeat(6) { hold.onFrame("F0A0") }

        assertEquals(HoldSteady.Phase.NoPose, hold.onFrame(null))
        assertEquals(HoldSteady.Phase.Filling(1), hold.onFrame("F0A0"))
    }

    @Test
    fun `the hold target is about half a second at the camera cadence`() {
        val millis = HoldSteady.HOLD_FRAMES * HoldSteady.FRAME_MILLIS

        assertTrue(millis in 450..550, "hold target was $millis ms")
        assertEquals(100, HoldSteady.percent(HoldSteady.HOLD_FRAMES))
        assertEquals(6, HoldSteady.percent(1))
    }

    @Test
    fun `an empty history is not tried`() {
        assertEquals(GestureVerdict.NOT_TRIED, PracticeScore.verdictOf(emptyList()))
    }

    @Test
    fun `the last two accepted attempts pass`() {
        assertEquals(GestureVerdict.PASS, PracticeScore.verdictOf(listOf(false, true, true)))
    }

    @Test
    fun `three of the last five pass even when the last two are not both accepted`() {
        assertEquals(GestureVerdict.PASS, PracticeScore.verdictOf(listOf(true, false, true, false, true)))
        assertEquals(GestureVerdict.PASS, PracticeScore.verdictOf(listOf(false, true, true, true, false)))
    }

    @Test
    fun `a rejection after an earlier pass fails`() {
        assertEquals(GestureVerdict.FAIL, PracticeScore.verdictOf(listOf(true, false)))
    }

    @Test
    fun `a lone accepted attempt is not a pass yet`() {
        assertEquals(GestureVerdict.FAIL, PracticeScore.verdictOf(listOf(true)))
    }

    @Test
    fun `only the last five attempts count`() {
        val old = listOf(true, true, true, false, false)

        assertEquals(GestureVerdict.FAIL, PracticeScore.verdictOf(old + listOf(false, false, false)))
    }

    @Test
    fun `rows cover a built-in pose and a saved gesture by their stored ids and labels`() {
        val attempts =
            listOf(
                PracticeAttempt("fist", "fist", accepted = true, expectedLabel = "Fist"),
                PracticeAttempt(
                    "fist",
                    "F2A1",
                    accepted = false,
                    expectedLabel = "Fist",
                    actualLabel = "Peace up",
                ),
                PracticeAttempt("custom:Grip", "custom:Grip", accepted = true, expectedLabel = "Grip"),
                PracticeAttempt("custom:Grip", "custom:Grip", accepted = true, expectedLabel = "Grip"),
            )

        val rows = PracticeScore.rows(attempts)

        assertEquals(listOf("custom:Grip", "fist"), rows.map { it.gesture })
        val grip = rows.first()
        assertEquals("Grip", grip.label)
        assertEquals(2, grip.attempts)
        assertEquals(2, grip.passes)
        assertEquals(GestureVerdict.PASS, grip.verdict)
        assertEquals(1f, grip.passRate)
        val fist = rows.last()
        assertEquals("Fist", fist.label)
        assertEquals(2, fist.attempts)
        assertEquals(1, fist.passes)
        assertEquals(GestureVerdict.FAIL, fist.verdict)
        assertEquals(0.5f, fist.passRate)
    }

    @Test
    fun `an empty attempt list has no rows`() {
        assertTrue(PracticeScore.rows(emptyList()).isEmpty())
    }

    @Test
    fun `the chosen target is pass only when its own attempts pass`() {
        val attempts =
            listOf(
                PracticeAttempt("fist", "fist", accepted = true, expectedLabel = "Fist"),
                PracticeAttempt("fist", "fist", accepted = true, expectedLabel = "Fist"),
            )

        assertEquals(GestureVerdict.PASS, PracticeScore.verdictFor(attempts, "fist"))
        assertEquals(GestureVerdict.NOT_TRIED, PracticeScore.verdictFor(attempts, "custom:Grip"))
    }
}
