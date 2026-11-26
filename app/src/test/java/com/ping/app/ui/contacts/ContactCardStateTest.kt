package com.ping.app.ui.contacts

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.data.ContactLabel
import com.ping.app.data.ContactRepository
import com.ping.app.model.Contact
import com.ping.app.ui.UiState
import com.ping.app.ui.readyValue
import com.ping.app.ui.screenshots.FakeContactDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The detail screen's extras behave like a small, capped ledger: a note is newest first, a label is
 * a toggle, and a custom field is keyed by its name rather than appended every time.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ContactCardStateTest {
    private val card = Contact(id = "known", displayName = "Ada", phone = "555")

    private fun loaded(): ContactDetailViewModel {
        val viewModel = ContactDetailViewModel(ContactRepository(FakeContactDao(listOf(card))), card.id)
        // The first state is Ready only after the extras read has landed too.
        runBlocking { withTimeout(5_000) { viewModel.state.first { it !is UiState.Loading } } }
        return viewModel
    }

    @Test
    fun `a note lands on top and deleting one keeps the rest`() {
        val vm = loaded()
        vm.addNote("first")
        vm.addNote("second")
        assertEquals(listOf("second", "first"), noteTexts(vm))
        vm.deleteNote(0)
        assertEquals(listOf("first"), noteTexts(vm))
        vm.deleteNote(7)
        assertEquals(listOf("first"), noteTexts(vm))
    }

    private fun noteTexts(vm: ContactDetailViewModel): List<String> {
        val notes = vm.extras.value.notes
        return notes.map { it.text }
    }

    @Test
    fun `a blank note is ignored`() {
        val vm = loaded()
        vm.addNote("   ")
        val extras = vm.extras.value
        assertTrue(extras.notes.isEmpty())
    }

    @Test
    fun `a label toggles on and off`() {
        val vm = loaded()
        vm.setLabel(ContactLabel.WORK, true)
        assertEquals(setOf(ContactLabel.WORK), vm.extras.value.labels)
        vm.setLabel(ContactLabel.WORK, false)
        val extras = vm.extras.value
        assertTrue(extras.labels.isEmpty())
    }

    @Test
    fun `a custom field is added, replaced and removed by name`() {
        val vm = loaded()
        vm.setCustomField("Matrix", "@ada:matrix.org")
        vm.setCustomField("Matrix", "@ada:elsewhere")
        val fields = vm.extras.value.fields
        assertEquals(1, fields.size)
        assertEquals("@ada:elsewhere", fields[0].value)
        vm.removeCustomField("Matrix")
        val after = vm.extras.value
        assertTrue(after.fields.isEmpty())
    }

    @Test
    fun `saving a card still updates the repository`() {
        val viewModel = loaded()
        viewModel.save(card.copy(displayName = "Ada Lovelace"))
        runBlocking {
            withTimeout(5_000) {
                viewModel.state.first { it == UiState.Ready(card.copy(displayName = "Ada Lovelace")) }
            }
        }
        val state = viewModel.state.value
        val ready = state.readyValue
        assertEquals("Ada Lovelace", ready?.displayName)
    }
}
