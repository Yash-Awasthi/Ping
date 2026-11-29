package com.ping.app.ui.contacts

import com.ping.app.model.Contact
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ContactFilterTest {

    private val ada = Contact(id = "a", displayName = "Ada Lovelace", email = "ada@x.io", receivedAt = 1)
    private val bob = Contact(id = "b", displayName = "Bob", phone = "555", receivedAt = 3)
    private val cy = Contact(id = "c", displayName = "Cy", note = "met at PyCon", isFavorite = true, receivedAt = 2)

    @Test
    fun `blank query keeps everyone, favourites first then newest`() {
        assertEquals(listOf("c", "b", "a"), filterContacts(listOf(ada, bob, cy), "  ").map { it.id })
    }

    @Test
    fun `matches any field ignoring case`() {
        assertEquals(listOf("a"), filterContacts(listOf(ada, bob, cy), "LOVE").map { it.id })
        assertEquals(listOf("b"), filterContacts(listOf(ada, bob, cy), "555").map { it.id })
        assertEquals(listOf("c"), filterContacts(listOf(ada, bob, cy), "pycon").map { it.id })
    }

    private val zone = ZoneOffset.UTC
    private val now =
        LocalDate
            .parse("2026-11-26")
            .atTime(12, 0)
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()

    private fun on(
        day: String,
        name: String,
    ) = Contact(
        id = name,
        displayName = name,
        receivedAt =
            LocalDate
                .parse(day)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
    )

    @Test
    fun `a swap day, month or year selects on when the card arrived`() {
        val mon = on("2026-11-24", "Mon")
        val tue = on("2026-11-25", "Tue")
        val lastYear = on("2025-11-24", "Old")
        val pool = listOf(mon, tue, lastYear)
        assertEquals(listOf("Tue"), filterContacts(pool, "2026-11-25", now = now, zone = zone).map { it.id })
        assertEquals(listOf("Tue"), filterContacts(pool, "yesterday", now = now, zone = zone).map { it.id })
        assertEquals(2, filterContacts(pool, "2026-11", now = now, zone = zone).size)
        assertEquals(listOf("Old"), filterContacts(pool, "2025", now = now, zone = zone).map { it.id })
        assertEquals(0, filterContacts(pool, "2024-01-02", now = now, zone = zone).size)
    }

    @Test
    fun `the date words follow the given day, not the wall clock`() {
        val mon = on("2026-11-25", "Mon")
        val tue = on("2026-11-26", "Tue")
        val two = listOf(mon, tue)
        assertEquals(listOf("Tue"), filterContacts(two, "today", now = now, zone = zone).map { it.id })
        assertEquals(listOf("Mon"), filterContacts(two, "yesterday", now = now, zone = zone).map { it.id })
        assertEquals(2, filterContacts(two, "this week", now = now, zone = zone).size)
        val october =
            LocalDate
                .parse("2026-10-26")
                .atTime(12, 0)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli()
        assertEquals(0, filterContacts(two, "this month", now = october, zone = zone).size)
    }

    @Test
    fun `every term must match, so a name and a date narrow together`() {
        val adaNow = on("2026-11-24", "Ada")
        val bobNow = on("2026-11-25", "Bob")
        assertEquals(
            listOf("Ada"),
            filterContacts(listOf(adaNow, bobNow), "ada 2026-11", now = now, zone = zone).map { it.id },
        )
        assertEquals(0, filterContacts(listOf(adaNow, bobNow), "ada 2026-10", now = now, zone = zone).size)
    }

    @Test
    fun `a malformed date is just text and matches nothing`() {
        assertTrue(filterContacts(listOf(ada, bob, cy), "2026-13-40", now = now, zone = zone).isEmpty())
        assertEquals(listOf("a"), filterContacts(listOf(ada, bob, cy), "ada", now = now, zone = zone).map { it.id })
    }

    @Test
    fun `the chips narrow while the text query still applies`() {
        val memo = Contact(id = "m", displayName = "Memo", memo = "met at a talk", receivedAt = 5)
        assertEquals(listOf("m"), filterContacts(listOf(ada, bob, memo), "", ContactFilterKind.MEMO).map { it.id })
        assertEquals(listOf("c"), filterContacts(listOf(ada, bob, cy), "", ContactFilterKind.FAVOURITES).map { it.id })
        assertEquals(
            listOf("c"),
            filterContacts(listOf(ada, bob, cy), "pycon", ContactFilterKind.FAVOURITES).map { it.id },
        )
        assertTrue(filterContacts(listOf(ada), "pycon", ContactFilterKind.FAVOURITES, now = now, zone = zone).isEmpty())
    }

    @Test
    fun `this month only keeps cards swapped in the current month`() {
        val inside = on("2026-11-02", "In")
        val outside = on("2026-10-31", "Out")
        assertEquals(
            listOf(
                "In",
            ),
            filterContacts(listOf(inside, outside), "", ContactFilterKind.THIS_MONTH, now = now, zone = zone).map {
                it.id
            },
        )
    }
}
