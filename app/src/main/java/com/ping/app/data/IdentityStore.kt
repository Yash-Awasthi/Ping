// SPDX-License-Identifier: MIT
package com.ping.app.data

import android.content.Context
import com.ping.app.model.Profile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val IDENTITY_VERSION = 1

/** File name inside the app-private files dir; a second profile row would need a Room migration. */
private const val IDENTITIES_FILE = "identities.json"

/** Bounds from the storage contract: a crafted file cannot grow the screen or the file without end. */
internal const val MAX_IDENTITIES = 8
internal const val MAX_ID_LENGTH = 64
internal const val MAX_LABEL_LENGTH = 24
internal const val MAX_NAME_LENGTH = 80
internal const val MAX_PHONE_LENGTH = 40
internal const val MAX_EMAIL_LENGTH = 120
internal const val MAX_SOCIAL_LENGTH = 120
internal const val MAX_NOTE_LENGTH = 280

/** One saved self-card: the same fields as [Profile], plus the label the switcher shows. */
@Serializable
data class Identity(
    val id: String,
    val label: String = "",
    val displayName: String = "",
    val phone: String = "",
    val email: String = "",
    val social: String = "",
    val note: String = "",
)

/** Every saved card plus the one a swap would send right now. */
@Serializable
data class IdentityBook(
    val identities: List<Identity> = emptyList(),
    val activeId: String = "",
) {
    /** The active card; an unknown [activeId] falls back to the first card. */
    val active: Identity?
        get() = identities.firstOrNull { it.id == activeId } ?: identities.firstOrNull()

    /** Trims, bounds and de-duplicates, and points [activeId] at a card that exists. */
    fun normalized(): IdentityBook {
        val bounded = identities.map { it.bounded() }.distinctBy { it.id }
        if (bounded.isEmpty()) return IdentityBook()
        val active = if (bounded.any { it.id == activeId }) activeId else bounded.first().id
        return IdentityBook(bounded, active)
    }
}

@Serializable
private class IdentityFile(
    val version: Int,
    val activeId: String,
    val identities: List<Identity>,
)

private val json =
    Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

/** The card a swap sends; [ProfileRepository] restamps `updatedAt`. */
fun Identity.toProfile(): Profile =
    Profile(
        displayName = displayName,
        phone = phone,
        email = email,
        social = social,
        note = note,
        updatedAt = 0,
    )

private fun Identity.bounded(): Identity =
    copy(
        id = id.trim().take(MAX_ID_LENGTH).ifBlank { UUID.randomUUID().toString() },
        label = label.trim().take(MAX_LABEL_LENGTH),
        displayName = displayName.trim().take(MAX_NAME_LENGTH),
        phone = phone.trim().take(MAX_PHONE_LENGTH),
        email = email.trim().take(MAX_EMAIL_LENGTH),
        social = social.trim().take(MAX_SOCIAL_LENGTH),
        note = note.trim().take(MAX_NOTE_LENGTH),
    )

/**
 * The saved self-cards, with the active one mirrored into the single Room profile.
 *
 * The room swap reads [ProfileRepository] only, so [activate] and every write to the active card
 * also write the Room row: the file is the library, the Room row is what goes on the wire.
 */
interface Identities {
    /** The current library, or null before [load] finishes. */
    val state: StateFlow<IdentityBook?>

    /** Reads the file, seeding one card from the Room profile on a fresh install. */
    suspend fun load(): IdentityBook

    /** Adds or replaces [identity]; no-op past [MAX_IDENTITIES] for a new card. */
    suspend fun save(identity: Identity): IdentityBook

    /** Writes the editor fields into the active card and, through it, the Room profile. */
    suspend fun saveActive(
        displayName: String,
        phone: String,
        email: String,
        social: String,
        note: String,
    ): IdentityBook

    /** Adds a blank card with [label] without making it active, so the live card is untouched. */
    suspend fun add(label: String): IdentityBook

    /** Makes [id] the active card and writes it into the Room profile. */
    suspend fun activate(id: String): IdentityBook

    /** Removes [id]; the last card cannot be deleted, and a removed active card falls to the first. */
    suspend fun delete(id: String): IdentityBook
}

/** [Identities] over a JSON file; [writeActive] is the Room profile the swap actually reads. */
class FileIdentities(
    private val file: File,
    private val writeActive: suspend (Profile) -> Unit,
    private val seed: suspend () -> Profile? = { null },
) : Identities {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<IdentityBook?>(null)
    override val state: StateFlow<IdentityBook?> = _state.asStateFlow()

    override suspend fun load(): IdentityBook =
        mutex.withLock {
            val read = readBook()
            if (read.seeded) persist(read.book)
            publish(read.book)
            read.book
        }

    override suspend fun save(identity: Identity): IdentityBook =
        commit { book ->
            val card = identity.bounded()
            val isNew = book.identities.none { it.id == card.id }
            if (isNew && book.identities.size >= MAX_IDENTITIES) return@commit book
            val list =
                if (isNew) {
                    book.identities + card
                } else {
                    book.identities.map { if (it.id == card.id) card else it }
                }
            book.copy(identities = list)
        }

    override suspend fun saveActive(
        displayName: String,
        phone: String,
        email: String,
        social: String,
        note: String,
    ): IdentityBook =
        commit { book ->
            val active = book.active
            if (active == null) {
                if (book.identities.size >= MAX_IDENTITIES) return@commit book
                val card =
                    Identity(
                        id = UUID.randomUUID().toString(),
                        displayName = displayName,
                        phone = phone,
                        email = email,
                        social = social,
                        note = note,
                    )
                book.copy(identities = listOf(card))
            } else {
                book.copy(
                    identities =
                        book.identities.map {
                            if (it.id != active.id) {
                                it
                            } else {
                                it.copy(
                                    displayName = displayName,
                                    phone = phone,
                                    email = email,
                                    social = social,
                                    note = note,
                                )
                            }
                        },
                )
            }
        }

    override suspend fun add(label: String): IdentityBook =
        commit { book ->
            if (book.identities.size >= MAX_IDENTITIES) return@commit book
            // A new card is not auto-selected: choosing it would blank the live card before it is filled.
            book.copy(identities = book.identities + Identity(id = UUID.randomUUID().toString(), label = label))
        }

    override suspend fun activate(id: String): IdentityBook =
        commit { book ->
            if (book.identities.none { it.id == id }) book else book.copy(activeId = id)
        }

    override suspend fun delete(id: String): IdentityBook =
        commit { book ->
            if (book.identities.size <= 1) return@commit book
            val remaining = book.identities.filterNot { it.id == id }
            if (remaining.size == book.identities.size) book else book.copy(identities = remaining)
        }

    /**
     * Applies [change] under the lock, persists it, and mirrors the active card into the Room profile
     * whenever [change] made a different card active or changed the active card's fields.
     */
    private suspend fun commit(change: (IdentityBook) -> IdentityBook): IdentityBook =
        mutex.withLock {
            val before = _state.value ?: readBook().book
            val after = change(before).normalized()
            if (after == before) return@withLock before
            persist(after)
            if (after.active?.toProfile() != before.active?.toProfile()) {
                after.active?.let { writeActive(it.toProfile()) }
            }
            publish(after)
            after
        }

    private fun publish(book: IdentityBook) {
        _state.value = book
    }

    private suspend fun persist(book: IdentityBook) =
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            val payload = IdentityFile(IDENTITY_VERSION, book.activeId, book.identities)
            file.writeText(json.encodeToString(IdentityFile.serializer(), payload))
        }

    private data class Read(
        val book: IdentityBook,
        val seeded: Boolean,
    )

    /** Missing file seeds from the Room card; unreadable or foreign content is an empty library. */
    private suspend fun readBook(): Read =
        withContext(Dispatchers.IO) {
            val text = file.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
            if (text == null) return@withContext Read(seeded(), seeded = true)
            val decoded = runCatching { json.decodeFromString(IdentityFile.serializer(), text) }.getOrNull()
            if (decoded == null || decoded.version != IDENTITY_VERSION) {
                return@withContext Read(IdentityBook(), seeded = false)
            }
            Read(IdentityBook(decoded.identities, decoded.activeId).normalized(), seeded = false)
        }

    private suspend fun seeded(): IdentityBook {
        val profile = runCatching { seed() }.getOrNull() ?: return IdentityBook()
        return IdentityBook(
            identities =
                listOf(
                    Identity(
                        id = UUID.randomUUID().toString(),
                        displayName = profile.displayName,
                        phone = profile.phone,
                        email = profile.email,
                        social = profile.social,
                        note = profile.note,
                    ),
                ),
            activeId = "",
        ).normalized()
    }
}

/** The app's single [Identities]: a JSON file in app-private storage, mirroring Room on switch. */
@Singleton
class IdentityStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
        profiles: ProfileRepository,
    ) : Identities by FileIdentities(
            file = File(context.filesDir, IDENTITIES_FILE),
            writeActive = { profiles.save(it) },
            seed = { profiles.get() },
        )
