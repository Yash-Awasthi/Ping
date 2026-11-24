package com.ping.app.ui.contacts

import com.ping.app.model.Contact
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DuplicateFinderTest {

    private fun contact(
        id: String,
        name: String = "",
        phone: String = "",
        email: String = "",
        social: String = "",
        note: String = "",
        memo: String = "",
        receivedAt: Long = 1,
        favorite: Boolean = false,
    ) = Contact(
        id = id,
        displayName = name,
        phone = phone,
        email = email,
        social = social,
        note = note,
        memo = memo,
        receivedAt = receivedAt,
        isFavorite = favorite,
    )

    @Test
    fun `the same number written differently is one person`() {
        val a = contact("a", name = "Ada", phone = "+44 (20) 7946-0958")
        val b = contact("b", name = "Ada L", phone = "44 20 7946 0958")
        val group = findDuplicates(listOf(a, b)).single()
        assertEquals(DuplicateReason.PHONE, group.reason)
        assertEquals(setOf("a", "b"), group.contacts.map { it.id }.toSet())
    }

    @Test
    fun `email match ignores case and surrounding spaces`() {
        val a = contact("a", name = "Ada", email = "ADA@Example.COM ")
        val b = contact("b", name = "A. Lovelace", email = "ada@example.com")
        val group = findDuplicates(listOf(a, b)).single()
        assertEquals(DuplicateReason.EMAIL, group.reason)
    }

    @Test
    fun `a social link and its handle are one person`() {
        val a = contact("a", name = "Ada", social = "https://www.Instagram.com/Ada/")
        val b = contact("b", name = "A. L.", social = "@ada")
        val group = findDuplicates(listOf(a, b)).single()
        assertEquals(DuplicateReason.SOCIAL, group.reason)
    }

    @Test
    fun `same name alone never groups, but same name plus a note does`() {
        val a = contact("a", name = "Ada Lovelace")
        val b = contact("b", name = "ada lovelace")
        assertTrue(findDuplicates(listOf(a, b)).isEmpty(), "a shared name is not enough")

        val withNote =
            findDuplicates(
                listOf(a.copy(note = "met at PyCon"), b.copy(note = "Met at PyCon ")),
            ).single()
        assertEquals(DuplicateReason.NAME, withNote.reason)
    }

    @Test
    fun `blank or absent fields never match`() {
        val blank = contact("a", name = "")
        val blank2 = contact("b", name = "  ")
        val noted = contact("c", name = "", note = "pycon")
        val noted2 = contact("d", name = " ", note = "pycon")
        assertTrue(findDuplicates(listOf(blank, blank2)).isEmpty())
        assertTrue(findDuplicates(listOf(noted, noted2)).isEmpty())
        assertTrue(findDuplicates(listOf(blank, noted)).isEmpty())
    }

    @Test
    fun `groups that overlap become one group`() {
        val a = contact("a", name = "A", phone = "555")
        val b = contact("b", name = "B", phone = "555", email = "b@x.io")
        val c = contact("c", name = "C", email = "B@X.IO")
        val group = findDuplicates(listOf(a, b, c)).single()
        assertEquals(3, group.contacts.size)
        assertEquals(DuplicateReason.PHONE, group.reason)
    }

    @Test
    fun `unrelated cards stay apart`() {
        val a = contact("a", name = "Ada", phone = "111", email = "ada@x.io")
        val b = contact("b", name = "Bo", phone = "222", email = "bo@x.io")
        assertTrue(findDuplicates(listOf(a, b)).isEmpty())
    }

    @Test
    fun `the key and the members are stable whatever the input order`() {
        val a = contact("a", name = "Ada", phone = "111")
        val b = contact("b", name = "Ada", phone = "111", email = "ada@x.io")
        val c = contact("c", name = "Ada", email = "ADA@x.io", social = "ada")
        val one = findDuplicates(listOf(a, b, c)).single()
        val two = findDuplicates(listOf(c, a, b)).single()
        assertEquals(one.key, two.key)
        assertEquals(one.contacts.map { it.id }.toSet(), two.contacts.map { it.id }.toSet())
        val ids = one.contacts.map { it.id }
        assertEquals(one.key, ids.sorted().joinToString("|"))
    }

    @Test
    fun `the suggested survivor is the card with the most filled fields`() {
        val sparse = contact("a", name = "Ada", phone = "111")
        val rich = contact("b", name = "Ada", phone = "111", email = "ada@x.io", note = "met")
        val group = findDuplicates(listOf(sparse, rich)).single()
        assertEquals("b", group.keep.id)
        assertEquals("a", group.duplicates.single().id)
    }

    @Test
    fun `merge keeps the survivor, fills blanks and records the other values in the note`() {
        val keep = contact("keep", name = "Ada", phone = "111", social = "ada", note = "met at PyCon")
        val other =
            contact(
                id = "other",
                name = "Ada L",
                phone = "222",
                email = "ada@x.io",
                social = "ada",
                note = "works at X",
                memo = "coffee at the cafe",
                favorite = true,
            )
        val group = findDuplicates(listOf(keep, other)).single()

        val merged = merge(group, keep)

        assertEquals("keep", merged.id)
        assertEquals("Ada", merged.displayName)
        assertEquals("111", merged.phone, "the survivor's number stays")
        assertEquals("ada@x.io", merged.email, "a blank field is filled")
        assertEquals("met at PyCon", merged.note.lineSequence().first())
        assertTrue(merged.note.contains("works at X"))
        assertTrue(merged.note.contains("222"), "the conflicting number is recorded, not dropped")
        assertEquals("coffee at the cafe", merged.memo)
        assertTrue(merged.isFavorite)
    }

    @Test
    fun `merge can keep the other card and uses the given labels`() {
        val keep = contact("keep", name = "Ada", phone = "111", social = "ada")
        val other = contact("other", name = "Ada L", phone = "222", social = "ada", note = "met")
        val group = findDuplicates(listOf(keep, other)).single()

        val merged =
            merge(
                group,
                other,
                MergeLabels(
                    mergedFrom = "zusammengefuehrt aus",
                    phone = "Telefon",
                ),
            )

        assertEquals("other", merged.id)
        assertEquals("222", merged.phone)
        assertEquals("met", merged.note.lineSequence().first())
        assertTrue(merged.note.contains("zusammengefuehrt aus Ada: Telefon 111"))
    }

    @Test
    fun `merging a single card returns it untouched`() {
        val only = contact("only", name = "Ada", phone = "111")
        val group = DuplicateGroup(key = "only", reason = DuplicateReason.PHONE, contacts = listOf(only))
        assertEquals(only, merge(group, only))
        assertFalse(merge(group, only).note.contains("merged from"))
    }
}
