package com.ping.app.ui.contacts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ping.app.data.ContactExtras
import com.ping.app.data.ContactExtrasStore
import com.ping.app.data.ContactLabel
import com.ping.app.data.ContactRepository
import com.ping.app.data.FileContactExtrasStore
import com.ping.app.data.MemoryContactExtrasStore
import com.ping.app.model.Contact
import com.ping.app.ui.UiState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

@HiltViewModel(assistedFactory = ContactDetailViewModel.Factory::class)
class ContactDetailViewModel
    @AssistedInject
    constructor(
        private val contactRepository: ContactRepository,
        @Assisted private val contactId: String,
        // Null only in unit tests that build the view model without Hilt; extras then live in memory.
        @ApplicationContext context: Context? = null,
    ) : ViewModel() {

        @AssistedFactory
        interface Factory {
            fun create(contactId: String): ContactDetailViewModel
        }

        private val extrasStore: ContactExtrasStore =
            context?.let { FileContactExtrasStore(File(it.filesDir, "contact-extras.json")) }
                ?: MemoryContactExtrasStore()

        private val _state = MutableStateFlow<UiState<Contact?>>(UiState.Loading)

        /**
         * [UiState.Loading] until the first read finishes, then the card or [UiState.Ready] with a
         * null value when the id is unknown or the card was deleted.
         */
        val state: StateFlow<UiState<Contact?>> = _state

        private val _extras = MutableStateFlow(ContactExtras())

        /** The labels, custom fields and note history stored beside the card. */
        val extras: StateFlow<ContactExtras> = _extras

        init {
            viewModelScope.launch {
                if (contactId.isBlank()) {
                    _state.value = UiState.Ready(null)
                    return@launch
                }
                try {
                    _extras.value = extrasStore.load(contactId)
                    _state.value = UiState.Ready(contactRepository.getById(contactId))
                } catch (e: Exception) {
                    _state.value = UiState.Failed(e)
                }
            }
        }

        fun deleteContact(contact: Contact) {
            viewModelScope.launch {
                contactRepository.delete(contact)
                extrasStore.delete(contact.id)
            }
        }

        fun save(contact: Contact) {
            viewModelScope.launch {
                contactRepository.update(contact)
                _state.value = UiState.Ready(contact)
            }
        }

        fun toggleFavorite(contact: Contact) {
            viewModelScope.launch {
                val updated = contact.copy(isFavorite = !contact.isFavorite)
                contactRepository.update(updated)
                _state.value = UiState.Ready(updated)
            }
        }

        /** Adds [text] to the top of the note history; blank text is ignored. */
        fun addNote(text: String) {
            updateExtras { it.withNote(text, System.currentTimeMillis()) }
        }

        /** Removes the note at [index] in the displayed (newest first) history. */
        fun deleteNote(index: Int) {
            updateExtras { it.withoutNote(index) }
        }

        fun setLabel(
            label: ContactLabel,
            on: Boolean,
        ) {
            updateExtras { it.withLabel(label, on) }
        }

        fun setCustomField(
            name: String,
            value: String,
        ) {
            updateExtras { it.withField(name, value) }
        }

        fun removeCustomField(name: String) {
            updateExtras { it.withoutField(name) }
        }

        private fun updateExtras(transform: (ContactExtras) -> ContactExtras) {
            val updated = transform(_extras.value)
            _extras.value = updated
            if (contactId.isBlank()) return
            viewModelScope.launch {
                extrasStore.save(contactId, updated)
            }
        }
    }
