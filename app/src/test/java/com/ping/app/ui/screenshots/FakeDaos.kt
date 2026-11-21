package com.ping.app.ui.screenshots

import com.ping.app.data.ContactRepository
import com.ping.app.data.ProfileRepository
import com.ping.app.data.local.ContactDao
import com.ping.app.data.local.ProfileDao
import com.ping.app.model.Contact
import com.ping.app.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory stand-ins for the two Room DAOs, so a screen can be rendered by Robolectric with the
 * same repositories it uses on a phone and no database, Hilt graph or device.
 */
internal class FakeProfileDao(
    initial: Profile? = null,
) : ProfileDao {
    private val row = MutableStateFlow(initial)

    override fun observe(id: String): Flow<Profile?> = row

    override suspend fun get(id: String): Profile? = row.value

    override suspend fun upsert(profile: Profile) {
        row.value = profile
    }
}

internal class FakeContactDao(
    initial: List<Contact> = emptyList(),
) : ContactDao {
    private val rows = MutableStateFlow(initial)

    override fun observeAll(): Flow<List<Contact>> = rows.map { list -> list.sortedByDescending { it.receivedAt } }

    override suspend fun getById(id: String): Contact? = rows.value.firstOrNull { it.id == id }

    override suspend fun insert(contact: Contact) {
        rows.value = rows.value.filterNot { it.id == contact.id } + contact
    }

    override suspend fun insertAll(contacts: List<Contact>) {
        rows.value = rows.value + contacts
    }

    override suspend fun update(contact: Contact) = insert(contact)

    override suspend fun delete(contact: Contact) {
        rows.value = rows.value.filterNot { it.id == contact.id }
    }

    override suspend fun deleteAll() {
        rows.value = emptyList()
    }

    override suspend fun count(): Int = rows.value.size

    override fun observeCount(): Flow<Int> = rows.map { it.size }
}

internal fun repositories(
    profile: Profile? = null,
    contacts: List<Contact> = emptyList(),
): Pair<ProfileRepository, ContactRepository> =
    ProfileRepository(FakeProfileDao(profile)) to ContactRepository(FakeContactDao(contacts))
