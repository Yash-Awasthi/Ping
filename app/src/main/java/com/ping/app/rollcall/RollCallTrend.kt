// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

/** One session reduced to what a trend needs: how much of the roster answered. */
data class TrendPoint(
    val sessionId: String,
    val label: String,
    val present: Int,
    val total: Int,
) {
    val rate: Float get() = if (total <= 0) 0f else present.toFloat() / total
}

/** Sessions oldest first, at most [RollCallTrend.MAX_POINTS] of them. */
data class AttendanceTrend(
    val points: List<TrendPoint> = emptyList(),
) {
    val latest: TrendPoint? get() = points.lastOrNull()

    val previous: TrendPoint? get() = points.dropLast(1).lastOrNull()

    /** Percentage points between the last two sessions; null until two sessions exist. */
    val changePoints: Int?
        get() {
            val before = previous ?: return null
            val after = latest ?: return null
            if (before.total <= 0 || after.total <= 0) return null
            return Math.round(after.rate * 100) - Math.round(before.rate * 100)
        }
}

/** How many of the recent sessions [roll] answered. */
data class StudentTrend(
    val present: Int,
    val sessions: Int,
)

object RollCallTrend {
    const val MAX_POINTS = 8

    /** [sessions] arrives newest first from the DAO, as the history screen shows it. */
    fun forClass(
        sessions: List<SessionSummary>,
        roster: Int,
    ): AttendanceTrend {
        val recent = sessions.asReversed().takeLast(MAX_POINTS)
        return AttendanceTrend(
            recent.map { s ->
                // A room can hold more marks than the list knows about; never report over 100 percent.
                TrendPoint(s.id, s.label, s.present, maxOf(roster, s.present))
            },
        )
    }

    /** Null before the first session, because there is nothing to compare against. */
    fun forStudent(
        roll: String,
        sessions: List<SessionSummary>,
        marks: List<Attendance>,
    ): StudentTrend? {
        val recent = sessions.asReversed().takeLast(MAX_POINTS)
        if (recent.isEmpty()) return null
        val ids = recent.mapTo(HashSet()) { it.id }
        val seen = marks.count { it.roll == roll && it.sessionId in ids }
        return StudentTrend(seen, recent.size)
    }
}
