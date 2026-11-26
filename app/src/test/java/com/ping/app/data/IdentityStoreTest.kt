// SPDX-License-Identifier: MIT
package com.ping.app.data

import com.ping.app.model.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class IdentityStoreTest {

    @TempDir
    lateinit var dir: Path

    private val written = mutableListOf<Profile>()

    private fun store(
        file: File = File(dir.toFile(), "identities.json"),
        seed: suspend () -> Profile? = { null },
    ) = FileIdentities(file = file, writeActive = { written += it }, seed = seed)

    @Test
    fun `cards and the active choice survive a new instance`() =
        runBlocking {
            val file = File(dir.toFile(), "identities.json")
            val first = store(file)
            first.load()
            first.add("work")
            first.add("travel")
            val work =
                first.state.value!!
                    .identities
                    .first { it.label == "work" }
            first.activate(work.id)

            val reopened = store(file)
            val book = reopened.load()
            assertEquals(listOf("work", "travel"), book.identities.map { it.label })
            assertEquals(work.id, book.active?.id)
        }

    @Test
    fun `a fresh install seeds one card from the Room profile and keeps its fields`() =
        runBlocking {
            val seeded = store(seed = { Profile(displayName = "Ada", phone = "+1 555", note = "hi") })
            val book = seeded.load()
            val card = book.identities.single()
            assertEquals("Ada", card.displayName)
            assertEquals("+1 555", card.phone)
            assertEquals("hi", card.note)
            assertEquals(card.id, book.active?.id)

            val reopened = store()
            assertEquals(card, reopened.load().identities.single())
        }

    @Test
    fun `saving the active card writes it through to Room`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            store.load()
            store.saveActive("Ada L", "1", "a@x.io", "@ada", "met at PyCon")

            val last = written.last()
            assertEquals("Ada L", last.displayName)
            assertEquals("1", last.phone)
            assertEquals("a@x.io", last.email)
            assertEquals("@ada", last.social)
            assertEquals("met at PyCon", last.note)
            assertEquals(
                "Ada L",
                store.state.value!!
                    .active
                    ?.displayName,
            )
        }

    @Test
    fun `adding a card does not make it active or touch Room`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            store.load()
            val before = written.size

            val book = store.add("work")
            val work = book.identities.first { it.label == "work" }

            assertEquals("Ada", book.active?.displayName)
            assertEquals(
                "Ada",
                store.state.value!!
                    .active
                    ?.displayName,
            )
            assertEquals(before, written.size)
            assertTrue(book.identities.any { it.id == work.id })
        }

    @Test
    fun `saving a card that is not active leaves Room alone`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            store.load()
            val before = written.size
            val work = store.add("work").identities.first { it.label == "work" }

            store.save(work.copy(displayName = "Ada at work", email = "ada@work.example"))

            val book = store.state.value!!
            assertEquals("Ada", book.active?.displayName)
            assertEquals("Ada at work", book.identities.first { it.id == work.id }.displayName)
            assertEquals(before, written.size)
        }

    @Test
    fun `switching cards writes the selected card into Room`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            store.load()
            val work = store.add("work").identities.first { it.label == "work" }
            store.save(work.copy(displayName = "Ada at work", email = "ada@work.example"))

            store.activate(work.id)

            val last = written.last()
            assertEquals("Ada at work", last.displayName)
            assertEquals("ada@work.example", last.email)
            assertEquals(
                work.id,
                store.state.value!!
                    .active
                    ?.id,
            )
        }

    @Test
    fun `the last card cannot be deleted`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            val book = store.load()
            val only = book.identities.single()

            assertEquals(book, store.delete(only.id))
            assertEquals(
                1,
                store.state.value!!
                    .identities.size,
            )
        }

    @Test
    fun `deleting the active card falls back to the first and writes it to Room`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            val ada = store.load().identities.single()
            val work = store.add("work").identities.first { it.label == "work" }
            val travel = store.add("travel").identities.first { it.label == "travel" }
            store.activate(travel.id)
            val before = written.size

            val book = store.delete(travel.id)

            assertEquals(listOf(ada.id, work.id), book.identities.map { it.id })
            assertEquals(ada.id, book.active?.id)
            assertEquals(before + 1, written.size)
            assertEquals("Ada", written.last().displayName)
        }

    @Test
    fun `an unknown active id falls back to the first card`() =
        runBlocking {
            val file = File(dir.toFile(), "identities.json")
            file.writeText(
                """{"version":1,"activeId":"gone","identities":[{"id":"a","label":"work"},{"id":"b","label":"home"}]}""",
            )

            assertEquals("a", store(file).load().active?.id)
        }

    @Test
    fun `corruption and a newer version read as an empty list`() =
        runBlocking {
            val corrupt = File(dir.toFile(), "corrupt.json").apply { writeText("not json") }
            assertEquals(IdentityBook(), store(corrupt).load())

            val newer =
                File(dir.toFile(), "newer.json").apply {
                    writeText("""{"version":99,"activeId":"","identities":[]}""")
                }
            assertEquals(IdentityBook(), store(newer).load())
        }

    @Test
    fun `the card count and every field are capped`() =
        runBlocking {
            val store = store(seed = { Profile(displayName = "Ada") })
            store.load()
            repeat(MAX_IDENTITIES + 3) { store.add("card $it") }
            assertEquals(
                MAX_IDENTITIES,
                store.state.value!!
                    .identities.size,
            )

            store.saveActive(
                displayName = "n".repeat(MAX_NAME_LENGTH + 20),
                phone = "1".repeat(MAX_PHONE_LENGTH + 20),
                email = "e".repeat(MAX_EMAIL_LENGTH + 20),
                social = "s".repeat(MAX_SOCIAL_LENGTH + 20),
                note = "x".repeat(MAX_NOTE_LENGTH + 20),
            )
            val active = store.state.value!!.active!!
            assertEquals(MAX_NAME_LENGTH, active.displayName.length)
            assertEquals(MAX_PHONE_LENGTH, active.phone.length)
            assertEquals(MAX_EMAIL_LENGTH, active.email.length)
            assertEquals(MAX_SOCIAL_LENGTH, active.social.length)
            assertEquals(MAX_NOTE_LENGTH, active.note.length)
        }

    @Test
    fun `the in-memory fake follows the same contract`() =
        runBlocking {
            val fake = FakeIdentities()
            fake.add("work")
            val work =
                fake.state.value!!
                    .identities
                    .single()

            fake.activate(work.id)

            assertEquals(
                work.id,
                fake.state.value!!
                    .active
                    ?.id,
            )
            assertTrue(fake.writes > 0)
            assertFalse(
                fake.state.value!!
                    .identities
                    .isEmpty(),
            )
        }

    /** A minimal [Identities] for screens and view models that should not touch disk. */
    private class FakeIdentities : Identities {
        private val _state = MutableStateFlow<IdentityBook?>(null)
        override val state: StateFlow<IdentityBook?> = _state.asStateFlow()
        var writes = 0
            private set

        override suspend fun load(): IdentityBook = (_state.value ?: IdentityBook()).also { _state.value = it }

        override suspend fun save(identity: Identity): IdentityBook {
            val book = load()
            val list = book.identities.filterNot { it.id == identity.id } + identity
            return publish(IdentityBook(list, book.activeId).normalized()).also { writes++ }
        }

        override suspend fun saveActive(
            displayName: String,
            phone: String,
            email: String,
            social: String,
            note: String,
        ): IdentityBook {
            val active = load().active ?: Identity(id = "fake-1")
            return save(
                active.copy(displayName = displayName, phone = phone, email = email, social = social, note = note),
            )
        }

        override suspend fun add(label: String): IdentityBook {
            val book = load()
            return save(Identity(id = "fake-${book.identities.size + 1}", label = label))
        }

        override suspend fun activate(id: String): IdentityBook {
            val book = load()
            return publish(book.copy(activeId = id).normalized()).also { writes++ }
        }

        override suspend fun delete(id: String): IdentityBook {
            val book = load()
            if (book.identities.size <= 1) return book
            return publish(book.copy(identities = book.identities.filterNot { it.id == id }).normalized())
                .also { writes++ }
        }

        private fun publish(book: IdentityBook): IdentityBook = book.also { _state.value = it }
    }
}
