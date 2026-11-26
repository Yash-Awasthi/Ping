// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RollCallTrendTest {
    private fun session(
        id: String,
        present: Int,
    ) = SessionSummary(id, "Class", id.drop(1).toLongOrNull() ?: 0L, present)

    @Test
    fun `the class trend reads oldest first and keeps the recent window`() {
        // The DAO returns newest first; the trend must flip it and keep the last eight.
        val sessions = (1..10).map { session("s$it", it * 2) }.reversed()
        val trend = RollCallTrend.forClass(sessions, roster = 20)
        assertEquals(RollCallTrend.MAX_POINTS, trend.points.size)
        assertEquals("s3", trend.points.first().sessionId)
        assertEquals("s10", trend.points.last().sessionId)
        assertEquals(20, trend.points.last().total)
    }

    @Test
    fun `a rate never exceeds one even when the room outnumbers the list`() {
        val trend = RollCallTrend.forClass(listOf(session("s1", 5)), roster = 2)
        assertEquals(5, trend.latest!!.total)
        assertEquals(1f, trend.latest!!.rate)
    }

    @Test
    fun `the change is measured in percentage points and needs two sessions`() {
        assertNull(RollCallTrend.forClass(listOf(session("s1", 5)), 10).changePoints)
        val up = RollCallTrend.forClass(listOf(session("s2", 6), session("s1", 4)), 10)
        assertEquals(20, up.changePoints!!)
        val down = RollCallTrend.forClass(listOf(session("s2", 2), session("s1", 4)), 10)
        assertEquals(-20, down.changePoints!!)
        val level = RollCallTrend.forClass(listOf(session("s2", 4), session("s1", 4)), 10)
        assertEquals(0, level.changePoints!!)
    }

    @Test
    fun `a student trend counts only their own answered sessions`() {
        val sessions = listOf(session("s2", 2), session("s1", 1))
        val marks =
            listOf(
                Attendance("s1", "A1", 0L),
                Attendance("s2", "A1", 0L),
                Attendance("s2", "A2", 0L),
            )
        assertEquals(StudentTrend(2, 2), RollCallTrend.forStudent("A1", sessions, marks))
        assertEquals(StudentTrend(1, 2), RollCallTrend.forStudent("A2", sessions, marks))
        assertNull(RollCallTrend.forStudent("A3", emptyList(), marks))
    }

    @Test
    fun `marks outside the recent window are left out`() {
        val sessions = (1..10).map { session("s$it", 10) }.reversed()
        val marks = listOf(Attendance("s1", "A1", 0L), Attendance("s10", "A1", 0L))
        assertEquals(StudentTrend(1, RollCallTrend.MAX_POINTS), RollCallTrend.forStudent("A1", sessions, marks))
    }
}
