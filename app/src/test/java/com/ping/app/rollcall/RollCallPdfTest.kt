// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RollCallPdfTest {
    private fun roster(count: Int) = (1..count).map { RollCallEntry("A$it", "Student $it", null) }

    private fun pdf(entries: List<RollCallEntry>) =
        RollCallPdf
            .render(RollCallSheet("Physics", "2026-11-26 10:00", entries))
            .toString(Charsets.US_ASCII)

    private fun expectedPages(count: Int): Int =
        maxOf(1, (count + RollCallPdf.ROWS_PER_PAGE - 1) / RollCallPdf.ROWS_PER_PAGE)

    @Test
    fun `the file opens as PDF 1-4 and closes with the end marker`() {
        val text = pdf(roster(2))
        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
    }

    @Test
    fun `the page tree count matches the rendered pages`() {
        assertEquals(1, count(text = pdf(roster(0))))
        assertEquals(1, count(text = pdf(roster(1))))
        assertEquals(1, count(text = pdf(roster(RollCallPdf.ROWS_PER_PAGE))))
        assertEquals(2, count(text = pdf(roster(RollCallPdf.ROWS_PER_PAGE + 1))))
        val longRoster = 3 * RollCallPdf.ROWS_PER_PAGE + 5
        assertEquals(expectedPages(longRoster), count(text = pdf(roster(longRoster))))
    }

    @Test
    fun `every xref offset lands exactly on its object header`() {
        val text = pdf(roster(3 * RollCallPdf.ROWS_PER_PAGE + 5))
        val offsets = offsets(text)
        // Catalog, page tree, two fonts, then a page object and a content stream per page.
        assertEquals(4 + count(text) * 2, offsets.size)
        offsets.forEach { (number, offset) ->
            assertTrue(offset > 0)
            assertTrue(text.startsWith("$number 0 obj", offset), "object $number is not at $offset")
        }
    }

    @Test
    fun `the trailer root points at a written catalog object`() {
        val text = pdf(roster(1))
        val root = Regex("/Root (\\d+) 0 R").find(text)!!.groupValues[1].toInt()
        val offset = offsets(text)[root] ?: error("no xref entry for the root object")
        assertTrue(text.startsWith("$root 0 obj", offset))
        assertTrue(text.startsWith("$root 0 obj\n<< /Type /Catalog", offset))
    }

    @Test
    fun `the kid list and the count agree`() {
        val text = pdf(roster(RollCallPdf.ROWS_PER_PAGE * 2 + 1))
        val kids =
            Regex("/Kids \\[([^\\]]*)]")
                .find(text)!!
                .groupValues[1]
                .trim()
                .split(" ")
        assertEquals(count(text), kids.chunked(3).count { it.size == 3 && it[2] == "R" })
        assertEquals(3, count(text))
        assertTrue(texts(text).contains("Page 3 of 3"))
    }

    @Test
    fun `a name with parentheses and a backslash survives escaping`() {
        val text = pdf(listOf(RollCallEntry("R(1)\\x", "A (B) \\ C", null)))
        assertTrue(text.contains("\\(B\\)"))
        assertTrue(text.contains("\\\\ C"))
        val printed = texts(text)
        assertTrue(printed.contains("A (B) \\ C"))
        assertTrue(printed.contains("R(1)\\x"))
    }

    @Test
    fun `accented letters are folded to ASCII and unrepresentable ones become a question mark`() {
        val text = pdf(listOf(RollCallEntry("A1", "Jos\u00E9 \u00D8stergaard \u00DF \u4E2D", null)))
        val printed = texts(text)
        assertTrue(printed.contains("Jose Ostergaard ss ?"))
    }

    @Test
    fun `a long roster paginates and keeps one row per student`() {
        val entries = roster(RollCallPdf.ROWS_PER_PAGE * 2 + 1)
        val text = pdf(entries)
        val printed = texts(text)
        assertEquals(3, count(text))
        assertTrue(printed.contains("Page 1 of 3"))
        assertTrue(printed.contains("Page 3 of 3"))
        assertTrue(printed.containsAll(entries.map { it.roll }))
    }

    @Test
    fun `an empty roster still yields one valid page`() {
        val text = pdf(emptyList())
        assertEquals(1, count(text))
        assertTrue(texts(text).contains("No students in this session."))
        assertTrue(offsets(text).values.all { it > 0 })
        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
    }

    private fun count(text: String): Int = Regex("/Count (\\d+)").find(text)!!.groupValues[1].toInt()

    private fun offsets(text: String): Map<Int, Int> {
        val at = text.indexOf("xref\n0 ")
        assertTrue(at > 0)
        val body = text.substring(at + "xref\n0 ".length)
        val total = body.substringBefore('\n').trim().toInt()
        val lines = body.substringAfter('\n').lines()
        return (1 until total).associateWith { number ->
            val line = lines[number]
            // Ten digits, a space, a generation, a type and a space, then the LF: 20 bytes.
            assertEquals(" 00000 n ", line.substring(10), "xref entry $number is not a normal object")
            assertEquals(19, line.length, "xref entry $number is not 20 bytes with its LF")
            line.take(10).toInt()
        }
    }

    /** Every string literal in a content stream, unescaped, as a reader would show it. */
    private fun texts(text: String): List<String> =
        Regex("""\((?:\\.|[^\\()])*\)""").findAll(text).map { match -> unescape(match.value) }.toList()

    private fun unescape(literal: String): String =
        buildString {
            var i = 1
            while (i < literal.length - 1) {
                val c = literal[i]
                if (c == '\\' && i + 1 < literal.length - 1) {
                    append(literal[i + 1])
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }
}
