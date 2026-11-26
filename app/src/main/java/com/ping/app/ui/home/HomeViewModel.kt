package com.ping.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ping.app.data.ContactRepository
import com.ping.app.data.ProfileRepository
import com.ping.app.model.Profile
import com.ping.app.ui.UiState
import com.ping.app.ui.asUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        profileRepository: ProfileRepository,
        contactRepository: ContactRepository,
    ) : ViewModel() {

        /** Loading first, then the card or Ready(null); the share button waits for a real answer. */
        val profile: StateFlow<UiState<Profile?>> =
            profileRepository.profile
                .asUiState()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

        val contactCount: StateFlow<Int> =
            contactRepository.contactCount
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    }
