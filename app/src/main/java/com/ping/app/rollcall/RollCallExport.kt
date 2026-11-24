// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One student's line in an attendance export: the roster row plus the mark, if any. */
data class RollCallEntry(
    val roll: String,
    val name: String,
    val mark: Attendance?,
) {
    /** The documented status column: exactly "absent", "present" or "late", never translated. */
    val status: String
        get() =
            when {
                mark == null -> "absent"
                mark.flag == Attendance.FLAG_LATE -> "late"
                else -> "present"
            }
}

/** One session ready for print: its label, the session date, and every entry in listing order. */
data class RollCallSheet(
    val label: String,
    val date: String,
    val entries: List<RollCallEntry>,
)

/**
 * The two files a session exports: the CSV columns fixed by docs/rollcall-export.md and the rows the
 * PDF sheet prints. Pure Kotlin, so the JVM tests read both without Android or a device.
 */
object RollCallExport {
    /** The header line of every export file; the column order never changes silently. */
    const val CSV_HEADER = "roll,name,status,time,note"
    const val CSV_MIME = "text/csv"
    const val PDF_MIME = "application/pdf"

    /** Session date shown on the PDF sheet; the CSV keeps the wider [CSV_TIME_PATTERN]. */
    private const val SHEET_DATE_PATTERN = "yyyy-MM-dd HH:mm"
    private const val CSV_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss"

    /**
     * Roster order first, then anyone marked who is not on the list, sorted by roll. A check-in from
     * an unknown roll must still reach the export, so it is never dropped.
     */
    fun entries(
        students: List<Student>,
        marks: List<Attendance>,
    ): List<RollCallEntry> {
        val byRoll = marks.associateBy { it.roll }
        val listed = students.mapTo(HashSet()) { it.roll }
        val unlisted =
            byRoll.keys
                .filter { it !in listed }
                .sorted()
                .map { Student(it, it, "") }
        return (students + unlisted).map { RollCallEntry(it.roll, it.name, byRoll[it.roll]) }
    }

    /**
     * One session as CSV: the header, then one record per entry. Fields follow the quoting rules in
     * docs/rollcall-export.md; [zone] fixes the time column's clock so tests are reproducible.
     */
    fun csv(
        students: List<Student>,
        marks: List<Attendance>,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        val time = SimpleDateFormat(CSV_TIME_PATTERN, Locale.US).apply { timeZone = zone }
        val field = RollCallProtocol::csvField
        return buildString {
            append(CSV_HEADER).append('\n')
            entries(students, marks).forEach { entry ->
                append(
                    listOf(
                        entry.roll,
                        entry.name,
                        entry.status,
                        entry.mark?.let { time.format(Date(it.seenAt)) }.orEmpty(),
                        entry.mark?.flag.orEmpty(),
                    ).joinToString(",") { field(it) },
                )
                append('\n')
            }
        }
    }

    /** The printable sheet for one session, dated in [zone]. */
    fun sheet(
        label: String,
        startedAt: Long,
        students: List<Student>,
        marks: List<Attendance>,
        zone: TimeZone = TimeZone.getDefault(),
    ): RollCallSheet {
        val date = SimpleDateFormat(SHEET_DATE_PATTERN, Locale.US).apply { timeZone = zone }.format(Date(startedAt))
        return RollCallSheet(label, date, entries(students, marks))
    }

    /** "attendance-Physics.csv": the class label reduced to what a file picker keeps intact. */
    fun fileName(
        label: String,
        extension: String,
    ): String {
        val safe = label.filter { it.isLetterOrDigit() || it == '-' }.ifBlank { "class" }
        return "attendance-$safe.$extension"
    }
}
