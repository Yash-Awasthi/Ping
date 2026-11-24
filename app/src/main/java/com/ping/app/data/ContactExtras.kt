// SPDX-License-Identifier: MIT
package com.ping.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Bump when a stored field changes meaning; older apps then ignore the file instead of misreading it. */
const val CONTACT_EXTRAS_VERSION = 1

/** A fixed tag, so the UI can name each one and a chip cannot invent a new label. */
@Serializable
enum class ContactLabel {
    WORK,
    PERSONAL,
    FAMILY,
}

/** One dated line in a contact's note history; [at] is epoch millis. */
@Serializable
data class ContactNote(
    val text: String,
    val at: Long,
)

/** A label/value pair the owner adds, such as "Matrix" and "@ada:matrix.org". */
@Serializable
data class ContactField(
    val name: String,
    val value: String,
)

/**
 * Everything the owner keeps about a card beyond the swapped fields: labels, custom fields and the
 * note history. Held in an app-private JSON file rather than the database, so no migration is needed.
 *
 * Every constructor and reader passes through [sanitised], which enforces the caps below; a hostile
 * import can therefore not grow the file without bound.
 */
@Serializable
data class ContactExtras(
    val labels: Set<ContactLabel> = emptySet(),
    val fields: List<ContactField> = emptyList(),
    val notes: List<ContactNote> = emptyList(),
) {
    /** [this] with [label] added when [on], removed otherwise. */
    fun withLabel(
        label: ContactLabel,
        on: Boolean,
    ): ContactExtras = copy(labels = if (on) labels + label else labels - label).sanitised()

    /** [this] with [name] set to [value]; a blank value removes the field instead. */
    fun withField(
        name: String,
        value: String,
    ): ContactExtras {
        val n = name.trim()
        if (n.isBlank()) return this
        val v = value.trim()
        if (v.isBlank()) return withoutField(n)
        val kept = fields.filterNot { it.name.equals(n, ignoreCase = true) }
        return copy(fields = (kept + ContactField(n, v)).take(MAX_FIELDS)).sanitised()
    }

    /** [this] without the field named [name], ignoring case. */
    fun withoutField(name: String): ContactExtras =
        copy(fields = fields.filterNot { it.name.equals(name.trim(), ignoreCase = true) }).sanitised()

    /** [this] with [text] as the newest note; the oldest is dropped once [MAX_NOTES] is reached. */
    fun withNote(
        text: String,
        at: Long,
    ): ContactExtras {
        val t = text.trim()
        if (t.isBlank()) return this
        return copy(notes = (listOf(ContactNote(t, at)) + notes).take(MAX_NOTES)).sanitised()
    }

    /** [this] without the note at [index]; an index outside the list changes nothing. */
    fun withoutNote(index: Int): ContactExtras =
        if (index !in notes.indices) this else copy(notes = notes.filterIndexed { i, _ -> i != index }).sanitised()

    /** Clamped, de-blanked and de-duplicated copy, so stored extras always fit the caps. */
    fun sanitised(): ContactExtras {
        val cleanLabels = labels.distinct().sortedBy { it.ordinal }.toSet()
        val seen = mutableSetOf<String>()
        val cleanFields =
            fields
                .filter { it.name.isNotBlank() && it.value.isNotBlank() }
                .map {
                    ContactField(
                        it.name.trim().take(MAX_FIELD_NAME),
                        it.value.trim().take(MAX_FIELD_VALUE),
                    )
                }.filter { seen.add(it.name.lowercase()) }
                .take(MAX_FIELDS)
        val cleanNotes =
            notes
                .filter { it.text.isNotBlank() }
                .map { ContactNote(it.text.trim().take(MAX_NOTE_LENGTH), it.at) }
                .take(MAX_NOTES)
        return ContactExtras(cleanLabels, cleanFields, cleanNotes)
    }

    companion object {
        const val MAX_NOTES = 50
        const val MAX_NOTE_LENGTH = 2_000
        const val MAX_FIELDS = 20
        const val MAX_FIELD_NAME = 40
        const val MAX_FIELD_VALUE = 200
        const val MAX_STORED_CONTACTS = 5_000
    }
}

/** The whole file: a version and one [ContactExtras] per contact id. */
@Serializable
data class ContactExtrasFile(
    val version: Int = CONTACT_EXTRAS_VERSION,
    val contacts: Map<String, ContactExtras> = emptyMap(),
)

private val extrasJson =
    Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

/**
 * JSON for [ContactExtras]; decode never throws and never returns more than the caps allow, so a
 * corrupt, truncated or hostile file reads as empty extras instead of breaking the screen.
 */
object ContactExtrasCodec {
    fun encode(extras: ContactExtras): String =
        extrasJson.encodeToString(ContactExtras.serializer(), extras.sanitised())

    fun decode(text: String): ContactExtras =
        runCatching { extrasJson.decodeFromString(ContactExtras.serializer(), text) }
            .getOrNull()
            ?.sanitised()
            ?: ContactExtras()

    fun encodeFile(contacts: Map<String, ContactExtras>): String {
        val clean =
            contacts.entries
                .filter { it.key.isNotBlank() }
                .take(ContactExtras.MAX_STORED_CONTACTS)
                .associate { it.key to it.value.sanitised() }
        return extrasJson.encodeToString(ContactExtrasFile.serializer(), ContactExtrasFile(contacts = clean))
    }

    fun decodeFile(text: String): Map<String, ContactExtras> {
        val file =
            runCatching { extrasJson.decodeFromString(ContactExtrasFile.serializer(), text) }.getOrNull()
                ?: return emptyMap()
        if (file.version != CONTACT_EXTRAS_VERSION) return emptyMap()
        return file.contacts.entries
            .filter { it.key.isNotBlank() }
            .take(ContactExtras.MAX_STORED_CONTACTS)
            .associate { it.key to it.value.sanitised() }
    }
}

/** Reads and writes the extras of each contact; the screen never touches the file directly. */
interface ContactExtrasStore {
    fun load(id: String): ContactExtras

    fun save(
        id: String,
        extras: ContactExtras,
    )

    fun delete(id: String)
}

/** The real store: one app-private JSON file, rewritten whole so a torn write cannot half-apply. */
class FileContactExtrasStore(
    private val file: File,
) : ContactExtrasStore {
    @Synchronized
    override fun load(id: String): ContactExtras = read()[id]?.sanitised() ?: ContactExtras()

    @Synchronized
    override fun save(
        id: String,
        extras: ContactExtras,
    ) {
        if (id.isBlank()) return
        val clean = extras.sanitised()
        val all = read().toMutableMap()
        if (clean.labels.isEmpty() && clean.fields.isEmpty() && clean.notes.isEmpty()) {
            all.remove(id)
        } else {
            all[id] = clean
        }
        write(all)
    }

    @Synchronized
    override fun delete(id: String) {
        if (id.isBlank()) return
        val all = read().toMutableMap()
        if (all.remove(id) != null) write(all)
    }

    private fun read(): Map<String, ContactExtras> {
        if (!file.isFile) return emptyMap()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyMap()
        return ContactExtrasCodec.decodeFile(text)
    }

    private fun write(contacts: Map<String, ContactExtras>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(ContactExtrasCodec.encodeFile(contacts))
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

/** In-memory store for previews and tests; nothing touches the disk. */
class MemoryContactExtrasStore : ContactExtrasStore {
    private val rows = mutableMapOf<String, ContactExtras>()

    @Synchronized
    override fun load(id: String): ContactExtras = rows[id]?.sanitised() ?: ContactExtras()

    @Synchronized
    override fun save(
        id: String,
        extras: ContactExtras,
    ) {
        if (id.isBlank()) return
        rows[id] = extras.sanitised()
    }

    @Synchronized
    override fun delete(id: String) {
        rows.remove(id)
    }
}
