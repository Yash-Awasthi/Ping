package com.ping.app.ui.contacts

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.data.ContactRepository
import com.ping.app.model.Contact
import com.ping.app.ui.UiState
import com.ping.app.ui.screenshots.FakeContactDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The detail screen tells "still reading" from "this id is gone". The unknown id is Ready(null),
 * not Failed: a deleted card is ordinary, and only a repository that threw is an error.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ContactDetailStateTest {
    private val card = Contact(id = "known", displayName = "Ada", phone = "555")

    private fun stateFor(
        contactId: String,
        contacts: List<Contact> = listOf(card),
    ): UiState<Contact?> {
        val viewModel = ContactDetailViewModel(ContactRepository(FakeContactDao(contacts)), contactId)
        return runBlocking {
            withTimeout(5_000) { viewModel.state.first { it !is UiState.Loading } }
        }
    }

    @Test
    fun `a known id ends ready with the contact`() {
        assertEquals(UiState.Ready(card), stateFor(card.id))
    }

    @Test
    fun `an unknown id ends ready with null`() {
        assertEquals(UiState.Ready(null), stateFor("deleted"))
    }

    @Test
    fun `a blank id never reads and ends ready with null`() {
        assertEquals(UiState.Ready(null), stateFor("", emptyList()))
    }
}
