// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import java.text.Normalizer
import java.util.Locale

/**
 * A minimal PDF 1.4 writer for one roll-call sheet: A4, base-14 Helvetica, one uncompressed content
 * stream per page, and a real cross-reference table. Pure Kotlin on purpose: android.graphics.pdf is
 * native, renders nothing under a JVM test, and cannot be inspected. The page furniture is passed in
 * as [Labels] so the app supplies translated text through string resources.
 */
object RollCallPdf {
    /** Rows of the table that fit on one A4 page before the sheet spills onto the next. */
    const val ROWS_PER_PAGE = 36

    private const val PAGE_WIDTH = 595.28
    private const val PAGE_HEIGHT = 841.89
    private const val X_LEFT = 50
    private const val X_NAME = 150
    private const val X_STATUS = 470
    private const val X_RIGHT = 545
    private const val Y_TITLE = 800
    private const val Y_HEADER = 748
    private const val Y_RULE = 742
    private const val Y_FIRST_ROW = 722
    private const val ROW_HEIGHT = 18
    private const val Y_FOOTER = 40

    private const val OBJ_CATALOG = 1
    private const val OBJ_PAGES = 2
    private const val OBJ_HELVETICA = 3
    private const val OBJ_HELVETICA_BOLD = 4
    private const val OBJ_FIRST_PAGE = 5

    /** The fixed text of the sheet, normally read from string resources. */
    data class Labels(
        val roll: String = "Roll",
        val name: String = "Name",
        val status: String = "Status",
        val page: String = "Page %1\$d of %2\$d",
        val empty: String = "No students in this session.",
    )

    /** Renders [sheet] as a complete PDF file; an empty roster still gets one valid page. */
    fun render(
        sheet: RollCallSheet,
        labels: Labels = Labels(),
    ): ByteArray {
        val rows =
            sheet.entries.map {
                Row(fold(it.roll).take(16), fold(it.name).take(48), it.status)
            }
        val pages: List<List<Row>> = if (rows.isEmpty()) listOf(emptyList()) else rows.chunked(ROWS_PER_PAGE)
        val pageObjects = pages.indices.map { OBJ_FIRST_PAGE + it * 2 }
        val pdf = PdfFile()

        pdf.add(OBJ_CATALOG, "<< /Type /Catalog /Pages $OBJ_PAGES 0 R >>")
        pdf.add(
            OBJ_PAGES,
            "<< /Type /Pages /Kids [${pageObjects.joinToString(" ") { "$it 0 R" }}] /Count ${pages.size} >>",
        )
        pdf.add(OBJ_HELVETICA, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
        pdf.add(
            OBJ_HELVETICA_BOLD,
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>",
        )
        pages.forEachIndexed { index, pageRows ->
            val content = content(sheet, labels, pageRows, index + 1, pages.size)
            val contentObject = pageObjects[index] + 1
            pdf.add(
                pageObjects[index],
                "<< /Type /Page /Parent $OBJ_PAGES 0 R /MediaBox [0 0 $PAGE_WIDTH $PAGE_HEIGHT] " +
                    "/Resources << /Font << /F1 $OBJ_HELVETICA 0 R /F2 $OBJ_HELVETICA_BOLD 0 R >> >> " +
                    "/Contents $contentObject 0 R >>",
            )
            pdf.addStream(contentObject, content)
        }
        return pdf.finish(OBJ_CATALOG).toByteArray(Charsets.US_ASCII)
    }

    private data class Row(
        val roll: String,
        val name: String,
        val status: String,
    )

    private fun content(
        sheet: RollCallSheet,
        labels: Labels,
        rows: List<Row>,
        page: Int,
        pages: Int,
    ): String =
        buildString {
            text("F2", 16, X_LEFT, Y_TITLE, fold("${sheet.label} - ${sheet.date}").take(78))
            text("F2", 10, X_LEFT, Y_HEADER, labels.roll)
            text("F2", 10, X_NAME, Y_HEADER, labels.name)
            text("F2", 10, X_STATUS, Y_HEADER, labels.status)
            append("0.6 w $X_LEFT $Y_RULE m $X_RIGHT $Y_RULE l S\n")
            if (rows.isEmpty()) text("F1", 10, X_LEFT, Y_FIRST_ROW, labels.empty)
            rows.forEachIndexed { index, row ->
                val y = Y_FIRST_ROW - index * ROW_HEIGHT
                text("F1", 10, X_LEFT, y, row.roll)
                text("F1", 10, X_NAME, y, row.name)
                text("F1", 10, X_STATUS, y, row.status)
            }
            text("F1", 9, X_LEFT, Y_FOOTER, String.format(Locale.US, labels.page, page, pages))
        }

    /** One absolute-positioned text line; callers pass already folded text. */
    private fun StringBuilder.text(
        font: String,
        size: Int,
        x: Int,
        y: Int,
        value: String,
    ) {
        append(
            "BT /" + font + ' ' + size + " Tf 1 0 0 1 " + x + ' ' + y +
                " Tm (" + escape(fold(value)) + ") Tj ET\n",
        )
    }

    /** Escapes the three characters a PDF string literal reserves. */
    private fun escape(value: String): String =
        buildString(value.length + 8) {
            value.forEach { c ->
                when (c) {
                    '\\' -> append("\\\\")
                    '(' -> append("\\(")
                    ')' -> append("\\)")
                    else -> append(c)
                }
            }
        }

    /**
     * The writer emits ASCII only, so accented Latin letters are folded to their base letter (e + a
     * combining accent becomes e) and anything still outside printable ASCII becomes '?'. The choice
     * keeps the file readable by every PDF viewer without embedding a font.
     */
    private fun fold(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        return buildString(value.length) {
            decomposed.forEach { c ->
                when {
                    c.code in 32..126 -> append(c)
                    // A combining mark left over from the fold carries no letter of its own.
                    isCombining(c) -> Unit
                    else -> append(ligatures[c] ?: "?")
                }
            }
        }
    }

    private fun isCombining(c: Char): Boolean {
        val type = Character.getType(c)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    /** Letters an NFD fold cannot reduce to ASCII; the rest of Latin-1 falls through to '?'. */
    private val ligatures =
        mapOf(
            '\u00DF' to "ss", // sharp s
            '\u00E6' to "ae",
            '\u00C6' to "AE",
            '\u0153' to "oe",
            '\u0152' to "OE",
            '\u00F8' to "o",
            '\u00D8' to "O",
            '\u0142' to "l",
            '\u0141' to "L",
            '\u00F0' to "d",
            '\u00D0' to "D",
            '\u00FE' to "th",
            '\u00DE' to "Th",
        )

    /** Writes objects and keeps their byte offsets so the final xref is exact. */
    private class PdfFile {
        private val out = StringBuilder("%PDF-1.4\n")
        private val offsets = ArrayList<Int>().apply { add(0) }

        fun add(
            number: Int,
            body: String,
        ) {
            while (offsets.size <= number) offsets.add(0)
            offsets[number] = out.length
            out.append("$number 0 obj\n$body\nendobj\n")
        }

        fun addStream(
            number: Int,
            content: String,
        ) {
            add(number, "<< /Length ${content.length} >>\nstream\n$content" + "endstream")
        }

        fun finish(root: Int): String {
            val xref = out.length
            val count = offsets.size
            out.append("xref\n0 $count\n0000000000 65535 f \n")
            for (number in 1 until count) {
                out.append(offsets[number].toString().padStart(10, '0')).append(" 00000 n \n")
            }
            out.append("trailer\n<< /Size $count /Root $root 0 R >>\nstartxref\n$xref\n%%EOF\n")
            return out.toString()
        }
    }
}
