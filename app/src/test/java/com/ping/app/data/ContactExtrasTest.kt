// SPDX-License-Identifier: MIT
package com.ping.app.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * The extras file is written by hand edits and read on every card open, so it has to round-trip and
 * to fail soft: a half-written or hostile file must read as empty extras, never as a crash or as
 * unbounded storage.
 */
class ContactExtrasTest {
    @TempDir
    lateinit var dir: Path

    private fun store(): FileContactExtrasStore = FileContactExtrasStore(File(dir.toFile(), "contact-extras.json"))

    private val full =
        ContactExtras(
            labels = setOf(ContactLabel.WORK, ContactLabel.FAMILY),
            fields = listOf(ContactField("Matrix", "@ada:matrix.org"), ContactField("Site", "ada.dev")),
            notes = listOf(ContactNote("newest", 3), ContactNote("oldest", 1)),
        )

    @Test
    fun `a file store round trips labels, fields and notes per contact`() {
        val store = store()
        store.save("ada", full)
        store.save("grace", ContactExtras(labels = setOf(ContactLabel.PERSONAL)))
        assertEquals(full, store.load("ada"))
        assertEquals(setOf(ContactLabel.PERSONAL), store.load("grace").labels)
        assertEquals(ContactExtras(), store.load("nobody"))
    }

    @Test
    fun `saving empty extras removes the contact and delete touches only one id`() {
        val store = store()
        store.save("ada", full)
        store.save("grace", full)
        store.save("ada", ContactExtras())
        assertEquals(ContactExtras(), store.load("ada"))
        assertEquals(full, store.load("grace"))
        store.delete("grace")
        assertEquals(ContactExtras(), store.load("grace"))
    }

    @Test
    fun `a corrupt or truncated file reads as empty extras`() {
        val file = File(dir.toFile(), "contact-extras.json")
        file.writeText("{\"version\":1,\"contacts\":{\"ada\":")
        assertEquals(ContactExtras(), store().load("ada"))
        file.writeText("\u0000\u0001not json\u0000")
        assertEquals(ContactExtras(), store().load("ada"))
        file.writeText("")
        assertEquals(ContactExtras(), store().load("ada"))
    }

    @Test
    fun `a truncation of a good file still reads as empty extras`() {
        val store = store()
        store.save("ada", full)
        val text = File(dir.toFile(), "contact-extras.json").readText()
        File(dir.toFile(), "contact-extras.json").writeText(text.substring(0, text.length / 2))
        assertEquals(ContactExtras(), store.load("ada"))
    }

    @Test
    fun `a file from another version is ignored instead of misread`() {
        File(dir.toFile(), "contact-extras.json")
            .writeText("{\"version\":99,\"contacts\":{\"ada\":{\"labels\":[\"WORK\"]}}}")
        assertEquals(ContactExtras(), store().load("ada"))
    }

    @Test
    fun `a hostile payload is capped on read`() {
        val notes = (1..200).joinToString(",") { """{"text":"note $it","at":$it}""" }
        val fields = (1..100).joinToString(",") { """{"name":"n$it","value":"v"}""" }
        val raw = """{"labels":["WORK","PERSONAL","FAMILY"],"fields":[$fields],"notes":[$notes]}"""
        val capped = ContactExtrasCodec.decode(raw)
        assertEquals(ContactExtras.MAX_NOTES, capped.notes.size)
        assertEquals(ContactExtras.MAX_FIELDS, capped.fields.size)
        assertEquals(3, capped.labels.size)

        val longText = "x".repeat(5_000)
        val longNote = ContactExtrasCodec.decode("""{"notes":[{"text":"$longText","at":1}]}""")
        assertEquals(ContactExtras.MAX_NOTE_LENGTH, longNote.notes[0].text.length)

        val wideJson = """{"fields":[{"name":"${"n".repeat(100)}","value":"${"v".repeat(1_000)}"}]}"""
        val wide = ContactExtrasCodec.decode(wideJson)
        assertEquals(ContactExtras.MAX_FIELD_NAME, wide.fields[0].name.length)
        assertEquals(ContactExtras.MAX_FIELD_VALUE, wide.fields[0].value.length)
    }

    @Test
    fun `a note goes to the top and the oldest falls off at the cap`() {
        var extras = ContactExtras()
        repeat(ContactExtras.MAX_NOTES + 5) { extras = extras.withNote("note $it", it.toLong()) }
        assertEquals(ContactExtras.MAX_NOTES, extras.notes.size)
        assertEquals("note ${ContactExtras.MAX_NOTES + 4}", extras.notes.first().text)
        assertTrue(extras.notes.none { it.text == "note 0" })
        extras = extras.withNote("   ", 1)
        assertEquals(ContactExtras.MAX_NOTES, extras.notes.size)
    }

    @Test
    fun `a field replaces the same name and a blank value removes it`() {
        var extras = ContactExtras().withField("Matrix", "@ada:matrix.org")
        extras = extras.withField("matrix", "@ada:elsewhere")
        assertEquals(1, extras.fields.size)
        assertEquals("@ada:elsewhere", extras.fields[0].value)
        extras = extras.withField("Matrix", " ")
        assertTrue(extras.fields.isEmpty())
        extras = extras.withField("  ", "value")
        assertTrue(extras.fields.isEmpty())
    }

    @Test
    fun `a label toggles and the set keeps a fixed order`() {
        var extras = ContactExtras().withLabel(ContactLabel.PERSONAL, true)
        extras = extras.withLabel(ContactLabel.WORK, true)
        assertEquals(listOf(ContactLabel.WORK, ContactLabel.PERSONAL), extras.labels.toList())
        extras = extras.withLabel(ContactLabel.PERSONAL, false)
        assertEquals(setOf(ContactLabel.WORK), extras.labels)
    }

    @Test
    fun `a blank id is never stored`() {
        val store = store()
        store.save("", full)
        assertEquals(ContactExtras(), store.load(""))
        assertTrue(!File(dir.toFile(), "contact-extras.json").exists())
    }

    @Test
    fun `an out of range note index changes nothing`() {
        assertEquals(full, full.withoutNote(9))
        assertEquals(full, full.withoutNote(-1))
    }
}
