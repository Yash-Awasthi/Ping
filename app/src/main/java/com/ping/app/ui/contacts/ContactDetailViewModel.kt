package com.ping.app.ui.contacts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ping.app.data.ContactRepository
import com.ping.app.model.Contact
import com.ping.app.ui.UiState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = ContactDetailViewModel.Factory::class)
class ContactDetailViewModel
    @AssistedInject
    constructor(
        private val contactRepository: ContactRepository,
        @Assisted contactId: String,
    ) : ViewModel() {

        @AssistedFactory
        interface Factory {
            fun create(contactId: String): ContactDetailViewModel
        }

        private val _state = MutableStateFlow<UiState<Contact?>>(UiState.Loading)

        /**
         * [UiState.Loading] until the first read finishes, then the card or [UiState.Ready] with a
         * null value when the id is unknown or the card was deleted.
         */
        val state: StateFlow<UiState<Contact?>> = _state

        init {
            viewModelScope.launch {
                _state.value =
                    if (contactId.isBlank()) {
                        UiState.Ready(null)
                    } else {
                        try {
                            UiState.Ready(contactRepository.getById(contactId))
                        } catch (e: Exception) {
                            UiState.Failed(e)
                        }
                    }
            }
        }

        fun deleteContact(contact: Contact) {
            viewModelScope.launch { contactRepository.delete(contact) }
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
    }
