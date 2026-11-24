// SPDX-License-Identifier: MIT
package com.ping.app.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Golden files for the vCard reader and writer: real 2.1, 3.0 and 4.0 cards as other phones write
 * them, names with commas, semicolons, escaped backslashes and non-Latin scripts, and a byte-level
 * expectation for what Ping exports.
 */
class ContactVCardTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/vcard/$name")) { "missing fixture /vcard/$name" }
            .bufferedReader(Charsets.UTF_8)
            .readText()
            // Fixtures carry the repo's line endings; a vCard is compared line by line.
            .replace("\r\n", "\n")

    private fun parsed(name: String): List<Contact> = Contact.fromVCards(fixture(name))

    private fun card(
        displayName: String,
        phone: String = "",
        email: String = "",
        social: String = "",
        note: String = "",
    ) = Contact(displayName = displayName, phone = phone, email = email, social = social, note = note)

    private fun assertCard(
        c: Contact,
        displayName: String,
        phone: String = "",
        email: String = "",
        social: String = "",
        note: String = "",
    ) {
        assertEquals(displayName, c.displayName, "display name")
        assertEquals(phone, c.phone, "phone")
        assertEquals(email, c.email, "email")
        assertEquals(social, c.social, "social")
        assertEquals(note, c.note, "note")
    }

    @Test
    fun `vCard 2_1 with quoted-printable and a soft line break`() {
        val cards = parsed("vcard21-quoted-printable.vcf")
        assertEquals(1, cards.size)
        assertCard(
            cards[0],
            displayName = "Aditya Sharma",
            phone = "+91 98765 43210",
            email = "aditya@example.com",
            note = "Met at the\r\nconference",
        )
    }

    @Test
    fun `vCard 3_0 with escaped commas, semicolons and backslashes`() {
        val cards = parsed("vcard30-escaped.vcf")
        assertEquals(1, cards.size)
        assertCard(
            cards[0],
            displayName = "Dr. Aditya Sharma, PhD",
            phone = "+91-22-4000-1234",
            email = "aditya.sharma@example.com",
            social = "https://example.com/aditya?ref=ping",
            note = "Line one\nLine two with a comma, a semicolon; and a backslash\\",
        )
    }

    @Test
    fun `vCard 4_0 keeps FN, drops the typed tel scheme and reads grouped lines`() {
        val cards = parsed("vcard40-typed.vcf")
        assertEquals(1, cards.size)
        assertCard(
            cards[0],
            displayName = "Aditya Sharma",
            phone = "+919876543210",
            email = "aditya@work.example",
            social = "https://ping.example/@aditya",
            note = "Plays tabla; lives in Pune",
        )
    }

    @Test
    fun `names in every script survive import`() {
        val cards = parsed("nonlatin-names.vcf")
        assertEquals(
            listOf("Адитя Шарма", "आदित्य शर्मा", "シャルマ・アディティヤ", "ياسمين الشمري", "李小龙 🐉"),
            cards.map { it.displayName },
        )
        assertEquals("aditya@пример.рф", cards[0].email)
        assertEquals("+966 50 123 4567", cards[3].phone)
        assertEquals("bruce@example.cn", cards[4].email)
    }

    @Test
    fun `a card with no field Ping keeps is dropped`() {
        val cards = parsed("nonlatin-names.vcf")
        assertEquals(5, cards.size, "the trailing empty VCARD is not a contact")
        assertTrue(cards.none { it.isEmptyCard })
    }

    @Test
    fun `import then export then import gives the same contacts`() {
        val first = parsed("roundtrip-input.vcf")
        assertEquals(2, first.size)
        assertCard(
            first[0],
            displayName = "Comma, Semicolon; Person",
            phone = "+1 (415) 555-0142",
            email = "comma@example.com",
            note = "Multi-line note\nspanning lines, with a semicolon; and a comma",
        )
        assertEquals("O'Brien-Ñuñez", first[1].displayName)
        assertEquals("+34 600 000 000", first[1].phone)

        val second = Contact.fromVCards(Contact.toVCards(first))
        assertEquals(first.size, second.size)
        first.zip(second).forEach { (a, b) ->
            assertCard(b, a.displayName, a.phone, a.email, a.social, a.note)
        }
    }

    @Test
    fun `export matches the golden file byte for byte`() {
        val contacts =
            listOf(
                card(
                    displayName = "Aditya Sharma, PhD",
                    phone = "+91 98765 43210",
                    email = "aditya@example.com",
                    social = "https://example.com/aditya",
                    note = "Met at the conference\nSecond line; ok",
                ),
                card(displayName = "आदित्य शर्मा"),
                card(displayName = "", phone = "+1 415 555 0142", email = "x@y.example"),
                card(displayName = "Semi; colon, comma\\back"),
            )
        // Normalise the writer's CRLF so the golden file can live in the repo's line endings.
        val written = Contact.toVCards(contacts).replace("\r\n", "\n")
        assertEquals(fixture("export-golden.vcf"), written)
    }
}
