// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.TimeZone

class RollCallExportTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun csv(
        students: List<Student>,
        marks: List<Attendance>,
    ) = RollCallExport.csv(students, marks, utc)

    @Test
    fun `the header is the documented schema and nothing else`() {
        assertEquals("roll,name,status,time,note\n", csv(emptyList(), emptyList()))
        assertEquals(RollCallExport.CSV_HEADER, csv(emptyList(), emptyList()).lines().first())
    }

    @Test
    fun `the status column is present, late or absent`() {
        val students = listOf(Student("A1", "Ann", ""), Student("A2", "Bob", ""), Student("A3", "Cy", ""))
        val marks =
            listOf(
                Attendance("s", "A1", 0L, ""),
                Attendance("s", "A2", 0L, Attendance.FLAG_LATE),
            )
        val rows = csv(students, marks).lines()
        assertEquals("A1,Ann,present,1970-01-01 00:00:00,", rows[1])
        assertEquals("A2,Bob,late,1970-01-01 00:00:00,late", rows[2])
        assertEquals("A3,Cy,absent,,", rows[3])
    }

    @Test
    fun `a roll or name containing a comma is quoted as one field`() {
        val text = csv(listOf(Student("A1,2", "Doe, Jane", "")), emptyList())
        assertTrue(text.contains("\"A1,2\",\"Doe, Jane\",absent,,"))
    }

    @Test
    fun `a quote inside a field is doubled inside the quotes`() {
        val text = csv(listOf(Student("A1", "Jo \"JJ\" Doe", "")), emptyList())
        assertTrue(text.contains("A1,\"Jo \"\"JJ\"\" Doe\",absent,,"))
    }

    @Test
    fun `a newline stays inside one quoted field, not a new record`() {
        val text = csv(listOf(Student("A1", "Line\nBreak", "")), emptyList())
        assertEquals("roll,name,status,time,note\nA1,\"Line\nBreak\",absent,,\n", text)
    }

    @Test
    fun `a backslash is kept as typed`() {
        val text = csv(listOf(Student("A1", "Doe\\Jane", "")), emptyList())
        assertTrue(text.contains("A1,Doe\\Jane,absent,,"))
    }

    @Test
    fun `a leading formula character is prefixed so a spreadsheet does not run it`() {
        val text = csv(listOf(Student("A1", "=cmd", "")), emptyList())
        assertTrue(text.contains("A1,'=cmd,absent,,"))
    }

    @Test
    fun `an unlisted check-in is exported after the roster`() {
        val students = listOf(Student("A1", "Ann", ""))
        val marks = listOf(Attendance("s", "Z9", 0L, RollCallProtocol.FLAG_NEW_ROLL), Attendance("s", "A1", 0L, ""))
        val rows = csv(students, marks).lines()
        assertEquals("A1,Ann,present,1970-01-01 00:00:00,", rows[1])
        assertEquals("Z9,Z9,present,1970-01-01 00:00:00,new roll", rows[2])
        assertEquals(4, rows.size)
    }

    @Test
    fun `the sheet carries the class label, the date and the same entries`() {
        val students = listOf(Student("A1", "Ann", ""))
        val sheet = RollCallExport.sheet("Physics", 0L, students, emptyList(), utc)
        assertEquals("Physics", sheet.label)
        assertEquals("1970-01-01 00:00", sheet.date)
        assertEquals(listOf(RollCallEntry("A1", "Ann", null)), sheet.entries)
    }

    @Test
    fun `the suggested file name keeps the label and the extension`() {
        assertEquals("attendance-Physics.csv", RollCallExport.fileName("Physics", "csv"))
        assertEquals("attendance-class.pdf", RollCallExport.fileName("  ", "pdf"))
        assertEquals("attendance-Physics101.pdf", RollCallExport.fileName("Physics 101", "pdf"))
    }
}
