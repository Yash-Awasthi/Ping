// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A room's seating plan, seat by seat. [seats] is always [rows] * [columns] long in row-major
 * order and a blank entry is an empty seat; [labels] names each row of a named layout such as
 * "Front left|A1,A2". A plain "6x8" plan has no seats and no labels.
 */
data class SeatingPlan(
    val rows: Int,
    val columns: Int,
    val seats: List<String> = List(rows * columns) { "" },
    val labels: List<String> = List(rows) { "" },
) {
    val seatCount: Int get() = rows * columns

    val placed: Int get() = seats.count { it.isNotBlank() }

    /** The layout's own name; empty unless the teacher labelled its rows. */
    val name: String get() = labels.filter { it.isNotBlank() }.joinToString(" / ")

    /** The roll at a row-major seat index, or empty when that seat is unassigned. */
    fun seat(index: Int): String = seats.getOrElse(index) { "" }

    /**
     * [students] in seat order so the grid and the room agree: placed seats first, row-major,
     * then everyone the plan does not place, by roll. A seat naming a roll nobody on the roster
     * has is skipped. With no seats the roster comes back untouched.
     */
    fun order(students: List<Student>): List<Student> {
        if (placed == 0 || students.isEmpty()) return students
        val known = students.associateBy { RollCallProtocol.cleanRoll(it.roll) }
        val placedStudents = seats.mapNotNull { known[RollCallProtocol.cleanRoll(it)] }.distinct()
        val placedRolls = placedStudents.mapTo(HashSet()) { RollCallProtocol.cleanRoll(it.roll) }
        val unplaced =
            students
                .filter { RollCallProtocol.cleanRoll(it.roll) !in placedRolls }
                .sortedBy { it.roll }
        return placedStudents + unplaced
    }
}

/** The outcome of reading what the teacher typed; a rejection never throws. */
sealed class SeatingParse {
    data class Ok(
        val plan: SeatingPlan,
    ) : SeatingParse()

    /** [detail] is the offending token, when one names the problem better than the sentence. */
    data class Failed(
        val problem: SeatingProblem,
        val detail: String = "",
    ) : SeatingParse()
}

/** Why a layout was refused; the UI turns each reason into one sentence. */
enum class SeatingProblem {
    EMPTY,
    BAD_SIZE,
    ZERO_SIZE,
    TOO_LARGE,
    BAD_ROLL,
    DUPLICATE_ROLL,
}

/**
 * Reads and writes the three layouts a teacher types or pastes: "6x8", "rows 6 cols 8", and one
 * line per row either as plain CSV ("A1,A2") or named ("Front left|A1,A2"). Rows are capped at
 * [MAX_SIDE] so a typo cannot ask the grid for a million tiles.
 */
object Seating {
    const val MAX_SIDE = 40

    /** A paste longer than this is a wrong file, not a layout. */
    const val MAX_TEXT = 4_000

    private val DIMS_X = Regex("""^(\d+)\s*[x*]\s*(\d+)$""", RegexOption.IGNORE_CASE)
    private val DIMS_ROWS_COLS = Regex("""^rows?\s+(\d+)\s*,?\s*cols?\s+(\d+)$""", RegexOption.IGNORE_CASE)
    private val BY_SIZE = Regex("""^\d+\D+\d+$""")

    fun parse(text: String): SeatingParse {
        val body = text.removePrefix("\uFEFF").trim()
        if (body.isEmpty()) return SeatingParse.Failed(SeatingProblem.EMPTY)
        if (body.length > MAX_TEXT) return SeatingParse.Failed(SeatingProblem.TOO_LARGE)
        val compact = body.replace(Regex("""\s+"""), " ")
        DIMS_X.matchEntire(compact)?.let { return sized(it) }
        DIMS_ROWS_COLS.matchEntire(compact)?.let { return sized(it) }

        val lines =
            body
                .lineSequence()
                .map(String::trim)
                .filter(String::isNotEmpty)
                .toList()
        val named = lines.any { '|' in it }
        if (lines.size > MAX_SIDE) return SeatingParse.Failed(SeatingProblem.TOO_LARGE)
        // One line with no seat separator is meant as a size unless it is a single roll number.
        if (!named && lines.size == 1 && ',' !in lines[0]) {
            val lone = lines[0]
            val looksLikeSize =
                lone.any(Char::isWhitespace) ||
                    lone.contains('x', true) ||
                    lone.startsWith("row", true) ||
                    BY_SIZE.matches(lone)
            if (looksLikeSize) return SeatingParse.Failed(SeatingProblem.BAD_SIZE)
        }

        val columns = lines.maxOf { splitRow(it, named).seats.size }
        if (columns > MAX_SIDE) return SeatingParse.Failed(SeatingProblem.TOO_LARGE)
        val seats = MutableList(lines.size * columns) { "" }
        val labels = MutableList(lines.size) { "" }
        val seen = HashSet<String>()
        lines.forEachIndexed { row, line ->
            val parts = splitRow(line, named)
            labels[row] = parts.label
            parts.seats.forEachIndexed { column, raw ->
                val roll = RollCallProtocol.cleanRoll(raw)
                if (raw.isNotBlank() && roll.isEmpty()) return SeatingParse.Failed(SeatingProblem.BAD_ROLL, raw.take(8))
                if (roll.isEmpty()) return@forEachIndexed
                if (!seen.add(roll)) return SeatingParse.Failed(SeatingProblem.DUPLICATE_ROLL, roll)
                seats[row * columns + column] = roll
            }
        }
        return SeatingParse.Ok(SeatingPlan(lines.size, columns, seats, labels))
    }

    /** The canonical text for [plan]: dimensions alone, or one labelled row per line. */
    fun export(plan: SeatingPlan): String {
        if (plan.placed == 0) return "${plan.rows}x${plan.columns}"
        return (0 until plan.rows).joinToString("\n") { row ->
            val label = plan.labels.getOrElse(row) { "" }
            val seats =
                (0 until plan.columns).joinToString(",") { column ->
                    plan.seats.getOrElse(row * plan.columns + column) { "" }
                }
            "$label|$seats"
        }
    }

    private fun sized(match: MatchResult): SeatingParse {
        val rows = match.groupValues[1].toIntOrNull() ?: return SeatingParse.Failed(SeatingProblem.TOO_LARGE)
        val columns = match.groupValues[2].toIntOrNull() ?: return SeatingParse.Failed(SeatingProblem.TOO_LARGE)
        if (rows <= 0 || columns <= 0) return SeatingParse.Failed(SeatingProblem.ZERO_SIZE)
        if (rows > MAX_SIDE || columns > MAX_SIDE) return SeatingParse.Failed(SeatingProblem.TOO_LARGE)
        return SeatingParse.Ok(SeatingPlan(rows, columns))
    }

    private class Row(
        val label: String,
        val seats: List<String>,
    )

    private fun splitRow(
        line: String,
        named: Boolean,
    ): Row {
        val label = if (named && '|' in line) RollCallProtocol.cleanName(line.substringBefore('|')) else ""
        val seatText = if (named && '|' in line) line.substringAfter('|') else line
        return Row(label, seatText.split(','))
    }
}

/**
 * The plan file: one small versioned JSON object in app-private storage. A future version reads
 * as no plan instead of being misread, and [decode] never throws.
 */
object SeatingJson {
    const val VERSION = 1

    @Serializable
    private class StoredPlan(
        val version: Int,
        val rows: Int,
        val columns: Int,
        val seats: List<String>,
        val labels: List<String>,
    )

    private val json =
        Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

    fun encode(plan: SeatingPlan): String =
        json.encodeToString(
            StoredPlan.serializer(),
            StoredPlan(SeatingJson.VERSION, plan.rows, plan.columns, plan.seats, plan.labels),
        )

    fun decode(text: String): SeatingPlan? =
        runCatching {
            json.decodeFromString(StoredPlan.serializer(), text).toPlan()
        }.getOrNull()

    private fun StoredPlan.toPlan(): SeatingPlan? {
        if (version != SeatingJson.VERSION) return null
        if (rows !in 1..Seating.MAX_SIDE || columns !in 1..Seating.MAX_SIDE) return null
        if (seats.size != rows * columns || labels.size != rows) return null
        val tooLong =
            seats.any { it.length > RollCallProtocol.MAX_ROLL } ||
                labels.any { it.length > RollCallProtocol.MAX_NAME }
        if (tooLong) return null
        return SeatingPlan(rows, columns, seats, labels)
    }
}

/** Where the plan is remembered; a store is a file on the phone and a map in tests. */
interface SeatingStore {
    fun load(): SeatingPlan?

    /** Passing null forgets the plan. */
    fun save(plan: SeatingPlan?)
}

/** One JSON file in app-private storage; an unreadable or unwritable file is simply no plan. */
class FileSeatingStore(
    private val file: File,
) : SeatingStore {
    override fun load(): SeatingPlan? =
        runCatching {
            if (!file.isFile) null else SeatingJson.decode(file.readText())
        }.getOrNull()

    override fun save(plan: SeatingPlan?) {
        runCatching {
            if (plan == null) {
                file.delete()
                return
            }
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(SeatingJson.encode(plan))
            // Rename over an existing file fails on some file systems; the copy is still atomic.
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }
}
