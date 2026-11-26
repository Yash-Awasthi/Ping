// SPDX-License-Identifier: MIT
package com.ping.app.rollcall

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SeatingTest {
    private fun ok(text: String): SeatingPlan {
        val parsed = Seating.parse(text)
        assertTrue(parsed is SeatingParse.Ok, "expected a plan, got $parsed")
        return (parsed as SeatingParse.Ok).plan
    }

    private fun problem(text: String): SeatingProblem {
        val parsed = Seating.parse(text)
        assertTrue(parsed is SeatingParse.Failed, "expected a refusal, got $parsed")
        return (parsed as SeatingParse.Failed).problem
    }

    private fun student(roll: String) = Student(roll, roll, "")

    @Test
    fun `rows by columns can be typed four ways`() {
        listOf("6x8", "6 x 8", "6 X 8", "rows 6 cols 8", " row 6 col 8 ").forEach { text ->
            val plan = ok(text)
            assertEquals(6, plan.rows, text)
            assertEquals(8, plan.columns, text)
            assertEquals(0, plan.placed, text)
            assertEquals(48, plan.seatCount, text)
        }
    }

    @Test
    fun `nonsense is refused with a reason and never throws`() {
        assertEquals(SeatingProblem.EMPTY, problem(""))
        assertEquals(SeatingProblem.EMPTY, problem("   \n "))
        assertEquals(SeatingProblem.ZERO_SIZE, problem("0x8"))
        assertEquals(SeatingProblem.ZERO_SIZE, problem("6 x 0"))
        assertEquals(SeatingProblem.TOO_LARGE, problem("41x8"))
        assertEquals(SeatingProblem.TOO_LARGE, problem("6 x 41"))
        assertEquals(SeatingProblem.BAD_SIZE, problem("six x eight"))
        assertEquals(SeatingProblem.BAD_SIZE, problem("rows 6 cols eight"))
        assertEquals(SeatingProblem.BAD_SIZE, problem("6 by 8"))
        assertEquals(SeatingProblem.BAD_SIZE, problem("6x"))
        assertEquals(SeatingProblem.TOO_LARGE, problem((1..41).joinToString("\n") { "A$it" }))
        assertEquals(SeatingProblem.TOO_LARGE, problem("A".repeat(Seating.MAX_TEXT + 1)))
    }

    @Test
    fun `a named layout fills seats row by row`() {
        val plan = ok("Front left|A1,A2\nFront right|B1,B2")
        assertEquals(2, plan.rows)
        assertEquals(2, plan.columns)
        assertEquals(listOf("A1", "A2", "B1", "B2"), plan.seats)
        assertEquals(listOf("Front left", "Front right"), plan.labels)
        assertEquals("Front left / Front right", plan.name)
        assertEquals(4, plan.placed)
        assertEquals("B1", plan.seat(2))
        assertEquals("", plan.seat(9))
    }

    @Test
    fun `plain csv is row-major and pads short rows`() {
        val plan = ok("A1,A2,A3\nB1,B2")
        assertEquals(2, plan.rows)
        assertEquals(3, plan.columns)
        assertEquals(listOf("A1", "A2", "A3", "B1", "B2", ""), plan.seats)
        assertEquals(1, ok("A1").placed)
    }

    @Test
    fun `a repeated roll or an impossible roll is refused`() {
        val duplicate = Seating.parse("A1,A2\nA1,A3") as SeatingParse.Failed
        assertEquals(SeatingProblem.DUPLICATE_ROLL, duplicate.problem)
        assertEquals("A1", duplicate.detail)
        assertEquals(SeatingProblem.BAD_ROLL, problem("A1,@@@"))
    }

    @Test
    fun `every accepted form exports back to an equal plan`() {
        listOf(
            "6x8",
            "Front left|A1,A2\nFront right|B1,B2",
            "A1,A2,A3\nB1,B2",
            "A1,A2",
        ).forEach { text ->
            val plan = ok(text)
            assertEquals(SeatingParse.Ok(plan), Seating.parse(Seating.export(plan)), text)
        }
        assertEquals("6x8", Seating.export(ok("6 x 8")))
    }

    @Test
    fun `the roster comes back in seat order with unplaced rolls last`() {
        val students =
            listOf(
                student("B2"),
                student("A1"),
                student("C3"),
                student("A2"),
            )
        val plan = ok("Front left|A1,A2\nFront right|B1,B2")
        assertEquals(listOf("A1", "A2", "B2", "C3"), plan.order(students).map { it.roll })
    }

    @Test
    fun `a seat nobody on the roster has is skipped`() {
        val plan = ok("Z9,A1")
        assertEquals(listOf("A1"), plan.order(listOf(student("A1"))).map { it.roll })
    }

    @Test
    fun `a plan with no seats leaves the roster alone`() {
        val students = listOf(student("B2"), student("A1"))
        assertEquals(students, ok("6x8").order(students))
    }

    @Test
    fun `the stored json round-trips and refuses damage or a newer version`() {
        val plan = ok("Front \"left\"|A1,A2\nFront right|B1,B2")
        assertEquals(plan, SeatingJson.decode(SeatingJson.encode(plan)))
        assertNull(SeatingJson.decode("not json"))
        assertNull(SeatingJson.decode("{\"version\":2,\"rows\":1,\"columns\":1,\"seats\":[\"A1\"],\"labels\":[\"\"]}"))
        assertNull(SeatingJson.decode("{\"version\":1,\"rows\":2,\"columns\":2,\"seats\":[\"A1\"],\"labels\":[\"\"]}"))
        assertNull(SeatingJson.decode("{\"version\":1,\"rows\":0,\"columns\":2,\"seats\":[],\"labels\":[]}"))
    }

    @Test
    fun `the file store remembers a plan and treats a damaged file as none`(
        @TempDir dir: File,
    ) {
        val store = FileSeatingStore(File(dir, "seating.json"))
        assertNull(store.load())
        val plan = ok("Front left|A1,A2")
        store.save(plan)
        assertEquals(plan, store.load())
        File(dir, "seating.json").writeText("{broken")
        assertNull(store.load())
        store.save(plan)
        store.save(null)
        assertNull(store.load())
    }

    @Test
    fun `the in-memory store keeps the same contract`() {
        val store = MemorySeatingStore()
        assertNull(store.load())
        val plan = ok("6x8")
        store.save(plan)
        assertEquals(plan, store.load())
        store.save(null)
        assertNull(store.load())
    }
}

private class MemorySeatingStore : SeatingStore {
    private var plan: SeatingPlan? = null

    override fun load() = plan

    override fun save(plan: SeatingPlan?) {
        this.plan = plan
    }
}
