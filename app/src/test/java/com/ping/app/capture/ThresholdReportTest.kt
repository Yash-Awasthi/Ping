// SPDX-License-Identifier: MIT
package com.ping.app.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThresholdReportTest {
    private fun trials(vararg cells: Triple<String, String, Int>) =
        cells.flatMap { (expected, recognised, count) -> List(count) { RecognitionTrial(expected, recognised) } }

    private val grid =
        trials(
            Triple("fist", "fist", 7),
            Triple("fist", "peace", 1),
            Triple("peace", "fist", 2),
            Triple("peace", "peace", 6),
        )

    @Test
    fun `per gesture rates match a hand computed 2x2 table`() {
        val rows = ThresholdReport.from(grid, subjects = 5).rows.associateBy { it.gesture }

        assertEquals(8, rows.getValue("fist").falseRejectRate.trials)
        assertEquals(1, rows.getValue("fist").falseRejectRate.count)
        assertEquals("1/8 (12.50%)", rows.getValue("fist").falseRejectRate.toString())
        assertEquals(8, rows.getValue("fist").falseAcceptRate.trials)
        assertEquals(2, rows.getValue("fist").falseAcceptRate.count)
        assertEquals("2/8 (25.00%)", rows.getValue("fist").falseAcceptRate.toString())

        assertEquals("2/8 (25.00%)", rows.getValue("peace").falseRejectRate.toString())
        assertEquals("1/8 (12.50%)", rows.getValue("peace").falseAcceptRate.toString())
    }

    @Test
    fun `overall rates pool counts rather than averaging percentages`() {
        val report = ThresholdReport.from(grid, subjects = 5)
        assertEquals("3/16 (18.75%)", report.falseReject.toString())
        assertEquals("3/16 (18.75%)", report.falseAccept.toString())
    }

    @Test
    fun `a gesture with zero trials says no data`() {
        val report = ThresholdReport.from(trials(Triple("fist", "fist", 4)), 5, gestures = listOf("peace"))
        val peace = report.rows.first { it.gesture == "peace" }
        assertEquals(0, peace.falseRejectRate.trials)
        assertEquals("no data", peace.falseRejectRate.toString())
        assertTrue(report.markdown().contains("| peace | 0 | 0 | no data |"), report.markdown())
    }

    @Test
    fun `the report is a paste ready markdown table`() {
        val lines = ThresholdReport.from(grid, subjects = 5).markdown().lines()
        assertEquals(
            "| Gesture | Genuine trials | False rejects | FRR | Impostor trials | False accepts | FAR |",
            lines.first(),
        )
        assertTrue(lines[1].startsWith("| --- |"), lines[1])
        assertEquals("| fist | 8 | 1 | 1/8 (12.50%) | 8 | 2 | 2/8 (25.00%) |", lines[2])
        assertTrue(lines.last().startsWith("| **Overall** |"), lines.last())
    }

    @Test
    fun `an empty run has no data overall`() {
        val report = ThresholdReport.from(emptyList(), subjects = 0)
        assertTrue(report.rows.isEmpty())
        assertEquals("no data", report.falseReject.toString())
        assertEquals("no data", report.falseAccept.toString())
        assertEquals("No rates published: 0 subjects, minimum 5.", report.markdown())
    }

    @Test
    fun `fewer people than the minimum publishes no rate`() {
        val report = ThresholdReport.from(grid, subjects = 4)
        assertTrue(!report.isPublishable)
        assertEquals("No rates published: 4 subjects, minimum 5.", report.markdown())
    }
}
